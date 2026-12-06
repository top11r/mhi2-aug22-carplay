// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r
package com.mhi2.touch;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.Socket;

/* The cursor channel as cursor_render sees it: a client on 19812 sends READY, then gets
 * CMD_CURSOR_STATE frames for show (repeats dropped) and a hide frame. */
public final class CursorChannelTest {
    static void check(boolean ok, String what) {
        if (!ok) {
            System.out.println("CursorChannelTest FAIL " + what);
            System.exit(1);
        }
    }

    static byte[] frame(DataInputStream in, int type) throws Exception {
        while (true) {
            check(in.readInt() == CarplayBus.MAGIC, "magic");
            in.readInt();
            int t = in.readUnsignedShort();
            in.readUnsignedByte();
            in.readUnsignedByte();
            byte[] p = new byte[in.readInt()];
            in.readFully(p);
            if (t == type) return p;
        }
    }

    public static void main(String[] args) throws Exception {
        NativeCursorTransport nc = NativeCursorTransport.get();
        CarplayBus.CURSOR.start();
        check(!nc.show(10, 10, false, false, 1.0F, 1L), "show before READY");
        Socket s = null;
        for (int i = 0; i < 50 && s == null; i++) {
            try {
                s = new Socket("127.0.0.1", CarplayBus.PORT_CURSOR);
            } catch (java.io.IOException e) {
                Thread.sleep(50);
            }
        }
        check(s != null, "connect");
        s.setSoTimeout(2000);
        DataOutputStream out = new DataOutputStream(s.getOutputStream());
        DataInputStream in = new DataInputStream(s.getInputStream());
        out.writeInt(CarplayBus.MAGIC);
        out.writeInt(1);
        out.writeShort(CarplayBus.EVT_CURSOR_READY);
        out.writeByte(CarplayBus.FLAG_BINARY | CarplayBus.FLAG_STICKY);
        out.writeByte(0);
        out.writeInt(1);
        out.writeByte(1);
        out.flush();
        for (int i = 0; i < 100 && !nc.available(); i++) Thread.sleep(20);
        check(nc.available(), "READY handshake");

        check(nc.show(300, 200, true, false, 1.0F, 10L), "show");
        check(nc.show(300, 200, true, false, 1.0F, 11L), "repeat accepted");
        check(nc.show(301, 200, false, true, 0.5F, 12L), "move");
        nc.hide();
        /* Queued visible states are coalesced latest-wins, so the first may be gone; the
         * dropped repeat must never appear, and the last visible state must be the move. */
        java.util.List states = new java.util.ArrayList();
        byte[] p;
        while ((p = frame(in, CarplayBus.CMD_CURSOR_STATE))[0] != 0) states.add(p);
        check(states.size() == 1 || states.size() == 2, "state frames: " + states.size());
        if (states.size() == 2) {
            byte[] f = (byte[]) states.get(0);
            check(f.length == 10 && f[0] == 5 && (f[1] & 255) == 44 && f[2] == 1 && f[3] == (byte) 200
                && f[4] == 0 && f[5] == (byte) 255, "first state: visible|moving, x 300 LE, y 200 LE, alpha 255");
        }
        p = (byte[]) states.get(states.size() - 1);
        check(p[0] == 3 && (p[1] & 255) == 45 && (p[5] & 255) == 128, "last state: visible|pressed, x 301, alpha 128");
        s.close();
        System.out.println("CursorChannelTest PASS");
        System.exit(0);
    }
}
