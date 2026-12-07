/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 LuKa (@LuKa_dev), Copyright (C) 2026 top11r - see media_nav.c */
#ifndef MEDIA_NAV_H
#define MEDIA_NAV_H

#include <stddef.h>

#define MEDIA_NAV_SENTINEL_URL "music:" /* DSICarplay.requestUI(4), sent only by MEDIA */
#define MEDIA_NAV_FALLBACK_URL "nowplaying:"
#define MEDIA_NAV_BUNDLE_MAX 128
#define MEDIA_NAV_PPS_PATH "/ramdisk/pps/iap2/nowplaying"

typedef int (*media_nav_request_ui_fn)(void *, const void *, void *, void *);
typedef void *(*media_nav_cf_str_fn)(void *, const char *, unsigned int);
typedef int (*media_nav_cf_equal_fn)(const void *, const void *);
typedef void (*media_nav_cf_release_fn)(const void *);

/* The playing app's link for a PlaybackAppBundleID (case-insensitive); nowplaying: otherwise. */
const char *media_nav_resolve_url(const char *bundle_id);
size_t media_nav_table_count(void);
const char *media_nav_table_bundle(size_t i);
const char *media_nav_table_url(size_t i);

int media_nav_bundle_from_pps(const char *buf, size_t len, char *out, size_t cap);

/* The request with real and CF passed in (the exported function passes dlsym's). */
int media_nav_dispatch(media_nav_request_ui_fn real, media_nav_cf_str_fn cf_str,
                       media_nav_cf_equal_fn cf_equal, media_nav_cf_release_fn cf_release,
                       void *session, const void *url, void *completion, void *context);

/* Host tests point these elsewhere. */
void media_nav_set_pps_path(const char *path);
void media_nav_set_log_path(const char *path);

#endif
