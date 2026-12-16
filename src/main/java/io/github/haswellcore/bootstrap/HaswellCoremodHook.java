package io.github.haswellcore.bootstrap;

import cpw.mods.fml.common.launcher.FMLTweaker;
import io.github.haswellcore.HaswellCoreConfigs;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.File;
import java.nio.charset.Charset;

public class HaswellCoremodHook {
    // Too lazy for a coremod
    public static void coremodHandleLaunch(File mcDir, LaunchClassLoader classLoader, FMLTweaker tweaker) {
        classLoader.addClassLoaderExclusion("io.github.haswellcore.bootstrap.");
        // Some launchers replace System.out between ServerLaunchWrapper.main and the coremod
        // phase. Reattach before HaswellCoreConfigs and LoaderFix emit their early diagnostics.
        HaswellCoreConsoleStream.install();
        // Validate Java before loading HaswellCore config or discovering the remaining coremods.
        Lwjgl3ifyGlue.checkJava();
        warnOnNonUtf8DefaultCharset();
        try {
            // Ensure our config is loaded way before everything that may need it
            Class.forName("io.github.haswellcore.HaswellCoreConfigs", true, classLoader);
        } catch (ClassNotFoundException e) {
            throw new RuntimeException(e);
        }

        // HaswellCore - LoaderFix absorbed into the core: delegate the GravitLauncher request
        // pipeline (and log4j2 when the parent provides it) to the parent classloader, so the
        // server authlib reaches ServerWrapper's live session-check connection.
        HaswellCoreLoaderFix.install(classLoader);

        classLoader.registerTransformer("io.github.haswellcore.patches.StreamsTransformer");
        classLoader.registerTransformer("thermos.ThermosClassTransformer");

        // Registered last on purpose: the frame-safety net has to run after every other transformer
        // (Mixin included) has done its COMPUTE_MAXS-only pass, so the frames it recomputes are the
        // final ones the split verifier sees.
        registerFrameSafetyTransformer(classLoader);
    }

    /**
     * Registers the StackMapTable recompute transformer when {@code haswell.asm.frameSafety} is on (or
     * {@code -Dhaswellcore.frameSafety=true} says so) <em>and</em> the JVM is Java 9+.
     *
     * <p>Off by default, and refused on Java 8: there the verifier fails over to the old type-inference
     * algorithm for these class files, so a stale frame is accepted and recomputing every class at load
     * would only cost boot time. On Java 9+ it repairs the {@code VerifyError: Expecting a stackmap frame
     * at branch target N} that a Mixin-heavy pack raises on a modern JDK. See
     * {@code docs/asm-frame-safety.ru.md}.
     */
    private static void registerFrameSafetyTransformer(LaunchClassLoader classLoader) {
        final String override = System.getProperty("haswellcore.frameSafety");
        final boolean enabled = override != null
                ? Boolean.parseBoolean(override.trim())
                : HaswellCoreConfigs.configs.haswell_asm_frameSafety;
        if (!enabled) {
            return;
        }

        if (!isJava9OrNewer()) {
            System.out.println("[HaswellCore] haswell.asm.frameSafety is enabled, but the server runs on Java "
                    + System.getProperty("java.specification.version", "?")
                    + ": stale StackMapTables are accepted on this JVM, so the frame-safety transformer was not registered.");
            return;
        }

        classLoader.registerTransformer("io.github.haswellcore.asm.AsmFrameSafetyTransformer");
        System.out.println("[HaswellCore] Frame safety is on: StackMapTables will be recomputed as the last "
                + "transform step for scope '" + HaswellCoreConfigs.configs.haswell_asm_frameSafetyScope
                + "'. Every in-scope class is rewritten at load, which adds boot time; "
                + "turn it off with -Dhaswellcore.frameSafety=false.");
    }

    /** Java 8 reports {@code 1.8}; Java 9+ reports the feature number ({@code 9}, {@code 17}, {@code 21}). */
    private static boolean isJava9OrNewer() {
        final String spec = System.getProperty("java.specification.version", "1.8");
        try {
            if (spec.startsWith("1.")) {
                return Integer.parseInt(spec.substring(2)) >= 9;
            }
            return Integer.parseInt(spec) >= 9;
        } catch (NumberFormatException e) {
            return false; // unrecognised format: stay on the safe side and skip the transformer
        }
    }

    /**
     * Warns once at launch when the JVM default charset is not UTF-8 (upstream Crucible issue #154).
     *
     * <p>Java 8 picks the charset from the OS locale, so a Russian Windows server lands on
     * {@code windows-1251} and an English one on {@code US-ASCII} unless {@code -Dfile.encoding=UTF-8}
     * is passed. Nothing in HaswellCore or in the pack's own configs is affected by that - our YAML
     * mappers always read and write UTF-8 explicitly - but plenty of third-party plugins read files
     * with {@code new FileReader(...)} or {@code new InputStreamReader(...)} and no charset, and those
     * silently decode UTF-8 text as the platform charset. The result is mojibake in plugin configs,
     * SQL and log files that looks like data corruption and is very hard to trace back to a launch
     * flag, which is why it is worth one line at boot.
     *
     * <p>Informational only: it never changes behaviour, and {@code sun.jnu.encoding} is reported
     * separately because it governs file <em>names</em> rather than file contents.
     */
    private static void warnOnNonUtf8DefaultCharset() {
        final String file = Charset.defaultCharset().name();
        if ("UTF-8".equalsIgnoreCase(file)) {
            return;
        }
        final String jnu = System.getProperty("sun.jnu.encoding", "?");
        System.out.println("[HaswellCore] WARNING: the JVM default charset is " + file + ", not UTF-8 "
                + "(sun.jnu.encoding=" + jnu + "). Plugin files read without an explicit charset - "
                + "new FileReader(...), new InputStreamReader(...), Scanner on a stream - will be "
                + "decoded as " + file + " and non-ASCII text will come out garbled. HaswellCore's own "
                + "configs are unaffected, but third-party plugins may not be. Start the server with "
                + "-Dfile.encoding=UTF-8 to fix it; see docs/config-files.md.");
    }
}
