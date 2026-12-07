// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 LuKa (@LuKa_dev) - the VirtualButton patch (tools/java/TouchpadWidgetPatch.java,
//   https://github.com/luka-dev/mib2q-carplay-rgi)
// Copyright (C) 2026 top11r - the CarPlay DSI controller hooks
//
// Patches the builder's own stock classes and writes the patched class files into a jar's class
// tree. No stock code is in this repo. Every hook must find exactly one site, so a firmware whose
// classes differ fails the build. Two parts, one per jar (only one jar may carry a stock class):
//   controller: CarplayDSILifecycleController -> com.mhi2.hooks.CarplayHooks (carplay_hooks.jar)
//   widget:     VirtualButton -> com.mhi2.touch.CursorPad (touch_cursor.jar)
//
//   java -cp <asm jars>:<this> HookPatch <stock lsd.jar> <output class dir> controller|widget
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

public final class HookPatch {
    static final String HOOKS = "com/mhi2/hooks/CarplayHooks";
    static final String PAD = "com/mhi2/touch/CursorPad";
    static final String WIDGET = "de/esolutions/hmi/widgets/audi/base/widgets/VirtualButton";
    static final String MODEL = "de/audi/atip/hmi/modelaccess/VirtualButtonModelGUI";
    static final String EVENT = "Lde/audi/atip/hmi/event/TouchEvent;";
    static final String OUTER = "de/audi/app/terminalmode/dsi/carplay/CarplayDSILifecycleController";
    static final String CONTROLLER = OUTER + "$CarplayDSIController";
    static final String KEYS = OUTER + "$TerminalModeDSIKeyEventsController";
    static final String THIS0 = "this$0";
    static final String OUTER_DESC = "L" + OUTER + ";";
    static final String KEY = "Lde/audi/app/terminalmode/keyevents/Key;";
    static final String KEY_STATE = "Lde/audi/app/terminalmode/keyevents/KeyState;";
    static final String TOUCHES = "[Lde/audi/app/terminalmode/keyevents/TouchEvent;";

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !(args[2].equals("controller") || args[2].equals("widget"))) {
            throw new IllegalArgumentException("usage: HookPatch <stock lsd.jar> <class dir> controller|widget");
        }
        JarFile jar = new JarFile(args[0]);
        try {
            if (args[2].equals("widget")) {
                write(args[1], WIDGET, widget(read(jar, WIDGET)));
            } else {
                write(args[1], CONTROLLER, controller(read(jar, CONTROLLER)));
                write(args[1], KEYS, keys(read(jar, KEYS)));
                write(args[1], OUTER, outer(read(jar, OUTER)));
            }
        } finally {
            jar.close();
        }
    }

    /* luka-dev's TouchpadWidgetPatch: hand the original TouchEvent to CursorPad before the model
     * call's signature drops finger count and separation; CursorPad calls the model itself when
     * it does not take the event. */
    static ClassNode widget(ClassNode c) {
        int edits = 0;
        for (int m = 0; m < c.methods.size(); m++) {
            MethodNode method = (MethodNode) c.methods.get(m);
            if (!method.desc.equals("(" + EVENT + ")V") || !(method.name.equals("touchPadPositionMoved")
                    || method.name.equals("touchPadPressed") || method.name.equals("touchPadReleased"))) continue;
            AbstractInsnNode[] insns = method.instructions.toArray();
            for (int i = 0; i < insns.length; i++) {
                if (!(insns[i] instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insns[i];
                if (!call.owner.equals(MODEL) || !call.name.equals(method.name)) continue;
                method.instructions.insertBefore(call, new VarInsnNode(Opcodes.ALOAD, 1));
                String desc = "(L" + MODEL + ";" + call.desc.substring(1, call.desc.indexOf(')')) + EVENT + ")V";
                method.instructions.set(call, new MethodInsnNode(Opcodes.INVOKESTATIC, PAD, method.name, desc, false));
                edits++;
            }
        }
        require(edits == 3, WIDGET + ": expected three pad model calls, got " + edits);
        return c;
    }

    /* startService: inputFeatures = CarplayHooks.inputFeatures(this$0, value); requestUI; stopService: stop. */
    static ClassNode controller(ClassNode c) {
        MethodNode start = method(c, "startService", null);
        int edits = 0;
        AbstractInsnNode[] insns = start.instructions.toArray();
        for (int i = 0; i < insns.length; i++) {
            if (!(insns[i] instanceof FieldInsnNode)) continue;
            FieldInsnNode put = (FieldInsnNode) insns[i];
            if (put.getOpcode() != Opcodes.PUTFIELD || !put.name.equals("inputFeatures")
                    || !put.owner.equals("org/dsi/ifc/carplay/ServiceConfiguration")) continue;
            InsnList hook = new InsnList();
            hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
            hook.add(new FieldInsnNode(Opcodes.GETFIELD, CONTROLLER, THIS0, OUTER_DESC));
            hook.add(new InsnNode(Opcodes.SWAP));
            hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "inputFeatures", "(Ljava/lang/Object;I)I", false));
            start.instructions.insertBefore(put, hook);
            edits++;
        }
        require(edits == 1, CONTROLLER + ".startService: expected one inputFeatures store, got " + edits);
        /* requestUI: DSICarplay.requestUI(CarplayHooks.requestUI(this$0, mapUIId(i))). */
        MethodNode ui = method(c, "requestUI", "(I)V");
        edits = 0;
        insns = ui.instructions.toArray();
        for (int i = 0; i < insns.length; i++) {
            if (!(insns[i] instanceof MethodInsnNode)) continue;
            MethodInsnNode call = (MethodInsnNode) insns[i];
            if (call.getOpcode() != Opcodes.INVOKEINTERFACE || !call.name.equals("requestUI")
                    || !call.owner.equals("org/dsi/ifc/carplay/DSICarplay") || !call.desc.equals("(I)V")) continue;
            InsnList hook = new InsnList();
            hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
            hook.add(new FieldInsnNode(Opcodes.GETFIELD, CONTROLLER, THIS0, OUTER_DESC));
            hook.add(new InsnNode(Opcodes.SWAP));
            hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "requestUI", "(Ljava/lang/Object;I)I", false));
            ui.instructions.insertBefore(call, hook);
            edits++;
        }
        require(edits == 1, CONTROLLER + ".requestUI: expected one DSICarplay.requestUI call, got " + edits);
        entry(method(c, "stopService", "()V"), CONTROLLER, "stop", "(Ljava/lang/Object;)V", new int[0], false);
        return c;
    }

    static ClassNode keys(ClassNode c) {
        entry(method(c, "updateKey", "(" + KEY + KEY_STATE + ")V"), KEYS, "key",
            "(Ljava/lang/Object;" + KEY + KEY_STATE + ")Z", new int[] {Opcodes.ALOAD, 1, Opcodes.ALOAD, 2}, true);
        entry(method(c, "updateRotary", "(I)V"), KEYS, "rotary", "(Ljava/lang/Object;I)V",
            new int[] {Opcodes.ILOAD, 1}, false);
        entry(method(c, "updateTouchEvents", "(" + TOUCHES + ")V"), KEYS, "touches",
            "(Ljava/lang/Object;" + TOUCHES + ")Z", new int[] {Opcodes.ALOAD, 1}, true);
        return c;
    }

    static ClassNode outer(ClassNode c) {
        MethodNode remove = method(c, "removeDSIService", "()V");
        InsnList hook = new InsnList();
        hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
        hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "stop", "(Ljava/lang/Object;)V", false));
        remove.instructions.insert(hook);
        return c;
    }

    /* At method entry: CarplayHooks.<name>(this$0, args...); a boolean hook returns early on true. */
    static void entry(MethodNode m, String owner, String name, String desc, int[] loads, boolean consumes) {
        InsnList hook = new InsnList();
        hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
        hook.add(new FieldInsnNode(Opcodes.GETFIELD, owner, THIS0, OUTER_DESC));
        for (int i = 0; i < loads.length; i += 2) hook.add(new VarInsnNode(loads[i], loads[i + 1]));
        hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, name, desc, false));
        if (consumes) {
            LabelNode stock = new LabelNode();
            hook.add(new JumpInsnNode(Opcodes.IFEQ, stock));
            hook.add(new InsnNode(Opcodes.RETURN));
            hook.add(stock);
        }
        m.instructions.insert(hook);
    }

    static MethodNode method(ClassNode c, String name, String desc) {
        MethodNode found = null;
        for (int i = 0; i < c.methods.size(); i++) {
            MethodNode m = (MethodNode) c.methods.get(i);
            if (!m.name.equals(name) || (desc != null && !m.desc.equals(desc))) continue;
            require(found == null, c.name + "." + name + ": more than one method");
            found = m;
        }
        require(found != null, c.name + "." + name + (desc == null ? "" : desc) + ": not found");
        return found;
    }

    static ClassNode read(JarFile jar, String name) throws Exception {
        ZipEntry e = jar.getEntry(name + ".class");
        require(e != null, name + ": not in the stock jar");
        InputStream in = jar.getInputStream(e);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0;) out.write(b, 0, n);
        in.close();
        ClassNode c = new ClassNode();
        new ClassReader(out.toByteArray()).accept(c, 0);
        require(c.version < Opcodes.V1_6, name + ": class version " + c.version + " needs stack map frames");
        return c;
    }

    static void write(String dir, String name, ClassNode c) throws Exception {
        /* The HMI's J9 (Java 1.4) loads no class above version 48: a 49 class from the stock jar
         * (lsd.jxe holds it pre-linked, so stock never hits this) left the smartphone interface on
         * "initialising" in the emulator (2026-12-06). 48 is safe without Java 5 bytecode. */
        if (c.version > Opcodes.V1_4) {
            for (int i = 0; i < c.methods.size(); i++) {
                MethodNode m = (MethodNode) c.methods.get(i);
                for (int k = 0; k < m.instructions.size(); k++) {
                    org.objectweb.asm.tree.AbstractInsnNode n = m.instructions.get(k);
                    require(!(n instanceof org.objectweb.asm.tree.LdcInsnNode
                        && ((org.objectweb.asm.tree.LdcInsnNode) n).cst instanceof org.objectweb.asm.Type),
                        name + "." + m.name + ": ldc of a class needs version 49");
                }
            }
            require(c.signature == null && c.visibleAnnotations == null && c.invisibleAnnotations == null
                && c.outerMethod == null, name + ": Java 5 attributes need version 49");
            c.version = Opcodes.V1_4;
        }
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        c.accept(w);
        byte[] bytes = w.toByteArray();
        /* The HMI runs J9 with -noverify: a broken stack would fail only at run time, so check here. */
        ClassNode check = new ClassNode();
        new ClassReader(bytes).accept(check, 0);
        for (int i = 0; i < check.methods.size(); i++) {
            new Analyzer(new BasicVerifier()).analyze(check.name, (MethodNode) check.methods.get(i));
        }
        File f = new File(dir, name + ".class");
        f.getParentFile().mkdirs();
        FileOutputStream out = new FileOutputStream(f);
        out.write(bytes);
        out.close();
        System.out.println("patched " + name);
    }

    static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
