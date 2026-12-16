package io.github.haswellcore;

import io.github.haswellcore.bootstrap.Lwjgl3ifyGlue;
import io.github.haswellcore.util.config.*;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class HaswellCoreConfigs extends YamlConfig {
    private static final int DEFAULT_SERVER_TICK_RATE = 20;
    private static final int DEFAULT_SERVER_TICK_TIME = 1000000000;

    public static final HaswellCoreConfigs configs = new HaswellCoreConfigs();

    @Comment("Dumps all materials with their corresponding id's")
    public boolean cauldron_settings_dumpMaterials = false;

    @Comment("Forces Chunk Loading on 'Provide' requests (speedup for mods that don't check if a chunk is loaded)")
    public boolean cauldron_settings_loadChunkOnRequest = true;

    @Comment("Forces Chunk Loading during Forge Server Tick events")
    public boolean cauldron_settings_loadChunkOnForgeTick = false;

    @Comment("Removes a living entity that exceeds the max bounding box size.")
    public boolean cauldron_settings_checkEntityBoundingBoxes = true;

    @Comment("Removes any entity that exceeds max speed.")
    public boolean cauldron_settings_checkEntityMaxSpeeds = false;

    @Comment("Max size of an entity's bounding box before removing it (either being too large or bugged and 'moving' too fast)")
    public int cauldron_settings_largeBoundingBoxLogSize = 1000;

    @Comment("Square of the max speed of an entity before removing it")
    public int cauldron_settings_entityMaxSpeed = 100;

    @Comment("Grace period of no-ticks before unload")
    public int cauldron_settings_chunkGCGracePeriod = 0;

    @Comment("Vanilla water source behavior - is infinite")
    public boolean cauldron_settings_infiniteWaterSource = true;

    @Comment("Lava behaves like vanilla water when source block is removed")
    public boolean cauldron_settings_flowingLavaDecay = false;

    @Comment("TNT ability to push other entities (including other TNTs)")
    public boolean cauldron_settings_allowTntPushing = true;

    @Comment("How many players will visible in the tab list (negative to use server's max players)")
    public int cauldron_settings_maxPlayersVisible = -1;

    @Comment("Allow plugins to be reloaded with /reload. WARNING - breaks with some mods. We *will not* support this!")
    public boolean plugin_settings_allowReload = false;

    @Comment("Settings migrated from spigot.yml. Values in this section take priority; a missing value continues to fall back to spigot.yml.")
    @Path("spigot")
    public Map<String, Object> spigot = new LinkedHashMap<String, Object>();

    @Comment("Settings migrated from bukkit.yml. Values in this section take priority; a missing value continues to fall back to bukkit.yml.")
    @Path("bukkit")
    public Map<String, Object> bukkit = new LinkedHashMap<String, Object>();

    @Comment("Live settings migrated from cauldron.yml. Values under cauldron.legacy take priority; a missing value continues to fall back to cauldron.yml.")
    @Path("cauldron.legacy")
    public Map<String, Object> cauldronLegacy = new LinkedHashMap<String, Object>();

    private transient boolean pluginAllowReloadKeyExplicit = false;
    private transient LegacyServerConfigMigrator.BukkitOverrideSnapshot bukkitOverrideSnapshot;

    @Comments({"Seconds between updates of each player's ping in the tab list. The default is 5 seconds; vanilla uses 30. Saved values are preserved, so set 3-5 if an existing config still says 30.",
            "The updates are spread over the interval, so a longer one sends fewer packets per tick.",
            "0 or less turns them off, and the tab list keeps the 1000ms a player joined with."})
    public int haswell_tabListPingInterval = 5;

    @Comment("Append each player's last tab-list ping in milliseconds to the player-list name sent to clients (for example, Steve 42ms). The Bukkit Player#getPlayerListName value is unchanged, but the displayed name is shortened as needed to fit Minecraft's 16-character limit; rare collisions caused by shortening get a small disambiguating marker. Disabled by default to avoid duplicating a numeric ping already drawn by a client HUD. Ping values are still sent in the normal player-list packet for clients that show them separately. Existing saved true values are preserved; set false to remove the name suffix after upgrading, or true to add it.")
    public boolean haswell_tabListPingDisplay = false;

    @Comment("Log a throttled warning (once per event class per 10s) when a mod fires a synchronous Bukkit event from a non-primary thread. Helps find mods that break protection plugins (CME, wrong allow/deny). Diagnostics only - behaviour is unchanged.")
    public boolean haswell_events_warnAsyncCalls = true;

    @Comment("Time synthetic (probe) events - events a mod marked via HaswellCoreAPI.callSyntheticEvent - in a separate Timings section 'Event (synthetic): ...' instead of the owning plugin's section. Default false: synthetic events are not timed at all, so probe spam (tens of thousands per second on modded servers) cannot drown out the Timings profiles of protection plugins.")
    public boolean haswell_events_timeSynthetic = false;

    @Comment("Absorb LoaderFix into the core: under GravitLauncher's ServerWrapper, delegate pro.gravit.* (the launcher request pipeline) and org.apache.logging.log4j.* (when the parent classpath provides it) to the parent classloader, and install a proxy for the launcher request service into the game classloader copy of Request, so the server authlib reaches the wrapper's live session-check connection. Only acts when ServerWrapper is detected on the parent classpath; never breaks the boot otherwise. Default true.")
    public boolean haswell_loaderfix_enabled = true;

    @Comment("LoaderFix: log every launcher request the bridge forwards (invoke, arguments, forwarding, return). The bridge fires on every player join, so with this on each login adds a block of lines to the console. Default false: on success the bridge stays silent, failures and the once-per-launch startup diagnostics are logged either way. Enable only while debugging the GravitLauncher connection.")
    public boolean haswell_loaderfix_verbose = false;

    @Comment("Force-recompute stale StackMapTables as the LAST class-transform step, so a Mixin/unimixins pass that only recomputes COMPUTE_MAXS cannot leave a class the split bytecode verifier rejects (VerifyError: Expecting a stackmap frame at branch target N; the textbook case is ChunkProviderServer.func_73153_a, which Dynmap reflectively scans for fields in postInit, so the server dies before Done). Measured on modern JDKs (21-25). Java 8 is unaffected - its verifier fails over to the old type-inference algorithm - so the transformer is refused on Java 8 and this stays off by default. Cost when enabled: every in-scope class is rewritten at load, which adds boot time. -Dhaswellcore.frameSafety=true|false overrides this setting.")
    public boolean haswell_asm_frameSafety = false;

    @Comment("Comma-separated prefixes: only classes whose deobfuscated name starts with one of them get their StackMapTables recomputed. The stale frames come from passes that target net.minecraft.*, so that is the default; all (or an empty value) rewrites thousands of mod classes at load for no benefit. -Dhaswellcore.frameSafety.scope=... overrides this setting.")
    public String haswell_asm_frameSafetyScope = "net.minecraft.";

    @Comment("Enable the HaswellCoreProtection API (io.github.haswellcore.api.HaswellCoreProtection): mods can then ask WorldGuard 6.1 whether a block may be broken/placed/interacted with or an entity damaged, without firing public Bukkit events. Requires WorldGuard to be installed; without it every check reports 'allowed' (vanilla behaviour). GriefPreventionPlus is not targeted. Default false.")
    public boolean haswell_protection_enabled = false;

    @Comment("Cache HaswellCoreProtection results for one tick (~50ms) per actor/block, so repeated probes of the same position within a tick cost one WorldGuard query. A region edit made mid-tick is visible at worst one tick later. Only matters when haswell_protection_enabled is true. Default false.")
    public boolean haswell_protection_cache = false;

    @Comment("Disable PermissionsEx 1.23.x update checks before the plugin loads, avoiding its external BukkitDev request. Default false: HaswellCore leaves the plugin's updater setting alone, so PermissionsEx keeps its own default (enabled). Set true here to write updater: false to plugins/PermissionsEx/config.yml. Existing HaswellCore.yml values are preserved; if this key is still true after upgrading from an older release, set it false to stop overriding PermissionsEx. If HaswellCore already wrote updater: false, set updater: true in the plugin config to restore checks. Changes take effect on the next server startup.")
    public boolean haswell_plugins_disablePermissionsExUpdater = false;

    @Comment("Check GitHub Releases for a newer stable HaswellCore version once per server start. The check runs asynchronously and only reports updates; it never downloads or installs files. Default true; set false to disable this network request. The server needs access to github.com.")
    public boolean haswell_updates_enabled = true;

    @Comment("Instead of DIM##, use the world name prescribed by the mod! Be careful with this one, could create incompatibilities with existing setups!")
    public boolean cauldron_settings_useWorldRealNames = false;

    @Comment("How many milliseconds the server must ignore before trying repeater updates")
    public int cauldron_optimization_redstoneRepeaterUpdateSpeed = -1;

    @Comment("How many milliseconds the server must ignore before trying redstone torch updates")
    public int cauldron_optimization_redstoneTorchUpdateSpeed = -1;

    @Comment("Whether to enable affinity locking. Very technical usage, recommended for dedicated hosts only. Ask on Discord or GitHub for info on how to set this up properly.")
    public boolean cauldron_optimization_affinityLocking = false;

    @Comment("Log worlds that appear to be leaking (buggy)")
    public boolean cauldron_logging_worldLeakDebug = false;

    @Comment("Log when chunks are loaded (dev)")
    public boolean cauldron_logging_chunkLoad = false;

    @Comment("Log when chunks are unloaded (dev)")
    public boolean cauldron_logging_chunkUnload = false;

    @Comment("Log when living entities are spawned (dev)")
    public boolean cauldron_logging_entitySpawn = false;

    @Comment("Log when living entities are despawned (dev)")
    public boolean cauldron_logging_entityDespawn = false;

    @Comment("Add stack traces to dev logging")
    public boolean cauldron_logging_logWithStackTraces = false;

    @Comment("Dump chunks in the event of a deadlock (helps to debug the deadlock)")
    public boolean cauldron_logging_dumpChunksOnDeadlock = false;

    @Comment("Dump the heap in the event of a deadlock (helps to debug the deadlock)")
    public boolean cauldron_logging_dumpHeapOnDeadlock = false;

    @Comment("Dump the the server thread on deadlock warning (helps to debug the deadlock)")
    public boolean cauldron_logging_dumpThreadsOnWarn = false;

    @Comment("On a deadlock (server hang), also write the FULL thread dump to a dedicated crash-reports/watchdog-threads-*.txt file, in addition to the console and latest.log. latest.log is rotated/overwritten on restart, so this file persists and is easy to attach to a bug report. It is small and only written when the server has actually hung. Default true; set false to disable.")
    public boolean cauldron_logging_dumpThreadsOnDeadlock = true;

    @Comment("Keep at most this many crash-*.txt files in crash-reports/, pruning the oldest on server start so a crash-looping server cannot fill the disk with reports. The watchdog-*.txt thread dumps are NEVER pruned (they are the durable hang evidence). Set 0 or less to disable pruning. Default 200 - far more than any healthy server accumulates.")
    public int cauldron_logging_maxCrashReports = 200;

    @Comment("Whether to log entity collision/count checks")
    public boolean cauldron_logging_entityCollisionChecks = false;

    @Comment("Whether to log entity removals due to speed")
    public boolean cauldron_logging_entitySpeedRemoval = false;

    @Comment("Number of colliding entities in one spot before logging a warning. Set to 0 to disable")
    public int cauldron_logging_largeCollisionWarnSize = 200;

    @Comment("Set true to enable debuggin user's login process")
    public boolean cauldron_logging_userLogin = false;

    @Comment("Set true to enable Java's thread contention monitoring for thread dumps")
    public boolean cauldron_debug_enableThreadContentionMonitoring = false;

    //TODO: Deprecate this option and change to something like <modid:item:meta>
    @Comment("Contains Block IDs that you want to NEVER exist in the world i.e. world anchors (just in case) (e.g. instantRemoval: 1,93,56,24)")
    public List<Integer> cauldron_protection_instantRemoval = Collections.emptyList();

    //TODO: Deprecate this option and let a plugin do the work of filtering commands.
    @Comment("Contains commands you want to block from being used in-game, you must also include command aliases (e.g. blockedCommands: /op,/deop,/stop,/restart .")
    public List<String> cauldron_protection_blockedCommands = Collections.emptyList();

    //TODO: Deprecate this option and let a plugin do the work of filtering commands.
    @Comment("Don't allow commands of the format plugin:cmd, the plugin: will be removed (recommended to keep at true)")
    public boolean cauldron_protection_noFallbackAlias = true;

    @Comment("Set the OP command to only be allowed to run in console")
    public boolean haswell_opConsoleOnly = true;

    @Comment("Log material injection event")
    public boolean haswell_logging_materialInjection = false;

    @Comment("Print the client's full mod list during the join handshake. Default false: the join line keeps only the mod count, so the console stays quiet on modded servers where the list is long. Set true while debugging client/server mod mismatches.")
    public boolean haswell_logging_clientModList = false;

    @Comment("Allow nether portals in dimensions besides overworld")
    public boolean haswell_allowNetherPortal = false;

    @Comments({"Enable Oversized Chunk to be saved",
            "What is an oversized chunk?",
            " - Oversized chunks are chunks over 1 mb (exceeding the 255 sections limit) which by default is just",
            "   discarted by vanilla mc rolling back the chunk to the previous valid disk version.",
            "Why is it enabled by default?",
            " - Oversized chunks are abused by dupers to possibly damage your server and economy, having it enabled by default",
            "   will prevent the headache of having to deal with duped items later.",
            "   It also might save some player's bases with a big applied energistics system"})
    public boolean haswell_enableOversizedChunk = true;

    @Comments({"Warn about Oversized Chunks",
            "Log in the console when an oversized chunk is saved helping you to find it later."})
    public boolean haswell_warnOversizedChunk = true;

    @Comment("Size of cached chunk")
    public int haswell_chunkCacheSize = 256;

    @Comments({"Maximum number of chunks the server streams to a single player per tick.",
            "Forge sends 5, which was also its packet size; the two are separate settings here and",
            "the default is 20, draining a join queue in a quarter of the ticks. Raising it further",
            "keeps speeding up joining and teleporting.",
            "Chunks still leave in bulk packets of at most 'spigot.world-settings.default.max-bulk-chunks' in HaswellCore.yml (legacy source: spigot.yml), so this",
            "only changes how many of those a tick may send. Keep it at 50 or below, and lower it",
            "when many players can be streaming at once: every chunk in the budget is serialized on",
            "the server thread before it leaves."})
    public int haswell_optimization_maxChunkSendsPerTick = 20;

    @Comments({"Deflate level for the bulk packets that stream chunks to players, from 0 to 9, or",
            "-1 for zlib's own default. Single chunk update packets keep a fixed level of 4.",
            "0 does not compress at all, 1 is the fastest real compression, 9 the smallest output.",
            "The cost is CPU on the netty threads and the benefit is bandwidth, so the useful answer",
            "depends on which of the two your host runs out of first. Measured on real chunk traffic,",
            "going above 4 is close to worthless - level 9 buys 10% fewer bytes for 14x the CPU - while",
            "2 gives back 45% of the CPU for 28% more bytes, which is why it is the default.",
            "At 0 a packet does not shrink, and one carrying more than 12 full chunks outgrows the",
            "2MB protocol frame and disconnects the player. A packet holds the smaller of",
            "'spigot.world-settings.default.max-bulk-chunks' in HaswellCore.yml and the setting above, so 0 is only safe while both are.",
            "Only read when a network thread starts compressing, so a change needs a restart."})
    public int haswell_optimization_chunkCompressionLevel = 2;

    @Comment("Log Material injections.")
    public boolean haswell_logging_logMaterialInjection = false;

    @Comments({"Log the plugin/caller as prefix on System.out usages, no more mysterious console usages.",
            "Be warned that looking up the caller can have a noticeable performance impact."})
    public boolean haswell_logging_logStdOutCaller = false;

    @Comment("Dump packet information whenever packet processing of a player takes too long.")
    public boolean haswell_logging_packetTimeout = false;

    @Comment("Maximum time (in milliseconds) a packet can take before getting dumped.")
    public long haswell_logging_packetTimeoutMs = 500;

    @Comment("World names where the use of modded items and blocks is disabled.")
    public List<String> haswell_protectedWorld = Collections.singletonList("spawn");

    @Comment("List of numeric item IDs for modded items that can be used in protected worlds")
    public List<Integer> haswell_protectedWorldWhitelist = Collections.emptyList();

    @Comment("Invert the protection whitelist and use it as a blacklist.")
    public boolean haswell_protectedWorldWhitelistInvert = false;

    @Comments({"Attempts to reduce console spam by removing \"useless\" logs.",
            "What is removed?",
            " - \"The mcmod.info file in modfile cannot be parsed as valid JSON. It will be ignored\" spam",
            " - FileNotFoundException when a core user list (like whitelist.json) does not exist: by default HaswellCore logs it as one short line; enable this to hide it completely."})
    public boolean haswell_logging_reduceSpam = false;

    @Comment("Sets the server max tps, it will break plugins and other things that requires a normal tickrate!")
    public int haswell_tickHandler_serverTickRate = 20;

    @Comment("Sets the server max tick time, it will break plugins and other things that requires a normal tickrate!")
    public int haswell_tickHandler_serverTickTime = 1000000000;

    @Comments({"Removes some restrictions and safety checks, we will not offer support for this setting and it may cause problems.",
            "Use it at your own risk!",
            "Currently disabled checks by this:",
            " * Server Icon max size check"})
    public boolean haswell_unsafe = false;

    @Comment("Prevents grass tick from loading Chunks!")
    public boolean haswell_noGrassChunkLoading = true;

    @Comments({
            "Command names HaswellCore must not allow to be registered.",
            "Accepted forms Examples:",
            " - 'msg'               blocks that name '/msg' no matter who owns it",
            " - 'bukkit:msg'        blocks a single owner. Owner is 'bukkit' for Bukkit's own commands",
            " - 'modid:mod_command' is that same form aimed at a mod, so mod commands can be disabled",
            " - 'essentials:msg'    is that same form aimed at a plugin, so plugin commands can be disabled",
            " - 'bukkit:*'          blocks every command of that owner, 'pluginid:*', 'modid:*' every command of that owner",
            "Blocking a command's own name also drops its aliases, while blocking an alias keeps the",
            "rest of the command. So 'bukkit:tell' removes /tell, /w and /msg, and 'bukkit:msg' removes",
            "only /msg. The 'owner:command' form stays registered either way.",
            "A plugin's own command can be blocked too, but expect that plugin to break without it."
    })
    public List<String> haswell_commands_unregister = Collections.emptyList();

    @Comment("Let timings be turned on since the server statup!")
    public boolean timings_enabledSinceServerStartup = false;

    @Comment("Make timings Verbose! (http://tinyurl.com/wtf-is-verbose)")
    public boolean timings_verbose = false;

    @Comment("Make timings Utra-Verbose! (Needs 'timings_verbose=true') This can cause LAG, and depending on how many tiles loaded on your server, will not even work! Don't use always!")
    public boolean timings_ultraverbose_enabled = false;

    @Comment("Only tiles that cost more than this limiar of time in nano-seconds will be sent to timings paste. One tick has 50000 nano-seconds, so 2500 means 5% o the tick!")
    public int timings_ultraverbose_limiar = 2500;

    public boolean timings_serverNamePrivacy = false;

    public List<String> timings_hiddenConfigEntries = Arrays.asList("database", "settings.bungeecord-addresses");

    public int timings_historyInterval = 300;

    public int timings_historyLength = 3600;

    public String timings_serverName = "HaswellCore Server";

    @Comment("Enums to make extensible at runtime")
    public List<String> lwjgl3ify_extensibleEnums = new ArrayList<>(Arrays.asList(Lwjgl3ifyGlue.DEFAULT_EXTENSIBLE_ENUMS));

    private HaswellCoreConfigs() {
        CONFIG_FILE = new File("HaswellCore.yml");
        CONFIG_MODE = ConfigMode.PATH_BY_UNDERSCORE;

        // HaswellCore: the config was called Haswell.yml before the v18 rename. Copy the old
        // file over so existing servers keep every setting they had; the old file stays put.
        File legacyConfig = new File("Haswell.yml");
        if (!CONFIG_FILE.exists() && legacyConfig.isFile()) {
            try {
                Files.copy(legacyConfig.toPath(), CONFIG_FILE.toPath());
                System.out.println("[HaswellCore] Copied Haswell.yml to HaswellCore.yml; the old file was left untouched.");
            } catch (Exception e) {
                System.out.println("[HaswellCore] Could not copy Haswell.yml to HaswellCore.yml: " + e.getMessage());
            }
        }

        try {
            init();
            validateTickSettings();
            save(); //Update old configs.
        } catch (InvalidConfigurationException e) {
            e.printStackTrace();
        }
    }

    /**
     * v64: the four settings that lived under the legacy {@code thermos:} config section moved to
     * {@code haswell:} - the Thermos-era prefix is being phased out. An old HaswellCore.yml still
     * carries {@code thermos.*} keys, which no field maps to any more: without a migration they
     * would trip warnUnknownKeys() on every start and their values would be lost. This runs after
     * the YAML is parsed but before fields are filled, so it copies each old key to its new
     * {@code haswell.*} path (only when the new path is absent, so an admin's explicit value wins
     * over the new default) and then drops the whole {@code thermos} section. Idempotent: a config
     * that already uses {@code haswell.*} has no {@code thermos} section and is left untouched.
     */
    @Override
    public void update(ConfigSection section) {
        pluginAllowReloadKeyExplicit = section != null && section.has("plugin.settings.allowReload");
        if (!pluginAllowReloadKeyExplicit) {
            plugin_settings_allowReload = false;
        }
        if (section == null || !section.has("thermos")) {
            return;
        }
        boolean migrated = false;
        migrated |= migrateLegacyThermosKey(section, "opConsoleOnly");
        migrated |= migrateLegacyThermosKey(section, "logging.materialInjection");
        migrated |= migrateLegacyThermosKey(section, "logging.clientModList");
        migrated |= migrateLegacyThermosKey(section, "allowNetherPortal");
        // The thermos: section maps to no field now - remove it so its stale keys neither warn
        // as unknown nor linger in the rewritten file.
        section.remove("thermos");
        if (migrated) {
            System.out.println("[HaswellCore] Migrated legacy thermos: config keys to haswell:.");
        }
    }

    /**
     * Copies one {@code thermos.<subPath>} value to {@code haswell.<subPath>} when the old key is
     * present and the new one is not. Returns true when a value was copied.
     */
    private static boolean migrateLegacyThermosKey(ConfigSection section, String subPath) {
        String legacyPath = "thermos." + subPath;
        String modernPath = "haswell." + subPath;
        if (!section.has(legacyPath) || section.has(modernPath)) {
            return false;
        }
        Object value = section.get(legacyPath);
        if (value == null) {
            return false;
        }
        section.set(modernPath, value);
        return true;
    }

    /** Imports active Spigot settings and persists only the new HaswellCore section. */
    public synchronized int migrateSpigotSettings(File legacyFile) {
        Map<String, Object> legacy = loadLegacySettings(legacyFile, "spigot.yml");
        if (legacy == null) {
            return 0;
        }
        int copied = LegacyServerConfigMigrator.migrateSpigot(spigot, legacy);
        saveIfMigrated(copied, "spigot.yml");
        return copied;
    }

    /** Imports active Bukkit settings from the actual file selected by --bukkit-settings. */
    public synchronized int migrateBukkitSettings(File legacyFile) {
        Map<String, Object> legacy = loadLegacySettings(legacyFile, "bukkit.yml");
        if (legacy == null) {
            return 0;
        }
        int copied = LegacyServerConfigMigrator.migrateBukkit(bukkit, legacy);
        saveIfMigrated(copied, "bukkit.yml");
        return copied;
    }

    /** Applies the migrated Bukkit values to the live configuration and tracks them for safe saves. */
    public void applyBukkitSettings(org.bukkit.configuration.file.YamlConfiguration configuration) {
        bukkitOverrideSnapshot = LegacyServerConfigMigrator.applyBukkitOverrides(configuration, bukkit);
    }

    /** Saves normal Bukkit edits without persisting HaswellCore overrides into bukkit.yml. */
    public void saveBukkitSettings(org.bukkit.configuration.file.YamlConfiguration configuration, File file)
            throws java.io.IOException {
        LegacyServerConfigMigrator.saveBukkitConfiguration(configuration, file, bukkitOverrideSnapshot);
    }

    /** Imports live Cauldron settings and maps the old /reload key to its typed HaswellCore setting. */
    public synchronized int migrateCauldronSettings(File legacyFile) {
        Map<String, Object> legacy = loadLegacySettings(legacyFile, "cauldron.yml");
        if (legacy == null) {
            return 0;
        }

        int copied = LegacyServerConfigMigrator.migrateCauldron(cauldronLegacy, legacy);
        boolean changed = copied > 0;
        Object oldReloadValue = LegacyServerConfigMigrator.getPath(legacy, "plugin-settings.allow-reload");
        Boolean legacyReload = oldReloadValue instanceof Boolean ? (Boolean) oldReloadValue
            : oldReloadValue instanceof String
                ? org.apache.commons.lang.BooleanUtils.toBooleanObject((String) oldReloadValue)
                : null;
        boolean resolvedReload = LegacyServerConfigMigrator.resolvePluginReload(
            plugin_settings_allowReload, pluginAllowReloadKeyExplicit, legacyReload);
        if (resolvedReload != plugin_settings_allowReload) {
            plugin_settings_allowReload = resolvedReload;
            changed = true;
            copied++;
        }
        if (legacyReload != null && !pluginAllowReloadKeyExplicit) {
            pluginAllowReloadKeyExplicit = true;
            changed = true;
        }

        if (changed) {
            save();
            if (copied > 0) {
                System.out.println("[HaswellCore] Migrated " + copied + " live cauldron.yml setting(s) to HaswellCore.yml.");
            }
        }
        // Saving adds the typed setting to a fresh config even if cauldron.yml had no value.
        pluginAllowReloadKeyExplicit = true;
        return copied;
    }

    /** Returns a migrated Spigot setting, or null when it is absent in HaswellCore.yml. */
    public Object getMigratedSpigotValue(String path) {
        return LegacyServerConfigMigrator.getPath(spigot, path);
    }

    /** World-specific Spigot value wins over the migrated default-world value. */
    public Object getMigratedSpigotWorldValue(String worldName, String path) {
        Map<String, Object> worldSettings = LegacyServerConfigMigrator.asMap(spigot.get("world-settings"));
        return LegacyServerConfigMigrator.getWorldValue(worldSettings, worldName, path, false);
    }

    /** Returns an explicitly stored migrated Cauldron value, or null for legacy fallback. */
    public Object getMigratedCauldronValue(String path) {
        return LegacyServerConfigMigrator.getCauldronValue(cauldronLegacy, path);
    }

    /** World-specific Cauldron values take priority over the migrated default-world value. */
    public Object getMigratedCauldronWorldValue(String worldName, String path) {
        Map<String, Object> worlds = LegacyServerConfigMigrator.asMap(cauldronLegacy.get("world-settings"));
        return LegacyServerConfigMigrator.getWorldValue(worlds, worldName, path, true);
    }

    /** An explicit new value, including false, wins; otherwise retain the legacy Cauldron fallback. */
    public boolean isPluginReloadAllowed(boolean legacyValue) {
        return LegacyServerConfigMigrator.resolvePluginReload(
            plugin_settings_allowReload, pluginAllowReloadKeyExplicit, legacyValue);
    }

    private Map<String, Object> loadLegacySettings(File file, String label) {
        try {
            return LegacyServerConfigMigrator.load(file);
        } catch (Exception e) {
            System.out.println("[HaswellCore] Could not read " + label + " for migration: " + e.getMessage());
            return null;
        }
    }

    private void saveIfMigrated(int copied, String source) {
        if (copied > 0) {
            save();
            System.out.println("[HaswellCore] Migrated " + copied + " live setting(s) from " + source + " to HaswellCore.yml.");
        }
    }

    public void save() {
        try {
            super.save();
        } catch (InvalidConfigurationException e) {
            e.printStackTrace();
        }
    }

    /**
     * Restores the safe defaults if the configured rate would cause division by zero or a
     * zero/negative tick interval. Returns true when the configuration was changed.
     */
    private boolean validateTickSettings() {
        int tickRate = haswell_tickHandler_serverTickRate;
        int tickTime = haswell_tickHandler_serverTickTime;
        if (tickRate > 0 && tickTime > 0 && tickTime / tickRate > 0) {
            return false;
        }

        System.err.println("[HaswellCore] Invalid server tick settings (rate=" + tickRate +
                ", time=" + tickTime + "); restoring the defaults (20 TPS, 1000000000 ns).");
        haswell_tickHandler_serverTickRate = DEFAULT_SERVER_TICK_RATE;
        haswell_tickHandler_serverTickTime = DEFAULT_SERVER_TICK_TIME;
        return true;
    }

    public int getTickTime() {
        validateTickSettings();
        return haswell_tickHandler_serverTickTime / haswell_tickHandler_serverTickRate;
    }

    @Override
    public void reload() {
        try {
            super.load();
            if (validateTickSettings()) {
                save();
            }
        } catch (InvalidConfigurationException e) {
            e.printStackTrace();
        }
    }
}
