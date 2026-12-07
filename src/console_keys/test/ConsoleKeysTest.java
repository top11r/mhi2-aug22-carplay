// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.keys;

import com.mhi2.hooks.CarplayHooks;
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

    static void marker(File dir, String name, boolean on) throws Exception {
        File f = new File(dir, name);
        if (on) f.createNewFile(); else f.delete();
    }

    public static void main(String[] args) throws Exception {
        File dir = File.createTempFile("consolekeys", "");
        dir.delete();
        dir.mkdir();
        ConsoleKeys.dir = dir.getPath() + "/";
        ConsoleKeys.mediaNav = dir.getPath() + "/libmedia_nav.so";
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
        int n = ConsoleKeys.MODEL.length;
        check(n == 4 && ConsoleKeys.MODEL[3] == 119, "NAV, MEDIA, TEL and RADIO");
        ButtonModel[] models = new ButtonModel[n];
        Stock[] stock = new Stock[n];
        for (int i = 0; i < n; i++) {
            models[i] = new ButtonModel(ConsoleKeys.MODEL[i]);
            stock[i] = new Stock();
            models[i].setButtonListener(stock[i]);
            ConsoleKeys.wrap(models[i], i, null, c);
        }
        ButtonListener nav = (ButtonListener) CarplayHooks.field(models[0], "buttonListener");
        check(nav instanceof ConsoleKeys.Wrapper, "NAV wrapped");

        nav.keyTyped(0, 0, 0);
        check(stock[0].typed == 1 && screens.isEmpty(), "no CarPlay session: stock");

        ConsoleKeys hook = new ConsoleKeys();
        check(hook.inputFeatures(c, 9) == 9, "session start: inputFeatures unchanged");
        check(ConsoleKeys.enabled(0) && ConsoleKeys.enabled(1) && ConsoleKeys.enabled(2) && ConsoleKeys.enabled(3),
            "no markers: every key on");
        ButtonListener radio = (ButtonListener) CarplayHooks.field(models[3], "buttonListener");
        marker(dir, ConsoleKeys.MARKER[3], true); // as install.sh writes it on the first install
        radio.keyTyped(0, 0, 0);
        check(stock[3].typed == 1 && screens.isEmpty(), "RADIO unticked (install default): the Audi radio");
        marker(dir, ConsoleKeys.MARKER[3], false);
        radio.keyTyped(0, 0, 0);
        check(stock[3].typed == 1 && screens.size() == 1 && ((Integer) screens.get(0)).intValue() == 5,
            "RADIO ticked: Now Playing, " + screens);
        int[] want = {3, 5, 2};
        for (int i = 0; i < want.length; i++) {
            ButtonListener w = (ButtonListener) CarplayHooks.field(models[i], "buttonListener");
            screens.clear();
            w.keyTyped(0, 0, 0);
            check(screens.size() == 1 && ((Integer) screens.get(0)).intValue() == want[i] && stock[i].typed == (i == 0 ? 1 : 0),
                "key " + ConsoleKeys.MODEL[i] + " opens CarPlay screen " + want[i] + ", got " + screens);
            w.keyPressed(0, 0, 0);
            check(stock[i].pressed == 1, "key " + ConsoleKeys.MODEL[i] + ": press stays stock");
        }
        java.io.File lib = new java.io.File(ConsoleKeys.mediaNav);
        lib.createNewFile();
        screens.clear();
        ((ButtonListener) CarplayHooks.field(models[1], "buttonListener")).keyTyped(0, 0, 0);
        check(screens.size() == 1 && ((Integer) screens.get(0)).intValue() == 4 && hook.requestUI(c, 0) == 4,
            "with libmedia_nav.so MEDIA asks for 4 (music:, rewritten to the playing app), also after the switch");
        lib.delete();
        screens.clear();
        nav.keyTyped(0, 0, 1);
        check(stock[0].typed == 2 && screens.isEmpty(), "another terminal: stock");

        ButtonListener media = (ButtonListener) CarplayHooks.field(models[1], "buttonListener");
        marker(dir, ConsoleKeys.MARKER[1], true);
        media.keyTyped(0, 0, 0);
        check(stock[1].typed == 1 && screens.isEmpty(), "MEDIA unticked: stock (SD card)");
        marker(dir, ConsoleKeys.MARKER[1], false);
        nav.keyTyped(0, 0, 0);
        check(screens.size() == 1, "NAV still opens CarPlay");
        marker(dir, ConsoleKeys.MARKER[0], true);
        screens.clear();
        nav.keyTyped(0, 0, 0);
        check(stock[0].typed == 3 && screens.isEmpty(), "NAV unticked: stock");
        marker(dir, ConsoleKeys.MARKER[0], false);

        ButtonListener tel = (ButtonListener) CarplayHooks.field(models[2], "buttonListener");
        tel.keyTyped(0, 0, 0);
        check(hook.requestUI(c, 0) == 2 && hook.requestUI(c, 0) == 2,
            "the stock requestUI(0) of the switch to CarPlay becomes the key's screen");
        check(hook.requestUI(c, 5) == 5, "another screen the HMI asks for goes through");
        check(hook.requestUI(new Object(), 0) == 0, "another controller's requestUI(0) is left alone");
        ConsoleKeys.parkedAt -= ConsoleKeys.PARK_MS;
        check(hook.requestUI(c, 0) == 0 && ConsoleKeys.parked == 0, "after PARK_MS a requestUI(0) is left alone");
        tel.keyTyped(0, 0, 0);

        ConsoleKeys.wrap(models[0], 0, null, c);
        ButtonListener again = (ButtonListener) CarplayHooks.field(models[0], "buttonListener");
        check(again != nav && ((ConsoleKeys.Wrapper) again).stock == stock[0], "a second wrap keeps the stock listener");

        hook.stop(new Object());
        check(CarplayHooks.field(models[0], "buttonListener") != stock[0], "another controller's stop leaves the keys wrapped");
        hook.stop(c);
        check(hook.requestUI(c, 0) == 0, "the session end drops the parked screen");
        for (int i = 0; i < n; i++) {
            check(CarplayHooks.field(models[i], "buttonListener") == stock[i], "key " + ConsoleKeys.MODEL[i] + " restored");
        }
        nav.keyTyped(0, 0, 0);
        check(stock[0].typed == 4, "after the session: stock");
        dir.delete();
        if (failures > 0) System.exit(1);
        System.out.println("ConsoleKeys: screens, stock fallbacks, settings and restore PASS");
    }
}
