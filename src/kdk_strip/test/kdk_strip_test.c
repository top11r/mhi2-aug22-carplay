/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 *
 * Stamps into a fake 328x181 framebuffer, reads the strip back as the cockpit does (RGB,
 * 4 data bytes + 1 parity) and checks that nothing else and no GL state changed. */
#include <assert.h>
#include <math.h>
#include <stdio.h>

#define KDK_STRIP_TESTING
#include "../native/kdk_strip.c"

#define W 328
#define H 181
typedef struct { int fbo, box[4], scissor, dither; float color[4]; unsigned char mask[4]; } state_t;
static state_t st = { 7, { 3, 4, 50, 60 }, 0, 1, { 0.1f, 0.2f, 0.3f, 0.4f }, { 1, 0, 1, 0 } };
static unsigned char fb[H][W][4];

static void f_bind(unsigned t, unsigned f) { assert(t == GL_FRAMEBUFFER); st.fbo = (int)f; }
static void f_color(float r, float g, float b, float a) {
    st.color[0] = r; st.color[1] = g; st.color[2] = b; st.color[3] = a;
}
static void f_mask(unsigned char r, unsigned char g, unsigned char b, unsigned char a) {
    st.mask[0] = r; st.mask[1] = g; st.mask[2] = b; st.mask[3] = a;
}
static int *cap(unsigned c) {
    assert(c == GL_SCISSOR_TEST || c == GL_DITHER);
    return c == GL_DITHER ? &st.dither : &st.scissor;
}
static void f_disable(unsigned c) { *cap(c) = 0; }
static void f_enable(unsigned c) { *cap(c) = 1; }
static unsigned char f_isenabled(unsigned c) { return (unsigned char)*cap(c); }
static void f_getb(unsigned n, unsigned char *v) { assert(n == GL_COLOR_WRITEMASK); memcpy(v, st.mask, 4); }
static void f_getf(unsigned n, float *v) { assert(n == GL_COLOR_CLEAR_VALUE); memcpy(v, st.color, sizeof(st.color)); }
static void f_geti(unsigned n, int *v) {
    if (n == GL_FRAMEBUFFER_BINDING) *v = st.fbo;
    else { assert(n == GL_SCISSOR_BOX); memcpy(v, st.box, sizeof(st.box)); }
}
static void f_scissor(int x, int y, int w, int h) { st.box[0] = x; st.box[1] = y; st.box[2] = w; st.box[3] = h; }
static void f_clear(unsigned bits) {
    int x, y, c;
    assert(bits == GL_COLOR_BUFFER_BIT && st.fbo == 0 && st.scissor && !st.dither);
    for (y = st.box[1]; y < st.box[1] + st.box[3]; y++)
        for (x = st.box[0]; x < st.box[0] + st.box[2]; x++)
            for (c = 0; c < 4; c++)
                if (st.mask[c]) fb[y][x][c] = (unsigned char)lrintf(st.color[c] * 255.0f);
}

int main(void) {
    unsigned char rgb[STRIP_WIDTH * 3], data[24];
    state_t before;
    int x, y, i;
    memset(fb, 0x5a, sizeof(fb));
    gl.glBindFramebuffer = f_bind; gl.glClear = f_clear; gl.glClearColor = f_color;
    gl.glColorMask = f_mask; gl.glDisable = f_disable; gl.glEnable = f_enable;
    gl.glGetBooleanv = f_getb; gl.glGetFloatv = f_getf; gl.glGetIntegerv = f_geti;
    gl.glIsEnabled = f_isenabled; gl.glScissor = f_scissor;

    before = st;
    stamp();
    assert(memcmp(&before, &st, sizeof(st)) == 0);

    for (x = 0; x < STRIP_WIDTH; x++) {
        memcpy(rgb + x * 3, fb[0][x], 3);
        assert(fb[0][x][3] == 0xff);
    }
    for (i = 0; i < 6; i++) memcpy(data + i * 4, rgb + i * 5, 4);
    assert(data[0] == 'A' && data[8] == 10 && memcmp(data + 11, "KDK-V1|1-0", 10) == 0);
    for (i = STRIP_CODED * 3; i < STRIP_WIDTH * 3; i++) assert(rgb[i] == 0xcd);
    for (y = 0; y < H; y++)
        for (x = y ? 0 : STRIP_WIDTH; x < W; x++)
            for (i = 0; i < 4; i++) assert(fb[y][x][i] == 0x5a);
    puts("kdk_strip_test: ok");
    return 0;
}
