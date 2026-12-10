import io.github.haswellcore.LegacyServerConfigMigrator;
import io.github.haswellcore.util.config.ConfigMode;
import io.github.haswellcore.util.config.ConfigSection;
import io.github.haswellcore.util.config.InternalConverter;
import io.github.haswellcore.util.config.Path;
import io.github.haswellcore.util.config.SerializeOptions;
import io.github.haswellcore.util.config.YamlConfig;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.lang.reflect.ParameterizedType;
import java.nio.charset.Charset;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

/** Standalone contract tests for the legacy server-config migration, run against the built jar. */
public final class LegacyServerConfigMigrationSelfTest {
    private static int failures;

    public static void main(String[] args) throws Exception {
        testSpigotExplicitValuesAndWorldOverrides();
        testBukkitOnlyLiveKeysAndOverrides();
        testCauldronOnlyConsumedSettings();
        testPluginReloadPrecedence();
        testYamlLoaderPreservesDottedWorldNames();
        testConfigMapperPreservesDottedDynamicMapKeys();
        testNestedConfigMapperRoundTrip();
        testDottedBukkitWorldOverrides();
        testDefaultYamlConfigUnderscoreRoundTrip();
        testConfigConverterConstructsNestedConfigs();
        testConfigCollectionsPreserveNullElements();

        if (failures > 0) {
            System.err.println("LegacyServerConfigMigrationSelfTest: " + failures + " failure(s)");
            System.exit(1);
        }
        System.out.println("LegacyServerConfigMigrationSelfTest: all 11 groups passed");
    }

    private static void testSpigotExplicitValuesAndWorldOverrides() {
        Map<String, Object> target = new LinkedHashMap<String, Object>();
        put(target, "settings.timeout-time", 45);
        put(target, "commands.log", false);
        put(target, "messages.whitelist", "");
        put(target, "world-settings.default.anti-xray.hide-blocks", Collections.emptyList());

        Map<String, Object> legacy = new LinkedHashMap<String, Object>();
        put(legacy, "config-version", 7);
        put(legacy, "settings.timeout-time", 90);
        put(legacy, "settings.bungeecord", false);
        put(legacy, "commands.log", true);
        put(legacy, "messages.whitelist", "Legacy message");
        put(legacy, "messages.unknown-command", "Legacy unknown command");
        put(legacy, "world-settings.default.anti-xray.hide-blocks", java.util.Arrays.asList(14, 15));
        put(legacy, "world-settings.default.entity-activation-range.animals", 32);
        put(legacy, "world-settings.default.entity-activation-range.monsters", 32);
        Map<String, Object> legacyWorlds = map(path(legacy, "world-settings"));
        Map<String, Object> worldWithDots = new LinkedHashMap<String, Object>();
        put(worldWithDots, "entity-activation-range.monsters", 8);
        legacyWorlds.put("world.with.dots", worldWithDots);

        int copied = LegacyServerConfigMigrator.migrateSpigot(target, legacy);
        check("Spigot copied live settings", copied >= 5);
        checkEquals("new Spigot timeout wins", 45, path(target, "settings.timeout-time"));
        checkEquals("explicit false Spigot boolean wins", false, path(target, "commands.log"));
        checkEquals("false legacy boolean is copied", false, path(target, "settings.bungeecord"));
        checkEquals("new empty Spigot message wins", "", path(target, "messages.whitelist"));
        checkEquals("Spigot message copied", "Legacy unknown command", path(target, "messages.unknown-command"));
        checkEquals("new empty Spigot list wins", Collections.emptyList(),
            path(target, "world-settings.default.anti-xray.hide-blocks"));
        checkEquals("world default copied", 32, path(target, "world-settings.default.entity-activation-range.monsters"));
        Map<String, Object> migratedWorlds = map(path(target, "world-settings"));
        checkEquals("world-specific override copied with literal world name", 8,
            path(migratedWorlds.get("world.with.dots"), "entity-activation-range.monsters"));
        checkEquals("Spigot world lookup prefers the specific migrated override", 8,
            LegacyServerConfigMigrator.getWorldValue(migratedWorlds, "world.with.dots",
                "entity-activation-range.monsters", false));
        checkEquals("Spigot world lookup falls back to migrated default", 32,
            LegacyServerConfigMigrator.getWorldValue(migratedWorlds, "other-world",
                "entity-activation-range.monsters", false));
        check("Spigot schema metadata is not migrated", !LegacyServerConfigMigrator.hasPath(target, "config-version"));
    }

    private static void testBukkitOnlyLiveKeysAndOverrides() throws Exception {
        Map<String, Object> target = new LinkedHashMap<String, Object>();
        put(target, "settings.allow-end", false);

        Map<String, Object> legacy = new LinkedHashMap<String, Object>();
        put(legacy, "settings.allow-end", true);
        put(legacy, "settings.permissions-file", "custom-permissions.yml");
        put(legacy, "settings.spawn-radius", 8);
        put(legacy, "spawn-limits.monsters", 70);
        put(legacy, "chunk-gc.enabled", false);
        put(legacy, "chunk-gc.period-in-ticks", 300);
        put(legacy, "chunk-gc.load-threshold", 50);
        put(legacy, "ticks-per.autosave", 1200);
        put(legacy, "database.password", "secret");
        put(legacy, "aliases", "now-in-commands.yml");
        put(legacy, "worlds.world.generator", "ExamplePlugin:custom");
        put(legacy, "world-settings.nether.enabled", false);

        int copied = LegacyServerConfigMigrator.migrateBukkit(target, legacy);
        check("Bukkit copied live settings", copied >= 7);
        checkEquals("new Bukkit false wins", false, path(target, "settings.allow-end"));
        checkEquals("Bukkit chunk GC period copied", 300, path(target, "chunk-gc.period-in-ticks"));
        checkEquals("Bukkit database secret copied", "secret", path(target, "database.password"));
        checkEquals("Bukkit world generator copied", "ExamplePlugin:custom", path(target, "worlds.world.generator"));
        checkEquals("Bukkit world-type enabled copied", false, path(target, "world-settings.nether.enabled"));
        check("unused Bukkit chunk-gc.enabled is skipped", !LegacyServerConfigMigrator.hasPath(target, "chunk-gc.enabled"));
        check("Bukkit aliases remain on the commands.yml migration path", !LegacyServerConfigMigrator.hasPath(target, "aliases"));
        check("Bukkit spawn-radius remains on the server.properties migration path",
            !LegacyServerConfigMigrator.hasPath(target, "settings.spawn-radius"));

        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("settings.allow-end", true);
        configuration.set("spawn-limits.monsters", 70);
        configuration.set("world-settings.nether.enabled", true);
        put(target, "spawn-limits.monsters", 0);
        put(target, "world-settings.nether.enabled", false);
        LegacyServerConfigMigrator.BukkitOverrideSnapshot snapshot =
            LegacyServerConfigMigrator.applyBukkitOverrides(configuration, target);
        checkEquals("Bukkit false override is applied in memory", false, configuration.get("settings.allow-end"));
        checkEquals("Bukkit zero override is applied in memory", 0, configuration.get("spawn-limits.monsters"));
        checkEquals("Bukkit world override is applied in memory", false,
            configuration.get("world-settings.nether.enabled"));

        File persistedFile = File.createTempFile("haswell-bukkit-legacy-", ".yml");
        try {
            LegacyServerConfigMigrator.saveBukkitConfiguration(configuration, persistedFile, snapshot);
            YamlConfiguration persisted = new YamlConfiguration();
            persisted.load(persistedFile);
            checkEquals("Bukkit save preserves original legacy boolean", true, persisted.get("settings.allow-end"));
            checkEquals("Bukkit save preserves original legacy number", 70, persisted.get("spawn-limits.monsters"));
            checkEquals("Bukkit save preserves original world setting", true,
                persisted.get("world-settings.nether.enabled"));
            checkEquals("Bukkit overrides remain active after legacy save", false,
                configuration.get("settings.allow-end"));
        } finally {
            persistedFile.delete();
        }
    }

    private static void testCauldronOnlyConsumedSettings() {
        Map<String, Object> target = new LinkedHashMap<String, Object>();
        put(target, "plugin-settings.default.debug", false);

        Map<String, Object> legacy = new LinkedHashMap<String, Object>();
        put(legacy, "plugin-settings.allow-reload", false);
        put(legacy, "plugin-settings.default.debug", true);
        put(legacy, "plugin-settings.default.custom-class-loader", true);
        put(legacy, "plugin-settings.default.remap-plugin-file", false);
        put(legacy, "plugin-settings.SamplePlugin.debug", true);
        Map<String, Object> plugins = map(path(legacy, "plugin-settings"));
        Map<String, Object> dottedPlugin = new LinkedHashMap<String, Object>();
        put(dottedPlugin, "debug", true);
        plugins.put("Example.Plugin", dottedPlugin);
        put(legacy, "world-environment-settings.custom.enabled", false);
        put(legacy, "world-environment-settings.custom.keep-world-loaded", true);
        put(legacy, "worldgen-example-Generator", false);
        legacy.put("worldgen-example.com.Generator", true);
        put(legacy, "world-settings.world.entity-despawn-immediate", true);

        int copied = LegacyServerConfigMigrator.migrateCauldron(target, legacy);
        check("Cauldron copied live settings", copied >= 6);
        checkEquals("new Cauldron false wins", false, path(target, "plugin-settings.default.debug"));
        checkEquals("Cauldron plugin setting copied", true, path(target, "plugin-settings.default.custom-class-loader"));
        checkEquals("Cauldron per-plugin override copied", true, path(target, "plugin-settings.SamplePlugin.debug"));
        Map<String, Object> migratedPlugins = map(target.get("plugin-settings"));
        checkEquals("Cauldron dotted plugin name remains a literal map key", true,
            path(migratedPlugins.get("Example.Plugin"), "debug"));
        checkEquals("Cauldron dotted plugin lookup resolves the migrated override", true,
            LegacyServerConfigMigrator.getCauldronValue(target, "plugin-settings.Example.Plugin.debug"));
        checkEquals("Cauldron world environment copied", false,
            path(target, "world-environment-settings.custom.enabled"));
        checkEquals("Cauldron world generator toggle copied", false, path(target, "worldgen-example-Generator"));
        checkEquals("Cauldron dotted world-generator key remains literal", true,
            target.get("worldgen-example.com.Generator"));
        checkEquals("Cauldron dotted world-generator lookup resolves the migrated value", true,
            LegacyServerConfigMigrator.getCauldronValue(target, "worldgen-example.com.Generator"));
        checkEquals("Cauldron world setting copied", true,
            path(target, "world-settings.world.entity-despawn-immediate"));
        check("Cauldron reload is migrated to its typed HaswellCore setting",
            !LegacyServerConfigMigrator.hasPath(target, "plugin-settings.allow-reload"));
        check("unused remap-plugin-file is skipped",
            !LegacyServerConfigMigrator.hasPath(target, "plugin-settings.default.remap-plugin-file"));

        ConfigSection haswellConfig = new ConfigSection();
        haswellConfig.set("cauldron.settings.dumpMaterials", false);
        haswellConfig.set("cauldron.legacy.plugin-settings.default.debug", true);
        checkEquals("Cauldron legacy map does not shadow existing HaswellCore cauldron settings", false,
            haswellConfig.get("cauldron.settings.dumpMaterials"));
        checkEquals("Cauldron legacy map remains isolated under its dedicated subsection", true,
            haswellConfig.get("cauldron.legacy.plugin-settings.default.debug"));

        Map<String, Object> cauldronWorlds = new LinkedHashMap<String, Object>();
        put(cauldronWorlds, "default.entity-despawn-immediate", false);
        Map<String, Object> cauldronWorld = new LinkedHashMap<String, Object>();
        put(cauldronWorld, "entity-despawn-immediate", true);
        cauldronWorlds.put("World.With.Dots", cauldronWorld);
        checkEquals("Cauldron world lookup honors case-insensitive dotted world name", true,
            LegacyServerConfigMigrator.getWorldValue(cauldronWorlds, "world.with.dots",
                "entity-despawn-immediate", true));
        checkEquals("Cauldron world lookup falls back to default", false,
            LegacyServerConfigMigrator.getWorldValue(cauldronWorlds, "another-world",
                "entity-despawn-immediate", true));
    }

    private static void testPluginReloadPrecedence() {
        checkEquals("explicit new /reload false wins over legacy true", false,
            LegacyServerConfigMigrator.resolvePluginReload(false, true, true));
        checkEquals("explicit new /reload true wins over legacy false", true,
            LegacyServerConfigMigrator.resolvePluginReload(true, true, false));
        checkEquals("missing new /reload key falls back to legacy true", true,
            LegacyServerConfigMigrator.resolvePluginReload(false, false, true));
        checkEquals("missing new /reload key falls back to legacy false", false,
            LegacyServerConfigMigrator.resolvePluginReload(true, false, false));
        checkEquals("missing new and legacy /reload keys keep the default", false,
            LegacyServerConfigMigrator.resolvePluginReload(false, false, null));
    }

    private static void testYamlLoaderPreservesDottedWorldNames() throws Exception {
        File yaml = File.createTempFile("haswell-legacy-config-", ".yml");
        try {
            OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(yaml), Charset.forName("UTF-8"));
            try {
                writer.write("world-settings:\n");
                writer.write("  world.with.dots:\n");
                writer.write("    entity-activation-range:\n");
                writer.write("      monsters: 9\n");
            } finally {
                writer.close();
            }

            Map<String, Object> loaded = LegacyServerConfigMigrator.load(yaml);
            Map<String, Object> worlds = map(path(loaded, "world-settings"));
            checkEquals("YAML loader keeps dotted world name as one key", 9,
                path(worlds.get("world.with.dots"), "entity-activation-range.monsters"));
        } finally {
            yaml.delete();
        }
    }

    private static void testConfigMapperPreservesDottedDynamicMapKeys() throws Exception {
        File yaml = File.createTempFile("haswell-map-roundtrip-", ".yml");
        try {
            OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(yaml), Charset.forName("UTF-8"));
            try {
                writer.write("spigot:\n");
                writer.write("  world-settings:\n");
                writer.write("    world.with.dots:\n");
                writer.write("      entity-activation-range:\n");
                writer.write("        monsters: 9\n");
                writer.write("cauldron:\n");
                writer.write("  legacy:\n");
                writer.write("    plugin-settings:\n");
                writer.write("      Example.Plugin:\n");
                writer.write("        debug: true\n");
                writer.write("    worldgen-example.com.Generator: true\n");
            } finally {
                writer.close();
            }

            DottedMapYamlConfig config = new DottedMapYamlConfig();
            config.init(yaml);
            checkEquals("Config mapper reads dotted Spigot world key literally", 9,
                LegacyServerConfigMigrator.getPath(
                    map(map(config.spigot.get("world-settings")).get("world.with.dots")),
                    "entity-activation-range.monsters"));
            checkEquals("Config mapper reads dotted Cauldron plugin key literally", true,
                LegacyServerConfigMigrator.getPath(
                    map(map(config.cauldronLegacy.get("plugin-settings")).get("Example.Plugin")), "debug"));
            checkEquals("Config mapper reads dotted world-generator key literally", true,
                config.cauldronLegacy.get("worldgen-example.com.Generator"));

            config.save();
            DottedMapYamlConfig reloaded = new DottedMapYamlConfig();
            reloaded.init(yaml);
            checkEquals("Config mapper round-trips dotted Spigot world key", 9,
                LegacyServerConfigMigrator.getPath(
                    map(map(reloaded.spigot.get("world-settings")).get("world.with.dots")),
                    "entity-activation-range.monsters"));
            checkEquals("Config mapper round-trips dotted Cauldron plugin key", true,
                LegacyServerConfigMigrator.getPath(
                    map(map(reloaded.cauldronLegacy.get("plugin-settings")).get("Example.Plugin")), "debug"));
            checkEquals("Config mapper round-trips dotted world-generator key", true,
                reloaded.cauldronLegacy.get("worldgen-example.com.Generator"));
        } finally {
            yaml.delete();
        }
    }

    private static void testNestedConfigMapperRoundTrip() throws Exception {
        MapperDerivedConfig source = new MapperDerivedConfig();
        source.base_value = "inherited";
        source.child_value = 27;
        source.explicitValue = "annotated";

        for (ConfigMode mode : new ConfigMode[]{ConfigMode.DEFAULT, ConfigMode.PATH_BY_UNDERSCORE, ConfigMode.FIELD_IS_KEY}) {
            source.setConfigModeForTest(mode);
            Map<String, Object> saved = source.saveToMap(MapperDerivedConfig.class);
            String basePath = mode == ConfigMode.FIELD_IS_KEY ? "base_value" : "base.value";
            String childPath = mode == ConfigMode.FIELD_IS_KEY ? "child_value" : "child.value";
            checkEquals("nested mapper writes inherited field in " + mode, "inherited",
                mode == ConfigMode.FIELD_IS_KEY ? saved.get(basePath) : path(saved, basePath));
            checkEquals("nested mapper writes subclass field in " + mode, 27,
                mode == ConfigMode.FIELD_IS_KEY ? saved.get(childPath) : path(saved, childPath));
            checkEquals("nested mapper honors @Path in " + mode, "annotated", path(saved, "explicit.value"));

            MapperDerivedConfig restored = new MapperDerivedConfig();
            restored.setConfigModeForTest(mode);
            restored.loadFromMap(saved, MapperDerivedConfig.class);
            checkEquals("nested mapper reads inherited field in " + mode, "inherited", restored.base_value);
            checkEquals("nested mapper reads subclass field in " + mode, 27, restored.child_value);
            checkEquals("nested mapper reads @Path in " + mode, "annotated", restored.explicitValue);
        }

        check("mapper handles Object with no superclass", source.saveToMap(Object.class).isEmpty());
        source.loadFromMap(Collections.emptyMap(), Object.class);
    }

    private static void testDottedBukkitWorldOverrides() throws Exception {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.loadFromString("world-settings:\n"
            + "  world.with.dots:\n"
            + "    enabled: true\n"
            + "worlds:\n"
            + "  world.with.dots:\n"
            + "    generator: LegacyGenerator\n");

        Map<String, Object> modern = new LinkedHashMap<String, Object>();
        Map<String, Object> worldSettings = new LinkedHashMap<String, Object>();
        Map<String, Object> worldOverride = new LinkedHashMap<String, Object>();
        worldOverride.put("enabled", false);
        worldSettings.put("world.with.dots", worldOverride);
        modern.put("world-settings", worldSettings);

        Map<String, Object> worlds = new LinkedHashMap<String, Object>();
        Map<String, Object> generatorOverride = new LinkedHashMap<String, Object>();
        generatorOverride.put("generator", "ModernGenerator");
        worlds.put("world.with.dots", generatorOverride);
        modern.put("worlds", worlds);

        LegacyServerConfigMigrator.BukkitOverrideSnapshot snapshot =
            LegacyServerConfigMigrator.applyBukkitOverrides(configuration, modern);
        checkEquals("Bukkit dotted world-settings override applies through Bukkit's path separator", false,
            configuration.get("world-settings.world.with.dots.enabled"));
        checkEquals("Bukkit dotted world generator override applies through Bukkit's path separator",
            "ModernGenerator", configuration.get("worlds.world.with.dots.generator"));

        File persistedFile = File.createTempFile("haswell-dotted-bukkit-world-", ".yml");
        try {
            LegacyServerConfigMigrator.saveBukkitConfiguration(configuration, persistedFile, snapshot);
            YamlConfiguration persisted = new YamlConfiguration();
            persisted.load(persistedFile);
            checkEquals("Bukkit save restores dotted world's legacy enabled value", true,
                persisted.get("world-settings.world.with.dots.enabled"));
            checkEquals("Bukkit save restores dotted world's legacy generator", "LegacyGenerator",
                persisted.get("worlds.world.with.dots.generator"));
            checkEquals("dotted-world overrides stay active in memory after save", false,
                configuration.get("world-settings.world.with.dots.enabled"));
        } finally {
            persistedFile.delete();
        }
    }

    private static void testDefaultYamlConfigUnderscoreRoundTrip() throws Exception {
        File yaml = File.createTempFile("haswell-default-config-mode-", ".yml");
        try {
            OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(yaml), Charset.forName("UTF-8"));
            try {
                writer.write("plugin:\n");
                writer.write("  update:\n");
                writer.write("    check: true\n");
            } finally {
                writer.close();
            }

            DefaultModeYamlConfig config = new DefaultModeYamlConfig();
            config.init(yaml);
            check("DEFAULT YamlConfig loads underscored field from dotted nested path", config.plugin_update_check);
            config.plugin_update_check = false;
            config.save();

            DefaultModeYamlConfig reloaded = new DefaultModeYamlConfig();
            reloaded.init(yaml);
            checkEquals("DEFAULT YamlConfig round-trips false without losing its dotted path", false,
                reloaded.plugin_update_check);
        } finally {
            yaml.delete();
        }
    }

    private static void testConfigConverterConstructsNestedConfigs() throws Exception {
        io.github.haswellcore.util.config.converter.Config converter =
            new io.github.haswellcore.util.config.converter.Config(null);
        Object staticNested = converter.newInstance(StaticNestedYamlConfig.class);
        check("config converter instantiates static nested config with its no-arg constructor",
            staticNested instanceof StaticNestedYamlConfig);
        Object nonStaticNested = converter.newInstance(NonStaticNestedYamlConfig.class);
        check("config converter still constructs non-static inner config with its enclosing instance",
            nonStaticNested instanceof NonStaticNestedYamlConfig);
    }

    private static void testConfigCollectionsPreserveNullElements() throws Exception {
        InternalConverter stack = new InternalConverter();
        io.github.haswellcore.util.config.converter.List listConverter =
            new io.github.haswellcore.util.config.converter.List(stack);
        io.github.haswellcore.util.config.converter.Set setConverter =
            new io.github.haswellcore.util.config.converter.Set(stack);

        java.util.List<Object> listValues = java.util.Arrays.<Object>asList("before", null, "after");
        java.util.List<?> savedList = (java.util.List<?>) listConverter.toConfig(
            java.util.List.class, listValues, null);
        checkEquals("list config serialization preserves null values", listValues, savedList);

        java.util.Set<Object> setValues = new LinkedHashSet<Object>();
        setValues.add("before");
        setValues.add(null);
        setValues.add("after");
        java.util.List<?> savedSet = (java.util.List<?>) setConverter.toConfig(
            java.util.Set.class, setValues, null);
        check("set config serialization preserves a null value", savedSet.contains(null)
            && savedSet.contains("before") && savedSet.contains("after"));

        ParameterizedType listType = (ParameterizedType) ConfigCollectionHolder.class
            .getField("configs").getGenericType();
        java.util.List<?> loadedConfigs = (java.util.List<?>) listConverter.fromConfig(
            java.util.List.class, java.util.Arrays.<Object>asList(null, Collections.emptyMap()), listType);
        check("list config loading preserves null elements beside converted configs",
            loadedConfigs.size() == 2 && loadedConfigs.get(0) == null
                && loadedConfigs.get(1) instanceof StaticNestedYamlConfig);

        ParameterizedType setType = (ParameterizedType) ConfigCollectionHolder.class
            .getField("configSet").getGenericType();
        java.util.Set<?> loadedConfigSet = (java.util.Set<?>) setConverter.fromConfig(
            java.util.Set.class, java.util.Arrays.<Object>asList(null, Collections.emptyMap()), setType);
        check("set config loading preserves null elements beside converted configs",
            loadedConfigSet.size() == 2 && loadedConfigSet.contains(null));
    }

    public static class MapperBaseConfig extends YamlConfig {
        public String base_value = "base";

        public void setConfigModeForTest(ConfigMode mode) {
            CONFIG_MODE = mode;
        }
    }

    public static final class MapperDerivedConfig extends MapperBaseConfig {
        public int child_value = 1;
        @Path("explicit.value")
        public String explicitValue = "default";
    }

    public static final class DottedMapYamlConfig extends YamlConfig {
        @Path("spigot")
        public Map<String, Object> spigot = new LinkedHashMap<String, Object>();
        @Path("cauldron.legacy")
        public Map<String, Object> cauldronLegacy = new LinkedHashMap<String, Object>();
    }

    @SerializeOptions(configMode = ConfigMode.DEFAULT)
    public static final class DefaultModeYamlConfig extends YamlConfig {
        public boolean plugin_update_check = false;
    }

    public static final class StaticNestedYamlConfig extends YamlConfig {
    }

    public static final class ConfigCollectionHolder {
        public java.util.List<StaticNestedYamlConfig> configs;
        public java.util.Set<StaticNestedYamlConfig> configSet;
    }

    public final class NonStaticNestedYamlConfig extends YamlConfig {
    }

    private static void put(Map<String, Object> values, String path, Object value) {
        String[] parts = path.split("\\.");
        Map<String, Object> current = values;
        for (int i = 0; i < parts.length - 1; i++) {
            Object child = current.get(parts[i]);
            if (!(child instanceof Map)) {
                child = new LinkedHashMap<String, Object>();
                current.put(parts[i], child);
            }
            current = map(child);
        }
        current.put(parts[parts.length - 1], value);
    }

    private static Object path(Map<String, Object> values, String path) {
        return LegacyServerConfigMigrator.getPath(values, path);
    }

    private static Object path(Object value, String path) {
        return path(map(value), path);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<String, Object>();
    }

    private static void check(String name, boolean passed) {
        if (passed) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.err.println("FAIL " + name);
        }
    }

    private static void checkEquals(String name, Object expected, Object actual) {
        check(name, expected == null ? actual == null : expected.equals(actual));
    }
}
