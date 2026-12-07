/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 * Host test of libmedia_nav.so: luka-dev's table and resolver, the PPS read (with the car's
 * own iap2/nowplaying lines) and the request rewrite, with fake CF strings and a fake real
 * AirPlayReceiverSessionRequestUI. */
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "media_nav.h"

typedef struct { char text[128]; } fake_str;
static int allocs, releases, calls;
static char sent[128];
static const void *sent_ptr;
static int fail_alloc_for_target;

static void *fake_cf_str(void *alloc, const char *s, unsigned int enc) {
    fake_str *o;
    (void)alloc;
    assert(enc == 0x08000100u && s);
    if (fail_alloc_for_target && strcmp(s, "music:") != 0) return NULL;
    o = calloc(1, sizeof(*o));
    snprintf(o->text, sizeof(o->text), "%s", s);
    allocs++;
    return o;
}
static int fake_cf_equal(const void *a, const void *b) {
    return strcmp(((const fake_str *)a)->text, ((const fake_str *)b)->text) == 0;
}
static void fake_cf_release(const void *o) {
    releases++;
    free((void *)o);
}
static int fake_real(void *session, const void *url, void *completion, void *context) {
    (void)completion; (void)context;
    assert(session == (void *)0x5e55);
    calls++;
    sent_ptr = url;
    snprintf(sent, sizeof(sent), "%s", url ? ((const fake_str *)url)->text : "(null)");
    return 7;
}

static char pps[64];
static void write_pps(const char *body) {
    FILE *f = fopen(pps, "w");
    assert(f);
    fputs(body, f);
    fclose(f);
}

/* One request: what reached the real function, and no CF string leaked. */
static const char *request(const char *url) {
    fake_str in;
    int a, r;
    snprintf(in.text, sizeof(in.text), "%s", url);
    calls = 0;
    a = allocs; r = releases;
    assert(media_nav_dispatch(fake_real, fake_cf_str, fake_cf_equal, fake_cf_release,
                              (void *)0x5e55, &in, NULL, NULL) == 7);
    assert(calls == 1);
    assert(allocs - a == releases - r);
    return sent;
}

int main(void) {
    char out[MEDIA_NAV_BUNDLE_MAX], logp[64];
    size_t i, j;
    fake_str in;
    const char *car = "@nowplaying\nMediaItemTitle::\nPBiTunesRadioStationName::\n"
                      "PlaybackAppBundleID::com.spotify.client\nPlaybackAppName::Spotify\n";

    /* luka-dev's table: unique ids, every link a scheme or https. */
    assert(media_nav_table_count() > 80);
    for (i = 0; i < media_nav_table_count(); i++) {
        const char *u = media_nav_table_url(i);
        assert(strncmp(u, "https://", 8) == 0 || u[strlen(u) - 1] == ':');
        for (j = i + 1; j < media_nav_table_count(); j++)
            assert(strcmp(media_nav_table_bundle(i), media_nav_table_bundle(j)) != 0);
    }
    assert(strcmp(media_nav_resolve_url("com.apple.Music"), "music:") == 0);
    assert(strcmp(media_nav_resolve_url("COM.Apple.music"), "music:") == 0);
    assert(strcmp(media_nav_resolve_url("com.spotify.client"), "nowplaying:") == 0);
    assert(strcmp(media_nav_resolve_url("com.apple.podcasts"), "podcasts:") == 0);
    assert(strcmp(media_nav_resolve_url("com.example.unknown"), "nowplaying:") == 0);
    assert(strcmp(media_nav_resolve_url(""), "nowplaying:") == 0);
    assert(strcmp(media_nav_resolve_url(NULL), "nowplaying:") == 0);

    /* PPS lines as the car writes them. */
    assert(media_nav_bundle_from_pps(car, strlen(car), out, sizeof(out)) && strcmp(out, "com.spotify.client") == 0);
    assert(!media_nav_bundle_from_pps("@nowplaying\nPlaybackAppBundleID::\nPlaybackAppName::\n", 51, out, sizeof(out)));
    assert(!media_nav_bundle_from_pps("@nowplaying\nPlaybackAppName::x\n", 31, out, sizeof(out)));
    assert(media_nav_bundle_from_pps("PlaybackAppBundleID::fm.overcast.overcast \r", 43, out, sizeof(out))
           && strcmp(out, "fm.overcast.overcast") == 0);
    assert(media_nav_bundle_from_pps("PlaybackAppBundleID::com.apple.Music", 36, out, sizeof(out))
           && strcmp(out, "com.apple.Music") == 0); /* no newline at the end */
    assert(!media_nav_bundle_from_pps("PlaybackAppBundleID::com.spotify.client\n", 40, out, 5)); /* too long */

    snprintf(pps, sizeof(pps), "/tmp/media_nav_pps.%d", (int)getpid());
    snprintf(logp, sizeof(logp), "/tmp/media_nav_log.%d", (int)getpid());
    media_nav_set_pps_path(pps);
    media_nav_set_log_path(logp);

    write_pps(car);
    assert(strcmp(request("music:"), "nowplaying:") == 0); /* Spotify: Now Playing */
    write_pps("@nowplaying\nPlaybackAppBundleID::com.apple.Music\n");
    assert(strcmp(request("music:"), "music:") == 0);
    write_pps(car);
    assert(strcmp(request("maps:"), "maps:") == 0);
    assert(strcmp(request("nowplaying:"), "nowplaying:") == 0);
    assert(strcmp(request("mobilephone:"), "mobilephone:") == 0);
    write_pps("@nowplaying\nPlaybackAppBundleID::com.example.unknown\n");
    assert(strcmp(request("music:"), "nowplaying:") == 0);
    write_pps("@nowplaying\nPlaybackAppBundleID::\n");
    assert(strcmp(request("music:"), "nowplaying:") == 0);
    unlink(pps);
    assert(strcmp(request("music:"), "nowplaying:") == 0);

    /* Not rewritten: the original object goes through. */
    snprintf(in.text, sizeof(in.text), "maps:");
    media_nav_dispatch(fake_real, fake_cf_str, fake_cf_equal, fake_cf_release, (void *)0x5e55, &in, NULL, NULL);
    assert(sent_ptr == &in);
    /* NULL URL (the stock HMI's requestUI(0)) and missing CF: straight through. */
    calls = 0;
    assert(media_nav_dispatch(fake_real, fake_cf_str, fake_cf_equal, fake_cf_release, (void *)0x5e55, NULL, NULL, NULL) == 7
           && calls == 1 && strcmp(sent, "(null)") == 0);
    snprintf(in.text, sizeof(in.text), "music:");
    assert(media_nav_dispatch(fake_real, NULL, fake_cf_equal, fake_cf_release, (void *)0x5e55, &in, NULL, NULL) == 7
           && sent_ptr == &in);
    /* The rewritten string cannot be made: the original request. */
    write_pps(car);
    fail_alloc_for_target = 1;
    assert(strcmp(request("music:"), "music:") == 0);
    fail_alloc_for_target = 0;
    /* No real function: luka-dev's unsupported error. */
    assert(media_nav_dispatch(NULL, fake_cf_str, fake_cf_equal, fake_cf_release, NULL, &in, NULL, NULL) == -6735);

    unlink(pps);
    unlink(logp);
    printf("media_nav_test PASS (%zu apps)\n", media_nav_table_count());
    return 0;
}
