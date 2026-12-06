/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r - after luka-dev's hook/framework/airplay_seams.c
 *
 * libtouch_pinch.so: preloaded into dio_manager after libcarplay_hook.so (design D9).
 * Runs luka-dev's pinch module (pinch.c, which also exports HIDDevicePostReport) from
 * the three AirPlay seams it needs, each chained to the next definition with RTLD_NEXT.
 * Built with hidden visibility: only these four symbols are exported, so the bus_* and
 * log_* names here never bind to libcarplay_hook.so's own. */
#include "pinch.h"
#include "framework/bus.h"
#include "framework/logging.h"

static pthread_once_t g_once = PTHREAD_ONCE_INIT;

/* Not an ELF constructor: dio_manager's own start-up runs first, as in luka-dev's hook. */
static void start(void) {
    log_open("/tmp/touch_pinch.log");
    bus_set_periodic_tick(cursor_pinch_tick);
    cursor_pinch_module.on_init();
    if (bus_init_port(BUS_PORT_PINCH) != HOOK_OK) log_write("ERROR", "PINCH", "bus thread failed");
}

typedef void *(*copyinfo_fn)(void *, void *, void *, void *);
typedef int (*setup_fn)(void *, void *, void **, int);
typedef int (*teardown_fn)(void *, void *, int, int);

/* The /info the phone reads first: Eso_TouchScreen gets its two-contact descriptor here. */
HOOK_EXPORT void *AirPlayCopyServerInfo(void *session, void *qualifier, void *mac, void *err) {
    static copyinfo_fn real;
    pthread_once(&g_once, start);
    if (!real) real = (copyinfo_fn)dlsym(RTLD_NEXT, "AirPlayCopyServerInfo");
    cursor_pinch_prepare(session);
    return real ? real(session, qualifier, mac, err) : NULL;
}

HOOK_EXPORT int AirPlayReceiverSessionSetup(void *session, void *request, void **resp, int a4) {
    static setup_fn real;
    pthread_once(&g_once, start);
    if (!real) real = (setup_fn)dlsym(RTLD_NEXT, "AirPlayReceiverSessionSetup");
    hook_setup_ctx_t setup;
    memset(&setup, 0, sizeof(setup));
    setup.session = session;
    setup.request = request;
    cursor_pinch_module.airplay.on_setup_request(&setup);
    return real ? real(session, request, resp, a4) : -6727; /* kBadReferenceErr */
}

/* shortcut: every teardown counts as a full one (luka-dev reads the request's "streams"),
 * so an audio-stream teardown mid-pinch lifts the fingers; classify it if the car shows it. */
HOOK_EXPORT int AirPlayReceiverSessionTearDown(void *session, void *request, int reason, int a4) {
    static teardown_fn real;
    if (!real) real = (teardown_fn)dlsym(RTLD_NEXT, "AirPlayReceiverSessionTearDown");
    cursor_pinch_module.airplay.on_teardown(session, NULL, reason);
    return real ? real(session, request, reason, a4) : reason;
}
