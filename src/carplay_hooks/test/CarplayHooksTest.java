// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.hooks;

import de.audi.app.terminalmode.keyevents.Key;
import de.audi.app.terminalmode.keyevents.KeyState;
import de.audi.app.terminalmode.keyevents.TouchEvent;

/* Host test of the dispatch: a missing feature jar, a feature that throws, one that consumes. */
public final class CarplayHooksTest {
    static int failures;
    static int stops;

    static void check(boolean ok, String what) {
        if (!ok) {
            failures++;
            System.out.println("FAIL " + what);
        }
    }

    static class Feature implements CarplayHook {
        final int bit;
        final boolean consume, fail;
        int keys, touches, rotaries;

        Feature(int bit, boolean consume, boolean fail) {
            this.bit = bit;
            this.consume = consume;
            this.fail = fail;
        }

        public int inputFeatures(Object c, int f) {
            if (fail) throw new IllegalStateException("broken");
            return f | bit;
        }

        public int requestUI(Object c, int ui) {
            if (fail) throw new IllegalStateException("broken");
            return ui == 0 && bit == 16 ? 3 : ui;
        }

        public void stop(Object c) {
            stops++;
            if (fail) throw new IllegalStateException("broken");
        }

        public boolean key(Object c, Key k, KeyState s) {
            keys++;
            if (fail) throw new IllegalStateException("broken");
            return consume;
        }

        public void rotary(Object c, int steps) {
            rotaries++;
        }

        public boolean touches(Object c, TouchEvent[] e) {
            touches++;
            if (fail) throw new IllegalStateException("broken");
            return consume;
        }
    }

    public static void main(String[] args) {
        check(CarplayHooks.load(new String[] {"com.mhi2.no.SuchFeature"}).length == 0, "a missing feature jar is skipped");
        CarplayHooks.set(new CarplayHook[0]);
        check(CarplayHooks.inputFeatures(null, 9) == 9 && !CarplayHooks.key(null, null, null)
            && !CarplayHooks.touches(null, null), "no feature: stock");

        Feature broken = new Feature(2, true, true), touch = new Feature(4, false, false), keys = new Feature(16, true, false);
        CarplayHooks.set(new CarplayHook[] {broken, touch, keys});
        check(CarplayHooks.inputFeatures(null, 9) == (9 | 4 | 16), "inputFeatures chains through the features, a throwing one keeps the value");
        check(CarplayHooks.key(null, null, null) && broken.keys == 1 && touch.keys == 1 && keys.keys == 1,
            "key: a throwing feature is skipped, the first consuming one wins");
        check(CarplayHooks.requestUI(null, 0) == 3 && CarplayHooks.requestUI(null, 5) == 5,
            "requestUI chains through the features, a throwing one keeps the id");
        CarplayHooks.stop(null);
        check(stops == 3, "stop reaches every feature, also after one throws");
        check(CarplayHooks.touches(null, null) && touch.touches == 1 && keys.touches == 1, "touches: stops at the consumer");
        CarplayHooks.rotary(null, 1);
        check(touch.rotaries == 1 && keys.rotaries == 1, "rotary reaches every feature");

        if (failures > 0) System.exit(1);
        System.out.println("CarplayHooksTest PASS (missing, throwing and consuming features)");
    }
}
