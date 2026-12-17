package io.github.haswellcore.bootstrap.rfb;

import com.gtnewhorizons.retrofuturabootstrap.api.ClassNodeHandle;
import com.gtnewhorizons.retrofuturabootstrap.api.ExtensibleClassLoader;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbClassTransformer;
import java.util.jar.Manifest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Keeps CoFHCore's deobfuscation check aligned with Forge's earlier runtime-mode decision.
 *
 * <p>CoFHCore 1.7.10 probes {@code Launch.classLoader.getClassBytes("net.minecraft.world.World")}
 * from {@code cofh.asm.LoadingPlugin.<clinit>}. FML makes the same check before coremod discovery
 * and records whether runtime deobfuscation is required. By the time CoFHCore initializes, a
 * later classpath entry can make that MCP-named resource visible; CoFH then incorrectly enters
 * its development-only MCP remapper and crashes on production servers without Gradle's
 * {@code packaged.srg}/{@code joined.srg}. FML adds a LaunchWrapper transformer exclusion for
 * each coremod plugin before loading it, but RFB still runs its compatibility-transformer pipeline
 * in {@code LCL_NO_TRANSFORMS} for that class. Redirect only that exact call through the helper
 * that honors FML's authoritative decision. If the probe's bytecode changes, leave it untouched.</p>
 */
public final class CoFHDeobfuscationProbeTransformer implements RfbClassTransformer {
    private static final String TARGET_CLASS = "cofh.asm.LoadingPlugin";
    private static final String PROBE_CLASS_NAME = "net.minecraft.world.World";
    private static final String LAUNCH_OWNER = "net/minecraft/launchwrapper/Launch";
    private static final String LAUNCH_CLASS_LOADER_FIELD = "classLoader";
    private static final String CLASS_LOADER_DESC = "Lnet/minecraft/launchwrapper/LaunchClassLoader;";
    private static final String CLASS_LOADER_OWNER = "net/minecraft/launchwrapper/LaunchClassLoader";
    private static final String GET_CLASS_BYTES = "getClassBytes";
    private static final String GET_CLASS_BYTES_DESC = "(Ljava/lang/String;)[B";
    private static final String COMPAT_OWNER = "io/github/haswellcore/bootstrap/HaswellCoreRuntimeCompat";
    private static final String COMPAT_METHOD = "getClassBytesForCoFHProbe";
    private static final String COMPAT_METHOD_DESC =
            "(Lnet/minecraft/launchwrapper/LaunchClassLoader;Ljava/lang/String;)[B";

    @Override
    public @NotNull String id() {
        return "haswellcore-cofh-deobfuscation-probe";
    }

    @Override
    public boolean shouldTransformClass(
            @NotNull ExtensibleClassLoader classLoader,
            @NotNull Context context,
            @Nullable Manifest manifest,
            @NotNull String className,
            @NotNull ClassNodeHandle classNode) {
        return TARGET_CLASS.equals(className) && classNode.isPresent();
    }

    @Override
    public boolean transformClassIfNeeded(
            @NotNull ExtensibleClassLoader classLoader,
            @NotNull Context context,
            @Nullable Manifest manifest,
            @NotNull String className,
            @NotNull ClassNodeHandle classNode) {
        ClassNode node = classNode.getNode();
        if (node == null || node.methods == null) {
            return false;
        }
        for (MethodNode method : node.methods) {
            if ("<clinit>".equals(method.name) && rewriteProbe(method)) {
                logApplied();
                return true;
            }
        }
        return false;
    }

    /** Rewrites only CoFHCore's exact World-class probe; package-private for bytecode regression tests. */
    static boolean rewriteProbe(MethodNode method) {
        if (method == null || method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode current : method.instructions.toArray()) {
            if (!(current instanceof MethodInsnNode)) {
                continue;
            }
            MethodInsnNode call = (MethodInsnNode) current;
            if (call.getOpcode() != Opcodes.INVOKEVIRTUAL
                    || !CLASS_LOADER_OWNER.equals(call.owner)
                    || !GET_CLASS_BYTES.equals(call.name)
                    || !GET_CLASS_BYTES_DESC.equals(call.desc)) {
                continue;
            }

            AbstractInsnNode classNameNode = previousExecutable(call);
            if (!(classNameNode instanceof LdcInsnNode)
                    || !PROBE_CLASS_NAME.equals(((LdcInsnNode) classNameNode).cst)) {
                continue;
            }
            AbstractInsnNode receiverNode = previousExecutable(classNameNode);
            if (!(receiverNode instanceof FieldInsnNode)) {
                continue;
            }
            FieldInsnNode receiver = (FieldInsnNode) receiverNode;
            if (receiver.getOpcode() != Opcodes.GETSTATIC
                    || !LAUNCH_OWNER.equals(receiver.owner)
                    || !LAUNCH_CLASS_LOADER_FIELD.equals(receiver.name)
                    || !CLASS_LOADER_DESC.equals(receiver.desc)) {
                continue;
            }

            method.instructions.set(call, new MethodInsnNode(
                    Opcodes.INVOKESTATIC, COMPAT_OWNER, COMPAT_METHOD, COMPAT_METHOD_DESC, false));
            return true;
        }
        return false;
    }

    private static AbstractInsnNode previousExecutable(AbstractInsnNode node) {
        AbstractInsnNode previous = node.getPrevious();
        while (previous instanceof LabelNode || previous instanceof LineNumberNode || previous instanceof FrameNode) {
            previous = previous.getPrevious();
        }
        return previous;
    }

    private static void logApplied() {
        try {
            org.apache.logging.log4j.LogManager.getLogger("HaswellCore-CoFHCompat")
                    .info("[HaswellCore] Aligned CoFHCore's deobfuscation probe with Forge's runtime mode.");
        } catch (Throwable loggingUnavailable) {
            // A diagnostic must never prevent the compatibility patch from taking effect.
        }
    }
}
