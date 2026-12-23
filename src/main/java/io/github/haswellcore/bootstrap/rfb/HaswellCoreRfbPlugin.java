package io.github.haswellcore.bootstrap.rfb;

import com.gtnewhorizons.retrofuturabootstrap.api.PluginContext;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbClassTransformer;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbPlugin;
import io.github.haswellcore.bootstrap.DeferredLibraries;
import io.github.haswellcore.bootstrap.HaswellCoreConsoleStream;
import io.github.haswellcore.bootstrap.HaswellCoreServerMainHook;
import io.github.haswellcore.bootstrap.Lwjgl3ifyIntegration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class HaswellCoreRfbPlugin implements RfbPlugin {
    @Override
    public void onConstruction(@NotNull PluginContext ctx) {
        // The early RFB plugin emits console output before FML reaches ServerLaunchWrapper.main.
        // Load inject.properties first so the first translated line sees the configured langdir.
        HaswellCoreServerMainHook.loadInjectProperties();
        HaswellCoreConsoleStream.install();
        nameLaunchThreadMain();
        Lwjgl3ifyIntegration.registerExtensibleEnums();
        DeferredLibraries.attachSupported();
    }

    /**
     * Names the thread that runs the whole RFB/LaunchWrapper launch {@code main}, so UniMixins'
     * {@code MixinServiceLaunchWrapper} heuristics evaluate the way they were designed to (HANDOFF
     * Issue 1).
     *
     * <p>{@code findInStackTrace("net.minecraft.launchwrapper.Launch", "launch")} returns 0 for any
     * thread not named {@code main}, and {@code init()} logs the false
     * "MixinBootstrap.doInit() called during a tweak constructor!" ERROR when that result is
     * {@code < 4}. GravitLauncher's ServerWrapper invokes the server from one of its own worker
     * threads, so on every boot the check tripped even though the call site is the normal
     * production path. RFB is explicitly built for a {@code main}-named launch: its
     * {@code Launch.launch} keeps the {@code rfb$realLaunch} delegation on line 35 under the
     * comment "Hack for mixin line-number-based stacktrace detection, the line number of the
     * realLaunch() call has to be less than 132" (Launch.java:31-35). With the thread named
     * {@code main} the same frame reports 35: {@code 35 >= 4} - the ERROR never fires, and
     * {@code 35 <= 132} - {@code getInitialPhase()} still returns {@code PREINIT}, exactly the
     * phase the launch has today (0 also maps to PREINIT), so no mixin behaviour changes.</p>
     *
     * <p>This runs from RFB's {@code PluginLoader.initializePlugins()} (Launch.java:197), inside
     * {@code rfb$realLaunch} and before the tweaker loop constructs {@code MixinTweaker} - i.e.
     * provably on the same thread, before the heuristic is evaluated, on every platform (on macOS
     * RFB's first-thread dance renames its spawn thread "RFB-Main" and runs this plugin on it).
     * Renaming is cosmetic: nothing in ServerWrapper, RFB, Forge, Bukkit or UniMixins keys off
     * thread names except this one heuristic (verified by source scan), and the JVM does not treat
     * the name specially.</p>
     */
    private static void nameLaunchThreadMain() {
        try {
            final Thread current = Thread.currentThread();
            if (!"main".equals(current.getName())) {
                current.setName("main");
            }
        } catch (Throwable renamingUnavailable) {
            // Never fail the boot over a thread name; the console-level ConsoleNoiseFilter
            // remains as the fallback layer for the doInit() ERROR.
        }
    }

    @Override
    public @Nullable RfbClassTransformer @Nullable [] makeTransformers() {
        return new RfbClassTransformer[]{
                new JoptSimpleCompatTransformer(),
                new HodgepodgeBukkitProbeTransformer(),
                new CoFHDeobfuscationProbeTransformer(),
                new NeiLoginStateTransformer(),
        };
    }
}
