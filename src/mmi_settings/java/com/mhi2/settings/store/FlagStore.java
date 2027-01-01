// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.settings.store;

import com.mhi2.settings.Log;
import com.mhi2.settings.Settings;
import java.io.File;
import java.io.FileOutputStream;

/*
 * Settings are the flag files in /mnt/app that the modules read (design D4).
 * Reading is File.exists(), or a key of the cockpit map address for a
 * parameter row. A change is written directly when /mnt/app is
 * already writable; otherwise /mnt/app is remounted read-write for that one
 * create/delete and read-only again right after. Nothing keeps it open: a
 * writable /mnt/app at power-on stores DTC 01556 / B200087 in 5F. Writes run
 * on the Commands worker.
 */
public final class FlagStore {
    public static final String DIR = "/mnt/app";
    private static final String MOUNT = "/bin/mount";
    private static final int READ_ONLY_RETRIES = 3;

    /* Told the flag's state after a write attempt (whatever the outcome). */
    public interface Done {
        void written(boolean present);
    }

    private FlagStore() {
    }

    public static boolean isPresent(String flag) {
        return new File(DIR, flag).exists();
    }

    /* Creates (present) or deletes the flag; calls done on the worker thread with the file's state afterwards. */
    public static void set(final String flag, final boolean present, final Done done) {
        Commands.submit(new Runnable() {
            public void run() {
                write(flag, present);
                boolean now = isPresent(flag);
                Log.log("flags: " + flag + (now ? " present" : " absent")
                    + (now == present ? "" : " - write failed, wanted " + (present ? "present" : "absent")));
                if (done != null) {
                    done.written(now);
                }
            }
        });
    }

    private static void write(String flag, boolean present) {
        if (isPresent(flag) == present || change(flag, present)) {
            return;
        }
        if (Commands.run(new String[] {MOUNT, "-uw", DIR}) != 0) {
            Log.log("flags: " + DIR + " cannot be remounted, " + flag + " not changed");
            return;
        }
        try {
            if (!change(flag, present)) {
                Log.log("flags: " + flag + " not changed although " + DIR + " was remounted");
            }
        } finally {
            readOnly();
        }
    }

    /* A parameter row (add-cockpit-url-options D2): the file's address holds key=yes or key=1. */
    public static boolean paramSet(String file, String key) {
        return paramSet(new File(DIR), file, key);
    }

    /* Ticks (on) or unticks the row's key in its view's file and keeps the other view's file in step
     * (D3), in one remount; done is told paramSet() afterwards. */
    public static void setParam(final String file, final String key, final boolean on, final Done done) {
        Commands.submit(new Runnable() {
            public void run() {
                writeParam(new File(DIR), file, key, on);
                boolean now = paramSet(file, key);
                Log.log("flags: " + file + " " + key + (now ? " set" : " not set")
                    + (now == on ? "" : " - write failed, wanted " + (on ? "set" : "not set")));
                if (done != null) {
                    done.written(now);
                }
            }
        });
    }

    static boolean paramSet(File dir, String file, String key) {
        String value = value(address(dir, file), key);
        return "yes".equals(value) || "1".equals(value);
    }

    /* D3: the key is yes in a view whose row is ticked, no in a view whose row is not while the other
     * one is (iOS keeps a missing key from the other view), absent while neither is. */
    static void writeParam(File dir, String file, String key, boolean on) {
        String[] names = {Settings.URL_FILE, Settings.URL_SMALL_FILE};
        boolean big = names[0].equals(file) ? on : paramSet(dir, names[0], key);
        boolean small = names[1].equals(file) ? on : paramSet(dir, names[1], key);
        String[] wanted = {big ? "yes" : small ? "no" : null, small ? "yes" : big ? "no" : null};
        writeKeys(dir, names, key, wanted, false);
    }

    /* A combo row: the index in values of the key's value in the file (case ignored, as iOS reads it);
     * 0 (the first choice, null = no key) for a missing key or a value not in the list. */
    public static int choice(String file, String key, String[] values) {
        return choice(new File(DIR), file, key, values);
    }

    static int choice(File dir, String file, String key, String[] values) {
        if (key == null) {
            return fileChoice(dir, file, values);
        }
        String value = choiceValue(address(dir, file), key);
        for (int i = 0; value != null && i < values.length; i++) {
            if (values[i] != null && values[i].toLowerCase().equals(value)) {
                return i;
            }
        }
        return 0;
    }

    /* A file-choice row (key null): the index of the file's trimmed text, of null if absent or not in the
     * list; a marker row (one non-null value) reads any present file as that value. */
    static int fileChoice(File dir, String file, String[] values) {
        String text = text(dir, file);
        int none = 0, only = -1, named = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == null) {
                none = i;
            } else {
                only = i;
                named++;
                if (text != null && values[i].equals(text.trim())) {
                    return i;
                }
            }
        }
        return text != null && named == 1 ? only : none;
    }

    /* Sets the key to value (null removes it) in the one file; done is told whether it holds it after.
     * A file-choice row (key null): the file holds value, or is removed for null. */
    public static void setChoice(final String file, final String key, final String value, final Done done) {
        if (key == null) {
            Commands.submit(new Runnable() {
                public void run() {
                    writeFileChoice(new File(DIR), file, value);
                    String now = text(new File(DIR), file);
                    boolean ok = value == null ? now == null : now != null && value.equals(now.trim());
                    Log.log("flags: " + file + "=" + (now == null ? "absent" : now.trim()) + (ok ? "" : " - write failed, wanted " + value));
                    if (done != null) {
                        done.written(ok);
                    }
                }
            });
            return;
        }
        Commands.submit(new Runnable() {
            public void run() {
                writeKeys(new File(DIR), new String[] {file}, key, new String[] {value}, true);
                String now = choiceValue(address(new File(DIR), file), key);
                boolean ok = value == null ? now == null : value.toLowerCase().equals(now);
                Log.log("flags: " + file + " " + key + "=" + now + (ok ? "" : " - write failed, wanted " + value));
                if (done != null) {
                    done.written(ok);
                }
            }
        });
    }

    /* What a combo row reads: a display row Settings.MAP_ONLY on the map-only path (or a hand-written
     * mapsPresentation=map), else null; any other row the key's value. */
    static String choiceValue(String address, String key) {
        if (!Settings.DISPLAY.equals(key) || address == null) {
            return value(address, key);
        }
        int query = address.indexOf('?');
        String path = query < 0 ? address : address.substring(0, query);
        return path.endsWith("/map") || "map".equals(value(address, "mapsPresentation")) ? Settings.MAP_ONLY : null;
    }

    /* The file-choice write, remounting /mnt/app once if needed. */
    static void writeFileChoice(File dir, String file, String value) {
        if (Settings.SIZE_FILE.equals(file) && value != null && !ourAreas(text(dir, Settings.AREAS_FILE))) {
            Log.log("flags: " + Settings.AREAS_FILE + " is hand-written, " + file + " not changed");
            return;
        }
        if (changeFileChoice(dir, file, value)) {
            return;
        }
        if (Commands.run(new String[] {MOUNT, "-uw", DIR}) != 0) {
            Log.log("flags: " + DIR + " cannot be remounted, " + file + " not changed");
            return;
        }
        try {
            if (!changeFileChoice(dir, file, value)) {
                Log.log("flags: " + file + " not changed although " + DIR + " was remounted");
            }
        } finally {
            readOnly();
        }
    }

    private static boolean changeFileChoice(File dir, String file, String value) {
        String now = text(dir, file);
        boolean size = Settings.SIZE_FILE.equals(file);
        if (value == null) {
            return (now == null || new File(dir, file).delete()) && (!size || areasInStep(dir));
        }
        /* a larger picture never without its areas: those first */
        if (size && !areasInStep(dir, indexOf(Settings.SIZES, value))) {
            return false;
        }
        return now != null && value.equals(now.trim()) || writeText(dir, file, value + "\n");
    }

    /* Each file whose key is not as wanted gets it, remounting /mnt/app once if needed. exact: the value
     * itself must match; else a boolean key, where 1/0 already mean yes/no and other values stay. */
    private static void writeKeys(File dir, String[] names, String key, String[] wanted, boolean exact) {
        if (changeParams(dir, names, key, wanted, exact)) {
            return;
        }
        if (Commands.run(new String[] {MOUNT, "-uw", DIR}) != 0) {
            Log.log("flags: " + DIR + " cannot be remounted, " + key + " not changed");
            return;
        }
        try {
            if (!changeParams(dir, names, key, wanted, exact)) {
                Log.log("flags: " + key + " not changed although " + DIR + " was remounted");
            }
        } finally {
            readOnly();
        }
    }

    /* false at the first file that cannot be written. */
    private static boolean changeParams(File dir, String[] names, String key, String[] wanted, boolean exact) {
        for (int i = 0; i < names.length; i++) {
            String value = exact ? choiceValue(address(dir, names[i]), key) : value(address(dir, names[i]), key);
            boolean same = exact ? (wanted[i] == null ? value == null : wanted[i].toLowerCase().equals(value))
                : inStep(value, wanted[i]);
            if (!same && !(exact ? changeChoice(dir, names[i], key, wanted[i]) : changeParam(dir, names[i], key, wanted[i]))) {
                return false;
            }
        }
        return !"showETA".equals(key) || areasInStep(dir);
    }

    /* The key already means what wanted says: yes/1 for "yes", no/0 for "no", neither for absent (a
     * value we do not write, such as user, stays). */
    private static boolean inStep(String value, String wanted) {
        boolean on = "yes".equals(value) || "1".equals(value);
        boolean off = "no".equals(value) || "0".equals(value);
        return "yes".equals(wanted) ? on : "no".equals(wanted) ? off : !on && !off;
    }

    /* The address the hook sends from this file: its first line, trimmed, if it starts with "maps:" (the
     * hook's own test), else null (the hook sends its built-in path). */
    static String address(File dir, String name) {
        String text = text(dir, name);
        if (text == null) {
            return null;
        }
        int end = text.indexOf('\n');
        String line = (end < 0 ? text : text.substring(0, end)).trim();
        return line.startsWith("maps:") ? line : null;
    }

    /* The whole file as text; null if absent or unreadable. */
    private static String text(File dir, String name) {
        File file = new File(dir, name);
        try {
            if (!file.exists()) {
                return null;
            }
            byte[] all = new byte[(int)file.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(file);
            try {
                int at = 0;
                while (at < all.length) {
                    int n = in.read(all, at, all.length - at);
                    if (n < 0) {
                        break;
                    }
                    at += n;
                }
            } finally {
                in.close();
            }
            return new String(all, "UTF-8");
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean areasInStep(File dir) {
        return areasInStep(dir, fileChoice(dir, Settings.SIZE_FILE, Settings.SIZES));
    }

    /* The view areas for this map scale and the Sport and Classic arrival time (Settings.areas). A file with
     * other text is hand-written and stays. false if it cannot be written. */
    private static boolean areasInStep(File dir, int scale) {
        String text = text(dir, Settings.AREAS_FILE);
        String wanted = Settings.areas(scale, paramSet(dir, Settings.URL_SMALL_FILE, "showETA"));
        if (!ourAreas(text) || (wanted == null ? text == null : wanted.equals(text))) {
            return true;
        }
        return wanted == null ? new File(dir, Settings.AREAS_FILE).delete() : writeText(dir, Settings.AREAS_FILE, wanted);
    }

    /* Absent, or a text this menu writes. */
    private static boolean ourAreas(String text) {
        boolean ours = text == null;
        for (int scale = 0; scale < Settings.SIZES.length; scale++) {
            ours |= text != null && (text.equals(Settings.areas(scale, false)) || text.equals(Settings.areas(scale, true)));
        }
        return ours;
    }

    private static int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) {
            if (value.equals(values[i])) {
                return i;
            }
        }
        return 0;
    }

    /* The key's value, lowercased as iOS reads it; "" for a key without "="; null if absent. */
    static String value(String address, String key) {
        String[] pairs = pairs(address);
        for (int i = 0; i < pairs.length; i++) {
            int eq = pairs[i].indexOf('=');
            if ((eq < 0 ? pairs[i] : pairs[i].substring(0, eq)).equals(key)) {
                return eq < 0 ? "" : pairs[i].substring(eq + 1).toLowerCase();
            }
        }
        return null;
    }

    /* The address with key=value in place of the key's pair (at the end if absent); value null removes
     * it. The path and the other pairs keep their order (D3). */
    static String withParam(String address, String key, String value) {
        int query = address.indexOf('?');
        String path = query < 0 ? address : address.substring(0, query);
        String[] pairs = pairs(address);
        StringBuffer kept = new StringBuffer();
        boolean placed = value == null;
        for (int i = 0; i < pairs.length; i++) {
            int eq = pairs[i].indexOf('=');
            boolean ours = (eq < 0 ? pairs[i] : pairs[i].substring(0, eq)).equals(key);
            if (pairs[i].length() == 0 || (ours && placed)) {
                continue;
            }
            kept.append(kept.length() == 0 ? "" : "&").append(ours ? key + "=" + value : pairs[i]);
            placed |= ours;
        }
        if (!placed) {
            kept.append(kept.length() == 0 ? "" : "&").append(key + "=" + value);
        }
        return kept.length() == 0 ? path : path + "?" + kept;
    }

    /* The address's key=value pairs. Not String.split: the unit's J9 (Foundation 1.1) has no regex and
     * froze the HMI on it (emulator, 2026-12-03). */
    private static String[] pairs(String address) {
        int at = address == null ? -1 : address.indexOf('?') + 1;
        java.util.Vector found = new java.util.Vector();
        while (at > 0) {
            int end = address.indexOf('&', at);
            found.addElement(end < 0 ? address.substring(at) : address.substring(at, end));
            at = end < 0 ? -1 : end + 1;
        }
        String[] all = new String[found.size()];
        found.copyInto(all);
        return all;
    }

    /* value null removes the key. A new altscreen_url_small takes altscreen_url's path (the views show
     * one app) and starts with Settings.SMALL_LAYOUT; no key left on the built-in path = no file. */
    private static boolean changeParam(File dir, String name, String key, String value) {
        String old = address(dir, name);
        if (old == null) {
            if (value == null) {
                return true;
            }
            String big = Settings.URL_SMALL_FILE.equals(name) ? address(dir, Settings.URL_FILE) : null;
            old = big == null ? Settings.URL_PATH : shown(big.substring(0, big.indexOf('?') < 0 ? big.length() : big.indexOf('?')));
            old += Settings.URL_SMALL_FILE.equals(name) ? "?" + Settings.SMALL_LAYOUT : "";
        }
        return writeLine(dir, name, withParam(old, key, value));
    }

    /* A combo row: value on the key; a display row only the path: Settings.MAP_ONLY = "<path>/map", null =
     * the path without "/map" and without mapsPresentation. The side is the position row's. */
    private static boolean changeChoice(File dir, String name, String key, String value) {
        String old = address(dir, name);
        if (old == null) {
            if (value == null) {
                return true;
            }
            old = Settings.URL_PATH;
        }
        if (!Settings.DISPLAY.equals(key)) {
            return writeLine(dir, name, withParam(old, key, value));
        }
        int query = old.indexOf('?');
        String path = shown(query < 0 ? old : old.substring(0, query));
        boolean mapOnly = Settings.MAP_ONLY.equals(value);
        return writeLine(dir, name,
            withParam((mapOnly ? path + "/map" : path) + (query < 0 ? "" : old.substring(query)), "mapsPresentation", null));
    }

    /* The path without the map-only "/map". */
    private static String shown(String path) {
        return path.endsWith("/map") ? path.substring(0, path.length() - 4) : path;
    }

    /* Writes the address as the file's one line; the hook's built-in address alone = no file. */
    private static boolean writeLine(File dir, String name, String line) {
        if (line.equals(Settings.URL_PATH)) {
            /* nothing left: the hook's built-in address, as before any option */
            File file = new File(dir, name);
            return !file.exists() || file.delete();
        }
        return writeText(dir, name, line + "\n");
    }

    private static boolean writeText(File dir, String name, String text) {
        try {
            FileOutputStream out = new FileOutputStream(new File(dir, name));
            try {
                out.write(text.getBytes("UTF-8"));
            } finally {
                out.close();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /* Creates or deletes the file; false if the file system refused (read-only). */
    private static boolean change(String flag, boolean present) {
        File file = new File(DIR, flag);
        try {
            if (present) {
                new FileOutputStream(file).close();
                return true;
            }
            return file.delete();
        } catch (Throwable t) {
            return false;
        }
    }

    private static void readOnly() {
        for (int i = 0; i < READ_ONLY_RETRIES; i++) {
            if (Commands.run(new String[] {MOUNT, "-ur", DIR}) == 0) {
                return;
            }
        }
        Log.log("flags: " + DIR + " could not be made read-only again");
    }
}
