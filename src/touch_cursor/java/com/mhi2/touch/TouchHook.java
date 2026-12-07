// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

import com.mhi2.hooks.CarplayHook;
import de.audi.app.terminalmode.keyevents.Key;
import de.audi.app.terminalmode.keyevents.KeyState;
import de.audi.app.terminalmode.keyevents.TouchEvent;

/* touch_cursor.jar's feature in carplay_hooks.jar (CarplayHooks loads it by name). */
public final class TouchHook implements CarplayHook {
    public int inputFeatures(Object controller, int features) {
        return TouchHooks.inputFeatures(controller, features);
    }

    public int requestUI(Object controller, int ui) {
        return ui;
    }

    public void stop(Object controller) {
        TouchHooks.stop(controller);
    }

    public boolean key(Object controller, Key key, KeyState state) {
        return TouchHooks.key(controller, key, state);
    }

    public void rotary(Object controller, int steps) {
        TouchHooks.rotary(controller, steps);
    }

    public boolean touches(Object controller, TouchEvent[] events) {
        return TouchHooks.touches(controller, events);
    }
}
