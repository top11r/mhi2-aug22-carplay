// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.settings.store;

import com.mhi2.settings.Log;
import java.io.File;
import java.io.FileOutputStream;

/*
 * Settings are the flag files in /mnt/app that the modules read (design D4).
 * Reading is File.exists(). A change is written directly when /mnt/app is
 * already writable (altscreen_sup.sh opens it for a CarPlay session);
 * otherwise /mnt/app is remounted read-write for that one create/delete and
 * read-only again right after. The mount is left as it was found. Writes run
 * on the Commands worker.
 */
public final class FlagStore {
    public static final String DIR = "/mnt/app";
    private static final String MOUNT = "/bin/mount";
    private static final int READ_ONLY_RETRIES = 3;
    /* altscreen_sup.sh writes it, then opens /mnt/app for the rest of the boot (roller long press). */
    private static final String SESSION_OPENED = "/dev/shmem/altscreen_sup.pid";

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

    /* A text setting (design D1/D2 of add-cockpit-eta-option): set = every file holds exactly its text. */
    public static boolean holdsAll(String[] names, String[] texts) {
        return holdsAll(new File(DIR), names, texts);
    }

    /* Writes every file's text (present) or deletes the files that hold it (absent: a file with other
     * text, written by hand, is left), in one remount; done is told holdsAll() afterwards. */
    public static void setTexts(final String[] names, final String[] texts, final boolean present, final Done done) {
        Commands.submit(new Runnable() {
            public void run() {
                writeTexts(new File(DIR), names, texts, present);
                boolean now = holdsAll(names, texts);
                Log.log("flags: " + names[0] + (now ? " set" : " not set")
                    + (now == present ? "" : " - write failed, wanted " + (present ? "set" : "not set")));
                if (done != null) {
                    done.written(now);
                }
            }
        });
    }

    static boolean holdsAll(File dir, String[] names, String[] texts) {
        for (int i = 0; i < names.length; i++) {
            if (!holds(new File(dir, names[i]), texts[i])) {
                return false;
            }
        }
        return true;
    }

    static void writeTexts(File dir, String[] names, String[] texts, boolean present) {
        if (textsDone(dir, names, texts, present) || changeTexts(dir, names, texts, present)) {
            return;
        }
        if (Commands.run(new String[] {MOUNT, "-uw", DIR}) != 0) {
            Log.log("flags: " + DIR + " cannot be remounted, " + names[0] + " not changed");
            return;
        }
        try {
            if (!changeTexts(dir, names, texts, present)) {
                Log.log("flags: " + names[0] + " not changed although " + DIR + " was remounted");
            }
        } finally {
            readOnly();
        }
    }

    /* Nothing to do: all files hold their text (present), or none does (absent). */
    private static boolean textsDone(File dir, String[] names, String[] texts, boolean present) {
        for (int i = 0; i < names.length; i++) {
            if (holds(new File(dir, names[i]), texts[i]) != present) {
                return false;
            }
        }
        return true;
    }

    private static boolean changeTexts(File dir, String[] names, String[] texts, boolean present) {
        for (int i = 0; i < names.length; i++) {
            File file = new File(dir, names[i]);
            try {
                if (present) {
                    if (!holds(file, texts[i])) {
                        FileOutputStream out = new FileOutputStream(file);
                        try {
                            out.write(texts[i].getBytes("UTF-8"));
                        } finally {
                            out.close();
                        }
                    }
                } else if (holds(file, texts[i]) && !file.delete()) {
                    return false;
                }
            } catch (Throwable t) {
                return false;
            }
        }
        return true;
    }

    private static boolean holds(File file, String text) {
        try {
            byte[] want = text.getBytes("UTF-8");
            if (file.length() != want.length) {
                return false;
            }
            byte[] have = new byte[want.length];
            java.io.FileInputStream in = new java.io.FileInputStream(file);
            try {
                int at = 0;
                while (at < have.length) {
                    int n = in.read(have, at, have.length - at);
                    if (n < 0) {
                        return false;
                    }
                    at += n;
                }
            } finally {
                in.close();
            }
            return java.util.Arrays.equals(have, want);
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
        if (new File(SESSION_OPENED).exists()) {
            /* a CarPlay session started while we wrote: leave /mnt/app open, as the supervisor wants it */
            Log.log("flags: " + DIR + " left writable, altscreen_sup.sh has opened it");
            return;
        }
        for (int i = 0; i < READ_ONLY_RETRIES; i++) {
            if (Commands.run(new String[] {MOUNT, "-ur", DIR}) == 0) {
                return;
            }
        }
        Log.log("flags: " + DIR + " could not be made read-only again");
    }
}
