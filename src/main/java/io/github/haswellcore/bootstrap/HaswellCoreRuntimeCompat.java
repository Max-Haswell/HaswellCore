package io.github.haswellcore.bootstrap;

import java.io.IOException;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;

/** Small runtime compatibility helpers callable from third-party class transformers. */
public final class HaswellCoreRuntimeCompat {
    private static final String DEOBFUSCATED_ENVIRONMENT = "fml.deobfuscatedEnvironment";

    private HaswellCoreRuntimeCompat() {
    }

    /**
     * Returns Forge's authoritative environment decision when it has been published.
     * The boxed return distinguishes an explicit {@code false} from older launch paths
     * where Forge has not published a decision yet.
     */
    public static Boolean getForgeDeobfuscatedEnvironment() {
        Object environment = Launch.blackboard == null
                ? null
                : Launch.blackboard.get(DEOBFUSCATED_ENVIRONMENT);
        return environment instanceof Boolean ? (Boolean) environment : null;
    }

    /**
     * Answers CoFHCore's early "is this a deobfuscated workspace?" probe using Forge's
     * environment decision, which is made before coremod discovery. A later classpath entry
     * or transformer may make an MCP-named resource visible even when runtime deobfuscation
     * is still required; treating that as a dev environment makes CoFH demand Gradle-only
     * files such as {@code packaged.srg} on a production server.
     *
     * <p>If Forge has not published its decision, preserve CoFHCore's original probe behavior.</p>
     */
    public static byte[] getClassBytesForCoFHProbe(LaunchClassLoader classLoader, String className)
            throws IOException {
        if (Boolean.FALSE.equals(getForgeDeobfuscatedEnvironment())) {
            return null;
        }
        return classLoader.getClassBytes(className);
    }

    /** Logs the precise NEI cache miss that the login-state transformer repairs. */
    public static void logMissingNeiPlayerSave(String playerName) {
        try {
            org.apache.logging.log4j.LogManager.getLogger("HaswellCore-NEICompat")
                    .warn("[HaswellCore] NEI had no PlayerSave for player '" + playerName
                            + "' while preparing login state; reloading the player's NEI data.");
        } catch (Throwable loggingUnavailable) {
            // Logging is best-effort; NEI's own loadPlayer call is the actual recovery.
        }
    }
}
