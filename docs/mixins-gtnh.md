# Mixin mods on HaswellCore (GTNH stack): UniMixins, GTNHLib, Hodgepodge

Russian version: [mixins-gtnh.ru.md](mixins-gtnh.ru.md).

HaswellCore stays out of the mixin stack: the core adds no loader exceptions for
`org.spongepowered.asm.*`, does not touch the FML tweaker chain and does not filter the
mod list. GTNH mods therefore run on the core exactly as they do on vanilla Forge 1614.
Below are the install rules that actually affect startup, plus what to look for in the
log.

## Install rules (these matter most)

1. **Put `+unimixins-all-1.7.10-0.3.2.jar` in `mods/` under a name starting with `+`.**
   UniMixins requires its jar to come first in alphabetical sort order (mods carrying
   mixins must not be discovered before the loader itself). If renaming the jar breaks
   anything, the prefix can be swapped for `!`.
   **When running through ServerWrapper (GravitLauncher) and the plus sign misbehaves:**
   `libraries/` and `mods/` file names go through `UnsafeFilenameComparator`, so UniMixins
   may end up sorting after a mixin-carrying mod - rename the jar to
   `!unimixins-all-1.7.10-0.3.2.jar` (the exclamation mark sorts before everything).
2. **Do not place other mixin loaders next to it**: separate `gtnhmixins`,
   `spongemixins`, `mixinbooterlegacy`, `grimoire`, `gasstation` jars together with
   `unimixins-all` produce duplicate mod sources and a startup crash. `unimixins-all`
   already bundles them.
3. **Hodgepodge, Angelica, ArchaicFix and other GTNH mods depend on UniMixins** - they
   need `unimixins-all` itself (or the module set), not an old standalone loader.
   Hodgepodge 2.7.x officially requires UniMixins 0.1.14+ and GTNHLib 0.2.2+; the
   0.3.2 generation covers both.
4. **GTNHLib 0.12.13** is an ordinary library mod; drop it in `mods/` with the rest, it
   needs no separate configuration. Keep it from the same build generation as UniMixins
   (0.3.2 <-> 0.12.x), as in the GTNH packs.
5. Client side: if a mod has a client component (Angelica etc.), the client must carry
   the same `+unimixins-all` + mod pair; otherwise FML kicks honestly at handshake (the
   "Client attempting to join with N mods" line shows only the count - the full list of
   client mods is toggled in `HaswellCore.yml` via
   `thermos.logging.clientModList: true`).
6. **lwjgl3ify is not needed on a dedicated server and must not sit in `mods/`** - it is a
   client-side layer (Java 17 + LWJGL 3). HaswellCore picks it up reflectively only when
   the mod is actually present; its absence on the server is normal, not an error.

## What to check in the log on the first boot with these mods

* `Forge Mod Loader has identified N mods to load` - N grows by the UniMixins sources
  (it provides several mod sources: `unimixins`, `unimixins-mixin`, `unimixins-compat`,
  `mixingasm`, `spongemixins`, `mixinbooterlegacy`, `gtnhmixins`, `mixinextras`);
* no `Duplicate mods` / `Failed to discover` - if they appear, a second mixin loader is
  present (rule 2);
* no `org.spongepowered.asm` lines inside the HaswellCore loader blocks - the core does
  not touch them;
* no "Attempted to load class ... for invalid side SERVER" (SideTransformer) - the
  classic crash of client-side mod code on a dedicated server; Hodgepodge does not
  cause it (it is server-safe), while a stray client-only mod in `mods/` does. Find the
  culprit in the stack trace, not in the obfuscated class name;
* player joins: the LoaderFix block stays silent by default (its "LoaderFix: ..." line
  appears only when a Gravit installation is visible - under ServerWrapper it is, and
  that is normal; it never affects joins);
* UniMixins/Hodgepodge tweakers start in the common FML order - the core does not filter
  the tweaker chain, and the lwjgl3ify transformers (com.sun/javax/...) activate only
  when lwjgl3ify itself is present.

## What the core does and does not do

* HaswellCore's loader exceptions cover only `pro.gravit.*` and
  `org.apache.logging.log4j.*` - mixin classes are transformed the standard way;
* the FML tweaker chain (`ServerLaunchWrapper`) is not filtered: UniMixins tweakers and
  coremods run in the common order;
* `HaswellCoreProtection` (the WorldGuard probe API) is disabled by default and has no
  bearing on the mixin stack;
* if a mod module uses the SpongePowered/Fabric/GTNH mixin fork **without** UniMixins'
  `compat` module, Forge may fail to detect it - the UniMixins docs then call for
  `-Dunimixins.compat.hackClasspathModDiscovery=true`; on the `+unimixins-all` + GTNH-mod
  combination this is usually not needed.
* on Java 9+ a Mixin pack can die with `VerifyError: Expecting a stackmap frame at branch
  target N` - a COMPUTE_MAXS-only pass leaves stale StackMapTables and the split verifier
  rejects the class (Java 8 is unaffected: its verifier fails over to type-inference). The
  `haswell.asm.frameSafety` transformer repairs it and is **off** by default; see
  [asm-frame-safety.md](asm-frame-safety.md).
## Crash on v60 with Hodgepodge 2.8.19 — fixed in v61

Hodgepodge's `MixinRegionFile_FastChunkCompression` uses `@Redirect(at=@At(value="NEW",
target="Ljava/util/zip/DeflaterOutputStream;"))` and expects the vanilla
single-argument `new DeflaterOutputStream(OutputStream)` call inside
`RegionFile.getChunkDataOutputStream`. Core patch #177 had replaced it with the
two-argument `(OutputStream, Deflater)` call, so the mixin failed with
`InvalidInjectionException`, the `RegionFile` transformation broke and the first
chunk load crashed with `NoClassDefFoundError`.

Since v61 `getChunkDataOutputStream` always contains exactly one single-argument
`NEW DeflaterOutputStream` (the mixin's target). With Hodgepodge present that branch
runs and deflater pooling is delegated to Hodgepodge; without Hodgepodge our own
`ThreadLocal<Deflater>` pooling runs via the `haswellPooledDeflaterStream` helper -
the two-argument constructor call lives in a separate method the mixin never sees.

Retest result (v61, confirmed by a real server log on 2026-12-04): no
`InvalidInjectionException` / `Mixin apply for mod hodgepodge_2 failed`, no
`NoClassDefFoundError: ...RegionFile`, the server reached "Done (1,552s)", a player
joined, and the world unloaded and saved cleanly. Hodgepodge 2.8.19 + GTNHLib
0.12.14 + UniMixins 0.3.2 all work on the core.

## GTNH stack console messages on HaswellCore: causes and statuses

A line-by-line breakdown of everything visible when starting with `+unimixins-all` +
GTNHLib + Hodgepodge. Honest statuses: what the core fixes, what is harmless
third-party cosmetics, and what can only be fixed upstream.

### Fixed in the core

* CoFHCore startup failure `Could not find packaged.srg or joined.srg` / `Failed to select
  mappings directory` - its `cofh.asm.LoadingPlugin` uses the presence of
  `net.minecraft.world.World` in `LaunchClassLoader` as a development-environment probe, then
  starts a Gradle-only MCP remapper when the probe succeeds. HaswellCore now publishes Forge's
  environment decision before discovering coremods and, for the exact CoFH probe bytecode, routes
  the lookup through a compatibility helper: when Forge says runtime deobfuscation is enabled, the
  helper returns `null` and CoFH skips its development-only mappings search; in a deobfuscated
  workspace or when Forge's decision is unavailable, the original class lookup is preserved. The
  RFB transformer is intentionally pattern-specific and logs when it applies; if CoFH changes
  the probe, it leaves the class untouched.
* `SLF4J: Failed to load class "org.slf4j.impl.StaticLoggerBinder"` (3 lines) -
  **fixed in v62**. Cause: ServerWrapper runs against slf4j-api but has no binding
  (the published slf4j-api artifact contains no `org/slf4j/impl` classes at all, and
  ServerWrapper's fat jar excludes `org/slf4j/**` on purpose). Without a binding
  every slf4j call from the wrapper and its libraries was silently dropped.
  HaswellCore runs on the same class path (`java -cp ServerWrapper.jar:HaswellCore-...jar`),
  so since v62 the core ships its own `org.slf4j.impl.StaticLoggerBinder` (shaped
  after the official slf4j-jdk14 binding) that routes slf4j logging to
  java.util.logging. The warning disappears and the wrapper's logs are no longer lost.

### Harmless third-party cosmetics (fixed locally where possible)

* `[ERROR] MixinBootstrap.doInit() called during a tweak constructor!` - a heuristic
  inside Mixin itself (MixinServiceLaunchWrapper.init): `findInStackTrace` returns 0
  for any thread not named `main`, and the `0 < 4` condition logs the ERROR.
  GravitLauncher invokes the server from one of its worker threads, so the line
  appeared on every boot (the same ERROR shows up in plain vanilla Forge dev
  launches with the `Client thread`). Initialisation itself is fully normal (see the
  `SpongePowered MIXIN Subsystem ...` and `Initialised Mixin FML Remapper Adapter`
  lines right after). **Really fixed since v66:** RFB is designed for a
  `main`-named launch - its `Launch.java` keeps the `rfb$realLaunch` delegation on
  line 35 under the explicit comment "Hack for mixin line-number-based stacktrace
  detection, the line number of the realLaunch() call has to be less than 132"
  (Launch.java:31-35). The HaswellCore RFB plugin renames the launch thread to
  `main` in `onConstruction` (which runs inside `rfb$realLaunch`, before the
  tweaker-construction loop, at Launch.java:197), and the heuristic then evaluates
  as designed: `35 >= 4` - no ERROR; `35 <= 132` - the mixin startup phase stays
  `PREINIT`, exactly what it was before (0 also maps to `PREINIT`), so no mixin
  behaviour changes at all. No risk: the single thread-name check in the whole
  stack (UniMixins, RFB, ServerWrapper, Forge, Bukkit) is this very heuristic.
  `ConsoleNoiseFilter` (v65) stays as a safety net for exotic launchers; on a
  normal boot it now drops nothing. A ready-to-file issue text lives in
  [docs/HANDOFF-upstream-issues.md](HANDOFF-upstream-issues.md) (the sandbox GitHub token cannot open issues on other repos; an upstream fix is still wanted - it repairs the heuristic for every launcher, not just HaswellCore).
* `Thermos/Bukkit detected; This is an unsupported configuration` + `Using
  org.bukkit.craftbukkit.v1_7_R4.CraftServer for CraftServer Package` - Hodgepodge's
  `HodgepodgeCore` constructor probes `Launch.classLoader.getClassBytes("org.bukkit.World")`
  and prints the four-line "unsupported configuration" banner when it hits. For
  HaswellCore that is a guaranteed false alarm: the core IS the Bukkit/Forge hybrid
  (the probe can never come back empty), Hodgepodge has no config to disable it,
  and Hodgepodge itself ships dedicated Thermos/Bukkit mixins
  (`MixinWorldServer_SimulationDistanceThermosFix`, `MixinWorld_BukkitSpawnReason`,
  `MixinChunkProviderServer_EntityGuard_Bukkit`, `ThermosFurnaceSledgeHammer`) - it
  does support hybrids in practice. The CraftServer class shown is the correct one
  for the core (`v1_7_R4`), so there is nothing to update in any config file.
  **Really fixed since v66:** the `HodgepodgeBukkitProbeTransformer` RFB transformer
  rewrites the probe in `HodgepodgeCore`'s constructor bytecode to a constant
  `null` at class-load time (GETSTATIC + LDC + INVOKEVIRTUAL -> ACONST_NULL; same
  net stack effect, no locals or branch targets touched), so the banner block is
  physically unreachable - whatever the message text and config. The second probe
  in the same constructor (CoFH detection) is not matched: the class name, the
  `Launch.classLoader` field and the `"org.bukkit.World"` string are all verified.
  If an upstream release restructures the probe, the transformer silently passes
  the class through - and the `ConsoleNoiseFilter` (v65, console-level only;
  `logs/latest.log` always keeps the lines) remains as the safety net. When the
  transformer fires, an INFO line "[HaswellCore] Patched HodgepodgeCore's org.bukkit.World
  probe; its constructor will skip the false-positive Bukkit warning branch." is logged.
  It confirms only this probe was rewritten; it does not rule out warnings from another class
  or classloader. If a Bukkit warning remains, identify its logger/source and exact text before
  extending any filter. ConsoleNoiseFilter never suppresses lines tagged "[HaswellCore]".
  A ready-to-file issue text lives in [docs/HANDOFF-upstream-issues.md](HANDOFF-upstream-issues.md)
  (Issue 4 - the sandbox GitHub token cannot open issues on other repos).
* `Duplicate tweaker class org.spongepowered.asm.launch.MixinTweaker` (x2) - the
  TweakClass is declared in the manifests of all three stack jars (unimixins,
  GTNHLib, Hodgepodge) - upstream does this so each jar also works standalone. Each
  declaration used to reach the launchwrapper `TweakClasses` queue through
  `FMLTweaker.injectCascadingTweak` as a plain `add()`, queuing the class three
  times; RFB (RetroFuturaBootstrap) de-duplicates tweakers but logs a warning for
  every repeat. The core now queues each distinct tweaker once (patch
  `FMLTweaker.java.patch`: `injectCascadingTweak` adds only when the class is not
  already queued), so a single MixinTweaker is queued and constructed
  (`+unimixins` sorts first) and the warning no longer appears.
* `@Mixin target net/minecraftforge/common/ForgeVersion$1 was not found` - the
  Hodgepodge mixin `MixinForgeVersion_FixUpdateCheck` fixes the Forge update-check
  URL (http -> https) by rewriting the `new URL(String)` argument inside the
  anonymous thread `ForgeVersion$1`. The `ForgeVersion.java.patch` used to delete
  that anonymous class entirely (the update check is pointless: the domain
  files.minecraftforge.net has been dead for years), so the mixin found no target
  and logged two WARN lines "target not found, skipped". The patch now keeps the
  anonymous class `ForgeVersion$1` and the `new URL(String)` call inside its
  `run()`, but makes the check a no-op: the thread is never started (`.start()`
  removed), no request to the dead domain is ever made, and the status is set to
  `UP_TO_DATE` right away. Hodgepodge's mixin applies normally, the WARN lines are
  gone, and the update check stays disabled.
* `[ERROR] Unable to find team for player <uuid> (<name>)` - on player login GTNHLib
  calls `getOrCreateTeam`, which first runs `getTeamByPlayer`; on the normal
  "player has no team yet" path (first login) that query logs an ERROR and returns
  null, and then the team is created and sync proceeds normally. This is a
  log-level bug in GTNHLib (a @Nullable query should not log ERROR): the player
  does get a team, login succeeds, no data is lost. **As of v78 the core suppresses
  this message at the console layer** (`ConsoleNoiseFilter`, HANDOFF Issue 2) - it
  no longer appears in the console/wrapper log; `logs/latest.log` still receives the
  line (full diagnostics). A ready-to-file issue text lives in the same file.
* `This world was saved by mod ... version X, but now version Y` - normal INFO after
  a core/mod update.

### Core identity: migrating away from Thermos/Bukkit step by step

HaswellCore is a fork of Crucible, and Crucible is a fork of Thermos; core identity
strings are gradually moving to HaswellCore while the compatibility shims
(`thermos.*` classes, `org.bukkit.*` API, legacy manifest attributes) stay, because
old mods and plugins rely on them - for example GTNHLib enables its brigadier
command wrapper by finding `thermos.ThermosRemapper`, which is a feature we must
keep, not a mislabel. Since v62: `HaswellCore-*` manifest attributes mirror the
legacy `Thermos-*` ones (new code should read HaswellCore-*), and the `[Thermos]`
prefix in config-class messages became `[HaswellCore]`.
