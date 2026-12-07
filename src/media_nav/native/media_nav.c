/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 LuKa (@LuKa_dev) - the app table and the resolver, from
 *   hook/media/media_nav_hook.c in https://github.com/luka-dev/mib2q-carplay-rgi
 * Copyright (C) 2026 top11r - the K3346 port: the music: sentinel, the bundle id from PPS
 *
 * libmedia_nav.so: preloaded into dio_manager's carplay child after libcarplay_hook.so.
 * Stock dio_manager turns DSICarplay.requestUI(4) into AirPlayReceiverSessionRequestUI
 * (session, "music:", NULL, NULL); the stock HMI never sends 4, only console_keys.jar's
 * MEDIA does. That request is rewritten to the link of the app that is playing, read
 * from the stock PPS object iap2/nowplaying (PlaybackAppBundleID), or nowplaying: when
 * the app is unknown or nothing plays. Every other request goes through unchanged.
 * Built with hidden visibility: only AirPlayReceiverSessionRequestUI is exported.
 *
 * CFLite ABI: only CFStringCreateWithCString (3 args), CFEqual and CFRelease, which match
 * between QNX's stock CFLite and CoreFoundation (luka-dev's note). */
#include <dlfcn.h>
#include <fcntl.h>
#include <stdarg.h>
#include <stddef.h>
#include <stdio.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#include "media_nav.h"

#define MEDIA_NAV_CFENC_UTF8 0x08000100u
#define MEDIA_NAV_UNSUPPORTED_ERR (-6735)
#define LOG_PATH "/tmp/media_nav.log"
#define LOG_MAX_BYTES (64 * 1024)

typedef struct {
    const char *bundle_id;
    const char *url;
} media_nav_entry_t;

/* luka-dev's verified PlaybackAppBundleID -> requestUI links (custom URL schemes and
 * AASA-verified Universal Links; iOS opens both without Enhanced Integration). */
static const media_nav_entry_t k_media_nav_table[] = {
    /* Apple */
    { "com.apple.Music",                        "music:" },
    { "com.apple.music.classical",              "classical:" },
    { "com.apple.podcasts",                     "podcasts:" },
    { "com.apple.iBooks",                       "ibooks:" },

    /* Global Streaming */
    /* K3346 car 2026-12-07: iOS answers spotify: with status 0 but ignores it once the Audi
     * radio has paused Spotify; Now Playing shows Spotify's player every time. */
    { "com.spotify.client",                     "nowplaying:" },
    { "com.aspiro.TIDAL",                       "tidal:" },
    { "com.google.ios.youtubemusic",            "youtubemusic:" },
    { "com.google.ios.youtube",                 "youtube:" },
    { "com.qobuz.music",                        "https://open.qobuz.com/" },
    { "com.deezer.Deezer",                      "deezer:" },
    { "com.soundcloud.TouchApp",                "soundcloud:" },
    { "com.amazon.mp3.AmazonCloudPlayer",       "amznmp3:" },
    { "com.amazon.mp3.CloudPlayer",             "amznmp3:" },
    { "com.pandora",                            "pandora:" },
    { "com.siriusxm.siriusxmonline",            "sxm:" },
    { "com.clearchannel.iheartradio",           "iheartradio:" },
    { "com.mixcloud.iphone",                    "mixcloud:" },
    { "com.bandcamp.iosapp",                    "bandcamp:" },
    { "com.rhapsody.iphone.Rhapsody3",          "rhapsody:" },
    { "com.audiomack.iphone",                   "audiomack:" },
    { "com.slacker.radio",                      "slacker:" },
    { "net.nugs.multiband",                     "nugs:" },
    { "com.myclassicworld.idagio.storeapp",     "idagio:" },

    /* CIS / RU (including App Store mirrors for Zvuk, VK, MTS, Litres) */
    { "ru.yandex.mobile.music",                 "yandexmusic:" },
    { "ru.plus.bookmate",                       "https://books.yandex.ru/" },
    { "com.music.vk",                           "vkmusic:" },
    { "com.vk.vkclient",                        "vk:" },
    { "com.zvooq.app",                          "https://open.zvuk.com/" },
    { "audio.silazvuka",                        "https://open.zvuk.com/" },
    { "com.sound.power",                        "https://open.zvuk.com/" },
    { "me.soundapp.zvyk",                       "https://open.zvuk.com/" },
    { "me.unisound.openplay",                   "https://open.zvuk.com/" },
    { "ru.mts.mobile.music",                    "https://music.mts.ru/" },
    { "by.mts.music",                           "https://music.mts.ru/" },
    { "ru.litres.app",                          "https://www.litres.ru/" },
    { "ru.litres.audio",                        "https://www.litres.ru/" },
    { "ru.mts.books",                           "stroki:" },
    { "com.imobilco.Patephone",                 "patephone:" },
    { "com.cronos.recordplayer",                "radiorecord:" },

    /* Podcasts & Audiobooks */
    { "com.audible.iphone",                     "audible:" },
    { "fm.overcast.overcast",                   "overcast:" },
    { "au.com.shiftyjelly.podcasts",            "pktc:" },
    { "co.supertop.Castro-2",                   "castro2:" },
    { "com.jamawkinaw.downcast",                "downcast:" },
    { "ai.topicfinder.podcastdiscovery",        "snipd:" },
    { "com.podbean.app.podcast",                "podbean:" },
    { "fm.castbox.audiobook.radio.podcast",     "castbox:" },
    { "com.storytel.iphone",                    "https://www.storytel.com/" },
    { "com.bookbeat.ios",                       "bookbeat:" },
    { "com.nextory.nextoryapp",                 "nextory:" },
    { "com.overdrive.dewey",                    "libby:" },
    { "com.hoopladigital.hoopla",               "hoopladigital:" },
    { "com.chipbooks.chirp",                    "chirp:" },
    { "com.tortugapower.audiobookplayer",       "bookplayer:" },
    { "me.charlick.prismbooks",                 "prologue:" },
    { "me.wehrfritz.plappa",                    "plappa:" },

    /* Hi-Fi / Local FLAC / Self-hosted */
    { "tv.plex.labs.plexamp",                   "plexamp:" },
    { "tv.plex.plexamp",                        "plexamp:" },
    { "com.roon.onthego",                       "roonarc:" },
    { "com.foobar2000.mobile",                  "foobar2000:" },
    { "org.videolan.vlc-ios",                   "vlc:" },
    { "com.leshko.flap",                        "lsflap:" },
    { "com.leshko.cloudplayer",                 "lsevermusic:" },
    { "com.neutroncode.NeutronMP",              "neutronmp:" },
    { "com.adityarajveer.Marvis",               "marvis:" },
    { "dk.mbh.play-Sub",                        "playsub:" },
    { "com.reillywilkinson.NaviMus",            "arpeggi:" },
    { "com.synology.DSaudio",                   "dsaudio:" },

    /* Internet Radio */
    { "com.tunein.TuneInRadio",                 "tunein:" },
    { "com.alexanderben.RadioIn",               "tuneinpro:" },
    { "fm.di.appleapp",                         "difm:" },
    { "io.radio",                               "radionet:" },
    { "mobi.digitalminds.itunerfree",           "mytuner:" },
    { "com.simpleradio.SimpleRadioFree",        "simpleradio:" },
    { "com.radioplayer.mobile",                 "radioplayer:" },
    { "com.bbc.sounds",                         "bbcsounds:" },
    { "de.ard.audiothek",                       "ardaudiothek:" },

    /* Asia / MENA */
    { "com.tencent.QQMusic",                    "qqmusic:" },
    { "com.netease.cloudmusic",                 "orpheus:" },
    { "com.anghami.anghami",                    "anghami:" },
    { "com.Saavn.Saavn",                        "jiosaavn:" },
    { "com.kkbox.kkboxs",                       "kkbox:" },
    { "com.kugou.iphone",                       "kugou:" },
    { "com.til.gaana",                          "gaana:" },
};

static const size_t k_media_nav_table_count = sizeof(k_media_nav_table) / sizeof(k_media_nav_table[0]);

static int ascii_eq_ci(const char *a, const char *b) {
    while (*a && *b) {
        unsigned char ca = (unsigned char)*a++;
        unsigned char cb = (unsigned char)*b++;
        if (ca >= 'A' && ca <= 'Z') ca = (unsigned char)(ca + ('a' - 'A'));
        if (cb >= 'A' && cb <= 'Z') cb = (unsigned char)(cb + ('a' - 'A'));
        if (ca != cb) return 0;
    }
    return *a == '\0' && *b == '\0';
}

const char *media_nav_resolve_url(const char *bundle_id) {
    size_t i;
    if (!bundle_id || !bundle_id[0]) return MEDIA_NAV_FALLBACK_URL;
    for (i = 0; i < k_media_nav_table_count; i++) {
        if (ascii_eq_ci(bundle_id, k_media_nav_table[i].bundle_id)) return k_media_nav_table[i].url;
    }
    return MEDIA_NAV_FALLBACK_URL;
}

size_t media_nav_table_count(void) { return k_media_nav_table_count; }
const char *media_nav_table_bundle(size_t i) { return k_media_nav_table[i].bundle_id; }
const char *media_nav_table_url(size_t i) { return k_media_nav_table[i].url; }

/* A PPS object as read from its file: "@nowplaying\n" then "name:encoding:value" lines.
 * Takes PlaybackAppBundleID's value, trailing blanks trimmed; 0 when missing or empty. */
int media_nav_bundle_from_pps(const char *buf, size_t len, char *out, size_t cap) {
    static const char key[] = "PlaybackAppBundleID:";
    const size_t klen = sizeof(key) - 1;
    size_t i = 0;
    if (!buf || !out || cap < 2) return 0;
    while (i < len) {
        size_t end = i, n;
        const char *v;
        while (end < len && buf[end] != '\n') end++;
        if (end - i > klen && memcmp(buf + i, key, klen) == 0) {
            v = memchr(buf + i + klen, ':', end - i - klen); /* past the encoding */
            if (!v) return 0;
            v++;
            n = (size_t)(buf + end - v);
            while (n > 0 && (v[n - 1] == ' ' || v[n - 1] == '\t' || v[n - 1] == '\r')) n--;
            if (n == 0 || n >= cap) return 0;
            memcpy(out, v, n);
            out[n] = '\0';
            return 1;
        }
        i = end + 1;
    }
    return 0;
}

static const char *g_pps_path = MEDIA_NAV_PPS_PATH;

void media_nav_set_pps_path(const char *path) { g_pps_path = path; }

/* One small read per MEDIA tap; no cache, so never stale. */
static int read_bundle(char *out, size_t cap) {
    char buf[4096];
    ssize_t n;
    int fd = open(g_pps_path, O_RDONLY);
    if (fd < 0) return 0;
    n = read(fd, buf, sizeof(buf));
    close(fd);
    return n > 0 ? media_nav_bundle_from_pps(buf, (size_t)n, out, cap) : 0;
}

static const char *g_log_path = LOG_PATH;

void media_nav_set_log_path(const char *path) { g_log_path = path; }

static void log_line(const char *fmt, ...) {
    char line[256];
    struct stat st;
    va_list ap;
    int fd, n;
    if (stat(g_log_path, &st) == 0 && st.st_size > LOG_MAX_BYTES) return;
    n = snprintf(line, sizeof(line), "%ld ", (long)time(NULL));
    va_start(ap, fmt);
    n += vsnprintf(line + n, sizeof(line) - (size_t)n - 1, fmt, ap);
    va_end(ap);
    if (n > (int)sizeof(line) - 2) n = (int)sizeof(line) - 2;
    line[n++] = '\n';
    fd = open(g_log_path, O_WRONLY | O_CREAT | O_APPEND, 0644);
    if (fd < 0) return;
    if (write(fd, line, (size_t)n) < 0) { /* nowhere else to report it */ }
    close(fd);
}

int media_nav_dispatch(media_nav_request_ui_fn real, media_nav_cf_str_fn cf_str,
                       media_nav_cf_equal_fn cf_equal, media_nav_cf_release_fn cf_release,
                       void *session, const void *url, void *completion, void *context) {
    void *sentinel, *rewritten;
    char bundle[MEDIA_NAV_BUNDLE_MAX];
    const char *target;
    int is_media, rc;

    if (!real) return MEDIA_NAV_UNSUPPORTED_ERR;
    if (!url || !cf_str || !cf_equal || !cf_release) return real(session, url, completion, context);
    sentinel = cf_str(NULL, MEDIA_NAV_SENTINEL_URL, MEDIA_NAV_CFENC_UTF8);
    if (!sentinel) return real(session, url, completion, context);
    is_media = cf_equal(url, sentinel);
    cf_release(sentinel);
    if (!is_media) return real(session, url, completion, context);

    if (!read_bundle(bundle, sizeof(bundle))) bundle[0] = '\0';
    target = media_nav_resolve_url(bundle);
    rewritten = cf_str(NULL, target, MEDIA_NAV_CFENC_UTF8);
    if (!rewritten) {
        log_line("CFStringCreateWithCString failed for '%s'", target);
        return real(session, url, completion, context);
    }
    log_line("requestUI music: bundle='%s' -> '%s'", bundle, target);
    rc = real(session, rewritten, completion, context);
    cf_release(rewritten);
    return rc;
}

#ifndef MEDIA_NAV_TESTING
__attribute__((visibility("default")))
int AirPlayReceiverSessionRequestUI(void *session, const void *url, void *completion, void *context) {
    static media_nav_request_ui_fn real;
    static media_nav_cf_str_fn cf_str;
    static media_nav_cf_equal_fn cf_equal;
    static media_nav_cf_release_fn cf_release;
    static int warned;

    if (!real) real = (media_nav_request_ui_fn)dlsym(RTLD_NEXT, "AirPlayReceiverSessionRequestUI");
    if (!real) {
        if (!warned) log_line("AirPlayReceiverSessionRequestUI: no next definition");
        warned = 1;
        return MEDIA_NAV_UNSUPPORTED_ERR;
    }
    if (!url) return real(session, url, completion, context);
    if (!cf_str) cf_str = (media_nav_cf_str_fn)dlsym(RTLD_DEFAULT, "CFStringCreateWithCString");
    if (!cf_equal) cf_equal = (media_nav_cf_equal_fn)dlsym(RTLD_DEFAULT, "CFEqual");
    if (!cf_release) cf_release = (media_nav_cf_release_fn)dlsym(RTLD_DEFAULT, "CFRelease");
    return media_nav_dispatch(real, cf_str, cf_equal, cf_release, session, url, completion, context);
}
#endif
