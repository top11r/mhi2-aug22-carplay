/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 *
 * The ring's window on K3346, which has no QNX Screen: an OpenKODE window from the stock
 * libdisplayinit.so, the recipe chefranov's maneuver_render uses (display_init, eglGetDisplay,
 * RGBA8888 config, display_create_window with the displayable id as caption, ES 2 context,
 * then display_swap_buffers' own steps, see kd_draw). The displaymanager composes the
 * window, premultiplied, while the active context lists the id (design D4). Everything runs
 * on the overlay thread, which owns the GL context. Libraries are dlopened: the toolchain has
 * no EGL/GLES import libraries. */
#include "cursor_overlay.h"
#include "framework/logging.h"

#include <dlfcn.h>
#include <stddef.h>
#include <string.h>
#include <stdint.h>

DEFINE_LOG_MODULE(CURSOR_KD);

/* EGL / GLES2 values used here (Khronos headers). */
#define EGL_ALPHA_SIZE             0x3021
#define EGL_SURFACE_TYPE           0x3033
#define EGL_RENDERABLE_TYPE        0x3040
#define EGL_WINDOW_BIT             0x0004
#define EGL_OPENGL_ES2_BIT         0x0004
#define EGL_BLUE_SIZE              0x3022
#define EGL_GREEN_SIZE             0x3023
#define EGL_RED_SIZE               0x3024
#define EGL_NONE                   0x3038
#define EGL_CONTEXT_CLIENT_VERSION 0x3098
#define EGL_OPENGL_ES_API          0x30A0
#define GL_TRIANGLE_STRIP          0x0005
#define GL_UNPACK_ALIGNMENT        0x0CF5
#define GL_TEXTURE_2D              0x0DE1
#define GL_BLEND                   0x0BE2
#define GL_UNSIGNED_BYTE           0x1401
#define GL_FLOAT                   0x1406
#define GL_RGBA                    0x1908
#define GL_NEAREST                 0x2600
#define GL_TEXTURE_MAG_FILTER      0x2800
#define GL_TEXTURE_MIN_FILTER      0x2801
#define GL_TEXTURE_WRAP_S          0x2802
#define GL_TEXTURE_WRAP_T          0x2803
#define GL_COLOR_BUFFER_BIT        0x4000
#define GL_CLAMP_TO_EDGE           0x812F
#define GL_FRAGMENT_SHADER         0x8B30
#define GL_VERTEX_SHADER           0x8B31
#define GL_COMPILE_STATUS          0x8B81
#define GL_LINK_STATUS             0x8B82

typedef void *ptr;
static struct {
    /* libdisplayinit.so (signatures from its disassembly; returns 1 on success) */
    int  (*display_init)(int *w, int *h);
    int  (*display_create_window)(ptr dpy, ptr cfg, int w, int h, int id, ptr *native, ptr *kdwin);
    int  (*display_destroy_window)(ptr kdwin);
    /* libKD.so */
    ptr  (*kdWaitEvent)(long long timeout);
    void (*kdDefaultEvent)(ptr event);
    /* EGL */
    ptr  (*eglGetDisplay)(ptr);
    int  (*eglInitialize)(ptr, int *, int *);
    int  (*eglBindAPI)(int);
    int  (*eglGetConfigs)(ptr, ptr *, int, int *);
    int  (*eglGetConfigAttrib)(ptr, ptr, int, int *);
    ptr  (*eglCreateWindowSurface)(ptr, ptr, ptr, const int *);
    ptr  (*eglCreateContext)(ptr, ptr, ptr, const int *);
    int  (*eglMakeCurrent)(ptr, ptr, ptr, ptr);
    int  (*eglSwapInterval)(ptr, int);
    int  (*eglSwapBuffers)(ptr, ptr);
    int  (*eglDestroySurface)(ptr, ptr);
    int  (*eglDestroyContext)(ptr, ptr);
    int  (*eglGetError)(void);
    /* GLES2 */
    unsigned (*glCreateShader)(unsigned);
    void (*glShaderSource)(unsigned, int, const char *const *, const int *);
    void (*glCompileShader)(unsigned);
    void (*glGetShaderiv)(unsigned, unsigned, int *);
    unsigned (*glCreateProgram)(void);
    void (*glAttachShader)(unsigned, unsigned);
    void (*glBindAttribLocation)(unsigned, unsigned, const char *);
    void (*glLinkProgram)(unsigned);
    void (*glGetProgramiv)(unsigned, unsigned, int *);
    void (*glUseProgram)(unsigned);
    int  (*glGetUniformLocation)(unsigned, const char *);
    void (*glUniform1f)(int, float);
    void (*glUniform1i)(int, int);
    void (*glGenTextures)(int, unsigned *);
    void (*glBindTexture)(unsigned, unsigned);
    void (*glTexParameteri)(unsigned, unsigned, int);
    void (*glPixelStorei)(unsigned, int);
    void (*glTexImage2D)(unsigned, int, int, int, int, int, unsigned, unsigned, const void *);
    void (*glTexSubImage2D)(unsigned, int, int, int, int, int, unsigned, unsigned, const void *);
    void (*glViewport)(int, int, int, int);
    void (*glDisable)(unsigned);
    void (*glClearColor)(float, float, float, float);
    void (*glClear)(unsigned);
    void (*glVertexAttribPointer)(unsigned, int, unsigned, unsigned char, int, const void *);
    void (*glEnableVertexAttribArray)(unsigned);
    void (*glDrawArrays)(unsigned, int, int);
} k;

/* Quiet after a failed open: the overlay retries every second, and only the first
 * failure's reasons are worth the space in the capped log. */
static bool g_quiet;
#define WARN(...) do { if (!g_quiet) LOG_WARN(LOG_MODULE, __VA_ARGS__); } while (0)

static bool g_loaded, g_inited;
static ptr g_dpy, g_cfg, g_surf, g_ctx, g_kdwin;
static int g_w, g_h;
static int g_u_alpha = -1;

static bool load(void) {
    if (g_loaded) return true;
    void *di = dlopen("libdisplayinit.so", RTLD_NOW);
    if (!di) di = dlopen("/mnt/app/eso/lib/libdisplayinit.so", RTLD_NOW);
    /* The names libdisplayinit.so links against; /lib has the .so.1 names as links to them. */
    void *kd = dlopen("libKD.so", RTLD_NOW);
    void *egl = dlopen("libEGL.so", RTLD_NOW);
    void *gl = dlopen("libGLESv2.so", RTLD_NOW);
    if (!egl) egl = dlopen("libEGL.so.1", RTLD_NOW);
    if (!gl) gl = dlopen("libGLESv2.so.1", RTLD_NOW);
    if (!di || !kd || !egl || !gl) {
        WARN("dlopen failed (displayinit %p, KD %p, EGL %p, GLESv2 %p): %s",
                 di, kd, egl, gl, dlerror());
        return false;
    }
#define SYM(lib, name) do {                                                   \
        void *s = dlsym(lib, #name);                                        \
        if (!s) { WARN("missing symbol %s", #name); return false; } \
        memcpy(&k.name, &s, sizeof(s));                                     \
    } while (0)
    SYM(di, display_init); SYM(di, display_create_window);
    SYM(di, display_destroy_window);
    SYM(kd, kdWaitEvent); SYM(kd, kdDefaultEvent);
    SYM(egl, eglGetDisplay); SYM(egl, eglInitialize); SYM(egl, eglBindAPI);
    SYM(egl, eglGetConfigs); SYM(egl, eglGetConfigAttrib); SYM(egl, eglCreateWindowSurface);
    SYM(egl, eglCreateContext); SYM(egl, eglMakeCurrent); SYM(egl, eglSwapInterval); SYM(egl, eglSwapBuffers);
    SYM(egl, eglDestroySurface); SYM(egl, eglDestroyContext); SYM(egl, eglGetError);
    SYM(gl, glCreateShader); SYM(gl, glShaderSource); SYM(gl, glCompileShader);
    SYM(gl, glGetShaderiv); SYM(gl, glCreateProgram); SYM(gl, glAttachShader);
    SYM(gl, glBindAttribLocation); SYM(gl, glLinkProgram); SYM(gl, glGetProgramiv);
    SYM(gl, glUseProgram); SYM(gl, glGetUniformLocation); SYM(gl, glUniform1f);
    SYM(gl, glUniform1i); SYM(gl, glGenTextures); SYM(gl, glBindTexture);
    SYM(gl, glTexParameteri); SYM(gl, glPixelStorei); SYM(gl, glTexImage2D);
    SYM(gl, glTexSubImage2D); SYM(gl, glViewport); SYM(gl, glDisable);
    SYM(gl, glClearColor); SYM(gl, glClear); SYM(gl, glVertexAttribPointer);
    SYM(gl, glEnableVertexAttribArray); SYM(gl, glDrawArrays);
#undef SYM
    g_loaded = true; /* the libraries stay loaded for the life of the process */
    return true;
}

static unsigned shader(unsigned type, const char *src) {
    unsigned s = k.glCreateShader(type);
    int ok = 0;
    k.glShaderSource(s, 1, &src, NULL);
    k.glCompileShader(s);
    k.glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    return ok ? s : 0;
}

/* One textured quad; the sprite is premultiplied, so alpha scales all four channels. */
static bool setup_gl(void) {
    static const char *vs =
        "attribute vec2 a_pos; attribute vec2 a_uv; varying vec2 v_uv;\n"
        "void main() { v_uv = a_uv; gl_Position = vec4(a_pos, 0.0, 1.0); }\n";
    static const char *fs =
        "precision mediump float; uniform sampler2D u_tex; uniform float u_alpha; varying vec2 v_uv;\n"
        "void main() { gl_FragColor = texture2D(u_tex, v_uv) * u_alpha; }\n";
    unsigned v = shader(GL_VERTEX_SHADER, vs), f = shader(GL_FRAGMENT_SHADER, fs);
    if (!v || !f) {
        WARN("shader compile failed (no libcgdrv.so on LD_LIBRARY_PATH?)");
        return false;
    }
    unsigned p = k.glCreateProgram();
    int ok = 0;
    k.glAttachShader(p, v);
    k.glAttachShader(p, f);
    k.glBindAttribLocation(p, 0, "a_pos");
    k.glBindAttribLocation(p, 1, "a_uv");
    k.glLinkProgram(p);
    k.glGetProgramiv(p, GL_LINK_STATUS, &ok);
    if (!ok) { WARN("program link failed"); return false; }
    k.glUseProgram(p);
    k.glUniform1i(k.glGetUniformLocation(p, "u_tex"), 0);
    g_u_alpha = k.glGetUniformLocation(p, "u_alpha");

    unsigned tex = 0;
    k.glGenTextures(1, &tex);
    k.glBindTexture(GL_TEXTURE_2D, tex);
    k.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST); /* 1:1 pixels */
    k.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    k.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    k.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    k.glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
    k.glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, CURSOR_CANVAS_W, CURSOR_CANVAS_H, 0,
                   GL_RGBA, GL_UNSIGNED_BYTE, NULL);
    k.glDisable(GL_BLEND); /* the quad overwrites a cleared frame */
    k.glViewport(0, 0, g_w, g_h);
    k.glClearColor(0.0f, 0.0f, 0.0f, 0.0f);
    k.glEnableVertexAttribArray(0);
    k.glEnableVertexAttribArray(1);
    return true;
}

static void kd_close(void) {
    if (g_dpy) k.eglMakeCurrent(g_dpy, NULL, NULL, NULL);
    if (g_surf) { k.eglDestroySurface(g_dpy, g_surf); g_surf = NULL; }
    if (g_ctx) { k.eglDestroyContext(g_dpy, g_ctx); g_ctx = NULL; }
    if (g_kdwin) { k.display_destroy_window(g_kdwin); g_kdwin = NULL; }
}

static bool try_open(int id) {
    if (!load()) return false;
    if (!g_inited) {
        int maj = 0, min = 0;
        if (k.display_init(&g_w, &g_h) != 1) { WARN("display_init failed"); return false; }
        g_dpy = k.eglGetDisplay(NULL);
        if (!g_dpy || !k.eglInitialize(g_dpy, &maj, &min)) {
            WARN("EGL init failed, err=0x%x", k.eglGetError());
            return false;
        }
        k.eglBindAPI(EGL_OPENGL_ES_API);
        /* On the unit eglChooseConfig(RGBA 8888) succeeds with 0 matches although config 1 is
         * RGBA8888 for windows and ES 2 (2026-12-06), so pick from the full list instead. */
        ptr cfgs[64];
        int n = 0;
        g_cfg = NULL;
        if (k.eglGetConfigs(g_dpy, cfgs, 64, &n)) {
            for (int i = 0; i < n && !g_cfg; i++) {
                int r = 0, g = 0, b = 0, a = 0, st = 0, rt = 0;
                k.eglGetConfigAttrib(g_dpy, cfgs[i], EGL_RED_SIZE, &r);
                k.eglGetConfigAttrib(g_dpy, cfgs[i], EGL_GREEN_SIZE, &g);
                k.eglGetConfigAttrib(g_dpy, cfgs[i], EGL_BLUE_SIZE, &b);
                k.eglGetConfigAttrib(g_dpy, cfgs[i], EGL_ALPHA_SIZE, &a);
                k.eglGetConfigAttrib(g_dpy, cfgs[i], EGL_SURFACE_TYPE, &st);
                k.eglGetConfigAttrib(g_dpy, cfgs[i], EGL_RENDERABLE_TYPE, &rt);
                if (r == 8 && g == 8 && b == 8 && a == 8 && (st & EGL_WINDOW_BIT) && (rt & EGL_OPENGL_ES2_BIT))
                    g_cfg = cfgs[i];
            }
        }
        if (!g_cfg) {
            WARN("no RGBA8888 window config for ES 2 among %d, err=0x%x", n, k.eglGetError());
            return false;
        }
        LOG_INFO(LOG_MODULE, "EGL %d.%d, display %dx%d", maj, min, g_w, g_h);
        g_inited = true;
    }
    static const int ctx_attrs[] = { EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE };
    ptr native = NULL;
    if (k.display_create_window(g_dpy, g_cfg, g_w, g_h, id, &native, &g_kdwin) != 1 || !native) {
        WARN("display_create_window(%d) failed", id);
        g_kdwin = NULL;
        return false;
    }
    g_surf = k.eglCreateWindowSurface(g_dpy, g_cfg, native, NULL);
    g_ctx = g_surf ? k.eglCreateContext(g_dpy, g_cfg, NULL, ctx_attrs) : NULL;
    if (!g_ctx || !k.eglMakeCurrent(g_dpy, g_surf, g_surf, g_ctx) || !setup_gl()) {
        WARN("EGL surface/context for displayable %d failed, err=0x%x", id, k.eglGetError());
        kd_close();
        return false;
    }
    /* The 60 Hz animation tick paces frames; the displaymanager composes the latest one. */
    k.eglSwapInterval(g_dpy, 0);
    LOG_INFO(LOG_MODULE, "window for displayable %d, %dx%d", id, g_w, g_h);
    return true;
}

static bool kd_open(int id) {
    bool ok = try_open(id);
    g_quiet = !ok;
    return ok;
}

static bool kd_draw(const uint8_t *sprite, int x, int y, int alpha) {
    k.glClear(GL_COLOR_BUFFER_BIT);
    if (sprite) {
        float x0 = 2.0f * (float)x / (float)g_w - 1.0f;
        float x1 = 2.0f * (float)(x + CURSOR_CANVAS_W) / (float)g_w - 1.0f;
        float y0 = 1.0f - 2.0f * (float)y / (float)g_h;
        float y1 = 1.0f - 2.0f * (float)(y + CURSOR_CANVAS_H) / (float)g_h;
        const float quad[16] = { x0, y0, 0.0f, 0.0f,   x1, y0, 1.0f, 0.0f,
                                 x0, y1, 0.0f, 1.0f,   x1, y1, 1.0f, 1.0f };
        k.glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, CURSOR_CANVAS_W, CURSOR_CANVAS_H,
                          GL_RGBA, GL_UNSIGNED_BYTE, sprite);
        k.glUniform1f(g_u_alpha, (float)(alpha < 0 ? 0 : alpha > 255 ? 255 : alpha) / 255.0f);
        k.glVertexAttribPointer(0, 2, GL_FLOAT, 0, 16, quad);
        k.glVertexAttribPointer(1, 2, GL_FLOAT, 0, 16, quad + 2);
        k.glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    }
    /* display_swap_buffers' steps (disassembly): drain one OpenKODE event, then swap. Called
     * through libdisplayinit it faulted at ip 0 in the emulator; these direct calls do not. */
    ptr ev = k.kdWaitEvent(0);
    if (ev) k.kdDefaultEvent(ev);
    return k.eglSwapBuffers(g_dpy, g_surf) == 1;
}

cursor_display_t cursor_display = { kd_open, kd_draw, kd_close };
