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
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Recovers NEI's per-player save before it serializes the login-state packet if the login cache
 * has no entry for the authenticated player.
 *
 * <p>Both the ChickenBones and GTNH NEI source trees implement {@code forPlayer(String)} as a
 * cache-only lookup, while {@code ServerHandler.loginEvent} is responsible for calling
 * {@code loadPlayer(EntityPlayer)}. {@code sendLoginState} assumes that event-created entry is
 * always present and dereferences it in its action loop. If an event/lifecycle path leaves no entry
 * at the point of use, the missing optional saved-action state becomes an NPE. The crash log alone
 * cannot distinguish a missed login initialization from an entry already removed during teardown;
 * check at the point of use and use NEI's own loader to restore the normal state before the
 * original lookup and action loop continue.</p>
 *
 * <p>The pattern is deliberately narrow: only NEI's {@code sendLoginState(EntityPlayerMP)} method
 * and its {@code PlayerSave.isActionEnabled(String)} path are changed. If NEI changes those
 * signatures, the class is left untouched rather than applying a speculative rewrite.</p>
 */
public final class NeiLoginStateTransformer implements RfbClassTransformer {
    private static final String TARGET_CLASS = "codechicken.nei.NEISPH";
    private static final String CONFIG_OWNER = "codechicken/nei/NEIServerConfig";
    private static final String PLAYER_SAVE_OWNER = "codechicken/nei/PlayerSave";
    private static final String FOR_PLAYER_NAME = "forPlayer";
    private static final String FOR_PLAYER_DESC = "(Ljava/lang/String;)Lcodechicken/nei/PlayerSave;";
    private static final String LOAD_PLAYER_NAME = "loadPlayer";
    private static final String LOAD_PLAYER_DESC = "(Lnet/minecraft/entity/player/EntityPlayer;)V";
    private static final String SEND_LOGIN_STATE_NAME = "sendLoginState";
    private static final String SEND_LOGIN_STATE_DESC =
            "(Lnet/minecraft/entity/player/EntityPlayerMP;)V";
    private static final String IS_ACTION_ENABLED_NAME = "isActionEnabled";
    private static final String IS_ACTION_ENABLED_DESC = "(Ljava/lang/String;)Z";
    private static final String LOG_MISSING_SAVE_OWNER =
            "io/github/haswellcore/bootstrap/HaswellCoreRuntimeCompat";
    private static final String LOG_MISSING_SAVE_NAME = "logMissingNeiPlayerSave";
    private static final String LOG_MISSING_SAVE_DESC = "(Ljava/lang/String;)V";

    @Override
    public @NotNull String id() {
        return "haswellcore-nei-login-player-save";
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
            if (SEND_LOGIN_STATE_NAME.equals(method.name)
                    && SEND_LOGIN_STATE_DESC.equals(method.desc)
                    && addMissingPlayerSaveRecovery(method)) {
                classNode.computeFrames();
                logApplied();
                return true;
            }
        }
        return false;
    }

    /** Adds a null-only load before NEI's existing cache lookup. Package-private for bytecode tests. */
    static boolean addMissingPlayerSaveRecovery(MethodNode method) {
        if (method == null || method.instructions == null || method.instructions.size() == 0) {
            return false;
        }

        MethodInsnNode playerLookup = null;
        boolean readsSavedActions = false;
        boolean alreadyRecovers = false;
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (!(instruction instanceof MethodInsnNode)) {
                continue;
            }
            MethodInsnNode call = (MethodInsnNode) instruction;
            if (call.getOpcode() == Opcodes.INVOKESTATIC
                    && CONFIG_OWNER.equals(call.owner)
                    && FOR_PLAYER_NAME.equals(call.name)
                    && FOR_PLAYER_DESC.equals(call.desc)
                    && playerLookup == null) {
                playerLookup = call;
            }
            if (PLAYER_SAVE_OWNER.equals(call.owner)
                    && IS_ACTION_ENABLED_NAME.equals(call.name)
                    && IS_ACTION_ENABLED_DESC.equals(call.desc)) {
                readsSavedActions = true;
            }
            if (call.getOpcode() == Opcodes.INVOKESTATIC
                    && CONFIG_OWNER.equals(call.owner)
                    && LOAD_PLAYER_NAME.equals(call.name)
                    && LOAD_PLAYER_DESC.equals(call.desc)) {
                alreadyRecovers = true;
            }
        }
        if (playerLookup == null || !readsSavedActions || alreadyRecovers) {
            return false;
        }

        // sendLoginState is an instance method taking EntityPlayerMP as its sole argument. Keep
        // the original username on the operand stack for NEI's original forPlayer call. The
        // duplicate is used for a cache-only probe; IFNONNULL consumes its result on both paths.
        final int playerLocal = (method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0;
        final LabelNode saveAlreadyLoaded = new LabelNode();
        InsnList guard = new InsnList();
        guard.add(new InsnNode(Opcodes.DUP));
        guard.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC, CONFIG_OWNER, FOR_PLAYER_NAME, FOR_PLAYER_DESC, false));
        guard.add(new JumpInsnNode(Opcodes.IFNONNULL, saveAlreadyLoaded));
        // The remaining stack value is the original username. Log the anomaly without consuming
        // it, then initialize through NEI's own lifecycle method before retrying the lookup.
        guard.add(new InsnNode(Opcodes.DUP));
        guard.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                LOG_MISSING_SAVE_OWNER,
                LOG_MISSING_SAVE_NAME,
                LOG_MISSING_SAVE_DESC,
                false));
        guard.add(new VarInsnNode(Opcodes.ALOAD, playerLocal));
        guard.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC, CONFIG_OWNER, LOAD_PLAYER_NAME, LOAD_PLAYER_DESC, false));
        guard.add(saveAlreadyLoaded);
        method.instructions.insertBefore(playerLookup, guard);
        return true;
    }

    private static void logApplied() {
        try {
            org.apache.logging.log4j.LogManager.getLogger("HaswellCore-NEICompat")
                    .info("[HaswellCore] Added a missing-PlayerSave fallback to NEI's login-state handler.");
        } catch (Throwable loggingUnavailable) {
            // A diagnostic must never prevent an optional compatibility rewrite from applying.
        }
    }
}
