// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

/* Touchpad Mode and Cursor Speed as the CarPlay settings menu writes them (mmi_settings):
 * the marker touchpad_dpad (present = D-pad) and touchpad_cursor_speed holding very_slow,
 * slow or fast (absent or anything else = Normal). Re-read at most every 250 ms, so a change
 * in the menu acts from the next touch without a file read per pad event. */
final class TouchSettings {
    static final String DPAD = "touchpad_dpad";
    static final String SPEED = "touchpad_cursor_speed";
    /* Console keys (add-console-keys), in ConsoleKeys.MODEL order: NAV/MAP, MEDIA and TEL open CarPlay
     * unless their _off marker exists, RADIO only with its marker. */
    static final String[] CONSOLE_KEY = {"console_key_nav_off", "console_key_media_off", "console_key_tel_off",
        "console_key_radio"};
    /* luka-dev's presets (linear gain, screen px per pad unit on the 45 mm / 1024 u B9 pad). */
    static final double VERY_SLOW = 0.36, SLOW = 0.54, NORMAL = 0.72, FAST = 0.96;
    private static final long REFRESH_MS = 250L;

    static String dir = "/mnt/app/"; // host tests point this elsewhere
    private static long readAt;
    private static boolean cursor = true;
    private static double gain = NORMAL;
    private static final boolean[] consoleKey = new boolean[CONSOLE_KEY.length];

    private TouchSettings() {
    }

    static synchronized boolean cursorMode() {
        refresh();
        return cursor;
    }

    static synchronized double gain() {
        refresh();
        return gain;
    }

    /* Whether console key i (ConsoleKeys.MODEL order) opens CarPlay. */
    static synchronized boolean consoleKey(int i) {
        refresh();
        return consoleKey[i];
    }

    static synchronized void invalidate() {
        readAt = 0L;
    }

    static double gainFor(String value) {
        if ("very_slow".equals(value)) return VERY_SLOW;
        if ("slow".equals(value)) return SLOW;
        if ("fast".equals(value)) return FAST;
        return NORMAL;
    }

    private static void refresh() {
        long now = System.currentTimeMillis();
        if (readAt != 0L && now >= readAt && now - readAt < REFRESH_MS) return;
        readAt = now;
        cursor = !exists(DPAD);
        for (int i = 0; i < CONSOLE_KEY.length; i++) {
            consoleKey[i] = exists(CONSOLE_KEY[i]) != CONSOLE_KEY[i].endsWith("_off");
        }
        gain = gainFor(read(dir + SPEED));
    }

    private static boolean exists(String name) {
        try {
            return new java.io.File(dir + name).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    private static String read(String path) {
        java.io.FileInputStream in = null;
        try {
            java.io.File f = new java.io.File(path);
            if (!f.exists()) return null;
            in = new java.io.FileInputStream(f);
            byte[] b = new byte[16];
            int n = in.read(b);
            return n <= 0 ? null : new String(b, 0, n).trim();
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable t) {
                    /* read or not, nothing to do */
                }
            }
        }
    }
}
