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
            TerminalModeIds.TEXTS_NOTE[0], TerminalModeIds.TEXTS_NOTE[1], TerminalModeIds.TEXTS_NOTE[2], TerminalModeIds.TEXTS_NOTE[3], TerminalModeIds.TEXT_SCREENS[0],
            TerminalModeIds.TEXT_SCREENS[1], TerminalModeIds.TEXT_SCREENS[2]};
        for (int i = 0; i < fixed.length; i++) {
            check(text.invoke(null, new Object[] {new Integer(fixed[i])}) != null, "text " + fixed[i]);
        }
        notes();
        textRow();

        System.out.println("host check: " + (failures == 0 ? "ok" : failures + " failed"));
        System.exit(failures == 0 ? 0 : 1);
    }

    /* The arrival-time row: after "Offer map to wireless adapters" on the cockpit map screen; ticked
     * only when both files hold the menu's text; writes both, unticking deletes only the menu's text,
     * a hand-written file survives; a read-only directory leaves the state unchanged. */
    private static void textRow() throws Exception {
        Settings eta = null;
        String order = "";
        for (int i = 0; i < Settings.ALL.length; i++) {
            if (Settings.ALL[i].screen == Settings.SCREEN_COCKPIT_MAP) {
                order += Settings.ALL[i].flag + " ";
            }
            if (Settings.ALL[i].files != null) {
                eta = Settings.ALL[i];
            }
        }
        check("altscreen_cluster_off altscreen_force altscreen_url ".equals(order), "cockpit map rows in order: " + order);
        check(eta != null && eta.effect == Settings.NEXT_PLUG && eta.hintKey() != null, "arrival-time row: next plug, with hint");
        check(Settings.ETA_URL.equals("maps:/car/instrumentcluster?showETA=yes\n"), "address as tested in the car");
        String[] lines = Settings.ETA_AREAS.split("\n");
        check(lines.length == 3 && lines[0].equals("0 0 1440 540 360 100 720 280")
            && lines[1].equals("0 0 1440 540 110 120 380 320") && lines[2].equals("0 0 1440 540 520 120 400 320"),
            "areas: big default, Sport and Classic 320 high, 20 px lower");
        check(eta.files.length == 3 && eta.files[2].equals("rgd_blank_street") && eta.texts[2].length() == 0,
            "third file: the empty marker rgd_blank_street");

        Class store = Class.forName("com.mhi2.settings.store.FlagStore");
        Method holds = store.getDeclaredMethod("holdsAll", new Class[] {File.class, String[].class, String[].class});
        Method write = store.getDeclaredMethod("writeTexts", new Class[] {File.class, String[].class, String[].class, boolean.class});
        holds.setAccessible(true);
        write.setAccessible(true);
        File dir = File.createTempFile("mmi_settings", "");
        dir.delete();
        dir.mkdir();
        File url = new File(dir, eta.files[0]);
        File areas = new File(dir, eta.files[1]);
        File blank = new File(dir, eta.files[2]);
        Object[] files = {eta.files, eta.texts};

        check(!set(holds, dir, files), "nothing written: unticked");
        write.invoke(null, new Object[] {dir, eta.files, eta.texts, Boolean.TRUE});
        check(set(holds, dir, files) && read(url).equals(Settings.ETA_URL) && read(areas).equals(Settings.ETA_AREAS)
            && blank.exists() && blank.length() == 0, "ticked: three files written, the marker empty");
        blank.delete();
        check(!set(holds, dir, files), "the two add-cockpit-eta-option files without the marker: unticked");
        writeFile(blank, "");
        areas.delete();
        check(!set(holds, dir, files), "address without areas: unticked");
        write.invoke(null, new Object[] {dir, eta.files, eta.texts, Boolean.FALSE});
        check(!url.exists() && !areas.exists() && !blank.exists(), "unticked: the menu's files deleted");
        writeFile(url, "maps:/car/instrumentcluster?showETA=user\n");
        check(!set(holds, dir, files), "hand-written address: unticked");
        write.invoke(null, new Object[] {dir, eta.files, eta.texts, Boolean.FALSE});
        check(read(url).equals("maps:/car/instrumentcluster?showETA=user\n"), "unticking keeps a hand-written address");
        writeFile(areas, Settings.ETA_AREAS);
        write.invoke(null, new Object[] {dir, eta.files, eta.texts, Boolean.FALSE});
        check(read(url).equals("maps:/car/instrumentcluster?showETA=user\n") && !areas.exists(),
            "unticking next to a hand-written address deletes only the menu's areas");
        write.invoke(null, new Object[] {dir, eta.files, eta.texts, Boolean.TRUE});
        check(set(holds, dir, files), "ticking replaces a hand-written address");
        write.invoke(null, new Object[] {dir, eta.files, eta.texts, Boolean.FALSE});
        dir.setWritable(false);
        write.invoke(null, new Object[] {dir, eta.files, eta.texts, Boolean.TRUE});
        check(!url.exists() && !areas.exists() && !blank.exists(), "read-only directory: nothing written");
        dir.setWritable(true);
        dir.delete();
    }

    private static boolean set(Method holds, File dir, Object[] files) throws Exception {
        return ((Boolean)holds.invoke(null, new Object[] {dir, files[0], files[1]})).booleanValue();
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
        for (int screen = Settings.SCREEN_ROUTE_GUIDANCE; screen <= Settings.SCREEN_COCKPIT_MAP; screen++) {
            int sub = target(tm, base, main, TerminalModeIds.EVENTS_OPEN[screen]);
            check(sub >= base && ((int[])get(tm, "stateDHSList"))[sub - base] == TerminalModeIds.SCREENS[screen]
                && target(tm, base, sub, TerminalModeIds.HK_RETURN) == main, "screen " + screen + " opens from and backs to the composite's main");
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
