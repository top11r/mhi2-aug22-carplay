/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 * The few names luka-dev's cursor_overlay.c and pinch.c take from his hook framework
 * (mib2q-carplay-rgi hook/framework/common.h), without the rest of it. */
#ifndef TOUCH_COMMON_H
#define TOUCH_COMMON_H
/* luka-dev's common.h pulls these in for every module; pinch.c relies on it. */
#include <dlfcn.h>
#include <errno.h>
#include <pthread.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#define HOOK_EXPORT __attribute__((visibility("default")))

typedef enum {
    HOOK_OK = 0,
    HOOK_ERR_INIT = -1,
    HOOK_ERR_PARAM = -2,
    HOOK_ERR_MEMORY = -3,
    HOOK_ERR_IO = -4
} hook_result_t;
#endif
