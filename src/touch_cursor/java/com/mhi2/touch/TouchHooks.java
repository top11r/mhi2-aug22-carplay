// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

import de.audi.app.terminalmode.ITerminalModeConfiguration;
import de.audi.app.terminalmode.keyevents.Key;
import de.audi.app.terminalmode.keyevents.KeyState;
import de.audi.app.terminalmode.keyevents.TouchEvent;
import de.audi.atip.base.IFrameworkAccess;
import org.dsi.ifc.carplay.DSICarplay;

/* Entry points the build patches into the stock CarPlay DSI controller (tools/HookPatch.java,
 * design D1). Each takes the stock CarplayDSILifecycleController as `controller`; its private
 * fw, configuration and dsiCarplay are read by reflection. The routing inside follows
 * luka-dev's patched CarplayDSILifecycleController (mib2q-carplay-rgi, MHI2Q-2026-12-06).
 * Nothing here may throw into the stock code: every entry catches and falls back to stock. */
public final class TouchHooks {
    /* CarPlay's high-fidelity touchscreen bit in ServiceConfiguration.inputFeatures. */
    static final int HIGH_FIDELITY_TOUCH = 4;
    static final String DISPLAY_MANAGER = "de.audi.tghu.fwhmi.DisplayManagerMIB2High";
    static final String CURSOR_LAYER_FIELD = "DISPLAYABLE_CARPLAY_CURSOR";
    static final int CURSOR_LAYER = 99;

    private static volatile Object session;

    private TouchHooks() {
    }

    static boolean sessionActive() {
        return session != null;
    }

    /* startService: the value about to be stored in ServiceConfiguration.inputFeatures. */
    public static int inputFeatures(Object controller, int features) {
        try {
            session = controller;
            CarplayBus.CURSOR.start();
            CarplayBus.PINCH.start();
            TouchSettings.invalidate();
            installDpad(controller);
            IFrameworkAccess fw = (IFrameworkAccess) field(controller, "fw");
            ConsoleKeys.install(fw, controller);
            ITerminalModeConfiguration cfg = (ITerminalModeConfiguration) field(controller, "configuration");
            DSICarplay dsi = (DSICarplay) field(controller, "dsiCarplay");
            if (fw != null && cfg != null && dsi != null && CursorPad.start(fw, cfg, controller, dsi)) {
                Log.i("TouchHooks", "cursor session started, inputFeatures " + features + " -> "
                    + (features | HIGH_FIDELITY_TOUCH));
                return features | HIGH_FIDELITY_TOUCH;
            }
            Log.i("TouchHooks", "touchpad as D-pad, inputFeatures " + features);
        } catch (Throwable t) {
            Log.w("TouchHooks", "start: " + t);
        }
        return features;
    }

    /* stopService and removeDSIService. */
    public static void stop(Object controller) {
        try {
            CursorPad.ending(controller);
            if (session == controller) {
                session = null;
                ConsoleKeys.uninstall();
                TouchpadController.getInstance().setTouchSink(null);
            }
        } catch (Throwable t) {
            Log.w("TouchHooks", "stop: " + t);
        }
    }

    /* updateKey: true = consumed (a knob press or release clicking under the ring). */
    public static boolean key(Object controller, Key key, KeyState state) {
        try {
            if (Key.DDS_SELECT.is(key)) {
                boolean pressed = state.is(KeyState.PRESSED);
                boolean released = state.is(KeyState.RELEASED);
                return (pressed || released) && CursorPad.knobKey(controller, pressed);
            }
            CursorPad.stockInput(controller);
        } catch (Throwable t) {
            Log.w("TouchHooks", "key: " + t);
        }
        return false;
    }

    /* updateRotary: a knob turn hides the ring; the turn itself stays stock. */
    public static void rotary(Object controller, int steps) {
        try {
            if (steps != 0) CursorPad.stockInput(controller);
        } catch (Throwable t) {
            Log.w("TouchHooks", "rotary: " + t);
        }
    }

    /* updateTouchEvents: a touchpad-only batch becomes D-pad ticks (or nothing while the cursor
     * owns the pad) and is consumed; stock would send it to the phone as native trackpad input.
     * Any batch with a touchscreen contact stays stock. */
    public static boolean touches(Object controller, TouchEvent[] events) {
        try {
            TouchpadController c = TouchpadController.getInstance();
            if (events == null || events.length == 0) {
                c.onTouchEnd();
                return true;
            }
            int active = 0, first = -1;
            for (int i = 0; i < events.length; i++) {
                if (events[i].isTouchScreen()) return false;
                if (events[i].getTouchState() != TouchEvent.TOUCH_STATE_RELEASED) {
                    if (active == 0) first = i;
                    active++;
                }
            }
            if (active == 1 && !(TouchSettings.cursorMode() && CursorPad.isActive())) {
                if (events[first].getTouchState() == TouchEvent.TOUCH_STATE_PRESSED) c.onTouchEnd();
                c.onOneFinger(events[first].getCurrentX(), events[first].getCurrentY());
            } else {
                c.onTouchEnd();
            }
            return true;
        } catch (Throwable t) {
            Log.w("TouchHooks", "touches: " + t);
            return false;
        }
    }

    /* rgd_hook.jar's DisplayManagerMIB2High declares the ring's layer in CarPlay context 78. */
    static boolean cursorLayerInstalled() {
        try {
            return Class.forName(DISPLAY_MANAGER).getField(CURSOR_LAYER_FIELD).getInt(null) == CURSOR_LAYER;
        } catch (Throwable t) {
            return false;
        }
    }

    /* D-pad as luka-dev wires it: left/right as knob steps (1-D focus, so lists and Now Playing
     * behave), up/down as joystick north/south press and release. */
    private static void installDpad(final Object controller) {
        TouchpadController.getInstance().setTouchSink(new TouchpadController.TouchSink() {
            public void postDpad(int keyCode) {
                try {
                    DSICarplay dsi = (DSICarplay) field(controller, "dsiCarplay");
                    if (dsi == null) return;
                    switch (keyCode) {
                        case TouchpadController.KEY_DPAD_LEFT:
                            dsi.postRotaryEvent(-1);
                            break;
                        case TouchpadController.KEY_DPAD_RIGHT:
                            dsi.postRotaryEvent(1);
                            break;
                        case TouchpadController.KEY_DPAD_UP:
                            dsi.postButtonEvent(7, 0);
                            dsi.postButtonEvent(7, 1);
                            break;
                        case TouchpadController.KEY_DPAD_DOWN:
                            dsi.postButtonEvent(8, 0);
                            dsi.postButtonEvent(8, 1);
                            break;
                        default:
                            break;
                    }
                } catch (Throwable t) {
                    /* never break the DSI flow */
                }
            }
        });
    }

    private static final java.util.Hashtable FIELDS = new java.util.Hashtable();

    /* A private field of the stock controller (or of a superclass), cached per class and name. */
    static Object field(Object owner, String name) throws Exception {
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
}
