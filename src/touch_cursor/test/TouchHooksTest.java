// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

import de.audi.app.terminalmode.keyevents.Key;
import de.audi.app.terminalmode.keyevents.KeyState;
import de.audi.app.terminalmode.keyevents.TouchEvent;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.dsi.ifc.carplay.DSICarplay;

/* Host test of the stock-controller entry points against the stock K3346 classes: what stays
 * stock, what is consumed, the D-pad wiring to DSI, the settings files, and the fallbacks. */
public final class TouchHooksTest {
    /* Stands in for CarplayDSILifecycleController: only dsiCarplay, no fw/configuration. */
    static final class Controller {
        Object dsiCarplay;
    }

    static int failures;

    static void check(boolean ok, String what) {
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    static TouchEvent pad(int state, int x, int y) throws Exception {
        TouchEvent e = new TouchEvent(x, y, x, y, false);
        java.lang.reflect.Field f = TouchEvent.class.getDeclaredField("touchState");
        f.setAccessible(true);
        f.setInt(e, state);
        return e;
    }

    static void write(File f, String s) throws Exception {
        FileOutputStream out = new FileOutputStream(f);
        out.write(s.getBytes());
        out.close();
    }

    public static void main(String[] args) throws Exception {
        File dir = File.createTempFile("touchpad", "");
        dir.delete();
        dir.mkdirs();
        TouchSettings.dir = dir.getPath() + "/";

        /* Settings: defaults, then the files the menu writes. */
        check(TouchSettings.cursorMode(), "no marker = Cursor");
        check(TouchSettings.gain() == TouchSettings.NORMAL, "no speed file = Normal");
        write(new File(dir, TouchSettings.DPAD), "");
        write(new File(dir, TouchSettings.SPEED), "fast\n");
        TouchSettings.invalidate();
        check(!TouchSettings.cursorMode(), "marker = D-pad");
        check(TouchSettings.gain() == TouchSettings.FAST, "fast");
        check(TouchSettings.gainFor("very_slow") == TouchSettings.VERY_SLOW, "very_slow");
        check(TouchSettings.gainFor("slow") == TouchSettings.SLOW, "slow");
        check(TouchSettings.gainFor("bogus") == TouchSettings.NORMAL, "unknown = Normal");

        final List calls = new ArrayList();
        DSICarplay dsi = (DSICarplay) Proxy.newProxyInstance(DSICarplay.class.getClassLoader(),
            new Class[] {DSICarplay.class}, new InvocationHandler() {
                public Object invoke(Object p, Method m, Object[] a) {
                    StringBuffer s = new StringBuffer(m.getName());
                    for (int i = 0; a != null && i < a.length; i++) s.append(' ').append(a[i]);
                    calls.add(s.toString());
                    return null;
                }
            });
        Controller c = new Controller();
        c.dsiCarplay = dsi;

        /* No fw/configuration: the cursor cannot start, inputFeatures stays as stock set it. */
        check(TouchHooks.inputFeatures(c, 9) == 9, "inputFeatures unchanged without a cursor");
        check(TouchHooks.sessionActive(), "session recorded");
        check(!TouchHooks.cursorLayerInstalled(), "no rgd_hook display table on the host");

        /* Touchscreen batches stay stock. */
        check(!TouchHooks.touches(c, new TouchEvent[] {new TouchEvent(1, 1, 1, 1, true)}), "touchscreen stays stock");

        /* D-pad: a one-finger slide right becomes knob steps; consumed. */
        check(TouchHooks.touches(c, new TouchEvent[] {pad(TouchEvent.TOUCH_STATE_PRESSED, 100, 500)}), "press consumed");
        for (int x = 140; x <= 900; x += 40) {
            Thread.sleep(5);
            TouchHooks.touches(c, new TouchEvent[] {pad(TouchEvent.TOUCH_STATE_MOVED, x, 500)});
        }
        check(TouchHooks.touches(c, new TouchEvent[] {pad(TouchEvent.TOUCH_STATE_RELEASED, 900, 500)}), "release consumed");
        check(calls.contains("postRotaryEvent 1") && !calls.contains("postRotaryEvent -1"), "slide right = rotary +1: " + calls);

        calls.clear();
        TouchHooks.touches(c, new TouchEvent[] {pad(TouchEvent.TOUCH_STATE_PRESSED, 500, 100)});
        for (int y = 140; y <= 900; y += 40) {
            Thread.sleep(5);
            TouchHooks.touches(c, new TouchEvent[] {pad(TouchEvent.TOUCH_STATE_MOVED, 500, y)});
        }
        TouchHooks.touches(c, new TouchEvent[0]);
        check(calls.contains("postButtonEvent 8 0") && calls.contains("postButtonEvent 8 1"), "slide down = JS_SOUTH: " + calls);

        /* Keys without a cursor session stay stock. */
        check(!TouchHooks.key(c, Key.DDS_SELECT, KeyState.PRESSED), "knob press stays stock");
        check(!TouchHooks.key(c, Key.BACK, KeyState.PRESSED), "BACK stays stock");
        TouchHooks.rotary(c, 1);

        /* Session end clears the D-pad sink. */
        TouchHooks.stop(c);
        check(!TouchHooks.sessionActive(), "session cleared");
        calls.clear();
        TouchHooks.touches(c, new TouchEvent[] {pad(TouchEvent.TOUCH_STATE_PRESSED, 100, 500)});
        for (int x = 140; x <= 900; x += 40) TouchHooks.touches(c, new TouchEvent[] {pad(TouchEvent.TOUCH_STATE_MOVED, x, 500)});
        check(calls.isEmpty(), "no DSI after stop: " + calls);

        new File(dir, TouchSettings.DPAD).delete();
        new File(dir, TouchSettings.SPEED).delete();
        dir.delete();
        System.out.println(failures == 0 ? "TouchHooksTest PASS" : "TouchHooksTest FAILED " + failures);
        System.exit(failures == 0 ? 0 : 1); // the bus threads would keep the JVM up
    }
}
