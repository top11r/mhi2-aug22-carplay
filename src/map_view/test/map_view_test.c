/* SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 top11r
 * Host test of libmap_view.so on macOS's own CoreFoundation, with the display list the car
 * sends (altscreen_probe.log, 2026-12-30, shortened). */
#include <CoreFoundation/CoreFoundation.h>
#include <assert.h>
#include <stdio.h>

#include "map_view.h"

#define MAIN_UUID "e5f7a68d-7b0f-4305-984b-974f677a150b"
#define CLUSTER_UUID "e5f7a68d-7b0f-4305-984b-974f677a1111"

static int fail_at, made; /* the fail_at-th string made is NULL (0: never) */
static void *str(void *a, const char *s, unsigned int e) {
    if (++made == fail_at) return NULL;
    return (void *)CFStringCreateWithCString(a, s, e);
}
static map_view_cf cf;

static CFMutableDictionaryRef parse(const char *xml) {
    CFDataRef d = CFDataCreate(NULL, (const UInt8 *)xml, (CFIndex)strlen(xml));
    CFPropertyListRef p = CFPropertyListCreateWithData(NULL, d, kCFPropertyListMutableContainers, NULL, NULL);
    CFRelease(d);
    assert(p);
    return (CFMutableDictionaryRef)p;
}
#define DISPLAY(uuid, w, type) "<dict><key>uuid</key><string>" uuid "</string><key>widthPixels</key><integer>" w \
    "</integer><key>type</key><integer>" type "</integer></dict>"
#define INFO(displays) "<plist version=\"1.0\"><dict><key>nightMode</key><true/><key>displays</key><array>" displays "</array></dict></plist>"
#define CAR INFO(DISPLAY(MAIN_UUID, "1024", "110") DISPLAY(CLUSTER_UUID, "1440", "111"))

/* The panels iOS must see, whole: the cockpit is an instrument cluster. */
#define PANEL(uuid, w, type, more) "<dict><key>uuid</key><string>" uuid "</string><key>uid</key><string>" uuid \
    "</string><key>widthPixels</key><integer>" w "</integer><key>type</key><integer>" type "</integer>" \
    "<key>cornerMasks</key><false/><key>limitedUI</key><false/><key>limitedUIElements</key><array/><key>nightMode</key><true/>" \
    "<key>initialVideoStreams</key><array><dict><key>originXPixels</key><integer>0</integer><key>originYPixels</key>" \
    "<integer>0</integer><key>zIndex</key><integer>0</integer><key>uuid</key><string>" uuid "</string></dict></array>" more "</dict>"
#define PANELS INFO(PANEL(MAIN_UUID, "1024", "110", "") PANEL(CLUSTER_UUID, "1440", "111", \
    "<key>name</key><string>Instrument Cluster</string><key>properties</key><array><string>Instrument Cluster</string><string>showsInstruments</string></array>"))

static void unchanged(const char *xml, const char *what) {
    CFMutableDictionaryRef info = parse(xml), before = parse(xml);
    int added = map_view_extend(&cf, info);
    if (added || !CFEqual(info, before)) { printf("FAIL: %s\n", what); assert(0); }
    CFRelease(info);
    CFRelease(before);
}

int main(void) {
    CFMutableDictionaryRef info, stock, want;
    CFTypeRef panels;
    int total, i;

    cf = (map_view_cf){ str, (void *)CFNumberCreate, (void *)CFNumberGetValue, (void *)CFRelease, (void *)CFGetTypeID,
        (void *)CFDictionaryGetTypeID, (void *)CFDictionaryCreateMutable, (void *)CFDictionaryGetCount,
        (void *)CFDictionaryGetKeysAndValues, (void *)CFDictionaryGetValue, (void *)CFDictionarySetValue,
        (void *)CFArrayGetTypeID, (void *)CFArrayCreateMutable, (void *)CFArrayGetCount,
        (void *)CFArrayGetValueAtIndex, (void *)CFArrayAppendValue, &kCFTypeDictionaryKeyCallBacks,
        &kCFTypeDictionaryValueCallBacks, &kCFTypeArrayCallBacks, kCFBooleanFalse };

    info = parse(CAR);
    stock = parse(CAR);
    want = parse(PANELS);
    assert(map_view_extend(&cf, info) == 1);
    total = made;
    panels = CFDictionaryGetValue(info, CFSTR("displayPanels"));
    assert(panels && CFEqual(panels, CFDictionaryGetValue(want, CFSTR("displays"))));
    assert(CFGetRetainCount(panels) == 1); /* only info holds it */
    assert(CFEqual(CFDictionaryGetValue(info, CFSTR("displays")), CFDictionaryGetValue(stock, CFSTR("displays"))));
    assert(map_view_extend(&cf, info) == 0); /* already there: left alone */
    CFRelease(info);
    CFRelease(stock);
    CFRelease(want);

    unchanged(INFO(DISPLAY(MAIN_UUID, "1024", "110")), "no cockpit display");
    unchanged(INFO(DISPLAY(MAIN_UUID, "1024", "110") DISPLAY(CLUSTER_UUID, "1440", "110")), "second display is not the cockpit");
    unchanged(INFO("<dict><key>type</key><integer>110</integer></dict>" DISPLAY(CLUSTER_UUID, "1440", "111")), "main without uuid");
    unchanged(INFO("<string>x</string>" DISPLAY(CLUSTER_UUID, "1440", "111")), "entry is not a dictionary");
    unchanged("<plist version=\"1.0\"><dict><key>displays</key><string>x</string></dict></plist>", "displays is not a list");
    unchanged("<plist version=\"1.0\"><dict/></plist>", "no displays");
    assert(map_view_extend(&cf, NULL) == 0);

    /* Out of memory: panels are all or nothing. The lookups of optional keys (type, nightMode) may
     * fail without stopping it, so a result is either unchanged or has displayPanels. */
    for (i = 1; i <= total; i++) {
        int added;
        info = parse(CAR);
        stock = parse(CAR);
        made = 0;
        fail_at = i;
        added = map_view_extend(&cf, info);
        fail_at = 0;
        assert(added == (CFDictionaryGetValue(info, CFSTR("displayPanels")) != NULL));
        assert(added || CFEqual(info, stock));
        CFRelease(info);
        CFRelease(stock);
    }
    printf("map_view_test PASS (%d strings failed in turn)\n", total);
    return 0;
}
