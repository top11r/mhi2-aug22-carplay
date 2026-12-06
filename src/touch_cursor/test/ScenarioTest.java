// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

import de.audi.app.terminalmode.ITerminalModeConfiguration;
import de.audi.atip.base.IFrameworkAccess;
import de.audi.atip.hmi.HMIService;
import de.audi.atip.hmi.HMITerminal;
import de.audi.atip.hmi.IRootWindow;
import de.audi.atip.hmi.event.EventDispatcher;
import de.audi.atip.hmi.event.RunnableEvent;
import de.audi.atip.hmi.event.TouchEvent;
import de.audi.atip.hmi.modelaccess.VirtualButtonModelGUI;
import de.audi.atip.hmi.view.IDisplayManager;
import de.audi.atip.hmi.view.IPartialPopupManager;
import de.audi.atip.hmi.view.IPopupManager;
import de.audi.atip.hmi.view.IScreenManager;
import de.audi.atip.hmi.view.Screen;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import org.dsi.ifc.carplay.DSICarplay;

/* The touch-cursor spec scenarios end to end on the host (add-touch-cursor 4.1, 6.2): pad events
 * through CursorPad's hooked entry points, with live ring and pinch buses whose native ends are
 * fake peers here; checks the CarPlay touches, the ring frames and the pinch frames. */
public final class ScenarioTest {
    static final List<String> dsi = new ArrayList<String>();
    static final List<RunnableEvent> timers = new ArrayList<RunnableEvent>();
    static final long[] clock = {1000L};
    static final Object owner = new Object();
    static VirtualButtonModelGUI model;

    static void check(boolean ok, String what) {
        if (!ok) {
            System.out.println("ScenarioTest FAIL " + what + "\n  dsi=" + dsi);
            System.exit(1);
        }
    }

    static <T> T mock(Class<T> type, InvocationHandler h) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class[] {type}, h));
    }

    /* A fake native end of one bus: sends its READY frame, then collects every frame it gets. */
    static final class Peer extends Thread {
        final List<int[]> frames = new ArrayList<int[]>(); // {type, payload bytes...}
        final DataInputStream in;

        Peer(int port, int readyType, byte[] ready) throws Exception {
            Socket s = null;
            for (int i = 0; i < 100 && s == null; i++) {
                try { s = new Socket("127.0.0.1", port); } catch (java.io.IOException e) { Thread.sleep(20); }
            }
            check(s != null, "connect " + port);
            in = new DataInputStream(s.getInputStream());
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeInt(CarplayBus.MAGIC);
            out.writeInt(1);
            out.writeShort(readyType);
            out.writeByte(CarplayBus.FLAG_BINARY | CarplayBus.FLAG_STICKY);
            out.writeByte(0);
            out.writeInt(ready.length);
            out.write(ready);
            out.flush();
            setDaemon(true);
            start();
        }

        public void run() {
            try {
                while (true) {
                    in.readInt();
                    in.readInt();
                    int type = in.readUnsignedShort();
                    in.readUnsignedByte();
                    in.readUnsignedByte();
                    byte[] p = new byte[in.readInt()];
                    in.readFully(p);
                    int[] f = new int[p.length + 1];
                    f[0] = type;
                    for (int i = 0; i < p.length; i++) f[i + 1] = p[i] & 255;
                    synchronized (frames) { frames.add(f); }
                }
            } catch (Exception end) { }
        }

        /* Waits for a frame of the type, after index from, that ok accepts; returns its index or -1. */
        int await(int type, int from, java.util.function.Predicate<int[]> ok) throws Exception {
            for (int t = 0; t < 100; t++) {
                synchronized (frames) {
                    for (int i = from; i < frames.size(); i++) {
                        if (frames.get(i)[0] == type && ok.test(frames.get(i))) return i;
                    }
                }
                Thread.sleep(10);
            }
            return -1;
        }

        int size() { synchronized (frames) { return frames.size(); } }
        int[] get(int i) { synchronized (frames) { return frames.get(i); } }
    }

    /* Ring state payload: [flags: 1 visible, 2 pressed, 4 moving][x LE][y LE][alpha]... */
    static boolean shown(int[] f) { return (f[1] & 1) != 0; }
    static int ringX(int[] f) { return f[2] | f[3] << 8; }
    static int alpha(int[] f) { return f[6]; }
    /* Pinch input payload: [token BE 4][phase: 1 begin, 2 move, 3 hold, 0 release][x][y][bx][by] LE */
    static int phase(int[] f) { return f[5]; }
    static int span(int[] f) { return Math.abs((f[10] | f[11] << 8) - (f[6] | f[7] << 8)); }

    static TouchEvent ev(int id, int x, int y, int fingers, int distance) {
        return new TouchEvent(null, id, clock[0], 0, x, y, fingers, distance, 0, 0);
    }

    static void down(int x, int y, int fingers, int distance) {
        CursorPad.touchPadPressed(model, x, y, 0, ev(TouchEvent.TOUCH_PAD_PRESSED, x, y, fingers, distance));
    }

    static void move(int x, int y, int fingers, int distance) {
        clock[0] += 20;
        CursorPad.touchPadPositionMoved(model, 0, 0, x, y, 0, ev(TouchEvent.TOUCH_PAD_MOVED_ABS, x, y, fingers, distance));
    }

    static void up(int x, int y) {
        clock[0] += 20;
        CursorPad.touchPadReleased(model, x, y, 0, ev(TouchEvent.TOUCH_PAD_RELEASED, x, y, 0, 0));
    }

    /* Runs the HMI timers that are due by now (the CursorPad tick, the delayed click release). */
    static void tick(long ms) {
        clock[0] += ms;
        List<RunnableEvent> due = new ArrayList<RunnableEvent>(timers);
        timers.clear();
        for (int i = 0; i < due.size(); i++) due.get(i).dispatch();
    }

    static String lastDsi() { return dsi.isEmpty() ? "" : dsi.get(dsi.size() - 1); }

    static int dsiX(String c) { return Integer.parseInt(c.split("/")[1]); }

    static CursorPad newPad(IFrameworkAccess fw, ITerminalModeConfiguration config, DSICarplay d) throws Exception {
        Constructor<CursorPad> ctor = CursorPad.class.getDeclaredConstructor(
            IFrameworkAccess.class, ITerminalModeConfiguration.class, Object.class, DSICarplay.class);
        ctor.setAccessible(true);
        CursorPad pad = ctor.newInstance(fw, config, owner, d);
        Field cur = CursorPad.class.getDeclaredField("current");
        cur.setAccessible(true);
        cur.set(null, pad);
        return pad;
    }

    public static void main(String[] args) throws Exception {
        EventDispatcher dispatcher = mock(EventDispatcher.class, (p, m, a) -> {
            if (m.getName().equals("postEvent")) timers.add((RunnableEvent)a[0]);
            return null;
        });
        Screen carPlay = mock(Screen.class, (p, m, a) -> m.getName().equals("getID") ? Integer.valueOf(3200000)
            : m.getReturnType() == boolean.class ? Boolean.FALSE : m.getReturnType() == int.class ? Integer.valueOf(0) : null);
        IRootWindow root = mock(IRootWindow.class, (p, m, a) -> m.getName().equals("getCurrentScreen") ? carPlay : null);
        IDisplayManager display = mock(IDisplayManager.class, (p, m, a) ->
            m.getName().equals("getCurrentContextID") ? Integer.valueOf(78) : Integer.valueOf(0));
        IScreenManager screens = mock(IScreenManager.class, (p, m, a) ->
            m.getName().equals("getCurrentConnectedScreen") ? carPlay : m.getReturnType() == boolean.class ? Boolean.FALSE : null);
        IPopupManager popups = mock(IPopupManager.class, (p, m, a) -> Boolean.FALSE);
        IPartialPopupManager partials = mock(IPartialPopupManager.class, (p, m, a) ->
            m.getReturnType() == boolean.class ? Boolean.FALSE : null);
        HMITerminal terminal = mock(HMITerminal.class, (p, m, a) -> m.getName().equals("getPartialPopupManager") ? partials : null);
        HMIService hmi = mock(HMIService.class, (p, m, a) -> {
            String n = m.getName();
            return n.equals("getRootWindow") ? root : n.equals("getDisplayManager") ? display
                : n.equals("getScreenManager") ? screens : n.equals("getPopupManager") ? popups
                : n.equals("getHMITerminal") ? terminal : dispatcher;
        });
        IFrameworkAccess fw = mock(IFrameworkAccess.class, (p, m, a) ->
            m.getName().equals("getMonotonicTime") ? Long.valueOf(clock[0]) : hmi);
        ITerminalModeConfiguration config = mock(ITerminalModeConfiguration.class, (p, m, a) ->
            m.getReturnType() == boolean.class ? Boolean.FALSE : m.getName().startsWith("getScreenOffset") ? Integer.valueOf(0)
            : Integer.valueOf(m.getName().equals("getWindowResolutionY") ? 480 : 1024));
        DSICarplay d = mock(DSICarplay.class, (p, m, a) -> {
            check(m.getName().equals("postTouchEvent") && a[0].equals(Integer.valueOf(1)), "only single touches to CarPlay: " + m);
            org.dsi.ifc.carplay.TouchEvent t = ((org.dsi.ifc.carplay.TouchEvent[])a[2])[0];
            dsi.add(a[1] + "/" + t.getX() + "/" + t.getY());
            return null;
        });
        final List<String> stock = new ArrayList<String>();
        model = mock(VirtualButtonModelGUI.class, (p, m, a) -> {
            if (m.getName().equals("getID")) return Integer.valueOf(3200038); // TERMINAL_MODE_VIRTUAL_BUTTON
            stock.add(m.getName());
            return null;
        });
        Field session = TouchHooks.class.getDeclaredField("session");
        session.setAccessible(true);
        session.set(null, owner);
        java.io.File dir = java.io.File.createTempFile("touchpad", "");
        dir.delete();
        dir.mkdirs();
        TouchSettings.dir = dir.getPath() + "/";

        CarplayBus.CURSOR.start();
        CarplayBus.PINCH.start();
        CursorPad pad = newPad(fw, config, d);
        Peer ring = new Peer(CarplayBus.PORT_CURSOR, CarplayBus.EVT_CURSOR_READY, new byte[] {1});
        for (int i = 0; i < 100 && !NativeCursorTransport.get().available(); i++) Thread.sleep(20);
        check(NativeCursorTransport.get().available(), "ring renderer READY");

        /* One finger moves the ring - Slide wakes the ring (42 pad units, about 3 mm), and not before. */
        down(500, 300, 1, 0);
        move(520, 300, 1, 0);
        Thread.sleep(100);
        check(ring.await(CarplayBus.CMD_CURSOR_STATE, 0, f -> shown(f)) < 0, "a 20-unit rest woke the ring");
        move(560, 300, 1, 0);
        move(640, 300, 1, 0);
        int at = ring.await(CarplayBus.CMD_CURSOR_STATE, 0, f -> shown(f));
        check(at >= 0, "a 60-unit slide did not wake the ring");
        check(dsi.isEmpty() && stock.isEmpty(), "pointing posted touches or reached the stock pad");
        /* Edge of the screen: the ring stops at the window's left edge. */
        for (int x = 600; x >= 0; x -= 60) move(x, 300, 1, 0);
        up(0, 300);
        for (int stroke = 0; stroke < 4; stroke++) {
            /* more strokes to the left than the screen is wide */
            down(1000, 300, 1, 0);
            for (int x = 960; x >= 0; x -= 40) move(x, 300, 1, 0);
            if (stroke < 3) up(0, 300);
        }
        int edge = ring.await(CarplayBus.CMD_CURSOR_STATE, at, f -> shown(f) && ringX(f) == 0);
        check(edge >= 0, "ring did not stop at x 0 (last x " + ringX(ring.get(ring.size() - 1)) + ", frames " + ring.size() + ")");
        up(0, 300);
        for (int x = 0; x < 6; x++) { down(100, 300, 1, 0); move(160, 300, 1, 0); move(400, 300, 1, 0); up(400, 300); }

        /* Knob press clicks under the ring (past the 200 ms wake guard): press and release there. */
        tick(300);
        Field fGestures = CursorPad.class.getDeclaredField("gestures");
        fGestures.setAccessible(true);
        PadGestures gestures = (PadGestures)fGestures.get(pad);
        int ringAt = gestures.x();
        check(CursorPad.knobKey(owner, true), "knob press with the ring shown went to stock");
        check(lastDsi().equals("1/" + ringAt + "/" + gestures.y()), "knob press not at the ring: " + lastDsi() + " ring " + ringAt);
        clock[0] += 80;
        check(CursorPad.knobKey(owner, false), "knob release went to stock");
        tick(50);
        check(lastDsi().startsWith("0/"), "knob release did not lift the touch");

        /* Two fingers drag from the ring, without the pinch peer (Pinch not available: the
         * finger spread changes too, and it is still a drag). */
        dsi.clear();
        down(600, 300, 2, 200);
        for (int i = 1; i <= 8; i++) move(600 - 30 * i, 300, 2, 200 + 10 * i);
        check(!dsi.isEmpty() && dsi.get(0).startsWith("1/"), "two-finger slide posted no drag");
        check(dsiX(lastDsi()) < dsiX(dsi.get(0)), "drag to the left moved right: " + dsi);
        up(360, 300);
        check(lastDsi().startsWith("0/"), "drag did not end on lift: " + lastDsi());

        /* Pinch zooms around the ring: with the pinch peer READY (token), spread then pinch. */
        Peer pinch = new Peer(CarplayBus.PORT_PINCH, 0x42, new byte[] {0, 0, 0x12, 0x34});
        Field fPinch = CursorPad.class.getDeclaredField("pinch");
        fPinch.setAccessible(true);
        PinchTransport pt = (PinchTransport)fPinch.get(pad);
        for (int i = 0; i < 100 && !pt.available(); i++) Thread.sleep(20);
        check(pt.available(), "pinch READY token");
        dsi.clear();
        down(400, 300, 2, 110);
        for (int i = 1; i <= 6; i++) move(400 + 10 * i, 300, 2, 110 + 20 * i);
        int begin = pinch.await(0x11C, 0, f -> phase(f) == 1 && f[3] == 0x12 && f[4] == 0x34);
        check(begin >= 0, "spread sent no pinch begin with the session token");
        int wide = pinch.await(0x11C, begin + 1, f -> phase(f) == 2 && span(f) > span(pinch.get(begin)));
        check(wide >= 0, "zoom in: the contacts did not move apart");
        check(dsi.isEmpty(), "pinch also posted single touches: " + dsi);
        up(460, 300);
        check(pinch.await(0x11C, wide, f -> phase(f) == 0) >= 0, "pinch not released on lift");
        int from = pinch.size();
        down(400, 300, 2, 250);
        for (int i = 1; i <= 6; i++) move(400 + 10 * i, 300, 2, 250 - 20 * i);
        int b2 = pinch.await(0x11C, from, f -> phase(f) == 1);
        check(b2 >= 0 && pinch.await(0x11C, b2 + 1, f -> phase(f) == 2 && span(f) < span(pinch.get(b2))) >= 0,
            "zoom out: the contacts did not move together");

        /* Knob turn hands back to CarPlay focus: mid-pinch, the pinch lifts and the ring hides. */
        int hides = ring.size();
        CursorPad.stockInput(owner);
        check(pinch.await(0x11C, b2, f -> phase(f) == 0) >= 0, "knob turn left the pinch pressed");
        check(ring.await(CarplayBus.CMD_CURSOR_STATE, hides, f -> !shown(f)) >= 0, "knob turn left the ring shown");
        up(460, 300);

        /* Idle ring fades: shown, then hands off - fading after 3.8 s, gone by 4.5 s. */
        tick(400);
        down(500, 300, 1, 0); move(560, 300, 1, 0); move(620, 300, 1, 0); up(620, 300);
        int fadeFrom = ring.size();
        for (int t = 0; t < 4600; t += 80) tick(80);
        check(ring.await(CarplayBus.CMD_CURSOR_STATE, fadeFrom, f -> shown(f) && alpha(f) < 255) >= 0, "the ring did not fade");
        check(ring.await(CarplayBus.CMD_CURSOR_STATE, fadeFrom, f -> !shown(f)) >= 0, "the ring was not gone after 4.5 s");

        /* Clean end of a CarPlay session - Unplug during a drag. */
        pinch.interrupt();
        Field token = PinchTransport.class.getDeclaredField("token");
        token.setAccessible(true);
        token.setInt(pt, 0); // a new session's pinch library has not said READY yet: two fingers drag
        tick(300);
        dsi.clear();
        down(600, 300, 2, 200);
        for (int i = 1; i <= 6; i++) move(600 - 30 * i, 300, 2, 200);
        check(lastDsi().startsWith("1/"), "no drag before the unplug: " + dsi);
        hides = ring.size();
        CursorPad.ending(owner);
        check(lastDsi().startsWith("0/"), "unplug left the drag pressed: " + lastDsi());
        check(ring.await(CarplayBus.CMD_CURSOR_STATE, hides, f -> !shown(f)) >= 0, "unplug left the ring shown");
        check(!CursorPad.isActive(), "the session's pad outlived the unplug");
        up(420, 300);
        /* Reconnected: the first touch is a fresh gesture (no drag, nothing shown until a slide). */
        pad = newPad(fw, config, d);
        dsi.clear();
        int fresh = ring.size();
        tick(300);
        down(500, 300, 1, 0);
        Thread.sleep(100);
        check(dsi.isEmpty() && ring.await(CarplayBus.CMD_CURSOR_STATE, fresh, f -> shown(f)) < 0,
            "first touch after reconnect continued the old gesture");
        up(500, 300);

        new java.io.File(dir, TouchSettings.DPAD).delete();
        dir.delete();
        System.out.println("ScenarioTest PASS (wake threshold, edge, knob click, two-finger drag, pinch fallback, "
            + "pinch in/out with token, release on lift, knob turn, idle fade, unplug mid-drag, fresh gesture)");
        System.exit(0);
    }
}
