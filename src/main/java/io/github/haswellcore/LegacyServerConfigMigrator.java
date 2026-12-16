package io.github.haswellcore;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Copies settings with active runtime consumers from the old server YAML files into the matching
 * HaswellCore sections. Migration never deletes legacy files or source keys; normal server config
 * owners retain their existing save behavior, with HaswellCore Bukkit overrides kept out of saves.
 */
public final class LegacyServerConfigMigrator {
    private static final String[] SPIGOT_GLOBAL_PATHS = {
        "settings.netty-threads",
        "settings.timeout-time",
        "settings.restart-on-crash",
        "settings.restart-script",
        "settings.fullMatchRate",
        "settings.player-shuffle",
        "settings.bungeecord",
        "commands.log",
        "commands.tab-complete",
        "messages.restart",
        "messages.whitelist",
        "messages.unknown-command",
        "messages.server-full",
        "messages.outdated-client",
        "messages.outdated-server"
    };

    /** Active SpigotWorldConfig settings; version fields and obsolete anti-xray.blocks are omitted. */
    private static final String[] SPIGOT_WORLD_PATHS = {
        "verbose",
        "chunks-per-tick",
        "clear-tick-list",
        "growth.cactus-modifier",
        "growth.cane-modifier",
        "growth.melon-modifier",
        "growth.mushroom-modifier",
        "growth.pumpkin-modifier",
        "growth.sapling-modifier",
        "growth.wheat-modifier",
        "merge-radius.item",
        "merge-radius.exp",
        "view-distance",
        "mob-spawn-range",
        "entity-activation-range.animals",
        "entity-activation-range.monsters",
        "entity-activation-range.misc",
        "entity-tracking-range.players",
        "entity-tracking-range.animals",
        "entity-tracking-range.monsters",
        "entity-tracking-range.misc",
        "entity-tracking-range.other",
        "ticks-per.hopper-transfer",
        "ticks-per.hopper-check",
        "random-light-updates",
        "save-structure-info",
        "item-despawn-rate",
        "arrow-despawn-rate",
        "anti-xray.enabled",
        "anti-xray.engine-mode",
        "anti-xray.hide-blocks",
        "anti-xray.replace-blocks",
        "zombie-aggressive-towards-villager",
        "nerf-spawner-mobs",
        "enable-zombie-pigmen-portal-spawns",
        "max-bulk-chunks",
        "max-entity-collisions",
        "max-tick-time.tile",
        "max-tick-time.entity",
        "max-tnt-per-tick",
        "use-async-lighting"
    };

    /** Live bukkit.yml values. Aliases and spawn-radius have separate migrations. */
    private static final String[] BUKKIT_PATHS = {
        "settings.allow-end",
        "settings.warn-on-overload",
        "settings.permissions-file",
        "settings.update-folder",
        "settings.ping-packet-limit",
        "settings.use-exact-login-location",
        "settings.plugin-profiling",
        "settings.connection-throttle",
        "settings.query-plugins",
        "settings.deprecated-verbose",
        "settings.shutdown-message",
        "settings.world-container",
        "spawn-limits.monsters",
        "spawn-limits.animals",
        "spawn-limits.water-animals",
        "spawn-limits.ambient",
        "chunk-gc.period-in-ticks",
        "chunk-gc.load-threshold",
        "ticks-per.animal-spawns",
        "ticks-per.monster-spawns",
        "ticks-per.autosave",
        "database.username",
        "database.isolation",
        "database.driver",
        "database.password",
        "database.url"
    };

    private static final String[] BUKKIT_WORLD_TYPE_PATHS = {"enabled"};
    private static final String[] BUKKIT_WORLD_PATHS = {"generator"};

    /**
     * These are the live options read by PluginClassLoader. remap-plugin-file is intentionally
     * excluded: it is declared in CauldronConfig but has no runtime consumer.
     */
    private static final String[] CAULDRON_PLUGIN_PATHS = {
        "custom-class-loader",
        "debug",
        "remap-nms-v1_7_R4",
        "remap-nms-v1_7_R3",
        "remap-nms-v1_7_R1",
        "remap-nms-v1_6_R3",
        "remap-nms-v1_5_R3",
        "remap-nms-pre",
        "remap-obc-v1_7_R4",
        "remap-obc-v1_7_R3",
        "remap-obc-v1_7_R1",
        "remap-obc-v1_6_R3",
        "remap-obc-v1_5_R3",
        "remap-obc-pre",
        "global-inheritance",
        "plugin-inheritance",
        "remap-reflect-field",
        "remap-reflect-class",
        "remap-allow-future",
        "remap-guava",
        "rfb-transformers",
        "lw-transformers",
        "plugin-transformers"
    };

    private static final String[] CAULDRON_WORLD_ENVIRONMENT_PATHS = {"enabled", "keep-world-loaded"};
    private static final String[] CAULDRON_WORLD_PATHS = {"entity-despawn-immediate"};

    private LegacyServerConfigMigrator() {
    }

    /** Loads a YAML file as ordinary nested maps/lists. A missing file is an empty map. */
    public static Map<String, Object> load(File file) throws IOException, InvalidConfigurationException {
        if (file == null || !file.isFile()) {
            return new LinkedHashMap<String, Object>();
        }

        YamlConfiguration yaml = new YamlConfiguration();
        // Bukkit treats dots in map keys as path separators while building ConfigurationSections.
        // Use a separator that cannot occur in the YAML keys so world/plugin names containing dots
        // remain one literal key in the migration map.
        yaml.options().pathSeparator(Character.MIN_VALUE);
        yaml.load(file);
        return copySection(yaml);
    }

    /** Copies active global and per-world Spigot settings that are not already in HaswellCore. */
    public static int migrateSpigot(Map<String, Object> target, Map<String, Object> legacy) {
        requireTarget(target);
        int copied = copyPaths(target, legacy, SPIGOT_GLOBAL_PATHS);
        copied += copyDynamicWorldSettings(target, legacy, "world-settings", SPIGOT_WORLD_PATHS);
        return copied;
    }

    /** Copies live Bukkit settings while leaving aliases, spawn-radius and the unused enabled flag alone. */
    public static int migrateBukkit(Map<String, Object> target, Map<String, Object> legacy) {
        requireTarget(target);
        int copied = copyPaths(target, legacy, BUKKIT_PATHS);
        copied += copyDynamicWorldSettings(target, legacy, "world-settings", BUKKIT_WORLD_TYPE_PATHS);
        copied += copyDynamicWorldSettings(target, legacy, "worlds", BUKKIT_WORLD_PATHS);
        return copied;
    }

    /** Copies the live Cauldron settings still stored in cauldron.yml (except the legacy /reload key). */
    public static int migrateCauldron(Map<String, Object> target, Map<String, Object> legacy) {
        requireTarget(target);
        int copied = copyCauldronPluginSettings(target, legacy);
        copied += copyDynamicWorldSettings(target, legacy, "world-environment-settings",
            CAULDRON_WORLD_ENVIRONMENT_PATHS);
        copied += copyDynamicWorldSettings(target, legacy, "world-settings", CAULDRON_WORLD_PATHS);

        for (Map.Entry<String, Object> entry : legacy.entrySet()) {
            String key = String.valueOf(entry.getKey());
            // World-generator names are dynamic top-level YAML keys and can contain dots. Treat
            // them as literal map keys rather than feeding them through the dotted-path helper.
            if (key.startsWith("worldgen-") && key.length() > "worldgen-".length()
                && !target.containsKey(key) && entry.getValue() != null) {
                target.put(key, copyValue(entry.getValue()));
                copied++;
            }
        }
        return copied;
    }

    /**
     * Applies new bukkit settings to the in-memory Bukkit configuration object for legacy readers.
     * Returns a snapshot so later Bukkit saves can persist legacy edits without writing these
     * HaswellCore overrides back into bukkit.yml.
     */
    public static BukkitOverrideSnapshot applyBukkitOverrides(YamlConfiguration configuration,
                                                               Map<String, Object> modern) {
        if (configuration == null || modern == null) {
            return null;
        }

        BukkitOverrideSnapshot snapshot = new BukkitOverrideSnapshot(configuration);
        for (String path : BUKKIT_PATHS) {
            Object value = getPath(modern, path);
            if (hasPath(modern, path) && value != null) {
                applyBukkitOverride(configuration, snapshot, path, value);
            }
        }
        applyDynamicWorldOverrides(configuration, snapshot, modern, "world-settings", BUKKIT_WORLD_TYPE_PATHS);
        applyDynamicWorldOverrides(configuration, snapshot, modern, "worlds", BUKKIT_WORLD_PATHS);
        return snapshot;
    }

    /** Saves Bukkit's configuration while temporarily removing migrated overrides. */
    public static void saveBukkitConfiguration(YamlConfiguration configuration, File file,
                                               BukkitOverrideSnapshot snapshot) throws IOException {
        if (configuration == null) {
            return;
        }
        if (snapshot == null || snapshot.configuration != configuration) {
            configuration.save(file);
            return;
        }

        snapshot.restoreLegacyValues();
        try {
            configuration.save(file);
        } finally {
            snapshot.applyModernValues();
        }
    }

    public static final class BukkitOverrideSnapshot {
        private final YamlConfiguration configuration;
        private final List<BukkitOverride> overrides = new ArrayList<BukkitOverride>();

        private BukkitOverrideSnapshot(YamlConfiguration configuration) {
            this.configuration = configuration;
        }

        private void add(String path, Object modernValue, boolean legacyPresent, Object legacyValue) {
            overrides.add(new BukkitOverride(path, copyValue(modernValue), legacyPresent, copyValue(legacyValue)));
        }

        private void restoreLegacyValues() {
            for (BukkitOverride override : overrides) {
                configuration.set(override.path, override.legacyPresent ? copyValue(override.legacyValue) : null);
            }
        }

        private void applyModernValues() {
            for (BukkitOverride override : overrides) {
                configuration.set(override.path, copyValue(override.modernValue));
            }
        }
    }

    private static final class BukkitOverride {
        private final String path;
        private final Object modernValue;
        private final boolean legacyPresent;
        private final Object legacyValue;

        private BukkitOverride(String path, Object modernValue, boolean legacyPresent, Object legacyValue) {
            this.path = path;
            this.modernValue = modernValue;
            this.legacyPresent = legacyPresent;
            this.legacyValue = legacyValue;
        }
    }

    private static void applyBukkitOverride(YamlConfiguration configuration, BukkitOverrideSnapshot snapshot,
                                            String path, Object modernValue) {
        boolean copyDefaults = configuration.options().copyDefaults();
        configuration.options().copyDefaults(false);
        Object legacyValue = configuration.get(path, null);
        boolean legacyPresent = configuration.isSet(path);
        configuration.options().copyDefaults(copyDefaults);

        snapshot.add(path, modernValue, legacyPresent, legacyValue);
        configuration.set(path, copyValue(modernValue));
    }

    private static void applyDynamicWorldOverrides(YamlConfiguration configuration, BukkitOverrideSnapshot snapshot,
                                                    Map<String, Object> modern, String sectionName,
                                                    String[] allowedPaths) {
        Map<String, Object> worlds = asMap(modern.get(sectionName));
        Map<String, Object> overrides = new LinkedHashMap<String, Object>();
        Set<String> duplicatePaths = new HashSet<String>();
        for (Map.Entry<String, Object> worldEntry : worlds.entrySet()) {
            Map<String, Object> settings = asMap(worldEntry.getValue());
            for (String path : allowedPaths) {
                Object value = getPath(settings, path);
                if (!hasPath(settings, path) || value == null) {
                    continue;
                }
                String bukkitPath = sectionName + "." + worldEntry.getKey() + "." + path;
                if (hasEmptyPathSegment(bukkitPath)) {
                    warnSkippedBukkitOverride(bukkitPath,
                        "the world name creates an empty segment in Bukkit's dotted path");
                    continue;
                }
                if (overrides.containsKey(bukkitPath)) {
                    duplicatePaths.add(bukkitPath);
                }
                overrides.put(bukkitPath, value);
            }
        }

        // A dynamic world name can extend another world's setting path. Bukkit's path API then
        // treats one scalar as a section (or vice versa), and applying both values silently erases
        // whichever one was written first. Neither override is representable in that case, so
        // leave the legacy configuration untouched rather than lose a world's value.
        Set<String> conflictingPaths = new HashSet<String>(duplicatePaths);
        for (String path : overrides.keySet()) {
            String[] segments = path.split("\\.", -1);
            StringBuilder prefix = new StringBuilder();
            for (int i = 0; i < segments.length - 1; i++) {
                if (i > 0) {
                    prefix.append('.');
                }
                prefix.append(segments[i]);
                String prefixPath = prefix.toString();
                if (overrides.containsKey(prefixPath)) {
                    conflictingPaths.add(path);
                    conflictingPaths.add(prefixPath);
                }
            }
        }

        for (Map.Entry<String, Object> override : overrides.entrySet()) {
            String path = override.getKey();
            if (conflictingPaths.contains(path)) {
                warnSkippedBukkitOverride(path,
                    "it overlaps another dynamic world setting after Bukkit splits dotted paths");
                continue;
            }
            if (hasConfigurationPathTypeConflict(configuration, path)) {
                warnSkippedBukkitOverride(path,
                    "applying it would replace an existing value or section with a different path type");
                continue;
            }
            applyBukkitOverride(configuration, snapshot, path, override.getValue());
        }
    }

    private static boolean hasEmptyPathSegment(String path) {
        return path.isEmpty() || path.charAt(0) == '.' || path.charAt(path.length() - 1) == '.'
            || path.contains("..");
    }

    /**
     * Checks the underlying section tree rather than resolving the full dotted path, so a scalar
     * that would be replaced by {@link ConfigurationSection#set(String, Object)} is detected
     * before it can destroy an existing Bukkit value.
     */
    private static boolean hasConfigurationPathTypeConflict(YamlConfiguration configuration, String path) {
        boolean copyDefaults = configuration.options().copyDefaults();
        configuration.options().copyDefaults(false);
        try {
            ConfigurationSection section = configuration;
            String[] segments = path.split("\\.", -1);
            for (int i = 0; i < segments.length; i++) {
                Map<String, Object> children = section.getValues(false);
                if (!children.containsKey(segments[i])) {
                    return false;
                }
                Object child = children.get(segments[i]);
                if (i == segments.length - 1) {
                    return child instanceof ConfigurationSection;
                }
                if (child == null) {
                    return false;
                }
                if (!(child instanceof ConfigurationSection)) {
                    return true;
                }
                section = (ConfigurationSection) child;
            }
            return false;
        } finally {
            configuration.options().copyDefaults(copyDefaults);
        }
    }

    private static void warnSkippedBukkitOverride(String path, String reason) {
        System.out.println("[HaswellCore] Skipping migrated Bukkit override '" + path + "': " + reason + ".");
    }

    /** Reads a Cauldron setting, preserving dynamic plugin and world-generator names containing dots. */
    public static Object getCauldronValue(Map<String, Object> settings, String path) {
        if (settings == null || path == null) {
            return null;
        }
        if (path.startsWith("worldgen-") && settings.containsKey(path)) {
            return settings.get(path);
        }

        String pluginPrefix = "plugin-settings.";
        if (path.startsWith(pluginPrefix)) {
            String pluginPath = path.substring(pluginPrefix.length());
            Map<String, Object> plugins = asMap(settings.get("plugin-settings"));
            for (String settingPath : CAULDRON_PLUGIN_PATHS) {
                String suffix = "." + settingPath;
                if (pluginPath.endsWith(suffix)) {
                    String pluginName = pluginPath.substring(0, pluginPath.length() - suffix.length());
                    if (pluginName.length() > 0) {
                        Map<String, Object> pluginSettings = asMap(plugins.get(pluginName));
                        if (hasPath(pluginSettings, settingPath)) {
                            return getPath(pluginSettings, settingPath);
                        }
                    }
                }
            }
        }
        return getPath(settings, path);
    }

    /** Resolves the typed /reload setting; a present new value, including false, always wins. */
    public static boolean resolvePluginReload(boolean modernValue, boolean modernKeyPresent, Boolean legacyValue) {
        if (modernKeyPresent) {
            return modernValue;
        }
        return legacyValue != null ? legacyValue : modernValue;
    }

    public static Object getPath(Map<String, Object> values, String path) {
        if (values == null || path == null || path.length() == 0) {
            return null;
        }
        Object current = values;
        String[] parts = path.split("\\.");
        for (String part : parts) {
            if (!(current instanceof Map)) {
                return null;
            }
            current = ((Map<?, ?>) current).get(part);
        }
        return current;
    }

    public static boolean hasPath(Map<String, Object> values, String path) {
        if (values == null || path == null || path.length() == 0) {
            return false;
        }
        Object current = values;
        String[] parts = path.split("\\.");
        for (int i = 0; i < parts.length; i++) {
            if (!(current instanceof Map)) {
                return false;
            }
            Map<?, ?> map = (Map<?, ?>) current;
            if (!map.containsKey(parts[i])) {
                return false;
            }
            current = map.get(parts[i]);
        }
        return true;
    }

    /** A world-specific value wins over the same setting in the default world section. */
    public static Object getWorldValue(Map<String, Object> worlds, String worldName, String path,
                                       boolean caseInsensitiveWorldNames) {
        Map<String, Object> world = asMap(worlds == null ? null : worlds.get(worldName));
        if (world.isEmpty() && caseInsensitiveWorldNames && worlds != null) {
            for (Map.Entry<String, Object> entry : worlds.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(worldName)) {
                    world = asMap(entry.getValue());
                    break;
                }
            }
        }
        if (hasPath(world, path)) {
            return getPath(world, path);
        }
        return getPath(asMap(worlds == null ? null : worlds.get("default")), path);
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object value) {
        if (value instanceof Map) {
            return (Map<String, Object>) value;
        }
        return Collections.emptyMap();
    }

    private static int copyPaths(Map<String, Object> target, Map<String, Object> source, String[] paths) {
        int copied = 0;
        for (String path : paths) {
            if (hasPath(source, path) && putIfMissing(target, path, getPath(source, path))) {
                copied++;
            }
        }
        return copied;
    }

    private static int copyDynamicWorldSettings(Map<String, Object> target, Map<String, Object> source,
                                                String sectionName, String[] allowedPaths) {
        Map<String, Object> sourceWorlds = asMap(source == null ? null : source.get(sectionName));
        if (sourceWorlds.isEmpty()) {
            return 0;
        }

        Object targetWorldsValue = target.get(sectionName);
        Map<String, Object> targetWorlds = asMap(targetWorldsValue);
        int copied = 0;
        for (Map.Entry<String, Object> worldEntry : sourceWorlds.entrySet()) {
            Map<String, Object> sourceSettings = asMap(worldEntry.getValue());
            if (sourceSettings.isEmpty()) {
                continue;
            }
            Object targetWorldValue = targetWorlds.get(worldEntry.getKey());
            Map<String, Object> targetSettings = asMap(targetWorldValue);
            for (String path : allowedPaths) {
                if (!hasPath(sourceSettings, path) || getPath(sourceSettings, path) == null
                    || hasPath(targetSettings, path)) {
                    continue;
                }
                if (!(targetWorldsValue instanceof Map)) {
                    targetWorlds = mutableSection(target, sectionName);
                    targetWorldsValue = targetWorlds;
                }
                if (!(targetWorldValue instanceof Map)) {
                    targetSettings = mutableChild(targetWorlds, worldEntry.getKey());
                    targetWorldValue = targetSettings;
                }
                if (putIfMissing(targetSettings, path, getPath(sourceSettings, path))) {
                    copied++;
                }
            }
        }
        return copied;
    }

    private static int copyCauldronPluginSettings(Map<String, Object> target, Map<String, Object> source) {
        Map<String, Object> sourcePlugins = asMap(source == null ? null : source.get("plugin-settings"));
        if (sourcePlugins.isEmpty()) {
            return 0;
        }

        Object targetPluginsValue = target.get("plugin-settings");
        Map<String, Object> targetPlugins = asMap(targetPluginsValue);
        int copied = 0;
        for (Map.Entry<String, Object> pluginEntry : sourcePlugins.entrySet()) {
            String pluginName = pluginEntry.getKey();
            if ("allow-reload".equals(pluginName)) {
                // This key has an existing typed HaswellCore setting at plugin.settings.allowReload.
                continue;
            }
            Map<String, Object> sourceSettings = asMap(pluginEntry.getValue());
            if (sourceSettings.isEmpty()) {
                continue;
            }
            Object targetPluginValue = targetPlugins.get(pluginName);
            Map<String, Object> targetSettings = asMap(targetPluginValue);
            for (String path : CAULDRON_PLUGIN_PATHS) {
                if (!hasPath(sourceSettings, path) || getPath(sourceSettings, path) == null
                    || hasPath(targetSettings, path)) {
                    continue;
                }
                if (!(targetPluginsValue instanceof Map)) {
                    targetPlugins = mutableSection(target, "plugin-settings");
                    targetPluginsValue = targetPlugins;
                }
                if (!(targetPluginValue instanceof Map)) {
                    targetSettings = mutableChild(targetPlugins, pluginName);
                    targetPluginValue = targetSettings;
                }
                if (putIfMissing(targetSettings, path, getPath(sourceSettings, path))) {
                    copied++;
                }
            }
        }
        return copied;
    }

    private static boolean putIfMissing(Map<String, Object> target, String path, Object value) {
        if (value == null || hasPath(target, path)) {
            return false;
        }
        putPath(target, path, copyValue(value));
        return true;
    }

    private static void putPath(Map<String, Object> target, String path, Object value) {
        String[] parts = path.split("\\.");
        Map<String, Object> current = target;
        for (int i = 0; i < parts.length - 1; i++) {
            current = mutableChild(current, parts[i]);
        }
        current.put(parts[parts.length - 1], value);
    }

    private static Map<String, Object> mutableSection(Map<String, Object> parent, String key) {
        Object existing = parent.get(key);
        if (existing instanceof Map) {
            return asMap(existing);
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        parent.put(key, result);
        return result;
    }

    private static Map<String, Object> mutableChild(Map<String, Object> parent, String key) {
        return mutableSection(parent, key);
    }

    private static Object copyValue(Object value) {
        if (value instanceof Map) {
            Map<String, Object> copy = new LinkedHashMap<String, Object>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                copy.put(String.valueOf(entry.getKey()), copyValue(entry.getValue()));
            }
            return copy;
        }
        if (value instanceof List) {
            List<Object> copy = new ArrayList<Object>();
            for (Object child : (List<?>) value) {
                copy.add(copyValue(child));
            }
            return copy;
        }
        return value;
    }

    private static Map<String, Object> copySection(ConfigurationSection section) {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        // getValues(false) exposes direct child keys without interpreting dots in world/plugin
        // names as Bukkit path separators.
        for (Map.Entry<String, Object> entry : section.getValues(false).entrySet()) {
            Object value = entry.getValue();
            if (value instanceof ConfigurationSection) {
                value = copySection((ConfigurationSection) value);
            } else {
                value = copyValue(value);
            }
            result.put(entry.getKey(), value);
        }
        return result;
    }

    private static void requireTarget(Map<String, Object> target) {
        if (target == null) {
            throw new IllegalArgumentException("Target config map cannot be null");
        }
    }
}
