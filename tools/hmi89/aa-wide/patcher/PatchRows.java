import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.FrameNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.IntInsnNode;
import jdk.internal.org.objectweb.asm.tree.JumpInsnNode;
import jdk.internal.org.objectweb.asm.tree.LabelNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * Redirects the settings panel's static calls to ToolboxSettings ("Updates &
 * information" rows) to ExtraRows and to VehicleSettings ("Vehicle preferences")
 * to VehicleRows; both have the same methods and add rows.
 * Only the owner changes; names and descriptors stay the same.
 * h89c15: TileSettingsPanel$State.visibleOnPage(kind) starts with
 *   int r = VehicleRows.onPage(kind, page); if (r >= 0) return r != 0;
 * (the "Full Link (Android Auto)" page).
 * h89c16: in TileSettingsPanel.tick() (value refresh) and Row$1 (tap ->
 * toggle), "state.page == 7" reads VehicleRows.vehiclePage(state.page), so
 * the Full Link page toggles and refreshes its rows like Vehicle preferences.
 *
 * Usage: PatchRows IN.class OUT.class [IN.class OUT.class ...]
 */
public final class PatchRows {
    private static final String[][] REDIRECTS = {
            {"moi3/performance/ToolboxSettings", "moi3/performance/ExtraRows",
                    "kinds owns information informationText label value enabled action"},
            {"moi3/performance/VehicleSettings", "moi3/performance/VehicleRows",
                    "kinds owns information showInformation label available checked toggle"}};

    public static void main(String[] args) throws Exception {
        int total = 0;
        for (int i = 0; i + 1 < args.length; i += 2) {
            ClassNode node = new ClassNode();
            new ClassReader(Files.readAllBytes(Paths.get(args[i]))).accept(node, 0);
            if (!node.name.startsWith("moi3/performance/TileSettingsPanel")) {
                throw new IllegalStateException("Unexpected class " + node.name);
            }
            int patched = 0;
            for (MethodNode method : node.methods) {
                for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode) {
                        MethodInsnNode call = (MethodInsnNode) insn;
                        for (String[] redirect : REDIRECTS) {
                            if (redirect[1].equals(call.owner)) {
                                throw new IllegalStateException("Already patched: " + node.name);
                            }
                            if (call.getOpcode() == Opcodes.INVOKESTATIC && redirect[0].equals(call.owner)
                                    && Arrays.asList(redirect[2].split(" ")).contains(call.name)) {
                                call.owner = redirect[1];
                                patched++;
                                break;
                            }
                        }
                    }
                }
            }
            if (patched == 0) {
                throw new IllegalStateException("No settings call in " + node.name);
            }
            if (node.name.equals("moi3/performance/TileSettingsPanel")
                    || node.name.equals("moi3/performance/TileSettingsPanel$Row$1")) {
                int checks = 0;
                for (MethodNode method : node.methods) {
                    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                        AbstractInsnNode next = insn.getNext();
                        if (insn.getOpcode() == Opcodes.GETFIELD && "moi3/performance/TileSettingsPanel$State".equals(((FieldInsnNode) insn).owner)
                                && "page".equals(((FieldInsnNode) insn).name) && next != null && next.getOpcode() == Opcodes.BIPUSH
                                && ((IntInsnNode) next).operand == 7) {
                            method.instructions.insert(insn, new MethodInsnNode(Opcodes.INVOKESTATIC,
                                    "moi3/performance/VehicleRows", "vehiclePage", "(I)I", false));
                            checks++;
                        }
                    }
                }
                if (checks != 1) {
                    throw new IllegalStateException("Vehicle page check found " + checks + " times in " + node.name);
                }
                System.out.println("Patched " + node.name + " (vehicle page check accepts the Full Link page)");
            }
            if (node.name.equals("moi3/performance/TileSettingsPanel$State")) {
                int pages = 0;
                for (MethodNode method : node.methods) {
                    if (!"visibleOnPage".equals(method.name) || !"(I)Z".equals(method.desc)) {
                        continue;
                    }
                    LabelNode stock = new LabelNode();
                    InsnList hook = new InsnList();
                    hook.add(new VarInsnNode(Opcodes.ILOAD, 1));
                    hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    hook.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, "page", "I"));
                    hook.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "moi3/performance/VehicleRows", "onPage", "(II)I", false));
                    hook.add(new InsnNode(Opcodes.DUP));
                    hook.add(new JumpInsnNode(Opcodes.IFLT, stock));
                    hook.add(new InsnNode(Opcodes.IRETURN));
                    hook.add(stock);
                    if ((node.version & 0xFFFF) >= 50) {
                        hook.add(new FrameNode(Opcodes.F_SAME1, 0, null, 1, new Object[]{Opcodes.INTEGER}));
                    }
                    hook.add(new InsnNode(Opcodes.POP));
                    method.instructions.insert(hook);
                    pages++;
                }
                if (pages != 1) {
                    throw new IllegalStateException("visibleOnPage(int) found " + pages + " times");
                }
                System.out.println("Patched " + node.name + ".visibleOnPage (Full Link page)");
            }
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            Files.write(Paths.get(args[i + 1]), writer.toByteArray());
            System.out.println("Patched " + node.name + " (" + patched + " settings calls -> ExtraRows/VehicleRows)");
            total += patched;
        }
        if (total == 0) {
            throw new IllegalStateException("Nothing patched");
        }
    }
}
