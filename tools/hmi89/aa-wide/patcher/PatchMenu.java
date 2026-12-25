import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FrameNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.JumpInsnNode;
import jdk.internal.org.objectweb.asm.tree.LabelNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Makes tile-runtime's HmiPlusSettings.kinds() return MenuFilter.top(rows):
 * one call inserted before every areturn of kinds().
 * h89c15: label(kind) starts with
 *   String s = MenuFilter.label(kind); if (s != null) return s;
 *
 * Usage: PatchMenu IN.class OUT.class
 */
public final class PatchMenu {
    private static final String OWNER = "moi3/performance/HmiPlusSettings";
    private static final String FILTER = "moi3/performance/MenuFilter";

    public static void main(String[] args) throws Exception {
        ClassNode node = new ClassNode();
        new ClassReader(Files.readAllBytes(Paths.get(args[0]))).accept(node, 0);
        if (!OWNER.equals(node.name)) {
            throw new IllegalStateException("Unexpected class " + node.name);
        }
        int patched = 0;
        for (MethodNode method : node.methods) {
            if (!"kinds".equals(method.name) || !"()[I".equals(method.desc)) {
                continue;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode && FILTER.equals(((MethodInsnNode) insn).owner)) {
                    throw new IllegalStateException("Already patched");
                }
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn.getOpcode() == Opcodes.ARETURN) {
                    method.instructions.insertBefore(insn,
                            new MethodInsnNode(Opcodes.INVOKESTATIC, FILTER, "top", "([I)[I", false));
                    patched++;
                }
            }
        }
        if (patched == 0) {
            throw new IllegalStateException("HmiPlusSettings.kinds() return not found");
        }
        int labels = 0;
        for (MethodNode method : node.methods) {
            if (!"label".equals(method.name) || !"(I)Ljava/lang/String;".equals(method.desc)) {
                continue;
            }
            LabelNode stock = new LabelNode();
            InsnList hook = new InsnList();
            hook.add(new VarInsnNode(Opcodes.ILOAD, 0));
            hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, FILTER, "label", "(I)Ljava/lang/String;", false));
            hook.add(new InsnNode(Opcodes.DUP));
            hook.add(new JumpInsnNode(Opcodes.IFNULL, stock));
            hook.add(new InsnNode(Opcodes.ARETURN));
            hook.add(stock);
            if ((node.version & 0xFFFF) >= 50) {
                hook.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[]{"java/lang/String"}));
            }
            hook.add(new InsnNode(Opcodes.POP));
            method.instructions.insert(hook);
            labels++;
        }
        if (labels != 1) {
            throw new IllegalStateException("HmiPlusSettings.label(int) found " + labels + " times");
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        Files.write(Paths.get(args[1]), writer.toByteArray());
        System.out.println("Patched " + OWNER + ".kinds() (" + patched + " returns)");
    }
}
