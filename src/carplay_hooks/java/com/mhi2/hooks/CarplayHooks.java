// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.hooks;

import de.audi.app.terminalmode.keyevents.Key;
import de.audi.app.terminalmode.keyevents.KeyState;
import de.audi.app.terminalmode.keyevents.TouchEvent;

/* Entry points the build patches into the stock CarPlay DSI controller (tools/HookPatch.java).
 * carplay_hooks.jar carries the one patched copy of that stock class; the features are separate
 * jars (touch_cursor.jar, console_keys.jar), each installed or not. A feature that is missing is
 * skipped, one that throws is logged and skipped for that call, so the stock code always runs. */
public final class CarplayHooks {
    static final String[] FEATURES = {"com.mhi2.touch.TouchHook", "com.mhi2.keys.ConsoleKeys"};
    public static final String LOG = "/tmp/carplay_hooks.log";
    private static final long LOG_MAX_BYTES = 64L * 1024L;

    private static CarplayHook[] hooks;

    private CarplayHooks() {
    }

    static synchronized CarplayHook[] hooks() {
        if (hooks == null) hooks = load(FEATURES);
        return hooks;
    }

    /* Host tests set the features directly. */
    static synchronized void set(CarplayHook[] features) {
        hooks = features;
    }

    static CarplayHook[] load(String[] names) {
        java.util.Vector found = new java.util.Vector();
        StringBuffer seen = new StringBuffer();
        for (int i = 0; i < names.length; i++) {
            try {
                found.addElement((CarplayHook) Class.forName(names[i]).newInstance());
                seen.append(' ').append(names[i]);
            } catch (Throwable t) {
                /* that feature's jar is not installed */
            }
        }
        log("features:" + (seen.length() == 0 ? " none" : seen.toString()));
        CarplayHook[] out = new CarplayHook[found.size()];
        found.copyInto(out);
        return out;
    }

    public static int inputFeatures(Object controller, int features) {
        CarplayHook[] h = hooks();
        for (int i = 0; i < h.length; i++) {
            try {
                features = h[i].inputFeatures(controller, features);
            } catch (Throwable t) {
                fault(h[i], "inputFeatures", t);
            }
        }
        return features;
    }

    public static int requestUI(Object controller, int ui) {
        CarplayHook[] h = hooks();
        for (int i = 0; i < h.length; i++) {
            try {
                ui = h[i].requestUI(controller, ui);
            } catch (Throwable t) {
                fault(h[i], "requestUI", t);
            }
        }
        return ui;
    }

    public static void stop(Object controller) {
        CarplayHook[] h = hooks();
        for (int i = 0; i < h.length; i++) {
            try {
                h[i].stop(controller);
            } catch (Throwable t) {
                fault(h[i], "stop", t);
            }
        }
    }

    public static boolean key(Object controller, Key key, KeyState state) {
        CarplayHook[] h = hooks();
        for (int i = 0; i < h.length; i++) {
            try {
                if (h[i].key(controller, key, state)) return true;
            } catch (Throwable t) {
                fault(h[i], "key", t);
            }
        }
        return false;
    }

    public static void rotary(Object controller, int steps) {
        CarplayHook[] h = hooks();
        for (int i = 0; i < h.length; i++) {
            try {
                h[i].rotary(controller, steps);
            } catch (Throwable t) {
                fault(h[i], "rotary", t);
            }
        }
    }

    public static boolean touches(Object controller, TouchEvent[] events) {
        CarplayHook[] h = hooks();
        for (int i = 0; i < h.length; i++) {
            try {
                if (h[i].touches(controller, events)) return true;
            } catch (Throwable t) {
                fault(h[i], "touches", t);
            }
        }
        return false;
    }

    private static void fault(CarplayHook h, String entry, Throwable t) {
        log("WARN " + h.getClass().getName() + "." + entry + ": " + t);
    }

    private static final java.util.Hashtable FIELDS = new java.util.Hashtable();

    /* A private field of a stock object (or of a superclass), cached per class and name. */
    public static Object field(Object owner, String name) throws Exception {
        Class c = owner.getClass();
        String k = c.getName() + "#" + name;
        java.lang.reflect.Field f = (java.lang.reflect.Field) FIELDS.get(k);
        if (f == null) {
            for (Class s = c; s != null && f == null; s = s.getSuperclass()) {
                try {
                    f = s.getDeclaredField(name);
                } catch (NoSuchFieldException e) {
                    /* look in the superclass */
                }
            }
            if (f == null) throw new NoSuchFieldException(k);
            f.setAccessible(true);
            FIELDS.put(k, f);
        }
        return f.get(owner);
    }

    /* The hooks' own log in RAM (the HMI's log channels are not collected); console_keys.jar uses it too. */
    public static synchronized void log(String line) {
        java.io.FileOutputStream out = null;
        try {
            if (new java.io.File(LOG).length() > LOG_MAX_BYTES) return;
            out = new java.io.FileOutputStream(LOG, true);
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
