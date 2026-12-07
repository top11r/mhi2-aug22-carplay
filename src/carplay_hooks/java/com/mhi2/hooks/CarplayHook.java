// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.hooks;

import de.audi.app.terminalmode.keyevents.Key;
import de.audi.app.terminalmode.keyevents.KeyState;
import de.audi.app.terminalmode.keyevents.TouchEvent;

/* A feature jar's part of the CarPlay DSI controller hooks (CarplayHooks). `controller` is the stock
 * CarplayDSILifecycleController. A boolean entry returns true when it consumed the event. */
public interface CarplayHook {
    /* startService: the value about to be stored in ServiceConfiguration.inputFeatures. */
    int inputFeatures(Object controller, int features);

    /* CarplayDSIController.requestUI: the DSI screen id about to go to the phone (0: none in
     * particular, which the stock mode switch sends); a feature may return another one. */
    int requestUI(Object controller, int ui);

    /* stopService and removeDSIService. */
    void stop(Object controller);

    boolean key(Object controller, Key key, KeyState state);

    void rotary(Object controller, int steps);

    boolean touches(Object controller, TouchEvent[] events);
}
