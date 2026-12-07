// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

import de.audi.atip.hmi.model.ButtonListener;
import de.audi.atip.hmi.model.ButtonModel;
import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.dsi.ifc.carplay.DSICarplay;

/* Host test of the console keys against the stock K3346 ButtonModel: what a tap opens, what stays
 * stock (no session, not the centre console, the settings), and that the stock listener comes back. */
public final class ConsoleKeysTest {
    static final class Controller {
        Object dsiCarplay;
    }

    static final class Stock implements ButtonListener {
        int typed, pressed;
        public void keyPressed(int id, int k, int t) { pressed++; }
        public void keyReleased(int id, int k, int t) {}
        public void keyTyped(int id, int k, int t) { typed++; }
        public void keyLongTyped(int id, int k, int t) {}
    }

    static int failures;
    static final List screens = new ArrayList();

    static void check(boolean ok, String what) {
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    static void session(Object controller) throws Exception {
        java.lang.reflect.Field f = TouchHooks.class.getDeclaredField("session");
        f.setAccessible(true);
        f.set(null, controller);
    }

    static void marker(File dir, String name, boolean on) throws Exception {
        File f = new File(dir, name);
        if (on) f.createNewFile(); else f.delete();
        TouchSettings.invalidate();
    }

    public static void main(String[] args) throws Exception {
        File dir = File.createTempFile("consolekeys", "");
        dir.delete();
        dir.mkdir();
        TouchSettings.dir = dir.getPath() + "/";
        TouchSettings.invalidate();
        Controller c = new Controller();
        c.dsiCarplay = Proxy.newProxyInstance(DSICarplay.class.getClassLoader(), new Class[] {DSICarplay.class},
            new InvocationHandler() {
                public Object invoke(Object p, Method m, Object[] a) {
                    if (m.getName().equals("requestUI")) screens.add(a[0]);
                    return null;
                }
            });

        /* The stock models log through the model bank's factory, which the HMI sets at start. */
        java.lang.reflect.Field lf = de.audi.atip.hmi.model.AbstractModelBank.class.getDeclaredField("logChannelFactory");
        lf.setAccessible(true);
        lf.set(null, Proxy.newProxyInstance(lf.getType().getClassLoader(), new Class[] {lf.getType()},
            new InvocationHandler() {
                public Object invoke(Object p, Method m, Object[] a) {
                    return null;
                }
            }));
        ButtonModel[] models = new ButtonModel[4];
        Stock[] stock = new Stock[4];
        for (int i = 0; i < 4; i++) {
            models[i] = new ButtonModel(ConsoleKeys.MODEL[i]);
            stock[i] = new Stock();
            models[i].setButtonListener(stock[i]);
            ConsoleKeys.wrap(models[i], i, null, c);
        }
        ButtonListener nav = (ButtonListener) TouchHooks.field(models[0], "buttonListener");
        check(nav instanceof ConsoleKeys.Wrapper, "NAV wrapped");

        nav.keyTyped(0, 0, 0);
        check(stock[0].typed == 1 && screens.isEmpty(), "no CarPlay session: stock");

        session(c);
        check(TouchSettings.consoleKey(0) && TouchSettings.consoleKey(1) && TouchSettings.consoleKey(2)
            && !TouchSettings.consoleKey(3), "defaults: NAV, MEDIA, TEL on, RADIO off");
        marker(dir, TouchSettings.CONSOLE_KEY[3], true);
        int[] want = {3, 5, 2, 5};
        for (int i = 0; i < 4; i++) {
            ButtonListener w = (ButtonListener) TouchHooks.field(models[i], "buttonListener");
            screens.clear();
            w.keyTyped(0, 0, 0);
            check(screens.size() == 1 && ((Integer) screens.get(0)).intValue() == want[i] && stock[i].typed == (i == 0 ? 1 : 0),
                "key " + ConsoleKeys.MODEL[i] + " opens CarPlay screen " + want[i] + ", got " + screens);
            w.keyPressed(0, 0, 0);
            check(stock[i].pressed == 1, "key " + ConsoleKeys.MODEL[i] + ": press stays stock");
        }
        screens.clear();
        nav.keyTyped(0, 0, 1);
        check(stock[0].typed == 2 && screens.isEmpty(), "another terminal: stock");

        ButtonListener radio = (ButtonListener) TouchHooks.field(models[3], "buttonListener");
        ButtonListener media = (ButtonListener) TouchHooks.field(models[1], "buttonListener");
        marker(dir, TouchSettings.CONSOLE_KEY[3], false);
        marker(dir, TouchSettings.CONSOLE_KEY[1], true);
        radio.keyTyped(0, 0, 0);
        media.keyTyped(0, 0, 0);
        check(stock[3].typed == 1 && stock[1].typed == 1 && screens.isEmpty(), "RADIO and MEDIA unticked: stock (SD card, radio)");
        nav.keyTyped(0, 0, 0);
        check(screens.size() == 1, "NAV still opens CarPlay");
        marker(dir, TouchSettings.CONSOLE_KEY[0], true);
        screens.clear();
        nav.keyTyped(0, 0, 0);
        check(stock[0].typed == 3 && screens.isEmpty(), "NAV unticked: stock");
        marker(dir, TouchSettings.CONSOLE_KEY[0], false);

        ConsoleKeys.wrap(models[0], 0, null, c);
        ButtonListener again = (ButtonListener) TouchHooks.field(models[0], "buttonListener");
        check(again != nav && ((ConsoleKeys.Wrapper) again).stock == stock[0], "a second wrap keeps the stock listener");

        ConsoleKeys.uninstall();
        for (int i = 0; i < 4; i++) {
            check(TouchHooks.field(models[i], "buttonListener") == stock[i], "key " + ConsoleKeys.MODEL[i] + " restored");
        }
        session(null);
        dir.delete();
        if (failures > 0) System.exit(1);
        System.out.println("ConsoleKeys: screens, stock fallbacks, settings and restore PASS");
    }
}
