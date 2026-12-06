// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

/* The HMI's log channels are not collected; the jar writes its own file in RAM.
 * Every line is kept (callers log state changes, never per touch), up to a size cap. */
public final class Log {
    public static final String FILE = "/tmp/touch_cursor.log";
    private static final long MAX_BYTES = 256L * 1024L;

    private Log() {
    }

    public static void i(String tag, String message) {
        write(tag + " " + message);
    }

    public static void w(String tag, String message) {
        write(tag + " WARN " + message);
    }

    public static void e(String tag, String message) {
        write(tag + " ERROR " + message);
    }

    private static synchronized void write(String line) {
        java.io.FileOutputStream out = null;
        try {
            if (new java.io.File(FILE).length() > MAX_BYTES) return;
            out = new java.io.FileOutputStream(FILE, true);
            out.write((System.currentTimeMillis() + " " + line + "\n").getBytes());
        } catch (Throwable t) {
            /* nowhere else to report it */
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable t) {
                    /* closed or not, nothing to do */
                }
            }
        }
    }
}
