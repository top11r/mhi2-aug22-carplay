/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 LuKa (@LuKa_dev) - what iOS reads from displayPanels, and the panel shape, from
 *   hook/altscreen/altscreen_hook.c in https://github.com/luka-dev/mib2q-carplay-rgi (#78, #148)
 * Copyright (C) 2026 top11r - the K3346 port: panels made from the display list already in /info
 *
 * libmap_view.so: preloaded into dio_manager's carplay child after libcarplay_hook.so.
 * How Apple Maps splits the main screen and the cockpit depends on whether iOS takes the
 * cockpit for an instrument cluster (showsInstruments):
 *   no:  Mirror, the cockpit follows the main screen's view;
 *   yes: Extend, one screen detailed and the other the route overview.
 * The hook lists the cockpit in /info's "displays" only, which gives Mirror (car, 2026-12-31).
 * Unless /mnt/app/altscreen_maps_view exists (Mirror), this adds "displayPanels", the list iOS
 * prefers, whose cockpit entry says "showsInstruments". With the file, or if any part cannot
 * be built, /info goes out as it was.
 * Built with hidden visibility: only AirPlayCopyServerInfo is exported. */
#include <dlfcn.h>
#include <stdint.h>
#include <stdio.h>
#include <unistd.h>

#include "map_view.h"

#define CF_UTF8 0x08000100u
#define CF_SINT64 4
#define MAX_KEYS 64
#define TYPE_CLUSTER 111

static int set(const map_view_cf *cf, void *dict, const char *key, const void *value) {
    void *k = value ? cf->str(NULL, key, CF_UTF8) : NULL;
    if (!k) return 0;
    cf->dict_set(dict, k, value);
    cf->release(k);
    return 1;
}

/* As set(), for a value made for this call: releases it. */
static int set_new(const map_view_cf *cf, void *dict, const char *key, void *value) {
    int ok = set(cf, dict, key, value);
    if (value) cf->release(value);
    return ok;
}

static const void *get(const map_view_cf *cf, const void *dict, const char *key) {
    void *k = cf->str(NULL, key, CF_UTF8);
    const void *v = k ? cf->dict_get(dict, k) : NULL;
    if (k) cf->release(k);
    return v;
}

static void *number(const map_view_cf *cf, int64_t v) { return cf->num(NULL, CF_SINT64, &v); }
static void *new_dict(const map_view_cf *cf) { return cf->dict_new(NULL, 0, cf->key_cb, cf->value_cb); }
static void *new_array(const map_view_cf *cf) { return cf->array_new(NULL, 0, cf->array_cb); }

/* [item], releasing item; NULL if either is missing. */
static void *array_of(const map_view_cf *cf, void *item) {
    void *a = item ? new_array(cf) : NULL;
    if (a) cf->array_add(a, item);
    if (item) cf->release(item);
    return a;
}

/* CarKit drops a panel, and with it the session, without a non-empty initialVideoStreams. */
static void *streams(const map_view_cf *cf, const void *uuid) {
    void *s = new_dict(cf);
    if (s && !(set_new(cf, s, "originXPixels", number(cf, 0)) && set_new(cf, s, "originYPixels", number(cf, 0))
            && set_new(cf, s, "zIndex", number(cf, 0)) && set(cf, s, "uuid", uuid))) {
        cf->release(s);
        s = NULL;
    }
    return array_of(cf, s);
}

/* What makes iOS take the cockpit for an instrument cluster. */
static void *properties(const map_view_cf *cf) {
    void *a = array_of(cf, cf->str(NULL, "Instrument Cluster", CF_UTF8));
    void *shows = a ? cf->str(NULL, "showsInstruments", CF_UTF8) : NULL;
    if (a && !shows) {
        cf->release(a);
        return NULL;
    }
    if (shows) {
        cf->array_add(a, shows);
        cf->release(shows);
    }
    return a;
}

/* A copy of one "displays" entry with the keys iOS wants in a panel; NULL if it cannot be made. */
static void *panel(const map_view_cf *cf, const void *display, const void *night, int *cluster) {
    const void *keys[MAX_KEYS], *values[MAX_KEYS], *uuid, *type;
    int64_t t = 0;
    long i, n;
    void *p;
    int ok;

    if (!display || cf->type_of(display) != cf->dict_type()) return NULL;
    n = cf->dict_count(display);
    uuid = get(cf, display, "uuid");
    if (n > MAX_KEYS || !uuid || !(p = new_dict(cf))) return NULL;
    cf->dict_all(display, keys, values);
    for (i = 0; i < n; i++) cf->dict_set(p, keys[i], values[i]);
    type = get(cf, display, "type");
    *cluster = type && cf->num_get(type, CF_SINT64, &t) && t == TYPE_CLUSTER;

    ok = set(cf, p, "uid", uuid) && set_new(cf, p, "initialVideoStreams", streams(cf, uuid))
        && set(cf, p, "cornerMasks", cf->no) && set(cf, p, "limitedUI", cf->no)
        && set_new(cf, p, "limitedUIElements", new_array(cf));
    if (ok && night && !get(cf, display, "nightMode")) ok = set(cf, p, "nightMode", night);
    if (ok && *cluster)
        ok = set_new(cf, p, "name", cf->str(NULL, "Instrument Cluster", CF_UTF8))
            && set_new(cf, p, "properties", properties(cf));
    if (!ok) {
        cf->release(p);
        return NULL;
    }
    return p;
}

int map_view_extend(const map_view_cf *cf, void *info) {
    const void *displays, *night;
    void *panels;
    long i, n;
    int clusters = 0, ok;

    if (!info || cf->type_of(info) != cf->dict_type() || get(cf, info, "displayPanels")) return 0;
    displays = get(cf, info, "displays");
    if (!displays || cf->type_of(displays) != cf->array_type() || !(panels = new_array(cf))) return 0;
    night = get(cf, info, "nightMode");
    n = cf->array_count(displays);
    for (i = 0; i < n; i++) {
        int cluster = 0;
        void *p = panel(cf, cf->array_at(displays, i), night, &cluster);
        if (!p) break;
        cf->array_add(panels, p);
        cf->release(p);
        clusters += cluster;
    }
    /* Only the main screen and one cockpit: no cockpit (map switched off) needs no panels. */
    ok = i == n && n > 1 && clusters == 1 && set(cf, info, "displayPanels", panels);
    cf->release(panels);
    return ok;
}

#ifndef MAP_VIEW_TESTING
#define FLAG_PATH "/mnt/app/altscreen_maps_view"
#define LOG_PATH "/tmp/map_view.log"

typedef void *(*server_info_fn)(void *session, void *properties, void *mac, int *err);

/* By dlsym, not linked: LD_PRELOAD also reaches processes that have no libairplay. */
static int load(map_view_cf *cf) {
    const void *const *no = (const void *const *)dlsym(RTLD_DEFAULT, "kCFLBooleanFalse");
#define SYM(field, name) ((*(void **)&cf->field = dlsym(RTLD_DEFAULT, name)) != NULL)
    cf->no = no ? *no : NULL;
    return cf->no && SYM(str, "CFStringCreateWithCString") && SYM(num, "CFNumberCreate")
        && SYM(num_get, "CFNumberGetValue") && SYM(release, "CFRelease") && SYM(type_of, "CFGetTypeID")
        && SYM(dict_type, "CFDictionaryGetTypeID") && SYM(dict_new, "CFDictionaryCreateMutable")
        && SYM(dict_count, "CFDictionaryGetCount") && SYM(dict_all, "CFDictionaryGetKeysAndValues")
        && SYM(dict_get, "CFDictionaryGetValue") && SYM(dict_set, "CFDictionarySetValue")
        && SYM(array_type, "CFArrayGetTypeID") && SYM(array_new, "CFArrayCreateMutable")
        && SYM(array_count, "CFArrayGetCount") && SYM(array_at, "CFArrayGetValueAtIndex")
        && SYM(array_add, "CFArrayAppendValue") && SYM(key_cb, "kCFLDictionaryKeyCallBacksCFLTypes")
        && SYM(value_cb, "kCFLDictionaryValueCallBacksCFLTypes") && SYM(array_cb, "kCFLArrayCallBacksCFLTypes");
#undef SYM
}

/* One line, the last /info with Extend. */
static void note(const char *text) {
    FILE *f = fopen(LOG_PATH, "w");
    if (!f) return;
    fprintf(f, "%s\n", text);
    fclose(f);
}

__attribute__((visibility("default")))
void *AirPlayCopyServerInfo(void *session, void *properties, void *mac, int *err) {
    static server_info_fn real;
    map_view_cf cf;
    void *info;

    if (!real) real = (server_info_fn)dlsym(RTLD_NEXT, "AirPlayCopyServerInfo");
    if (!real) {
        if (err) *err = -6735; /* kUnsupportedErr */
        return NULL;
    }
    info = real(session, properties, mac, err);
    if (info && access(FLAG_PATH, F_OK) != 0) {
        if (!load(&cf)) note("CFLite functions missing: /info unchanged");
        else note(map_view_extend(&cf, info) ? "displayPanels added: Apple Maps extended"
                                             : "no cockpit display or panel not built: /info unchanged");
    }
    return info;
}
#endif
