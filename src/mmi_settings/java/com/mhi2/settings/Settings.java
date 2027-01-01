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
    /* The cockpit map options per view (add-cockpit-url-options D1): the hook reads altscreen_url in the
     * Infotainment view, altscreen_url_small in Sport and Classic. */
    public static final int SCREEN_MAP_BIG = 3;
    public static final int SCREEN_MAP_SMALL = 4;
    /* Touchpad Mode and Cursor Speed (add-touch-cursor); last, so its row sits right before "Restart CarPlay". */
    public static final int SCREEN_CONTROLS = 5;
    /* The console keys, one row per key (add-console-keys), below Controls. */
    public static final int SCREEN_CONSOLE_KEYS = 6;
    /* The screen each screen's row is on (-1: the main screen is reached from outside). */
    public static final int[] PARENT = {-1, SCREEN_MAIN, SCREEN_MAIN, SCREEN_COCKPIT_MAP, SCREEN_COCKPIT_MAP, SCREEN_MAIN,
        SCREEN_CONTROLS};

    /* When a change takes effect. */
    public static final int LIVE = 0;
    public static final int NEXT_PLUG = 1;
    public static final int MMI_RESTART = 2;

    /* The cockpit map addresses libcarplay_hook.so sends: the first line of each file in /mnt/app, else
     * its built-in path (Sport and Classic: else URL_FILE). Parameter rows each own one key of one. */
    public static final String URL_FILE = "altscreen_url";
    public static final String URL_SMALL_FILE = "altscreen_url_small";
    public static final String URL_PATH = "maps:/car/instrumentcluster";
    /* Map scale (add-cockpit-map-scale): the picture libcarplay_hook.so asks the phone for (w h, mm w h;
     * absent = 1440 540 320 120, whose lower 84 rows are cut); altscreen_render shrinks it to 1440x456. */
    public static final String SIZE_FILE = "altscreen_size";
    public static final String[] SIZES = {null, "1792 568 320 101", "1920 608 320 101"};
    private static final int[] WIDTHS = {1440, 1792, 1920};
    private static final int[] HEIGHTS = {540, 568, 608};
    /* libcarplay_hook.so's view areas (x y w h, safe x y w h; read at connect), see areas(). */
    public static final String AREAS_FILE = "altscreen_areas";
    /* The areas file for a scale (index in SIZES); null = no file, the hook's own areas. With the arrival
     * time in Sport and Classic their safe areas sit higher, so it clears Audi's street name (car, 2026-12-04). */
    public static String areas(int scale, boolean smallEta) {
        if (scale == 0 && !smallEta) {
            return null;
        }
        int y = smallEta ? 90 : 100, h = smallEta ? 305 : 320;
        int[][] safe = {{360, 100, 720, 280}, {110, y, 380, h}, {520, y, 400, h}};
        /* 2 columns short of a scaled picture: altscreen_render crops, not scales, if they are equal */
        String view = "0 0 " + (WIDTHS[scale] - (scale == 0 ? 0 : 2)) + " " + HEIGHTS[scale];
        String text = "";
        for (int v = 0; v < safe.length; v++) {
            text += view;
            for (int i = 0; i < 4; i++) {
                text += " " + (scale == 0 ? safe[v][i] : safe[v][i] * WIDTHS[scale] / WIDTHS[0] & ~1);
            }
            text += "\n";
        }
        return text;
    }
    /* Sport and Classic always get the turn card on top: iOS keeps the last side of a session unless
     * one is sent (add-cockpit-turn-card-position D3). A new small file starts with it. */
    public static final String SMALL_LAYOUT = "maneuverLayout=topAligned";
    /* Display rows set the path, not a key: MAP_ONLY = <path>/map, iOS's map-only mode (no turn card;
     * luka-dev THIRD_PARTY_NAV_APPS.md: Maps kept the card on the root path even with showETA=no). The
     * side stays the user's: a left or right side still reserves its column, Top none. */
    public static final String DISPLAY = "<display>";
    public static final String MAP_ONLY = "map";

    /* Route guidance installed: its rows and submenu are shown. */
    public static final String RGD_JAR = "/mnt/app/eso/hmi/lsd/jars/rgd_hook.jar";
    /* Touch cursor installed: its rows on Controls are shown. Console keys installed: their submenu.
     * Controls is shown while either is installed. */
    public static final String TOUCH_JAR = "/mnt/app/eso/hmi/lsd/jars/touch_cursor.jar";
    public static final String KEYS_JAR = "/mnt/app/eso/hmi/lsd/jars/console_keys.jar";

    /* Installed with the cockpit map: the Apple Maps view row is shown. */
    public static final String MAP_VIEW_SO = "/mnt/app/eso/hmi/lib/libmap_view.so";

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
        /* The phone's arrival time, Apple Maps' speed-limit sign and compass, per view. Appended so the
         * ids above stay; the first three kept their flags from the single-address menu. */
        new Settings("altscreen_url", URL_FILE, "showETA", SCREEN_MAP_BIG),
        new Settings("altscreen_speed_limit", URL_FILE, "showSpeedLimit", SCREEN_MAP_BIG),
        new Settings("altscreen_compass", URL_FILE, "showCompass", SCREEN_MAP_BIG),
        new Settings("altscreen_small_eta", URL_SMALL_FILE, "showETA", SCREEN_MAP_SMALL),
        new Settings("altscreen_small_speed_limit", URL_SMALL_FILE, "showSpeedLimit", SCREEN_MAP_SMALL),
        new Settings("altscreen_small_compass", URL_SMALL_FILE, "showCompass", SCREEN_MAP_SMALL),
        /* Map and turn card (default) or map only, per view (add-cockpit-turn-card-position D3). */
        new Settings("altscreen_display", URL_FILE, DISPLAY, SCREEN_MAP_BIG, new String[] {null, MAP_ONLY}),
        new Settings("altscreen_small_display", URL_SMALL_FILE, DISPLAY, SCREEN_MAP_SMALL, new String[] {null, MAP_ONLY}),
        /* Turn card position in the Infotainment view: Automatic = no key. Sport and Classic: always on
         * top (Settings.SMALL_LAYOUT). */
        new Settings("altscreen_turn_card", URL_FILE, "maneuverLayout", SCREEN_MAP_BIG,
            new String[] {null, "topAligned", "leftAligned", "rightAligned"}),
        /* touch_cursor.jar's TouchSettings reads both at most every 250 ms: no note (add-touch-cursor).
         * Touchpad Mode: the marker touchpad_dpad, any content = D-pad. Cursor Speed: absent = Normal. */
        new Settings("touchpad_dpad", new String[] {null, "dpad"}, LIVE, SCREEN_CONTROLS, TOUCH_JAR),
        new Settings("touchpad_cursor_speed", new String[] {"very_slow", "slow", null, "fast"}, LIVE, SCREEN_CONTROLS, TOUCH_JAR),
        /* console_keys.jar's ConsoleKeys reads them at every key tap (add-console-keys): NAV/MAP, MEDIA and
         * TEL open CarPlay, RADIO Now Playing, unless their marker exists. install.sh writes
         * console_key_radio_off with the first console_keys.jar: RADIO stays the radio until ticked. */
        new Settings("console_key_nav_off", false, LIVE, SCREEN_CONSOLE_KEYS, null),
        new Settings("console_key_media_off", false, LIVE, SCREEN_CONSOLE_KEYS, null),
        new Settings("console_key_tel_off", false, LIVE, SCREEN_CONSOLE_KEYS, null),
        new Settings("console_key_radio_off", false, LIVE, SCREEN_CONSOLE_KEYS, null),
        new Settings(SIZE_FILE, SIZES, NEXT_PLUG, SCREEN_COCKPIT_MAP, null),
        /* libmap_view.so reads it when the phone connects: absent = Extend (one screen detailed, the
         * other the overview), present = Mirror (the cockpit follows the main screen; luka-dev's Apple Maps View). */
        new Settings("altscreen_maps_view", new String[] {null, "mirrored"}, NEXT_PLUG, SCREEN_COCKPIT_MAP, MAP_VIEW_SO),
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
    /* A parameter row: its address file and its key there ("yes" while ticked); null for a marker row.
     * A file-choice row: file = flag and key null; the choice is the whole file (null = absent). */
    public final String file;
    public final String key;
    /* A combo row: the key's value per choice (null = no key); null for a checkbox. */
    public final String[] values;

    private Settings(String flag, boolean presentMeansTicked, int effect, int screen, String requires) {
        this.flag = flag;
        this.presentMeansTicked = presentMeansTicked;
        this.effect = effect;
        this.screen = screen;
        this.requires = requires;
        this.file = null;
        this.key = null;
        this.values = null;
    }

    /* A parameter row: ticked = the file's address has key=yes; the hook reads it at the next plug. */
    private Settings(String flag, String file, String key, int screen) {
        this(flag, file, key, screen, null);
    }

    /* A combo row: the choice is the key's value in the file; also read at the next plug. */
    private Settings(String flag, String file, String key, int screen, String[] values) {
        this.flag = flag;
        this.presentMeansTicked = true;
        this.effect = NEXT_PLUG;
        this.screen = screen;
        this.requires = null;
        this.file = file;
        this.key = key;
        this.values = values;
    }

    /* A file-choice row: the file in /mnt/app holds the value. With a single non-null value it is a
     * marker: any present file means that choice. */
    private Settings(String flag, String[] values, int effect, int screen, String requires) {
        this.flag = flag;
        this.presentMeansTicked = true;
        this.effect = effect;
        this.screen = screen;
        this.requires = requires;
        this.file = flag;
        this.key = null;
        this.values = values;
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
