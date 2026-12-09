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
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Removes Hodgepodge's false-alarm "Thermos/Bukkit detected" startup warning at class-load
 * time, so the banner can never print on a HaswellCore server (HANDOFF Issue 4).
 *
 * <p>{@code HodgepodgeCore}'s constructor probes {@code Launch.classLoader.getClassBytes("org.bukkit.World")}
 * and, when the class is found, logs a four-line "unsupported configuration" banner. HaswellCore
 * <em>is</em> the Bukkit/Forge hybrid - the probe can never come back empty, Hodgepodge has no
 * config gate for the warning, and Hodgepodge itself ships dedicated Thermos/Bukkit mixins
 * ({@code MixinWorldServer_SimulationDistanceThermosFix}, {@code MixinWorld_BukkitSpawnReason},
 * {@code MixinChunkProviderServer_EntityGuard_Bukkit}, {@code ThermosFurnaceSledgeHammer}), so the
 * warning contradicts Hodgepodge's own code. This transformer rewrites the probe call in the
 * constructor's bytecode to a constant {@code null}:</p>
 *
 * <pre>
 *   GETSTATIC Launch.classLoader   ->  (removed)
 *   LDC    "org.bukkit.World"      ->  (removed)
 *   INVOKEVIRTUAL getClassBytes    ->  ACONST_NULL
 * </pre>
 *
 * <p>The {@code if (classBytes != null)} block is then simply skipped. The three-instruction
 * replacement pushes exactly one reference like the original sequence did (net stack effect
 * unchanged), touches no locals and no branch targets, so existing stack map frames stay valid
 * and the method's original max-stack bound remains conservative - no frame recomputation is
 * needed. The other {@code getClassBytes} probe in the same constructor (CoFH coremod detection)
 * is functional and is <em>not</em> matched: both the loaded class name and the {@code Launch.classLoader}
 * receiver are verified.</p>
 *
 * <p>The match is fully pattern-based: if a future Hodgepodge release rewords or restructures the
 * probe, the transformer passes the class through untouched (and the console-level
 * {@code ConsoleNoiseFilter} remains as the fallback layer). It runs for every load context -
 * {@code CoreModManager} excludes coremod classes from FML's own transformer chain right before
 * {@code Class.forName}, but RFB still applies its transformers in that case (context
 * {@code LCL_NO_TRANSFORMS}), and both loader pipelines call the registered RFB transformers.</p>
 *
 * <p>Loaded during the early bootstrap, so it must stay Java 8 compatible.</p>
 */
public class HodgepodgeBukkitProbeTransformer implements RfbClassTransformer {

    private static final String TARGET_CLASS = "com.mitchej123.hodgepodge.core.HodgepodgeCore";
    /** The class name the false-alarm probe looks up; the CoFH probe uses a different one. */
    private static final String PROBE_CLASS_NAME = "org.bukkit.World";
    private static final String LOADER_FIELD_OWNER = "net/minecraft/launchwrapper/Launch";
    private static final String LOADER_FIELD_NAME = "classLoader";
    private static final String LOADER_FIELD_DESC = "Lnet/minecraft/launchwrapper/LaunchClassLoader;";
    private static final String LOADER_CLASS_OWNER = "net/minecraft/launchwrapper/LaunchClassLoader";
    private static final String GET_CLASS_BYTES_NAME = "getClassBytes";
    private static final String GET_CLASS_BYTES_DESC = "(Ljava/lang/String;)[B";

    @Override
    public @NotNull String id() {
        return "haswellcore-hodgepodge-bukkit-probe";
    }

    @Override
    public boolean shouldTransformClass(
            @NotNull ExtensibleClassLoader classLoader,
            @NotNull Context context,
            @Nullable Manifest manifest,
            @NotNull String className,
            @NotNull ClassNodeHandle classNode) {
        // Cheap name check only - avoid triggering the lazy ASM parse for other classes.
        return className.equals(TARGET_CLASS) && classNode.isPresent();
    }

    @Override
    public boolean transformClassIfNeeded(
            @NotNull ExtensibleClassLoader classLoader,
            @NotNull Context context,
            @Nullable Manifest manifest,
            @NotNull String className,
            @NotNull ClassNodeHandle classNode) {
        final ClassNode node = classNode.getNode();
        if (node == null || node.methods == null) {
            return false;
        }
        for (final MethodNode method : node.methods) {
            if (!"<init>".equals(method.name) || method.instructions == null) {
                continue;
            }
            if (neutralizeProbe(method)) {
                logApplied();
                return true;
            }
        }
        // Pattern not found (restructured/removed upstream): leave the class untouched.
        return false;
    }

    /**
     * Finds {@code Launch.classLoader.getClassBytes("org.bukkit.World")} inside the constructor and
     * replaces the whole sequence with a single {@code ACONST_NULL}.
     *
     * @return {@code true} when the probe was neutralized.
     */
    private static boolean neutralizeProbe(MethodNode method) {
        final AbstractInsnNode[] all = method.instructions.toArray();
        for (int i = 0; i < all.length; i++) {
            final AbstractInsnNode current = all[i];
            if (!(current instanceof MethodInsnNode)) {
                continue;
            }
            final MethodInsnNode call = (MethodInsnNode) current;
            if (call.getOpcode() != Opcodes.INVOKEVIRTUAL
                    || !LOADER_CLASS_OWNER.equals(call.owner)
                    || !GET_CLASS_BYTES_NAME.equals(call.name)
                    || !GET_CLASS_BYTES_DESC.equals(call.desc)) {
                continue;
            }
            // javac emits the receiver first, then the argument: GETSTATIC Launch.classLoader,
            // LDC "org.bukkit.World", INVOKEVIRTUAL getClassBytes. Label/line/frame nodes can sit
            // between real instructions and are skipped.
            final AbstractInsnNode ldcNode = previousExecutable(call);
            if (!(ldcNode instanceof LdcInsnNode) || !PROBE_CLASS_NAME.equals(((LdcInsnNode) ldcNode).cst)) {
                continue;
            }
            final AbstractInsnNode receiverNode = previousExecutable(ldcNode);
            if (!(receiverNode instanceof FieldInsnNode)) {
                continue;
            }
            final FieldInsnNode receiver = (FieldInsnNode) receiverNode;
            if (receiver.getOpcode() != Opcodes.GETSTATIC
                    || !LOADER_FIELD_OWNER.equals(receiver.owner)
                    || !LOADER_FIELD_NAME.equals(receiver.name)
                    || !LOADER_FIELD_DESC.equals(receiver.desc)) {
                continue;
            }
            method.instructions.insert(receiverNode, new InsnNode(Opcodes.ACONST_NULL));
            method.instructions.remove(receiverNode);
            method.instructions.remove(ldcNode);
            method.instructions.remove(call);
            return true;
        }
        return false;
    }

    /** The nearest preceding instruction, skipping labels, line numbers and stack map frames. */
    private static @Nullable AbstractInsnNode previousExecutable(@NotNull AbstractInsnNode node) {
        AbstractInsnNode prev = node.getPrevious();
        while (prev instanceof LabelNode || prev instanceof LineNumberNode || prev instanceof FrameNode) {
            prev = prev.getPrevious();
        }
        return prev;
    }

    /**
     * One INFO line documenting that this specific HodgepodgeCore probe was rewritten. It does
     * not claim that every Bukkit-related warning from every source is gone. Fetched lazily and
     * best-effort: class transformation must never fail because of logging.
     */
    private static void logApplied() {
        try {
            // Wording note: the message must not quote the upstream warning text verbatim and
            // must carry the [HaswellCore] tag - ConsoleNoiseFilter never suppresses tagged
            // lines, and it once ate this proof line when it quoted the trigger phrase.
            org.apache.logging.log4j.LogManager.getLogger("HaswellCore-Hodgepodge")
                    .info("[HaswellCore] Patched HodgepodgeCore's org.bukkit.World probe; "
                            + "its constructor will skip the false-positive Bukkit warning branch.");
        } catch (Throwable loggingUnavailable) {
            // log4j2 not usable at this point - the transformation itself is what matters.
        }
    }
}