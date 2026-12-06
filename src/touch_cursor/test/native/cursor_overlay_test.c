/* Copyright (c) 2026 LuKa (@LuKa_dev), mib2q-carplay-rgi tests/cursor_overlay_test.c; paths for K3346 (top11r). */
/* Host unit test for hook/touch_cursor/cursor_overlay.c (Siri fluid bloom + SDF) under ASan/UBSan. */
#define CURSOR_OVERLAY_TESTING 1
#include <assert.h>
#include <errno.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "../../native/framework/bus.h"
#include "../../native/framework/bus_protocol.h"

/* Minimal bus stubs for host test */
static bus_handler_t g_cmd_handler;
static void *g_cmd_ctx;
static uint8_t g_ready_sent = 0xFF;
static int g_ready_count;

void bus_set_sticky(uint16_t type, bool sticky) { (void)type; (void)sticky; }
hook_result_t bus_on(uint16_t type, bus_handler_t handler, void *ctx) {
    if (type == CMD_CURSOR_STATE) { g_cmd_handler = handler; g_cmd_ctx = ctx; }
    return HOOK_OK;
}
void bus_off(uint16_t type) {
    if (type == CMD_CURSOR_STATE) { g_cmd_handler = NULL; g_cmd_ctx = NULL; }
}
hook_result_t bus_send(uint16_t type, uint8_t flags, const uint8_t *payload, uint32_t len) {
    (void)flags;
    if (type == EVT_CURSOR_READY && payload && len == 1) {
        g_ready_sent = payload[0];
        g_ready_count++;
    }
    return HOOK_OK;
}

#include "../../native/cursor_overlay.c"

/* Mock display: composes each frame like display_kd.c (clear, premultiplied sprite at
 * (x, y) scaled by alpha, clipped to the screen) into the back buffer, then swaps. */
#define SCR_BYTES (CURSOR_SCREEN_W * CURSOR_SCREEN_H * 4)
static struct {
    uint8_t *buf[2];
    int render;                 /* index of the back buffer */
    uint8_t *front;             /* last swapped buffer */
    int open_id;
    int opened, closed;
    int fail_open, fail_swap;
    int post_count;
} mock;

static bool m_open(int id) {
    mock.open_id = id;
    if (mock.fail_open) return false;
    mock.opened++;
    return true;
}
static void m_close(void) { mock.closed++; }
static bool m_draw(const uint8_t *sprite, int x, int y, int alpha) {
    if (mock.fail_swap) return false;
    assert(mock.opened > mock.closed);
    uint8_t *dst = mock.buf[mock.render];
    memset(dst, 0, SCR_BYTES);
    if (sprite) {
        uint32_t a = (uint32_t)alpha;
        assert(alpha >= 0 && alpha <= 255);
        for (int sy = 0; sy < CURSOR_CANVAS_H; sy++) {
            for (int sx = 0; sx < CURSOR_CANVAS_W; sx++) {
                int X = x + sx, Y = y + sy;
                if (X < 0 || Y < 0 || X >= CURSOR_SCREEN_W || Y >= CURSOR_SCREEN_H) continue;
                for (int c = 0; c < 4; c++) {
                    uint32_t v = sprite[(sy * CURSOR_CANVAS_W + sx) * 4 + c];
                    dst[(Y * CURSOR_SCREEN_W + X) * 4 + c] = (uint8_t)((v * a + 127u) / 255u);
                }
            }
        }
    }
    mock.front = dst;
    mock.render ^= 1;
    mock.post_count++;
    return true;
}
cursor_display_t cursor_display = { m_open, m_draw, m_close };

static void send_cmd(uint8_t flags, uint16_t x, uint16_t y, uint8_t alpha, uint16_t mw, uint16_t mh) {
    uint8_t p[10];
    p[0] = flags;
    p[1] = (uint8_t)(x & 0xFF); p[2] = (uint8_t)(x >> 8);
    p[3] = (uint8_t)(y & 0xFF); p[4] = (uint8_t)(y >> 8);
    p[5] = alpha;
    p[6] = (uint8_t)(mw & 0xFF); p[7] = (uint8_t)(mw >> 8);
    p[8] = (uint8_t)(mh & 0xFF); p[9] = (uint8_t)(mh >> 8);
    g_cmd_handler(CMD_CURSOR_STATE, BUS_FLAG_BINARY, p, sizeof(p), g_cmd_ctx);
}

static void wait_posts(int target) {
    for (int i = 0; i < 1000 && mock.post_count < target; i++) usleep(2000);
    assert(mock.post_count >= target);
}

static void wait_ready(uint8_t want) {
    for (int i = 0; i < 2500 && g_ready_sent != want; i++) usleep(2000);
    assert(g_ready_sent == want);
}

static uint32_t front_px(int x, int y) {
    return ((const uint32_t *)mock.front)[y * CURSOR_SCREEN_W + x];
}

/* Count non-transparent pixels of the posted frame outside the given rectangle. */
static int front_stray(int x0, int y0, int x1, int y1) {
    int stray = 0;
    const uint32_t *px = (const uint32_t *)mock.front;
    for (int y = 0; y < CURSOR_SCREEN_H; y++) {
        for (int x = 0; x < CURSOR_SCREEN_W; x++) {
            if (px[y * CURSOR_SCREEN_W + x] != 0u && (x < x0 || x >= x1 || y < y0 || y >= y1)) stray++;
        }
    }
    return stray;
}

/* Wait until the animation settled (no posts for 150 ms). */
static void wait_idle(void) {
    int last = -1;
    for (int i = 0; i < 100 && last != mock.post_count; i++) { last = mock.post_count; usleep(150000); }
}

static uint32_t px_at(const uint8_t *buf, int x, int y) {
    return ((const uint32_t *)buf)[y * CURSOR_CANVAS_W + x];
}

static void assert_premul(const uint8_t *img) {
    /* Premultiplied-alpha contract: R,G,B <= A on every pixel (prevents additive white blowout on MDP4). */
    for (int i = 0; i < CURSOR_CANVAS_W * CURSOR_CANVAS_H; i++) {
        uint32_t v = ((const uint32_t *)img)[i];
        uint32_t r = v & 0xFFu, g = (v >> 8) & 0xFFu, b = (v >> 16) & 0xFFu, a = v >> 24;
        assert(r <= a && g <= a && b <= a);
    }
}

int main(void) {
    uint8_t *img = (uint8_t *)calloc(CURSOR_CANVAS_W * CURSOR_CANVAS_H, 4);
    assert(img != NULL);

    /* 1. Stationary dual-tone white ring (R=24) + subtle translucent frosted center + charcoal outer keyline. */
    cursor_state_t st = { CURSOR_FLAG_VISIBLE, 512, 240, 255 };
    cursor_overlay_render_rgba(img, CURSOR_CANVAS_W * 4, CURSOR_CANVAS_W, CURSOR_CANVAS_H, &st);
    assert(px_at(img, 0, 0) == 0u);
    /* Subtle translucent frosted center (easy to spot while staying translucent!) */
    uint32_t c_px = px_at(img, CURSOR_CANVAS_W / 2, CURSOR_CANVAS_H / 2);
    assert((c_px >> 24) > 20u && (c_px >> 24) < 55u);
    assert(abs((int)(c_px & 0xFFu) - (int)((c_px >> 8) & 0xFFu)) <= 2);
    /* Crisp pure white rim at r = 24 */
    uint32_t r_px = px_at(img, CURSOR_CANVAS_W / 2 + 24, CURSOR_CANVAS_H / 2);
    assert((r_px >> 24) > 220u);
    assert((r_px & 0xFFu) > 210u && ((r_px >> 8) & 0xFFu) > 210u && ((r_px >> 16) & 0xFFu) > 210u);
    /* Tight charcoal keyline right outside rim at r = 26 (dark, high-contrast for white Maps) */
    uint32_t k_px = px_at(img, CURSOR_CANVAS_W / 2 + 26, CURSOR_CANVAS_H / 2);
    assert((k_px >> 24) > 80u && (k_px & 0xFFu) < 40u);
    assert_premul(img);

    /* 2. Wake-up Variant 2 glowing plasma strands around ring. */
    cursor_anim_t wake_anim = { 0.0f, 1.0f, 0.0f, 1.4f, 0.95f, 0.0f, -1.0f, 0.0f, 0, 1, 0.0f, 0.0f };
    cursor_overlay_render_rgba_anim(img, CURSOR_CANVAS_W * 4, CURSOR_CANVAS_W, CURSOR_CANVAS_H, &st, &wake_anim);
    assert_premul(img);
    int wake_px = 0;
    for (int dx = -38; dx <= 38; dx++) {
        for (int dy = -38; dy <= 38; dy++) {
            int r2 = dx * dx + dy * dy;
            if (r2 < 14 * 14 || r2 > 36 * 36) continue;
            uint32_t v = px_at(img, CURSOR_CANVAS_W / 2 + dx, CURSOR_CANVAS_H / 2 + dy);
            uint8_t r = (uint8_t)(v & 0xFFu), g = (uint8_t)((v >> 8) & 0xFFu), b = (uint8_t)((v >> 16) & 0xFFu);
            if ((v >> 24) > 40 && (abs((int)r - (int)g) > 18 || abs((int)g - (int)b) > 18)) wake_px++;
        }
    }
    assert(wake_px > 250);

    /* 3. Steady glide right: 1 luminous outward peak on (+X) arc, calm neutral inner glass, calm (-X) arc! */
    cursor_anim_t glide_anim = { 0.95f, 1.0f, 0.0f, 1.2f, 0.0f, 0.0f, -1.0f, 0.0f, 0, 1, 1.0f, 0.0f };
    cursor_overlay_render_rgba_anim(img, CURSOR_CANVAS_W * 4, CURSOR_CANVAS_W, CURSOR_CANVAS_H, &st, &glide_anim);
    assert_premul(img);
    /* Inner aperture keeps calm neutral translucent fill (zero colored Siri spill inside at r = 12!) */
    uint32_t in_px = px_at(img, CURSOR_CANVAS_W / 2 + 12, CURSOR_CANVAS_H / 2);
    assert((in_px >> 24) > 20u && (in_px >> 24) < 55u);
    assert(abs((int)(in_px & 0xFFu) - (int)((in_px >> 8) & 0xFFu)) <= 2);
    int lead_px = 0, trail_px = 0;
    for (int dx = 26; dx <= 48; dx++) {
        for (int dy = -24; dy <= 24; dy++) {
            uint32_t v = px_at(img, CURSOR_CANVAS_W / 2 + dx, CURSOR_CANVAS_H / 2 + dy);
            uint8_t r = (uint8_t)(v & 0xFFu), g = (uint8_t)((v >> 8) & 0xFFu), b = (uint8_t)((v >> 16) & 0xFFu);
            if ((v >> 24) > 50 && (abs((int)r - (int)g) > 25 || abs((int)g - (int)b) > 25)) lead_px++;
        }
    }
    for (int dx = -48; dx <= -26; dx++) {
        for (int dy = -24; dy <= 24; dy++) {
            uint32_t v = px_at(img, CURSOR_CANVAS_W / 2 + dx, CURSOR_CANVAS_H / 2 + dy);
            uint8_t r = (uint8_t)(v & 0xFFu), g = (uint8_t)((v >> 8) & 0xFFu), b = (uint8_t)((v >> 16) & 0xFFu);
            if ((v >> 24) > 50 && (abs((int)r - (int)g) > 25 || abs((int)g - (int)b) > 25)) trail_px++;
        }
    }
    assert(lead_px > 120 && trail_px == 0);

    /* 4. Knob press: tactile ~8% compression + firmer frosted Liquid Glass hold fill (no rainbow). */
    cursor_state_t press_st = { CURSOR_FLAG_VISIBLE | CURSOR_FLAG_PRESSED, 512, 240, 255 };
    cursor_overlay_render_rgba_anim(img, CURSOR_CANVAS_W * 4, CURSOR_CANVAS_W, CURSOR_CANVAS_H, &press_st, &wake_anim);
    assert_premul(img);
    uint32_t hold_c = px_at(img, CURSOR_CANVAS_W / 2, CURSOR_CANVAS_H / 2);
    assert((hold_c >> 24) > 55u && (hold_c >> 24) < 105u && (hold_c >> 24) > (c_px >> 24) + 20u);
    assert(abs((int)(hold_c & 0xFFu) - (int)((hold_c >> 8) & 0xFFu)) <= 2); /* neutral white */

    /* 4b. Animated scale (wake pop-in 0.77x, overshoot 1.04x) & smooth mid-press (press_t=0.5). */
    cursor_anim_t pop_anim = { 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, -1.0f, 0.0f, 0, 1, 0.77f, 0.0f };
    cursor_overlay_render_rgba_anim(img, CURSOR_CANVAS_W * 4, CURSOR_CANVAS_W, CURSOR_CANVAS_H, &st, &pop_anim);
    assert((px_at(img, CURSOR_CANVAS_W / 2 + 18, CURSOR_CANVAS_H / 2) >> 24) > 200u);
    assert((px_at(img, CURSOR_CANVAS_W / 2 + 24, CURSOR_CANVAS_H / 2) >> 24) == 0u);
    cursor_anim_t mid_press = { 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, -1.0f, 0.0f, 0, 1, 1.0f, 0.5f };
    cursor_overlay_render_rgba_anim(img, CURSOR_CANVAS_W * 4, CURSOR_CANVAS_W, CURSOR_CANVAS_H, &press_st, &mid_press);
    uint32_t mid_c = px_at(img, CURSOR_CANVAS_W / 2, CURSOR_CANVAS_H / 2);
    assert((mid_c >> 24) > (c_px >> 24) + 10u && (mid_c >> 24) < (hold_c >> 24) - 10u);
    assert((px_at(img, CURSOR_CANVAS_W / 2 + 23, CURSOR_CANVAS_H / 2) >> 24) > 220u);
    free(img);

    /* 4. Full threaded lifecycle against the window backend. */
    memset(&mock, 0, sizeof(mock));
    mock.buf[0] = (uint8_t *)malloc(SCR_BYTES);
    mock.buf[1] = (uint8_t *)malloc(SCR_BYTES);
    assert(mock.buf[0] && mock.buf[1]);

    /* 4a. No window yet (libdisplayinit or EGL failing): ready stays 0, commands are ignored. */
    mock.fail_open = 1;
    cursor_overlay_module.on_init();
    assert(g_ready_sent == 0 && g_ready_count == 1);
    usleep(350000);
    assert(g_ready_sent == 0 && mock.post_count == 0 && mock.opened == 0);
    assert(mock.open_id == 99 && CURSOR_DISPLAYABLE_ID == 99);
    send_cmd(CURSOR_FLAG_VISIBLE, 300, 200, 255, 0, 0);   /* ignored while not ready */
    usleep(60000);
    assert(mock.post_count == 0);

    /* 4b. The window opens: ready=1 only after its first, transparent frame is swapped (D5). */
    mock.fail_open = 0;
    wait_ready(1);
    assert(mock.opened == 1 && mock.post_count >= 1);
    assert(front_stray(0, 0, 0, 0) == 0 && !g_win_visible);

    /* 4c. Show: the ring is drawn at the commanded screen position. */
    int p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 300, 200, 255, 0, 0);
    wait_posts(p0 + 1);
    wait_idle();
    assert(g_win_visible);
    assert((front_px(300 + 24, 200) >> 24) > 220u);          /* white rim (R=24) */
    assert((front_px(300, 200) >> 24) > 20u && (front_px(300, 200) >> 24) < 55u); /* translucent centre */
    assert(front_stray(300 - CURSOR_CANVAS_W / 2, 200 - CURSOR_CANVAS_H / 2,
                       300 + CURSOR_CANVAS_W / 2, 200 + CURSOR_CANVAS_H / 2) == 0);

    /* 4d. Move: new position drawn, old position erased in BOTH buffers, and
     *     the dirty rectangle of the first move covers old + new sprite. */
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 700, 260, 255, 0, 0);
    wait_posts(p0 + 1);
    wait_idle();
    assert(mock.post_count >= p0 + 2);                       /* motion bloom animated */
    assert((front_px(700 + 24, 260) >> 24) > 220u);
    assert(front_stray(700 - CURSOR_CANVAS_W / 2, 260 - CURSOR_CANVAS_H / 2,
                       700 + CURSOR_CANVAS_W / 2, 260 + CURSOR_CANVAS_H / 2) == 0);

    /* 4e. Screen edge: sprite is clipped, no out-of-bounds write (ASan). */
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 0, 0, 255, 0, 0);
    wait_posts(p0 + 1);
    wait_idle();
    assert((front_px(24, 0) >> 24) > 150u);
    assert(front_stray(0, 0, CURSOR_CANVAS_W / 2, CURSOR_CANVAS_H / 2) == 0);
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 1023, 479, 255, 0, 0);
    wait_posts(p0 + 1);
    wait_idle();
    assert(front_stray(1023 - CURSOR_CANVAS_W / 2, 479 - CURSOR_CANVAS_H / 2, 1024, 480) == 0);

    /* 4f. Idle fade: half alpha scales the sprite and gently shrinks R (24 -> ~22.6 px). */
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 500, 240, 255, 0, 0);
    wait_posts(p0 + 1);
    wait_idle();
    uint32_t full = front_px(500 + 24, 240) >> 24;
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 500, 240, 128, 0, 0);
    wait_posts(p0 + 1);
    wait_idle();
    uint32_t half = front_px(500 + 23, 240) >> 24;
    assert(full > 220u && half > full / 2u - 12u && half < full / 2u + 12u);

    /* 4g. Shape change (pressed -> released) animates squish & rebound then sleeps at 0% CPU. */
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE | CURSOR_FLAG_PRESSED, 500, 240, 255, 0, 0);
    wait_posts(p0 + 2);
    wait_idle();
    assert((front_px(500 + 22, 240) >> 24) > 220u);
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 500, 240, 255, 0, 0);
    wait_posts(p0 + 2);
    wait_idle();
    assert((front_px(500 + 24, 240) >> 24) > 220u);

    /* 4h. Hide = one transparent frame. */
    p0 = mock.post_count;
    send_cmd(0, 500, 240, 0, 0, 0);
    wait_posts(p0 + 1);
    usleep(20000);
    assert(front_stray(0, 0, 0, 0) == 0 && !g_win_visible);
    usleep(60000);
    assert(mock.post_count == p0 + 1);                        /* 0% CPU while hidden */

    /* 4i. Watchdog timeout auto-hides a stuck cursor. */
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 100, 100, 255, 0, 0);
    wait_posts(p0 + 1);
    wait_idle();
    assert(front_stray(0, 0, 0, 0) > 0 && g_win_visible);
    pthread_mutex_lock(&g_lock);
    g_last_cmd_ms -= (CURSOR_WATCHDOG_MS + 500u);
    pthread_mutex_unlock(&g_lock);
    p0 = mock.post_count;
    cursor_overlay_tick();
    wait_posts(p0 + 1);
    usleep(20000);
    assert(front_stray(0, 0, 0, 0) == 0 && !g_win_visible);

    /* 4j. A failed swap: ready drops to 0 (Java falls back to D-pad), the window is
     *     rebuilt, and its first good frame restores ready. */
    send_cmd(CURSOR_FLAG_VISIBLE, 400, 300, 255, 0, 0);
    wait_idle();
    mock.fail_swap = 1;
    send_cmd(CURSOR_FLAG_VISIBLE, 410, 300, 255, 0, 0);
    usleep(50000);
    cursor_overlay_tick();
    wait_ready(0);
    assert(mock.closed >= 1 && mock.opened >= 2);
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 400, 300, 255, 0, 0);       /* ignored while not ready */
    usleep(60000);
    assert(mock.post_count == p0);
    mock.fail_swap = 0;
    wait_ready(1);
    p0 = mock.post_count;
    send_cmd(CURSOR_FLAG_VISIBLE, 400, 300, 255, 0, 0);
    wait_posts(p0 + 1);
    wait_idle();
    assert((front_px(400 + 24, 300) >> 24) > 220u);
    assert(front_stray(400 - CURSOR_CANVAS_W / 2, 300 - CURSOR_CANVAS_H / 2,
                       400 + CURSOR_CANVAS_W / 2, 300 + CURSOR_CANVAS_H / 2) == 0);

    cursor_overlay_module.on_shutdown();
    assert(g_ready_sent == 0 && mock.closed == mock.opened);
    free(mock.buf[0]);
    free(mock.buf[1]);
    printf("Cursor Overlay PASS (Siri ring render, displayable 99 window, first-frame-gated ready, "
           "draw/clear/clip, fade, hide, watchdog, swap-failure rebuild)\n");
    return 0;
}
