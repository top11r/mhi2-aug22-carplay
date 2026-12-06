// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

import de.audi.app.terminalmode.ITerminalModeConfiguration;
import de.audi.atip.base.IFrameworkAccess;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import org.dsi.ifc.carplay.DSICarplay;

/* CursorPad.start's gates (spec "Supported cars"). Run once on the stock classes (no cursor
 * layer: every car stays stock) and once with test-stub first (--layer: the B9 touchpad car
 * starts the cursor, each other car does not). */
public final class StartGateTest {
    static Object proxy(Class type, InvocationHandler h) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class[] {type}, h);
    }

    static boolean start(final int kombi, final boolean touchpad, final boolean touchscreen,
            final int padX, final int padY, final int winX, final int winY) {
        IFrameworkAccess fw = (IFrameworkAccess) proxy(IFrameworkAccess.class, new InvocationHandler() {
            public Object invoke(Object p, Method m, Object[] a) {
                if (m.getName().equals("getKombiType")) return Integer.valueOf(kombi);
                if (m.getReturnType() == long.class) return Long.valueOf(0L);
                return null;
            }
        });
        ITerminalModeConfiguration c = (ITerminalModeConfiguration) proxy(ITerminalModeConfiguration.class,
            new InvocationHandler() {
                public Object invoke(Object p, Method m, Object[] a) {
                    String n = m.getName();
                    if (n.equals("hasTouchpad")) return Boolean.valueOf(touchpad);
                    if (n.equals("hasTouchscreen")) return Boolean.valueOf(touchscreen);
                    if (n.equals("getTouchPadResolutionX")) return Integer.valueOf(padX);
                    if (n.equals("getTouchPadResolutionY")) return Integer.valueOf(padY);
                    if (n.equals("getWindowResolutionX")) return Integer.valueOf(winX);
                    if (n.equals("getWindowResolutionY")) return Integer.valueOf(winY);
                    if (m.getReturnType() == boolean.class) return Boolean.FALSE;
                    if (m.getReturnType() == int.class) return Integer.valueOf(0);
                    return null;
                }
            });
        DSICarplay dsi = (DSICarplay) proxy(DSICarplay.class, new InvocationHandler() {
            public Object invoke(Object p, Method m, Object[] a) {
                return null;
            }
        });
        Object owner = new Object();
        boolean ok = CursorPad.start(fw, c, owner, dsi);
        CursorPad.stop(owner);
        return ok;
    }

    public static void main(String[] args) {
        boolean layer = args.length > 0 && args[0].equals("--layer");
        int failures = 0;
        boolean[] want = {layer, false, false, false, false, false, false};
        boolean[] got = {
            start(0, true, false, 1024, 1024, 1024, 480),  // B9 touchpad car
            start(4, true, false, 1024, 1024, 1024, 480),  // G24 cluster
            start(0, false, false, 1024, 1024, 1024, 480), // no touchpad
            start(0, true, true, 1024, 1024, 1024, 480),   // touchscreen
            start(0, true, false, 1024, 768, 1024, 480),   // other pad
            start(0, true, false, 1024, 1024, 800, 480),   // other window
            start(0, true, false, 1024, 1024, 1024, 600),
        };
        for (int i = 0; i < want.length; i++) {
            if (want[i] != got[i]) {
                failures++;
                System.out.println("FAIL gate " + i + ": want " + want[i]);
            }
        }
        System.out.println(failures == 0 ? "StartGateTest" + (layer ? " --layer" : "") + " PASS" : "StartGateTest FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
