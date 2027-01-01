/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 LuKa (@LuKa_dev) - the strip's bytes and why it is needed, from
 *   maneuver_render/kdk_annotation.h in https://github.com/luka-dev/mib2q-carplay-rgi
 * Copyright (C) 2026 top11r - the K3346 port as a preload library
 *
 * libkdk_strip.so: preloaded into maneuver_render (chefranov's binary, no source here).
 * The car's navigation tells the cockpit "follow the road" in a 100x1 pixel strip under its
 * maneuver picture. Left on when CarPlay takes over, the cockpit's Sport layout draws its
 * own straight arrow over our maneuver. This stamps stock's "follow off" strip
 * (guidanceview/annotation_follow_off.bin) into the bottom row of every frame, just before
 * the swap. displaymanager passes the row on, and hides it from the tile, only while
 * displaymanager.json lists window 97 as annotated: rgd_render_sup.sh checks that first. */
#include <dlfcn.h>
#include <stddef.h>
#include <string.h>

#define GL_DITHER              0x0BD0
#define GL_SCISSOR_BOX         0x0C10
#define GL_SCISSOR_TEST        0x0C11
#define GL_COLOR_CLEAR_VALUE   0x0C22
#define GL_COLOR_WRITEMASK     0x0C23
#define GL_COLOR_BUFFER_BIT    0x4000
#define GL_FRAMEBUFFER         0x8D40
#define GL_FRAMEBUFFER_BINDING 0x8CA6

#define STRIP_WIDTH 100
#define STRIP_CODED 10 /* pixels that carry data; the rest is 0xcd padding */

/* "KDK-V1|1-0" in blocks of 4 data bytes and 1 parity byte, read as RGB. */
static const unsigned char k_follow_off[STRIP_CODED * 3] = {
    0x41, 0x0b, 0x08, 0x00, 0x5f, 0x0d, 0x00, 0x01, 0x00, 0x11,
    0x0a, 0x00, 0x01, 0x4b, 0x51, 0x44, 0x4b, 0x2d, 0x56, 0x05,
    0x31, 0x7c, 0x31, 0x2d, 0x5d, 0x30, 0x00, 0x00, 0x00, 0x41,
};

static struct {
    void (*glBindFramebuffer)(unsigned, unsigned);
    void (*glClear)(unsigned);
    void (*glClearColor)(float, float, float, float);
    void (*glColorMask)(unsigned char, unsigned char, unsigned char, unsigned char);
    void (*glDisable)(unsigned);
    void (*glEnable)(unsigned);
    void (*glGetBooleanv)(unsigned, unsigned char *);
    void (*glGetFloatv)(unsigned, float *);
    void (*glGetIntegerv)(unsigned, int *);
    unsigned char (*glIsEnabled)(unsigned);
    void (*glScissor)(int, int, int, int);
} gl;

static void fill(int x, int width, int r, int g, int b) {
    gl.glScissor(x, 0, width, 1);
    gl.glClearColor(r / 255.0f, g / 255.0f, b / 255.0f, 1.0f);
    gl.glClear(GL_COLOR_BUFFER_BIT);
}

/* One-pixel clears: exact bytes, no shader, no blending. The renderer's state goes back. */
static void stamp(void) {
    int fbo, box[4], i;
    float color[4];
    unsigned char mask[4];
    unsigned char scissor = gl.glIsEnabled(GL_SCISSOR_TEST), dither = gl.glIsEnabled(GL_DITHER);
    gl.glGetIntegerv(GL_FRAMEBUFFER_BINDING, &fbo);
    gl.glGetIntegerv(GL_SCISSOR_BOX, box);
    gl.glGetFloatv(GL_COLOR_CLEAR_VALUE, color);
    gl.glGetBooleanv(GL_COLOR_WRITEMASK, mask);

    gl.glBindFramebuffer(GL_FRAMEBUFFER, 0);
    gl.glColorMask(1, 1, 1, 1);
    gl.glDisable(GL_DITHER);
    gl.glEnable(GL_SCISSOR_TEST);
    for (i = 0; i < STRIP_CODED; i++)
        fill(i, 1, k_follow_off[i * 3], k_follow_off[i * 3 + 1], k_follow_off[i * 3 + 2]);
    fill(STRIP_CODED, STRIP_WIDTH - STRIP_CODED, 0xcd, 0xcd, 0xcd);

    if (!scissor) gl.glDisable(GL_SCISSOR_TEST);
    if (dither) gl.glEnable(GL_DITHER);
    gl.glColorMask(mask[0], mask[1], mask[2], mask[3]);
    gl.glClearColor(color[0], color[1], color[2], color[3]);
    gl.glScissor(box[0], box[1], box[2], box[3]);
    gl.glBindFramebuffer(GL_FRAMEBUFFER, (unsigned)fbo);
}

#ifndef KDK_STRIP_TESTING
static int load(void) {
#define SYM(name) do {                                   \
        void *s = dlsym(RTLD_DEFAULT, #name);            \
        if (!s) return 0;                                \
        memcpy(&gl.name, &s, sizeof(s));                 \
    } while (0)
    SYM(glBindFramebuffer); SYM(glClear); SYM(glClearColor); SYM(glColorMask);
    SYM(glDisable); SYM(glEnable); SYM(glGetBooleanv); SYM(glGetFloatv);
    SYM(glGetIntegerv); SYM(glIsEnabled); SYM(glScissor);
#undef SYM
    return 1;
}

/* maneuver_render swaps through libdisplayinit's display_swap_buffers, which calls this.
 * It draws and swaps on one thread. */
__attribute__((visibility("default"))) unsigned eglSwapBuffers(void *display, void *surface) {
    static unsigned (*next)(void *, void *);
    static int loaded = -1;
    if (!next) {
        void *s = dlsym(RTLD_NEXT, "eglSwapBuffers");
        if (!s) return 0;
        memcpy(&next, &s, sizeof(s));
    }
    if (loaded < 0) loaded = load();
    if (loaded) stamp();
    return next(display, surface);
}
#endif
