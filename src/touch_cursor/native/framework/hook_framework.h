/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 * luka-dev's module definition, reduced to the callbacks cursor_overlay.c and pinch.c
 * fill in. cursor_render.c and pinch_preload.c call them; there is no module table. */
#ifndef TOUCH_HOOK_FRAMEWORK_H
#define TOUCH_HOOK_FRAMEWORK_H
#include "common.h"

#define HOOK_PRIORITY_LOW 100

typedef struct {
    void *session;
    void *request;
    void *response;   /* NULL in the request phase */
    uint32_t sequence;
    int result;
} hook_setup_ctx_t;

typedef struct {
    void (*on_setup_request)(hook_setup_ctx_t *setup);
    void (*on_teardown)(void *session, void *request, int reason);
} hook_airplay_seams_t;

typedef struct {
    const char *name;
    int priority;
    void (*on_init)(void);
    void (*on_shutdown)(void);
    hook_airplay_seams_t airplay;
} hook_module_def_t;
#endif
