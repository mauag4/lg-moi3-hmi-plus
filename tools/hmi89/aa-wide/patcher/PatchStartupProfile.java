import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Wraps the driving profile memory's preference in tile-runtime's
 * DrivingProfileSettings.tick():
 *
 *   memory = new DrivingProfileMemory(new DrivingProfilePreference(file()));            // stock
 *   memory = new DrivingProfileMemory(StartupProfile.wrap(new DrivingProfilePreference(file())));
 *
 * Usage: PatchStartupProfile IN.class OUT.class
 */
public final class PatchStartupProfile {
    private static final String OWNER = "moi3/performance/DrivingProfileSettings";
    private static final String PREFERENCE = "moi3/performance/DrivingProfilePreference";
    private static final String MEMORY = "moi3/performance/DrivingProfileMemory";
    private static final String HOOK = "moi3/performance/StartupProfile";
    private static final String IFC = "L" + MEMORY + "$Preference;";

    public static void main(String[] args) throws Exception {
        ClassNode node = new ClassNode();
        new ClassReader(Files.readAllBytes(Paths.get(args[0]))).accept(node, 0);
        if (!OWNER.equals(node.name)) {
            throw new IllegalStateException("Unexpected class " + node.name);
        }
        int patched = 0;
        for (MethodNode method : node.methods) {
            if (!"tick".equals(method.name) || !"()V".equals(method.desc)) {
                continue;
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode && HOOK.equals(((MethodInsnNode) insn).owner)) {
                    throw new IllegalStateException("Already patched");
                }
            }
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn.getOpcode() != Opcodes.INVOKESPECIAL || !PREFERENCE.equals(((MethodInsnNode) insn).owner)
                        || !"<init>".equals(((MethodInsnNode) insn).name)) {
                    continue;
                }
                AbstractInsnNode after = insn.getNext();
                if (after == null || after.getOpcode() != Opcodes.INVOKESPECIAL
                        || !MEMORY.equals(((MethodInsnNode) after).owner)
                        || !("(" + IFC + ")V").equals(((MethodInsnNode) after).desc)) {
                    throw new IllegalStateException("DrivingProfilePreference is not passed straight to DrivingProfileMemory");
                }
                method.instructions.insert(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "wrap",
                        "(" + IFC + ")" + IFC, false));
                patched++;
            }
        }
        if (patched != 1) {
            throw new IllegalStateException("new DrivingProfilePreference(...) in tick() found " + patched + " times");
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        Files.write(Paths.get(args[1]), writer.toByteArray());
        System.out.println("Patched " + OWNER + ".tick() (start profile)");
    }
}
