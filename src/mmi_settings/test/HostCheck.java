// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 top11r

import com.mhi2.settings.Settings;
import com.mhi2.settings.mount.connectivity.ConnectivityIds;
import com.mhi2.settings.mount.connectivity.ConnectivitySMMExt;
import com.mhi2.settings.mount.terminalmode.TerminalModeIds;
import com.mhi2.settings.mount.terminalmode.TerminalModeModelBankExt;
import com.mhi2.settings.mount.terminalmode.TerminalModeSMMExt;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;

/*
 * Host check against the stock HMI classes (run by build.sh): the extended
 * state machine is built by running its init() on the stock arrays (no
 * framework needed), and every state and transition we add must be wired to
 * ids that exist. Also the model bank and the settings table.
 * Java 8 on the host; the head unit never loads this class.
 */
public class HostCheck {
    private static int failures;

    public static void main(String[] args) throws Exception {
        Object tm = smm(TerminalModeSMMExt.class);
        wired(tm, 32, 3200013);

        HashSet events = new HashSet();
        int[][] tmTriggers = (int[][])get(tm, "stateTriggerEventList");
        for (int i = 0; i < tmTriggers.length; i++) {
            for (int j = 0; tmTriggers[i] != null && j < tmTriggers[i].length; j++) {
                events.add(new Integer(tmTriggers[i][j]));
            }
        }
        for (int i = 0; i < TerminalModeIds.EVENTS_OPEN.length; i++) {
            check(events.contains(new Integer(TerminalModeIds.EVENTS_OPEN[i])), "event " + TerminalModeIds.EVENTS_OPEN[i] + " is a trigger");
        }

        exported(tm);
        connectionManager(smm(ConnectivitySMMExt.class));

        Object stock = new de.audi.atip.model.TerminalModeModelBank();
        Object ours = new TerminalModeModelBankExt();
        Field models = de.audi.atip.hmi.model.AbstractModelBank.class.getDeclaredField("models");
        models.setAccessible(true);
        int stockModels = ((Object[])models.get(stock)).length;
        check(stockModels == TerminalModeIds.FIRST_MODEL % 100000, "stock bank ends where ours starts (" + stockModels + ")");
        check(((Object[])models.get(ours)).length == TerminalModeIds.MODEL_RESTART % 100000 + 1, "bank holds every setting and the restart model");

        HashSet flags = new HashSet();
        Method text = TerminalModeIds.class.getDeclaredMethod("text", new Class[] {int.class});
        text.setAccessible(true);
        for (int i = 0; i < Settings.ALL.length; i++) {
            Settings s = Settings.ALL[i];
            check(flags.add(s.flag), "flag " + s.flag + " is unique");
            check(s.ticked(s.present(true)) && !s.ticked(s.present(false)), s.flag + ": ticked/present map back");
            String row = (String)text.invoke(null, new Object[] {new Integer(TerminalModeIds.FIRST_TEXT_SETTING + i)});
            check(row != null, s.flag + " has a label in en.json");
        }
        int[] fixed = {TerminalModeIds.TEXT_ENTRY_ROW, TerminalModeIds.TEXT_RESTART,
            TerminalModeIds.TEXTS_NOTE[0], TerminalModeIds.TEXTS_NOTE[1], TerminalModeIds.TEXTS_NOTE[2], TerminalModeIds.TEXTS_NOTE[3]};
        HashSet textIds = new HashSet();
        for (int i = 0; i < fixed.length + TerminalModeIds.TEXT_SCREENS.length; i++) {
            int id = i < fixed.length ? fixed[i] : TerminalModeIds.TEXT_SCREENS[i - fixed.length];
            check(text.invoke(null, new Object[] {new Integer(id)}) != null, "text " + id);
            check(textIds.add(new Integer(id)) && (id < TerminalModeIds.FIRST_TEXT_SETTING
                || id >= TerminalModeIds.FIRST_TEXT_HINT + Settings.ALL.length), "text " + id + " is unique");
        }
        check(TerminalModeIds.FIRST_TEXT_SETTING + Settings.ALL.length <= TerminalModeIds.FIRST_TEXT_HINT, "setting texts end before hints");
        int screens = TerminalModeIds.SCREENS.length;
        check(Settings.PARENT.length == screens && TerminalModeIds.EVENTS_OPEN.length == screens
            && TerminalModeIds.TEXT_SCREENS.length == screens && TerminalModeIds.INTERNAL_SUBMENUS.length == screens,
            "one parent, event, title and focus id per screen");
        notes();
        paramRows();
        touchpadRows();
        mapsViewRow();

        System.out.println("host check: " + (failures == 0 ? "ok" : failures + " failed"));
        System.exit(failures == 0 ? 0 : 1);
    }

    /* The cockpit map rows per view (add-cockpit-url-options D1, D3): each owns one key of its view's
     * file; the key is yes where ticked, no where unticked while the other view is ticked, else absent. */
    private static void paramRows() throws Exception {
        String[] keys = {"showETA", "showSpeedLimit", "showCompass"};
        Settings[][] rows = new Settings[2][3];
        String order = "";
        for (int i = 0; i < Settings.ALL.length; i++) {
            Settings s = Settings.ALL[i];
            if (s.screen >= Settings.SCREEN_COCKPIT_MAP && s.screen <= Settings.SCREEN_MAP_SMALL) {
                order += s.screen + ":" + s.flag + " ";
            }
            for (int k = 0; s.key != null && k < keys.length; k++) {
                if (keys[k].equals(s.key)) {
                    int view = s.screen == Settings.SCREEN_MAP_BIG ? 0 : 1;
                    rows[view][k] = s;
                    check(s.file.equals(view == 0 ? Settings.URL_FILE : Settings.URL_SMALL_FILE), s.flag + ": its view's file");
                }
            }
        }
        check(("2:altscreen_cluster_off 2:altscreen_force 3:altscreen_url 3:altscreen_speed_limit 3:altscreen_compass "
            + "4:altscreen_small_eta 4:altscreen_small_speed_limit 4:altscreen_small_compass 3:altscreen_display 4:altscreen_small_display 3:altscreen_turn_card 2:altscreen_size 2:altscreen_maps_view ").equals(order),
            "cockpit map rows: " + order);
        check(Settings.PARENT[Settings.SCREEN_MAP_BIG] == Settings.SCREEN_COCKPIT_MAP
            && Settings.PARENT[Settings.SCREEN_MAP_SMALL] == Settings.SCREEN_COCKPIT_MAP, "view submenus on the cockpit map screen");
        for (int v = 0; v < 2; v++) {
            check(rows[v][0].effect == Settings.NEXT_PLUG && rows[v][1].effect == Settings.NEXT_PLUG && rows[v][2].effect == Settings.NEXT_PLUG,
                "view " + v + ": next plug");
            check(rows[v][0].hintKey() == null && rows[v][1].hintKey() == null && rows[v][2].hintKey() == null,
                "view " + v + ": no hints (yes forces the sign, design D6)");
        }

        Class store = Class.forName("com.mhi2.settings.store.FlagStore");
        Method isSet = store.getDeclaredMethod("paramSet", new Class[] {File.class, String.class, String.class});
        Method write = store.getDeclaredMethod("writeParam", new Class[] {File.class, String.class, String.class, boolean.class});
        isSet.setAccessible(true);
        write.setAccessible(true);
        File dir = File.createTempFile("mmi_settings", "");
        dir.delete();
        dir.mkdir();
        File big = new File(dir, Settings.URL_FILE);
        File small = new File(dir, Settings.URL_SMALL_FILE);
        Object[] st = {dir, isSet, write};
        Settings eta = rows[0][0];
        Settings speed = rows[0][1];
        Settings compass = rows[0][2];
        Settings smallEta = rows[1][0];
        Settings smallSpeed = rows[1][1];
        String root = "maps:/car/instrumentcluster";

        check(!on(st, eta) && !on(st, smallEta) && !on(st, compass), "no file: every row unticked");
        set(st, eta, true);
        check(read(big).equals(root + "?showETA=yes\n") && read(small).equals(root + "?maneuverLayout=topAligned&showETA=no\n"),
            "one view only: yes there, no in the other");
        check(on(st, eta) && !on(st, smallEta), "rows read their own file");
        set(st, speed, true);
        check(read(big).equals(root + "?showETA=yes&showSpeedLimit=yes\n") && read(small).equals(root + "?maneuverLayout=topAligned&showETA=no&showSpeedLimit=no\n"),
            "second key added at the end of both");
        set(st, smallEta, true);
        check(read(big).equals(root + "?showETA=yes&showSpeedLimit=yes\n") && read(small).equals(root + "?maneuverLayout=topAligned&showETA=yes&showSpeedLimit=no\n"),
            "both views on: yes in both, in place");
        set(st, eta, false);
        check(read(big).equals(root + "?showETA=no&showSpeedLimit=yes\n") && read(small).equals(root + "?maneuverLayout=topAligned&showETA=yes&showSpeedLimit=no\n"),
            "off in one view while on in the other: no");
        set(st, smallEta, false);
        check(read(big).equals(root + "?showSpeedLimit=yes\n") && read(small).equals(root + "?maneuverLayout=topAligned&showSpeedLimit=no\n"),
            "off in both: the key gone from both");
        set(st, speed, false);
        check(!big.exists() && read(small).equals(root + "?maneuverLayout=topAligned\n"),
            "no key left: no big file (the hook's built-in address), the small file keeps its turn card on top");
        small.delete();

        writeFile(big, root + "?showETA=yes\n");
        check(on(st, eta) && !on(st, smallEta) && read(big).equals(root + "?showETA=yes\n") && !small.exists(),
            "the earlier menu's file: ticked in the Infotainment view, nothing written by reading");
        big.delete();

        writeFile(big, root + "/map?mapsPresentation=map&showCompass=yes\n");
        check(on(st, compass) && !on(st, eta), "hand-written address read per key");
        set(st, compass, false);
        check(read(big).equals(root + "/map?mapsPresentation=map\n") && !small.exists(), "path and other keys kept, no small file");
        set(st, smallSpeed, true);
        check(read(small).equals(root + "?maneuverLayout=topAligned&showSpeedLimit=yes\n") && read(big).equals(root + "/map?mapsPresentation=map&showSpeedLimit=no\n"),
            "a new small file takes the big file's path without its map-only (Display is per view)");
        set(st, smallSpeed, false);
        check(read(big).equals(root + "/map?mapsPresentation=map\n") && read(small).equals(root + "?maneuverLayout=topAligned\n"),
            "another path stays, the small file keeps its turn card on top");
        small.delete();

        writeFile(big, root + "?showSpeedLimit=user&showCompass=1&showETA=NO\n");
        check(!on(st, speed) && on(st, compass) && !on(st, eta), "user and NO read as unticked, 1 as ticked");
        set(st, speed, false);
        check(read(big).equals(root + "?showSpeedLimit=user&showCompass=1&showETA=NO\n") && !small.exists(),
            "unticked row over a value we do not write: files untouched");
        set(st, compass, true);
        check(read(big).equals(root + "?showSpeedLimit=user&showCompass=1&showETA=NO\n") && read(small).equals(root + "?maneuverLayout=topAligned&showCompass=no\n"),
            "1 already means yes; the other view gets no");
        small.delete();
        writeFile(big, root + "?showCompass=YES \nsecond line\n");
        check(on(st, compass), "first line, trimmed, value lowercased");
        writeFile(big, "garbage\n");
        check(!on(st, compass), "not a maps: address: unticked, as the hook ignores it");
        set(st, compass, true);
        check(read(big).equals(root + "?showCompass=yes\n"), "ticking over an address the hook ignores");
        big.delete();
        small.delete();

        turnCard(dir, big, small, root);
        etaAreas(st, rows[0][0], rows[1][0], new File(dir, Settings.AREAS_FILE));

        dir.setWritable(false);
        set(st, eta, true);
        check(!big.exists() && !small.exists(), "read-only directory: nothing written");
        dir.setWritable(true);
        dir.delete();
    }

    /* The combos (add-cockpit-turn-card-position D3): Display per view (map and turn card, or map only =
     * <path>/map with the card on top); Turn card position in the Infotainment view only (Automatic =
     * no key). Each writes only its own file. */
    private static void turnCard(File dir, File big, File small, String root) throws Exception {
        Settings card = null;
        Settings display = null;
        Settings smallDisplay = null;
        for (int i = 0; i < Settings.ALL.length; i++) {
            Settings s = Settings.ALL[i];
            if ("maneuverLayout".equals(s.key)) {
                check(card == null, "one turn card row");
                card = s;
            } else if (Settings.DISPLAY.equals(s.key)) {
                if (s.screen == Settings.SCREEN_MAP_BIG) {
                    display = s;
                } else {
                    smallDisplay = s;
                }
            }
        }
        java.util.List both = java.util.Arrays.asList(new String[] {null, Settings.MAP_ONLY});
        check(card != null && card.screen == Settings.SCREEN_MAP_BIG && Settings.URL_FILE.equals(card.file)
            && java.util.Arrays.asList(card.values).equals(java.util.Arrays.asList(new String[] {null, "topAligned", "leftAligned", "rightAligned"})),
            "turn card position: Infotainment only; Automatic, Top, Left, Right");
        check(display != null && Settings.URL_FILE.equals(display.file) && java.util.Arrays.asList(display.values).equals(both)
            && smallDisplay != null && smallDisplay.screen == Settings.SCREEN_MAP_SMALL && Settings.URL_SMALL_FILE.equals(smallDisplay.file)
            && java.util.Arrays.asList(smallDisplay.values).equals(both), "Display in both views: map and turn card, map only");
        Class store = Class.forName("com.mhi2.settings.store.FlagStore");
        Method choice = store.getDeclaredMethod("choice", new Class[] {File.class, String.class, String.class, String[].class});
        Method write = store.getDeclaredMethod("writeKeys",
            new Class[] {File.class, String[].class, String.class, String[].class, boolean.class});
        choice.setAccessible(true);
        write.setAccessible(true);
        Object[] at = {dir, card.file, card.key, card.values};
        Object[] shown = {dir, display.file, display.key, display.values};
        Object[] smallShown = {dir, smallDisplay.file, smallDisplay.key, smallDisplay.values};
        check(((Integer)choice.invoke(null, at)).intValue() == 0 && ((Integer)choice.invoke(null, shown)).intValue() == 0,
            "no file: Automatic, map and turn card");
        for (int c = 3; c >= 0; c--) {
            pick(write, dir, card, c);
            check(((Integer)choice.invoke(null, at)).intValue() == c, "turn card choice " + c + " reads back");
        }
        check(!big.exists() && !small.exists(), "back to Automatic: no file, no small file written");
        writeFile(big, root + "?showETA=yes&maneuverLayout=LEFTALIGNED\n");
        check(((Integer)choice.invoke(null, at)).intValue() == 2, "value read case-insensitively");
        pick(write, dir, card, 1);
        check(read(big).equals(root + "?showETA=yes&maneuverLayout=topAligned\n"), "replaced in place");
        writeFile(big, root + "?maneuverLayout=middle\n");
        check(((Integer)choice.invoke(null, at)).intValue() == 0, "unknown value: Automatic");
        pick(write, dir, card, 0);
        check(!big.exists(), "Automatic removes an unknown value too");

        writeFile(big, root + "?showETA=yes&maneuverLayout=leftAligned\n");
        pick(write, dir, display, 1);
        check(read(big).equals(root + "/map?showETA=yes&maneuverLayout=leftAligned\n") && !small.exists()
            && ((Integer)choice.invoke(null, shown)).intValue() == 1 && ((Integer)choice.invoke(null, at)).intValue() == 2,
            "map only: only the path changes, the side stays Left");
        pick(write, dir, card, 0);
        check(read(big).equals(root + "/map?showETA=yes\n") && ((Integer)choice.invoke(null, shown)).intValue() == 1,
            "position in map only: the key only, still map only");
        pick(write, dir, display, 0);
        check(read(big).equals(root + "?showETA=yes\n"), "map and turn card again: /map off");
        writeFile(big, root + "/map?mapsPresentation=map\n");
        check(((Integer)choice.invoke(null, shown)).intValue() == 1, "hand-written map-only address: map only");
        pick(write, dir, display, 0);
        check(!big.exists(), "map and turn card from it: /map and mapsPresentation gone, no file");
        pick(write, dir, display, 0);
        check(!big.exists(), "map and turn card with no file: nothing written");

        writeFile(small, root + "?" + Settings.SMALL_LAYOUT + "&showETA=no\n");
        pick(write, dir, smallDisplay, 1);
        check(read(small).equals(root + "/map?maneuverLayout=topAligned&showETA=no\n") && !big.exists()
            && ((Integer)choice.invoke(null, smallShown)).intValue() == 1 && ((Integer)choice.invoke(null, shown)).intValue() == 0,
            "Sport and Classic map only: its file only");
        pick(write, dir, smallDisplay, 0);
        check(read(small).equals(root + "?maneuverLayout=topAligned&showETA=no\n"), "Sport and Classic map and turn card again");
        small.delete();

        Method text = TerminalModeIds.class.getDeclaredMethod("text", new Class[] {int.class});
        text.setAccessible(true);
        Settings[] combos = {card, display, smallDisplay};
        for (int k = 0; k < combos.length; k++) {
            int row = java.util.Arrays.asList(Settings.ALL).indexOf(combos[k]);
            check(combos[k].values.length <= TerminalModeIds.CHOICES, combos[k].flag + ": choice text ids fit");
            for (int c = 0; c < combos[k].values.length; c++) {
                check(text.invoke(null, new Object[] {new Integer(TerminalModeIds.FIRST_TEXT_CHOICE + TerminalModeIds.CHOICES * row + c)}) != null,
                    combos[k].flag + " choice " + c + " has a text");
            }
        }
    }

    /* add-touch-cursor: Controls, the last submenu of the main screen (so its row sits right before
     * "Restart CarPlay"), with Touchpad Mode and Cursor Speed as whole files in /mnt/app, read as
     * touch_cursor.jar's TouchSettings reads them, live and without a note. */
    private static void touchpadRows() throws Exception {
        Settings mode = null, speed = null;
        for (int i = 0; i < Settings.ALL.length; i++) {
            if (Settings.ALL[i].flag.equals("touchpad_dpad")) mode = Settings.ALL[i];
            if (Settings.ALL[i].flag.equals("touchpad_cursor_speed")) speed = Settings.ALL[i];
        }
        check(mode != null && speed != null, "touchpad rows exist");
        boolean lastOnMain = Settings.PARENT[Settings.SCREEN_CONTROLS] == Settings.SCREEN_MAIN;
        for (int s = Settings.SCREEN_CONTROLS + 1; s < Settings.PARENT.length; s++) {
            lastOnMain &= Settings.PARENT[s] != Settings.SCREEN_MAIN;
        }
        check(lastOnMain, "Controls: last submenu of the main screen");
        check(Settings.PARENT[Settings.SCREEN_CONSOLE_KEYS] == Settings.SCREEN_CONTROLS, "Console keys below Controls");
        check(mode.screen == Settings.SCREEN_CONTROLS && speed.screen == Settings.SCREEN_CONTROLS, "touchpad rows on Controls");
        check(mode.effect == Settings.LIVE && speed.effect == Settings.LIVE, "touchpad rows act at once (no note)");
        check(Settings.TOUCH_JAR.equals(mode.requires) && Settings.TOUCH_JAR.equals(speed.requires),
            "touchpad rows only with touch_cursor.jar (Controls also holds the console keys)");
        check(mode.key == null && "touchpad_dpad".equals(mode.file) && speed.key == null
            && "touchpad_cursor_speed".equals(speed.file), "touchpad rows are their own files");

        Class store = Class.forName("com.mhi2.settings.store.FlagStore");
        Method choice = store.getDeclaredMethod("choice", new Class[] {File.class, String.class, String.class, String[].class});
        Method write = store.getDeclaredMethod("writeFileChoice", new Class[] {File.class, String.class, String.class});
        choice.setAccessible(true);
        write.setAccessible(true);
        File dir = File.createTempFile("touchpad", "");
        dir.delete();
        dir.mkdir();
        File dpad = new File(dir, "touchpad_dpad"), fast = new File(dir, "touchpad_cursor_speed");
        check(pickOf(choice, dir, mode) == 0 && pickOf(choice, dir, speed) == 2, "default: Cursor, Normal");
        write.invoke(null, new Object[] {dir, speed.file, speed.values[3]});
        check(read(fast).equals("fast\n") && pickOf(choice, dir, speed) == 3, "Fast: the file holds fast");
        write.invoke(null, new Object[] {dir, speed.file, speed.values[0]});
        check(read(fast).equals("very_slow\n") && pickOf(choice, dir, speed) == 0, "Very Slow");
        write.invoke(null, new Object[] {dir, speed.file, speed.values[2]});
        check(!fast.exists() && pickOf(choice, dir, speed) == 2, "back to Normal: the file is gone");
        writeFile(fast, "turbo");
        check(pickOf(choice, dir, speed) == 2, "unknown speed reads as Normal");
        fast.delete();
        write.invoke(null, new Object[] {dir, mode.file, mode.values[1]});
        check(dpad.exists() && pickOf(choice, dir, mode) == 1, "D-pad: the marker exists");
        writeFile(dpad, "");
        check(pickOf(choice, dir, mode) == 1, "any marker means D-pad, as TouchSettings reads it");
        write.invoke(null, new Object[] {dir, mode.file, mode.values[0]});
        check(!dpad.exists() && pickOf(choice, dir, mode) == 0, "Cursor: no marker");
        dir.delete();

        Method text = TerminalModeIds.class.getDeclaredMethod("text", new Class[] {int.class});
        text.setAccessible(true);
        Settings[] rows = {mode, speed};
        for (int k = 0; k < rows.length; k++) {
            int row = java.util.Arrays.asList(Settings.ALL).indexOf(rows[k]);
            check(rows[k].values.length <= TerminalModeIds.CHOICES, rows[k].flag + ": choice text ids fit");
            for (int c = 0; c < rows[k].values.length; c++) {
                check(text.invoke(null, new Object[] {new Integer(TerminalModeIds.FIRST_TEXT_CHOICE + TerminalModeIds.CHOICES * row + c)}) != null,
                    rows[k].flag + " choice " + c + " has a text");
            }
        }
        check(text.invoke(null, new Object[] {new Integer(TerminalModeIds.TEXT_SCREENS[Settings.SCREEN_CONTROLS])}) != null, "Controls has a title");
    }

    /* Apple Maps view: a marker choice on Virtual cockpit map, read at the next plug, Extend
     * without its file, appended so no other id moved. */
    private static void mapsViewRow() throws Exception {
        int last = Settings.ALL.length - 1;
        Settings view = Settings.ALL[last];
        check(view.flag.equals("altscreen_maps_view") && view.flag.equals(view.file) && view.key == null, "maps view row is last, its own file");
        check(view.screen == Settings.SCREEN_COCKPIT_MAP && view.effect == Settings.NEXT_PLUG
            && Settings.MAP_VIEW_SO.equals(view.requires), "maps view: on Virtual cockpit map, next plug, only with libmap_view.so");
        Class store = Class.forName("com.mhi2.settings.store.FlagStore");
        Method choice = store.getDeclaredMethod("choice", new Class[] {File.class, String.class, String.class, String[].class});
        Method write = store.getDeclaredMethod("writeFileChoice", new Class[] {File.class, String.class, String.class});
        Method text = TerminalModeIds.class.getDeclaredMethod("text", new Class[] {int.class});
        choice.setAccessible(true);
        write.setAccessible(true);
        text.setAccessible(true);
        File dir = File.createTempFile("mapsview", "");
        dir.delete();
        dir.mkdir();
        File file = new File(dir, view.file);
        check(pickOf(choice, dir, view) == 0, "maps view default: Extend");
        write.invoke(null, new Object[] {dir, view.file, view.values[1]});
        check(file.exists() && pickOf(choice, dir, view) == 1, "Mirror: the file exists");
        write.invoke(null, new Object[] {dir, view.file, view.values[0]});
        check(!file.exists() && pickOf(choice, dir, view) == 0, "Extend: no file");
        dir.delete();
        for (int c = 0; c < view.values.length; c++) {
            check(text.invoke(null, new Object[] {new Integer(TerminalModeIds.FIRST_TEXT_CHOICE + TerminalModeIds.CHOICES * last + c)}) != null,
                "maps view choice " + c + " has a text");
        }
    }

    private static int pickOf(Method choice, File dir, Settings s) throws Exception {
        return ((Integer)choice.invoke(null, new Object[] {dir, s.file, s.key, s.values})).intValue();
    }

    private static void pick(Method write, File dir, Settings card, int c) throws Exception {
        write.invoke(null, new Object[] {dir, new String[] {card.file}, card.key, new String[] {card.values[c]}, Boolean.TRUE});
    }

    private static boolean on(Object[] rows, Settings s) throws Exception {
        return ((Boolean)((Method)rows[1]).invoke(null, new Object[] {rows[0], s.file, s.key})).booleanValue();
    }

    /* Sport and Classic arrival time moves their safe areas up; the big view's alone does not; a
     * hand-written areas file is never touched. */
    private static void etaAreas(Object[] st, Settings eta, Settings smallEta, File areas) throws Exception {
        set(st, eta, false);
        set(st, smallEta, false);
        set(st, eta, true);
        check(!areas.exists(), "big view arrival time: no areas file");
        set(st, smallEta, true);
        check(Settings.areas(0, true).equals(read(areas)), "small arrival time: areas written: " + read(areas));
        set(st, eta, false);
        check(Settings.areas(0, true).equals(read(areas)), "big view off: small areas kept");
        set(st, smallEta, false);
        check(!areas.exists(), "small arrival time off: areas file gone");
        writeFile(areas, "0 0 1440 540 1 2 3 4\n");
        set(st, smallEta, true);
        set(st, smallEta, false);
        check("0 0 1440 540 1 2 3 4\n".equals(read(areas)), "hand-written areas kept");
        areas.delete();
        mapScale(st, smallEta, areas);
        new File(areas.getParentFile(), Settings.URL_FILE).delete();
        new File(areas.getParentFile(), Settings.URL_SMALL_FILE).delete();
    }

    /* Map scale and the small arrival time share the areas file, in either order (add-cockpit-map-scale). */
    private static void mapScale(Object[] st, Settings smallEta, File areas) throws Exception {
        Settings scale = null;
        for (int i = 0; i < Settings.ALL.length; i++) {
            if (Settings.ALL[i].flag.equals(Settings.SIZE_FILE)) scale = Settings.ALL[i];
        }
        check(scale != null && scale.effect == Settings.NEXT_PLUG && scale.key == null, "map scale: a file choice, next plug");
        String compact = "0 0 1918 608 480 132 960 372\n0 0 1918 608 146 132 506 426\n0 0 1918 608 692 132 532 426\n";
        check(compact.equals(Settings.areas(2, false)), "compact areas: " + Settings.areas(2, false));
        check(Settings.areas(0, false) == null, "standard without the arrival time: the hook's own areas");
        String install = read(new File("../../install.sh"));
        check(install.indexOf("COMPACT_AREAS=\"" + compact.trim() + "\"") > 0
            && install.indexOf("COMPACT_ETA_AREAS=\"" + Settings.areas(2, true).trim() + "\"") > 0
            && install.indexOf("\nETA_AREAS=\"" + Settings.areas(0, true).trim() + "\"") > 0
            && install.indexOf("echo \"" + Settings.SIZES[2] + "\"") > 0, "install.sh's default scale is this menu's Compact");
        Method choice = Class.forName("com.mhi2.settings.store.FlagStore").getDeclaredMethod("choice", new Class[] {File.class, String.class, String.class, String[].class});
        Method write = Class.forName("com.mhi2.settings.store.FlagStore").getDeclaredMethod("writeFileChoice", new Class[] {File.class, String.class, String.class});
        choice.setAccessible(true);
        write.setAccessible(true);
        File dir = areas.getParentFile(), size = new File(dir, Settings.SIZE_FILE);
        check(pickOf(choice, dir, scale) == 0 && !size.exists(), "map scale: no file is standard");
        for (int to = 0; to < 3; to++) {
            for (int from = 0; from < 3; from++) {
                for (int eta = 0; eta < 2; eta++) {
                    for (int etaFirst = 0; etaFirst < 2; etaFirst++) {
                        write.invoke(null, new Object[] {dir, scale.file, scale.values[from]});
                        set(st, smallEta, eta == 0);
                        if (etaFirst == 1) set(st, smallEta, eta == 1);
                        write.invoke(null, new Object[] {dir, scale.file, scale.values[to]});
                        if (etaFirst == 0) set(st, smallEta, eta == 1);
                        String areasNow = areas.exists() ? read(areas) : null, sizeNow = size.exists() ? read(size).trim() : null;
                        String wanted = Settings.areas(to, eta == 1);
                        check((wanted == null ? areasNow == null : wanted.equals(areasNow))
                            && (scale.values[to] == null ? sizeNow == null : scale.values[to].equals(sizeNow)) && pickOf(choice, dir, scale) == to,
                            "scale " + from + " to " + to + ", arrival time " + eta + ": size " + sizeNow + ", areas " + areasNow);
                    }
                }
                /* every safe area lies in its view, every view in the picture */
                String text = Settings.areas(to, from == 1);
                java.util.Scanner in = new java.util.Scanner(text == null ? "" : text);
                while (in.hasNextInt()) {
                    int[] a = new int[8];
                    for (int i = 0; i < 8; i++) a[i] = in.nextInt();
                    int rows = to == 0 ? 456 : a[3];
                    check(a[4] + a[6] <= a[2] && a[5] + a[7] <= rows && a[3] <= (to == 0 ? 540 : Integer.parseInt(scale.values[to].split(" ")[1])),
                        "scale " + to + ": safe area on the visible map");
                }
            }
        }
        set(st, smallEta, true);
        write.invoke(null, new Object[] {dir, scale.file, null});
        String shipped = "0 0 1440 540 360 100 720 280\n0 0 1440 540 110 90 380 305\n0 0 1440 540 520 90 400 305\n";
        check(shipped.equals(read(areas)), "standard with the arrival time: the areas as in k3346-v1.8.0");
        write.invoke(null, new Object[] {dir, scale.file, scale.values[1]});
        check(Settings.areas(1, true).equals(read(areas)), "an installed car's areas are taken over");
        write.invoke(null, new Object[] {dir, scale.file, null});
        writeFile(areas, "0 0 1440 540 1 2 3 4\n");
        write.invoke(null, new Object[] {dir, scale.file, scale.values[2]});
        check(!size.exists() && "0 0 1440 540 1 2 3 4\n".equals(read(areas)), "hand-written areas: compact refused, both files as they were");
        areas.delete();
        set(st, smallEta, false);
        dir.setWritable(false);
        write.invoke(null, new Object[] {dir, scale.file, scale.values[2]});
        dir.setWritable(true);
        check(!size.exists() && !areas.exists(), "read-only: neither file");
        Method text = TerminalModeIds.class.getDeclaredMethod("text", new Class[] {int.class});
        text.setAccessible(true);
        int row = java.util.Arrays.asList(Settings.ALL).indexOf(scale);
        for (int c = 0; c < 3; c++) {
            check(text.invoke(null, new Object[] {new Integer(TerminalModeIds.FIRST_TEXT_CHOICE + TerminalModeIds.CHOICES * row + c)}) != null, "map scale choice " + c + " has a text");
        }
    }

    private static void set(Object[] rows, Settings s, boolean on) throws Exception {
        ((Method)rows[2]).invoke(null, new Object[] {rows[0], s.file, s.key, Boolean.valueOf(on)});
    }

    private static String read(File f) throws Exception {
        return f.exists() ? new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8") : "";
    }

    private static void writeFile(File f, String text) throws Exception {
        java.nio.file.Files.write(f.toPath(), text.getBytes("UTF-8"));
    }

    /* The note after a change: next plug and MMI restart say when it applies, a live change none,
     * a failed save only "could not be saved". */
    private static void notes() throws Exception {
        Method noteFor = TerminalModeModelBankExt.class.getDeclaredMethod("noteFor", new Class[] {Settings.class, boolean.class});
        noteFor.setAccessible(true);
        int[] popups = TerminalModeIds.POPUPS_NOTE;
        for (int i = 0; i < Settings.ALL.length; i++) {
            Settings s = Settings.ALL[i];
            int saved = ((Integer)noteFor.invoke(null, new Object[] {s, Boolean.TRUE})).intValue();
            int failed = ((Integer)noteFor.invoke(null, new Object[] {s, Boolean.FALSE})).intValue();
            int want = s.effect == Settings.NEXT_PLUG ? popups[TerminalModeIds.NEXT_PLUG_NOTE]
                : s.effect == Settings.MMI_RESTART ? popups[TerminalModeIds.MMI_RESTART_NOTE] : 0;
            check(saved == want, s.flag + ": note after a saved change");
            check(failed == popups[TerminalModeIds.NOT_SAVED], s.flag + ": only 'not saved' after a failed change");
        }
        check(popups.length == TerminalModeIds.TEXTS_NOTE.length, "one text per note popup");
    }

    /* The settings composite Connection manager includes: exported, top level, ENTER to the main
     * settings screen, COMPLETION and Back end it; its main state opens the submenus. */
    private static void exported(Object tm) throws Exception {
        String[] labels = (String[])get(tm, "extStateLabelList");
        int at = -1;
        for (int i = 0; i < labels.length; i++) {
            if (TerminalModeIds.EXPORT.equals(labels[i])) {
                at = i;
            }
        }
        check(at >= 0, "'" + TerminalModeIds.EXPORT + "' is exported");
        if (at < 0) {
            return;
        }
        int base = TerminalModeIds.MODULE * 100000;
        int composite = ((int[])get(tm, "extStateIDList"))[at];
        int c = composite - base;
        check(((int[])get(tm, "stateSuperstateList"))[c] == -10 && ((int[])get(tm, "stateFlagList"))[c] == TerminalModeIds.COMPOSITE_FLAGS,
            "composite " + composite + " is top level with the flags of toneSystem");
        int main = target(tm, base, composite, TerminalModeIds.ENTER);
        check(main >= base && ((int[])get(tm, "stateDHSList"))[main - base] == TerminalModeIds.SCREENS[Settings.SCREEN_MAIN]
            && ((int[])get(tm, "stateSuperstateList"))[main - base] == composite, "ENTER leads to the settings screen inside the composite");
        check(target(tm, base, composite, TerminalModeIds.COMPLETION) == -10, "COMPLETION ends the composite");
        check(target(tm, base, composite, TerminalModeIds.HK_RETURN) == composite, "Back ends the composite");
        int[] states = new int[TerminalModeIds.SCREENS.length];
        states[Settings.SCREEN_MAIN] = main;
        for (int screen = Settings.SCREEN_MAIN + 1; screen < states.length; screen++) {
            int parent = states[Settings.PARENT[screen]];
            int sub = target(tm, base, parent, TerminalModeIds.EVENTS_OPEN[screen]);
            states[screen] = sub;
            check(Settings.PARENT[screen] < screen && sub >= base
                && ((int[])get(tm, "stateDHSList"))[sub - base] == TerminalModeIds.SCREENS[screen]
                && target(tm, base, sub, TerminalModeIds.HK_RETURN) == parent,
                "screen " + screen + " opens from and backs to its parent screen " + Settings.PARENT[screen]);
        }
    }

    /* Connection manager: our row's event leads to an include slot that requests the composite
     * and completes as the sound settings slot does. */
    private static void connectionManager(Object cm) throws Exception {
        int base = ConnectivityIds.MODULE * 100000;
        int slot = target(cm, base, ConnectivityIds.CONNECTIVITY_CENTER, ConnectivityIds.EVENT_OPEN);
        check(slot >= base, "connectivityCenter has a transition on " + ConnectivityIds.EVENT_OPEN);
        if (slot < base) {
            return;
        }
        wired(cm, ConnectivityIds.MODULE, slot);
        check(((int[])get(cm, "stateFlagList"))[slot - base] == ConnectivityIds.SLOT_FLAGS, "state " + slot + " is an include slot");
        String[] requested = (String[])get(cm, "reqExtStateLabelList");
        int enter = target(cm, base, slot, ConnectivityIds.ENTER);
        check(enter < 0 && TerminalModeIds.EXPORT.equals(requested[-enter]), "slot ENTER requests '" + TerminalModeIds.EXPORT + "'");
        int[] slots = (int[])get(cm, "incSlotList");
        int[] included = (int[])get(cm, "incSlotStateIDList");
        int i = slots.length - 1;
        check(slots[i] == slot && included[i] == enter, "slot " + slot + " is in the include table");
        int soundSlot = target(cm, base, ConnectivityIds.CONNECTIVITY_CENTER, ConnectivityIds.EVENT_SOUND_SETTINGS);
        check(out(cm, base, slot, ConnectivityIds.COMPLETION) == out(cm, base, soundSlot, ConnectivityIds.COMPLETION),
            "slot completes as the sound settings slot");
    }

    /* The transition a state takes on an event; -1 if none. */
    private static int out(Object smm, int base, int state, int event) throws Exception {
        int[] events = ((int[][])get(smm, "stateTriggerEventList"))[state - base];
        for (int i = 0; events != null && i < events.length; i++) {
            if (events[i] == event) {
                return ((int[][])get(smm, "stateOutTransList"))[state - base][i];
            }
        }
        return -1;
    }

    /* The first target of that transition; Integer.MIN_VALUE if none. */
    private static int target(Object smm, int base, int state, int event) throws Exception {
        int t = out(smm, base, state, event);
        return t < 0 ? Integer.MIN_VALUE : ((int[][])get(smm, "transTrgtStateList"))[t - base][0];
    }

    /* Every trigger of the states from `first` on leads to a transition we added, whose targets are states or labels. */
    private static void wired(Object smm, int module, int first) throws Exception {
        int base = module * 100000;
        int[][] triggers = (int[][])get(smm, "stateTriggerEventList");
        int[][] outs = (int[][])get(smm, "stateOutTransList");
        int[] transFlags = (int[])get(smm, "transFlagList");
        int[][] targets = (int[][])get(smm, "transTrgtStateList");
        int states = ((int[])get(smm, "stateFlagList")).length;
        check(((int[])get(smm, "stateSuperstateList")).length == states && ((int[])get(smm, "stateDHSList")).length == states
            && triggers.length == states && outs.length == states, "module " + module + ": state arrays have one length");
        check(targets.length == transFlags.length, "module " + module + ": transition arrays have one length");
        check(states > first - base, "module " + module + ": our states were added");
        for (int i = first - base; i < states; i++) {
            check(triggers[i].length == outs[i].length, "state " + (base + i) + ": a transition per trigger");
            for (int j = 0; j < outs[i].length; j++) {
                int t = outs[i][j] - base;
                check(t >= 0 && t < transFlags.length, "state " + (base + i) + ": transition " + outs[i][j] + " exists");
                if (t < 0 || t >= transFlags.length) {
                    continue;
                }
                for (int k = 0; k < targets[t].length; k++) {
                    int target = targets[t][k];
                    boolean ok = target == -10 || (target < 0 && (transFlags[t] & 1) == 1)
                        || (target >= base && target < base + states);
                    check(ok, "transition " + outs[i][j] + ": target " + target);
                }
            }
        }
    }

    /* The state machine's init() on the stock arrays, without its constructor (that needs the HMI framework). */
    private static Object smm(Class cls) throws Exception {
        Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Object smm = ((sun.misc.Unsafe)f.get(null)).allocateInstance(cls);
        Method init = cls.getDeclaredMethod("init", new Class[0]);
        init.setAccessible(true);
        init.invoke(smm, new Object[0]);
        return smm;
    }

    private static Object get(Object o, String name) throws Exception {
        for (Class c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                /* next superclass */
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }
}
