// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.keys;

import com.mhi2.hooks.CarplayHook;
import com.mhi2.hooks.CarplayHooks;
import de.audi.app.terminalmode.keyevents.Key;
import de.audi.app.terminalmode.keyevents.KeyState;
import de.audi.app.terminalmode.keyevents.TouchEvent;
import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.model.ButtonListener;
import de.audi.atip.hmi.model.ButtonModel;
import de.audi.atip.hmi.modelaccess.ChoiceModelApp;
import org.dsi.ifc.carplay.DSICarplay;

/* A tap on a console key opens CarPlay while it is connected, after luka-dev's ConsoleKeyCarPlay
 * (mib2q-carplay-rgi, by hxsseeb, #109), with a setting per key (MARKER). console_keys.jar's
 * feature in carplay_hooks.jar, which calls it at the CarPlay session start and end. The stock
 * AbstractAppManagerCore listens on button models 116 NAV/MAP, 114 MEDIA, 118 TEL and 119 RADIO;
 * their listeners are wrapped at the session start and restored at its end. The HMI fires keyTyped
 * on a tap, so the tap is diverted there; keyPressed, keyReleased and keyLongTyped stay stock.
 * K3346's DSICarplay has requestUI(int) only (no requestUI2 URLs), so MEDIA opens Now Playing.
 * RADIO opens Now Playing as in luka-dev's default; install.sh writes its marker on the first
 * install, so it stays the Audi radio until ticked. The screen comes up with the stock
 * "switch to Apple CarPlay" choice that rgd_hook's CarPlayDisclaimerSkip also flips. */
public final class ConsoleKeys implements CarplayHook {
    static final int NAV = 116, MEDIA = 114, TEL = 118, RADIO = 119;
    /* DSICarplay UI ids: PHONE 2, NAVIGATION 3, MEDIA_NOWPLAYING 5 (4 is music:, Apple Music only). */
    static final int[] MODEL = {NAV, MEDIA, TEL, RADIO};
    static final int[] SCREEN = {3, 5, 2, 5};
    /* With libmedia_nav.so in dio_manager, MEDIA asks for 4: dio_manager sends music:, which
     * the library turns into the playing app's own link (nowplaying: when unknown). Without
     * it music: would open Apple Music whatever plays, so MEDIA keeps Now Playing. */
    static final int MEDIA_APP = 4;
    static String mediaNav = "/mnt/app/eso/hmi/lib/libmedia_nav.so"; // host tests point this elsewhere
    static final int SWITCH_TO_TERMINAL_MODE_CHOICE = 4095;
    private static final long REPRESS_GUARD_MS = 1000L;
    /* In MODEL order: the key opens CarPlay unless its marker exists (mmi_settings' Console keys). */
    static final String[] MARKER = {"console_key_nav_off", "console_key_media_off", "console_key_tel_off",
        "console_key_radio_off"};
    static String dir = "/mnt/app/"; // host tests point this elsewhere

    private static volatile Object session;
    /* The screen a key asked for. Switching to CarPlay makes the stock code send requestUI(0)
     * (after requestModeChange, and when the screen passes to the phone), which would put the
     * phone back on its last screen; for PARK_MS that 0 becomes this screen (luka-dev 70344c6). */
    static final long PARK_MS = 5000L;
    static volatile int parked; // package-private for the host test
    static volatile long parkedAt;

    private static final Wrapper[] wrapped = new Wrapper[MODEL.length];
    private static long lastSwitch;

    /* CarplayHooks: the session starts (startService) and ends (stopService, removeDSIService). */
    public int inputFeatures(Object controller, int features) {
        session = controller;
        try {
            install((IFrameworkAccess) CarplayHooks.field(controller, "fw"), controller);
        } catch (Throwable t) {
            log("WARN install: " + t);
        }
        return features;
    }

    public int requestUI(Object controller, int ui) {
        int p = parked;
        if (ui != 0 || p == 0 || session != controller) return ui;
        if (System.currentTimeMillis() - parkedAt >= PARK_MS) {
            parked = 0;
            return ui;
        }
        log("requestUI 0 -> " + p);
        return p;
    }

    public void stop(Object controller) {
        if (session != controller) return;
        session = null;
        parked = 0;
        uninstall();
    }

    public boolean key(Object controller, Key key, KeyState state) {
        return false;
    }

    public void rotary(Object controller, int steps) {
    }

    public boolean touches(Object controller, TouchEvent[] events) {
        return false;
    }

    static boolean enabled(int index) {
        try {
            return !new java.io.File(dir + MARKER[index]).exists();
        } catch (Throwable t) {
            return true;
        }
    }

    static int screen(int model) {
        if (model == MEDIA && new java.io.File(mediaNav).exists()) return MEDIA_APP;
        for (int i = 0; i < MODEL.length; i++) if (MODEL[i] == model) return SCREEN[i];
        return 0;
    }

    static synchronized void install(IFrameworkAccess fw, Object controller) {
        int n = 0;
        for (int i = 0; i < MODEL.length; i++) {
            try {
                Object m = fw.getHMIService().getModel(MODEL[i]);
                if (m instanceof ButtonModel) {
                    wrap((ButtonModel) m, i, fw, controller);
                    n++;
                }
            } catch (Throwable t) {
                log("WARN wrap " + MODEL[i] + ": " + t);
            }
        }
        log("wrapped " + n + "/" + MODEL.length + " console keys");
    }

    static synchronized void wrap(ButtonModel model, int i, IFrameworkAccess fw, Object controller) throws Exception {
        ButtonListener stock = (ButtonListener) CarplayHooks.field(model, "buttonListener");
        if (stock instanceof Wrapper) stock = ((Wrapper) stock).stock; // a session that never ended
        Wrapper w = new Wrapper(model, stock, i, fw, controller);
        model.setButtonListener(w);
        wrapped[i] = w;
    }

    /* Puts the stock listener back, unless something else replaced ours meanwhile. */
    static synchronized void uninstall() {
        for (int i = 0; i < wrapped.length; i++) {
            Wrapper w = wrapped[i];
            wrapped[i] = null;
            if (w == null) continue;
            try {
                if (CarplayHooks.field(w.model, "buttonListener") == w) w.model.setButtonListener(w.stock);
            } catch (Throwable t) {
                log("WARN unwrap " + MODEL[i] + ": " + t);
            }
        }
    }

    static final class Wrapper implements ButtonListener {
        final ButtonModel model;
        final ButtonListener stock;
        final int key, index;
        final IFrameworkAccess fw;
        final Object controller;

        Wrapper(ButtonModel model, ButtonListener stock, int index, IFrameworkAccess fw, Object controller) {
            this.model = model;
            this.stock = stock;
            this.key = MODEL[index];
            this.index = index;
            this.fw = fw;
            this.controller = controller;
        }

        public void keyPressed(int id, int k, int terminal) {
            if (stock != null) stock.keyPressed(id, k, terminal);
        }

        public void keyReleased(int id, int k, int terminal) {
            if (stock != null) stock.keyReleased(id, k, terminal);
        }

        public void keyLongTyped(int id, int k, int terminal) {
            if (stock != null) stock.keyLongTyped(id, k, terminal);
        }

        public void keyTyped(int id, int k, int terminal) {
            try {
                if (terminal == 0 && session != null && enabled(index)) {
                    DSICarplay dsi = (DSICarplay) CarplayHooks.field(controller, "dsiCarplay");
                    int ui = screen(key);
                    parkedAt = System.currentTimeMillis();
                    parked = ui;
                    if (dsi != null) dsi.requestUI(ui);
                    switchToCarPlay(fw);
                    log("key " + key + " -> CarPlay screen " + ui);
                    return;
                }
            } catch (Throwable t) {
                log("WARN key " + key + ": " + t);
            }
            if (stock != null) stock.keyTyped(id, k, terminal);
        }
    }

    /* Flips the stock SWITCH_TO_TERMINAL_MODE choice: the system state machine then shows CarPlay.
     * A second flip within a second would switch back, so it is dropped. */
    static void switchToCarPlay(IFrameworkAccess fw) {
        long now = System.currentTimeMillis();
        synchronized (ConsoleKeys.class) {
            if (now >= lastSwitch && now - lastSwitch < REPRESS_GUARD_MS) return;
            lastSwitch = now;
        }
        try {
            ChoiceModelApp m = fw.getHmiServiceApp().getChoiceModel(SWITCH_TO_TERMINAL_MODE_CHOICE);
            m.setValue(m.getValue() == 0 ? 1 : 0);
        } catch (Throwable t) {
            log("WARN switch to CarPlay: " + t);
        }
    }

    private static void log(String line) {
        CarplayHooks.log("ConsoleKeys " + line);
    }
}
