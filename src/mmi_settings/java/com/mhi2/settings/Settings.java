// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.settings;

/*
 * The settings the menu shows: one row per flag file in /mnt/app that a
 * module reads (spec "Settings tree"). Order = row order on each screen.
 * Labels are texts keyed by the flag name, hints by "<flag>.hint" (i18n/*.json).
 * shortcut: the table is here, not loaded from descriptors in each hook jar
 * (design D5); move it out when a jar outside this repo needs its own rows.
 */
public final class Settings {
    public static final int SCREEN_MAIN = 0;
    public static final int SCREEN_ROUTE_GUIDANCE = 1;
    public static final int SCREEN_COCKPIT_MAP = 2;

    /* When a change takes effect. */
    public static final int LIVE = 0;
    public static final int NEXT_PLUG = 1;
    public static final int MMI_RESTART = 2;

    /* The cluster address with the phone's arrival time, and the view areas the hook offers iOS:
     * big view as the hook's default; Sport and Classic at the hook's default height, 20 px lower,
     * so the arrival time sits inside Audi's street box, which rgd_blank_street keeps empty
     * (blank-street-box-for-eta, car 2026-11-30). */
    public static final String ETA_URL = "maps:/car/instrumentcluster?showETA=yes\n";
    public static final String ETA_AREAS = "0 0 1440 540 360 100 720 280\n"
        + "0 0 1440 540 110 120 380 320\n"
        + "0 0 1440 540 520 120 400 320\n";

    /* Route guidance installed: its rows and submenu are shown. */
    public static final String RGD_JAR = "/mnt/app/eso/hmi/lsd/jars/rgd_hook.jar";

    public static final Settings[] ALL = {
        /* off: librgd_hook.so not loaded, no maneuvers and no CarPlay map in the cockpit; RgdSwitch caches it per HMI start */
        new Settings("rgd_disable", false, MMI_RESTART, SCREEN_MAIN, RGD_JAR),
        /* off: no route guidance component in the iAP2 identification, the cockpit keeps the CarPlay map */
        new Settings("rgd_map_only", false, NEXT_PLUG, SCREEN_ROUTE_GUIDANCE, null),
        /* overrides the view read from the cluster (ClusterSkin): a workaround where detection fails */
        new Settings("rgd_sport", true, LIVE, SCREEN_ROUTE_GUIDANCE, null),
        new Settings("rgd_eta_default", true, LIVE, SCREEN_ROUTE_GUIDANCE, null),
        /* off: plain arrow; maneuver_render reads it when it starts (it runs until the ignition goes off) */
        new Settings("rgd_no_arrow_fill", false, MMI_RESTART, SCREEN_ROUTE_GUIDANCE, null),
        /* BAPBridge reads it once per route guidance session */
        new Settings("rgd_cancel_native", true, NEXT_PLUG, SCREEN_ROUTE_GUIDANCE, null),
        new Settings("altscreen_cluster_off", false, LIVE, SCREEN_COCKPIT_MAP, null),
        new Settings("altscreen_force", true, NEXT_PLUG, SCREEN_COCKPIT_MAP, null),
        /* off: stock phone tab during CarPlay; GatedPhoneService reads it at every CarPlay connect.
         * Last in the table so the ids of the rows above stay as they were. */
        new Settings("rgd_phone_off", false, NEXT_PLUG, SCREEN_MAIN, RGD_JAR),
        /* The phone's arrival time: libcarplay_hook.so reads the url and areas when the phone
         * connects (add-cockpit-eta-option design D2/D3); rgd_hook empties Audi's street box while
         * the empty marker rgd_blank_street exists (blank-street-box-for-eta). Appended so the ids
         * above stay. */
        new Settings("altscreen_url", NEXT_PLUG, SCREEN_COCKPIT_MAP,
            new String[] {"altscreen_url", "altscreen_areas", "rgd_blank_street"},
            new String[] {ETA_URL, ETA_AREAS, ""}),
    };

    /* Flag file name in /mnt/app. */
    public final String flag;
    /* true: file present = ticked; false: file present = unticked (an "off" flag). */
    public final boolean presentMeansTicked;
    /* LIVE, NEXT_PLUG or MMI_RESTART; NEXT_PLUG and MMI_RESTART raise a note saying when the change applies. */
    public final int effect;
    public final int screen;
    /* File that must exist for the row to be shown (the feature it belongs to), or null. */
    public final String requires;
    /* A text row: files in /mnt/app and the exact text each holds while ticked; null for a marker row. */
    public final String[] files;
    public final String[] texts;

    private Settings(String flag, boolean presentMeansTicked, int effect, int screen, String requires) {
        this.flag = flag;
        this.presentMeansTicked = presentMeansTicked;
        this.effect = effect;
        this.screen = screen;
        this.requires = requires;
        this.files = null;
        this.texts = null;
    }

    /* A text row: ticked = every file holds its text. */
    private Settings(String flag, int effect, int screen, String[] files, String[] texts) {
        this.flag = flag;
        this.presentMeansTicked = true;
        this.effect = effect;
        this.screen = screen;
        this.requires = null;
        this.files = files;
        this.texts = texts;
    }

    /* Text key of the row's hint, or null if the row has none. */
    public String hintKey() {
        String key = this.flag + ".hint";
        return Texts.get(key, null) != null ? key : null;
    }

    public boolean shown() {
        return this.requires == null || new java.io.File(this.requires).exists();
    }

    public boolean ticked(boolean present) {
        return present == this.presentMeansTicked;
    }

    public boolean present(boolean ticked) {
        return ticked == this.presentMeansTicked;
    }
}
