import io.github.haswellcore.LegacyServerConfigMigrator;
import io.github.haswellcore.util.config.ConfigMode;
import io.github.haswellcore.util.config.ConfigSection;
import io.github.haswellcore.util.config.InternalConverter;
import io.github.haswellcore.util.config.Path;
import io.github.haswellcore.util.config.SerializeOptions;
import io.github.haswellcore.util.config.YamlConfig;
import io.github.haswellcore.util.config.converter.Array;
import io.github.haswellcore.util.config.converter.Converter;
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
        testConfigMapperHandlesNonPublicFields();
        testNestedConfigMapperRoundTrip();
        testDottedBukkitWorldOverrides();
        testDefaultYamlConfigUnderscoreRoundTrip();
        testConfigConverterConstructsNestedConfigs();
        testConfigCollectionsPreserveNullElements();
        testArrayConfigNullHandling();
        testNullConfigFields();
        testConfigSectionPathCollisions();
        testYamlConfigReloadRunsUpdateHook();
        testPrimitiveNumericWrappers();
        testMapFromConfigSupportsDeclaredTypes();
        testMapConfigSerializationDoesNotMutateSource();

        if (failures > 0) {
            System.err.println("LegacyServerConfigMigrationSelfTest: " + failures + " failure(s)");
            System.exit(1);
        }
        System.out.println("LegacyServerConfigMigrationSelfTest: all 19 groups passed");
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

    private static void testConfigMapperHandlesNonPublicFields() throws Exception {
        NonPublicYamlConfig config = new NonPublicYamlConfig();
        Map<String, Object> saved = config.saveToMap(NonPublicYamlConfig.class);
        check("ConfigMapper serializes protected and package-private config fields",
            Integer.valueOf(11).equals(saved.get("protectedNumber"))
                && Integer.valueOf(12).equals(saved.get("packageNumber")));

        Map<String, Object> updates = new LinkedHashMap<String, Object>();
        updates.put("protectedNumber", Integer.valueOf(21));
        updates.put("packageNumber", Integer.valueOf(22));
        boolean loaded = false;
        try {
            config.loadFromMap(updates, NonPublicYamlConfig.class);
            loaded = config.protectedNumber == 21 && config.packageNumber == 22;
        } catch (Exception failure) {
            failure.printStackTrace(System.err);
        }
        check("ConfigMapper loads protected and package-private config fields", loaded);

        File yaml = null;
        boolean roundTripped = false;
        try {
            yaml = File.createTempFile("hccore-reflective-config", ".yml");
            config.save(yaml);
            NonPublicYamlConfig reloaded = new NonPublicYamlConfig();
            reloaded.load(yaml);
            roundTripped = reloaded.protectedNumber == 21 && reloaded.packageNumber == 22;
        } catch (Exception failure) {
            failure.printStackTrace(System.err);
        } finally {
            if (yaml != null) {
                yaml.delete();
            }
        }
        check("YamlConfig saves and reloads non-public config fields", roundTripped);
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

        YamlConfiguration conflicting = new YamlConfiguration();
        conflicting.set("worlds.foo.generator", "LegacyGenerator");
        Map<String, Object> conflictingModern = new LinkedHashMap<String, Object>();
        Map<String, Object> conflictingWorlds = new LinkedHashMap<String, Object>();
        Map<String, Object> baseWorld = new LinkedHashMap<String, Object>();
        baseWorld.put("generator", "BaseWorldGenerator");
        Map<String, Object> dottedWorld = new LinkedHashMap<String, Object>();
        dottedWorld.put("generator", "DottedWorldGenerator");
        conflictingWorlds.put("foo", baseWorld);
        conflictingWorlds.put("foo.generator", dottedWorld);
        conflictingModern.put("worlds", conflictingWorlds);
        LegacyServerConfigMigrator.applyBukkitOverrides(conflicting, conflictingModern);
        checkEquals("overlapping dotted world names do not overwrite the existing generator",
            "LegacyGenerator", conflicting.get("worlds.foo.generator"));
        check("overlapping dotted world names do not create a partial nested generator path",
            conflicting.get("worlds.foo.generator.generator") == null);

        YamlConfiguration structuralConflict = new YamlConfiguration();
        structuralConflict.set("worlds.foo", "LegacyScalar");
        Map<String, Object> structuralModern = new LinkedHashMap<String, Object>();
        Map<String, Object> structuralWorlds = new LinkedHashMap<String, Object>();
        Map<String, Object> nestedWorld = new LinkedHashMap<String, Object>();
        nestedWorld.put("generator", "ModernGenerator");
        structuralWorlds.put("foo.bar", nestedWorld);
        structuralModern.put("worlds", structuralWorlds);
        LegacyServerConfigMigrator.applyBukkitOverrides(structuralConflict, structuralModern);
        checkEquals("dotted world override preserves a scalar that blocks Bukkit's nested path",
            "LegacyScalar", structuralConflict.get("worlds.foo"));

        YamlConfiguration emptySegment = new YamlConfiguration();
        Map<String, Object> emptySegmentModern = new LinkedHashMap<String, Object>();
        Map<String, Object> emptySegmentWorlds = new LinkedHashMap<String, Object>();
        emptySegmentWorlds.put("foo..bar", nestedWorld);
        emptySegmentModern.put("worlds", emptySegmentWorlds);
        LegacyServerConfigMigrator.applyBukkitOverrides(emptySegment, emptySegmentModern);
        check("world names with empty Bukkit path segments are skipped without throwing",
            emptySegment.getValues(false).isEmpty());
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

        ParameterizedType wildcardListType = (ParameterizedType) ConfigCollectionHolder.class
            .getField("wildcardConfigs").getGenericType();
        java.util.List<?> loadedWildcardList = (java.util.List<?>) listConverter.fromConfig(
            java.util.List.class, java.util.Arrays.<Object>asList(Collections.emptyMap()), wildcardListType);
        check("list wildcard upper bounds are converted to their config type",
            loadedWildcardList.get(0) instanceof StaticNestedYamlConfig);

        ParameterizedType wildcardSetType = (ParameterizedType) ConfigCollectionHolder.class
            .getField("wildcardConfigSet").getGenericType();
        java.util.Set<?> loadedWildcardSet = (java.util.Set<?>) setConverter.fromConfig(
            java.util.Set.class, java.util.Arrays.<Object>asList(Collections.emptyMap()), wildcardSetType);
        check("set wildcard upper bounds are converted to their config type",
            loadedWildcardSet.size() == 1 && loadedWildcardSet.iterator().next() instanceof StaticNestedYamlConfig);

        java.util.List<?> copiedList = (java.util.List<?>) listConverter.fromConfig(
            java.util.List.class, listValues, null);
        check("list loading copies raw values into a new list", copiedList != listValues && copiedList.equals(listValues));
        java.util.Set<?> copiedSet = (java.util.Set<?>) setConverter.fromConfig(
            java.util.Set.class, savedSet, null);
        check("set loading returns a new set containing the YAML values",
            copiedSet != (Object) savedSet && copiedSet.containsAll(savedSet));
        check("null list and set values remain null",
            listConverter.fromConfig(java.util.List.class, null, listType) == null
                && setConverter.fromConfig(java.util.Set.class, null, setType) == null);

        try {
            listConverter.fromConfig(java.util.List.class, "not a list", listType);
            check("list converter rejects a scalar instead of leaking a cast failure", false);
        } catch (IllegalArgumentException expected) {
            check("list converter reports a scalar/list type mismatch",
                expected.getMessage().contains("Expected a list value"));
        }
        try {
            setConverter.fromConfig(java.util.Set.class, "not a list", setType);
            check("set converter rejects a scalar instead of leaking a cast failure", false);
        } catch (IllegalArgumentException expected) {
            check("set converter reports a scalar/list type mismatch",
                expected.getMessage().contains("Expected a list value"));
        }

        ParameterizedType customListType = (ParameterizedType) NoDefaultCollectionHolder.class
            .getField("list").getGenericType();
        try {
            listConverter.fromConfig(NoDefaultList.class, java.util.Arrays.asList("value"), customListType);
            check("list converter does not silently return an incompatible fallback", false);
        } catch (IllegalArgumentException expected) {
            check("list converter identifies an unconstructible target type",
                expected.getMessage().contains(NoDefaultList.class.getName()));
        }
        ParameterizedType customSetType = (ParameterizedType) NoDefaultCollectionHolder.class
            .getField("set").getGenericType();
        try {
            setConverter.fromConfig(NoDefaultSet.class, java.util.Arrays.asList("value"), customSetType);
            check("set converter does not silently return an incompatible fallback", false);
        } catch (IllegalArgumentException expected) {
            check("set converter identifies an unconstructible target type",
                expected.getMessage().contains(NoDefaultSet.class.getName()));
        }

        File collectionFile = File.createTempFile("haswell-collection-config-", ".yml");
        try {
            OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(collectionFile), Charset.forName("UTF-8"));
            try {
                writer.write("items:\n");
                writer.write("  - first\n");
                writer.write("  - second\n");
                writer.write("labels:\n");
                writer.write("  - alpha\n");
                writer.write("  - beta\n");
                writer.write("properties:\n");
                writer.write("  answer: 42\n");
            } finally {
                writer.close();
            }

            CollectionYamlConfig config = new CollectionYamlConfig();
            config.init(collectionFile);
            checkEquals("initialized collection fields load list entries", java.util.Arrays.asList("first", "second"), config.items);
            checkEquals("initialized collection fields load set entries",
                new LinkedHashSet<String>(java.util.Arrays.asList("alpha", "beta")), config.labels);
            checkEquals("immutable map defaults load nested values", Integer.valueOf(42), config.properties.get("answer"));
            check("immutable collection defaults are replaced with compatible mutable implementations",
                config.items instanceof java.util.ArrayList && config.labels instanceof LinkedHashSet
                    && config.properties instanceof LinkedHashMap);
        } finally {
            collectionFile.delete();
        }
    }

    private static void testArrayConfigNullHandling() throws Exception {
        InternalConverter stack = new InternalConverter();
        Array arrayConverter = new Array(stack);
        check("array converter preserves null during loading",
            arrayConverter.fromConfig(String[].class, null, null) == null);
        check("array converter preserves null during serialization",
            arrayConverter.toConfig(String[].class, null, null) == null);
        int[] primitiveArray = (int[]) arrayConverter.fromConfig(int[].class, new int[]{4, 5}, null);
        check("array converter accepts an already-materialized primitive array",
            java.util.Arrays.equals(new int[]{4, 5}, primitiveArray));

        ArrayYamlConfig missing = new ArrayYamlConfig();
        missing.loadFromMap(Collections.<String, Object>emptyMap(), ArrayYamlConfig.class);
        check("map-backed config can omit an array field without throwing", missing.values == null);

        Map<String, Object> values = new LinkedHashMap<String, Object>();
        values.put("values", java.util.Arrays.asList("first", "second"));
        ArrayYamlConfig loaded = new ArrayYamlConfig();
        loaded.loadFromMap(values, ArrayYamlConfig.class);
        check("array converter still reconstructs populated reference arrays",
            java.util.Arrays.equals(new String[]{"first", "second"}, loaded.values));
    }

    private static void testNullConfigFields() throws Exception {
        File configFile = File.createTempFile("haswell-null-config-fields-", ".yml");
        try {
            NullableConfigFields config = new NullableConfigFields();
            config.init(configFile);
            check("YAML config can initialize null collections and a missing nested config",
                config.items == null && config.labels == null
                    && config.nested instanceof StaticNestedYamlConfig);
            check("a null generic map keeps the existing empty-map fallback",
                config.properties != null && config.properties.isEmpty());

            config.save();
            NullableConfigFields reloaded = new NullableConfigFields();
            reloaded.init(configFile);
            check("null collections and the default nested config survive a save/reload cycle",
                reloaded.items == null && reloaded.labels == null
                    && reloaded.nested instanceof StaticNestedYamlConfig);
            check("empty generic map survives a save/reload cycle",
                reloaded.properties != null && reloaded.properties.isEmpty());

            InternalConverter converters = new InternalConverter();
            io.github.haswellcore.util.config.converter.List listConverter =
                new io.github.haswellcore.util.config.converter.List(converters);
            io.github.haswellcore.util.config.converter.Set setConverter =
                new io.github.haswellcore.util.config.converter.Set(converters);
            io.github.haswellcore.util.config.converter.Map mapConverter =
                new io.github.haswellcore.util.config.converter.Map(converters);
            io.github.haswellcore.util.config.converter.Config configConverter =
                new io.github.haswellcore.util.config.converter.Config(converters);
            check("collection and config converters preserve null during serialization",
                listConverter.toConfig(java.util.List.class, null, null) == null
                    && setConverter.toConfig(java.util.Set.class, null, null) == null
                    && mapConverter.toConfig(Map.class, null, null) == null
                    && configConverter.toConfig(StaticNestedYamlConfig.class, null, null) == null);
            check("nested config converter uses declared defaults when the section is absent",
                configConverter.fromConfig(StaticNestedYamlConfig.class, null, null)
                    instanceof StaticNestedYamlConfig);
        } finally {
            configFile.delete();
        }
    }

    private static void testConfigSectionPathCollisions() throws Exception {
        ConfigSection root = new ConfigSection();
        root.set("scalar", "preserved");

        checkEquals("reading through a scalar returns null", null, root.get("scalar.child"));
        check("reading through a scalar does not mutate or replace it",
            "preserved".equals(root.getRawMap().get("scalar")) && !root.has("scalar.child"));

        boolean createRejected = false;
        try {
            root.create("scalar.child");
        } catch (IllegalArgumentException expected) {
            createRejected = true;
        }
        check("creating a nested path through a scalar is rejected", createRejected);
        checkEquals("failed section creation preserves the scalar", "preserved", root.get("scalar"));

        boolean setRejected = false;
        try {
            root.set("scalar.child", "not written");
        } catch (IllegalArgumentException expected) {
            setRejected = true;
        }
        check("setting a nested path through a scalar is rejected", setRejected);
        checkEquals("failed nested set preserves the scalar", "preserved", root.get("scalar"));

        ConfigSection child = root.create("branch.child");
        check("creating an existing section is idempotent", root.create("branch") == root.get("branch"));
        boolean replaceRejected = false;
        try {
            root.set("branch", "would discard children");
        } catch (IllegalArgumentException expected) {
            replaceRejected = true;
        }
        check("setting a scalar over a section is rejected", replaceRejected);
        check("rejected scalar replacement preserves nested data", root.get("branch.child") == child);

        root.remove("missing.deep");
        check("removing a missing nested path does not create empty sections", !root.has("missing"));

        boolean mapperCollisionRejected = false;
        try {
            new PathCollisionYamlConfig().saveToMap(PathCollisionYamlConfig.class);
        } catch (IllegalArgumentException expected) {
            mapperCollisionRejected = true;
        }
        check("config field paths cannot silently overwrite a nested section", mapperCollisionRejected);
    }

    private static void testYamlConfigReloadRunsUpdateHook() throws Exception {
        File yaml = File.createTempFile("haswell-config-reload-", ".yml");
        try {
            writeUtf8(yaml, "value: first-load\n");
            ReloadHookYamlConfig config = new ReloadHookYamlConfig(yaml.getAbsolutePath());
            config.load();
            check("initial YAML load runs the documented update hook",
                config.updateCalls == 1 && "normalized-by-update".equals(config.value));

            writeUtf8(yaml, "value: reload-value\n");
            config.reload();
            check("YAML reload reruns the update hook before applying fields",
                config.updateCalls == 2 && "normalized-by-update".equals(config.value));

            YamlConfig baseConfig = new YamlConfig(yaml.getAbsolutePath());
            baseConfig.load();
            baseConfig.reload();
            baseConfig.save();
            check("base YamlConfig can load, reload, and save without recursing past its root",
                true);
        } finally {
            yaml.delete();
        }
    }

    private static void writeUtf8(File file, String content) throws java.io.IOException {
        OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), Charset.forName("UTF-8"));
        try {
            writer.write(content);
        } finally {
            writer.close();
        }
    }

    private static void testPrimitiveNumericWrappers() throws Exception {
        InternalConverter converters = new InternalConverter();
        Converter shortConverter = converters.getConverter(short.class);
        Converter byteConverter = converters.getConverter(byte.class);
        Converter floatConverter = converters.getConverter(float.class);

        checkEquals("short config conversion accepts a Long wrapper", Short.valueOf((short) 17),
            shortConverter.fromConfig(short.class, Long.valueOf(17L), null));
        checkEquals("byte config conversion accepts a Long wrapper", Byte.valueOf((byte) 7),
            byteConverter.fromConfig(byte.class, Long.valueOf(7L), null));
        checkEquals("float config conversion accepts a Long wrapper", Float.valueOf(9000000000L),
            floatConverter.fromConfig(float.class, Long.valueOf(9000000000L), null));
    }

    private static void testMapFromConfigSupportsDeclaredTypes() throws Exception {
        InternalConverter converters = new InternalConverter();
        io.github.haswellcore.util.config.converter.Map mapConverter =
            new io.github.haswellcore.util.config.converter.Map(converters);

        Map<String, Object> child = new LinkedHashMap<String, Object>();
        child.put("enabled", Boolean.TRUE);
        Map<String, Object> source = new LinkedHashMap<String, Object>();
        source.put("child", child);

        ParameterizedType configMapType = (ParameterizedType) MapConfigHolder.class
            .getField("configs").getGenericType();
        Map<?, ?> loadedConfigs = (Map<?, ?>) mapConverter.fromConfig(Map.class, source, configMapType);
        check("generic map values are converted to their declared config type",
            loadedConfigs.get("child") instanceof StaticNestedYamlConfig);

        ParameterizedType wildcardMapType = (ParameterizedType) MapConfigHolder.class
            .getField("wildcardConfigs").getGenericType();
        Map<?, ?> loadedWildcardConfigs = (Map<?, ?>) mapConverter.fromConfig(
            Map.class, source, wildcardMapType);
        check("wildcard map value bounds are converted to their config type",
            loadedWildcardConfigs.get("child") instanceof StaticNestedYamlConfig);

        ParameterizedType sortedMapType = (ParameterizedType) MapConfigHolder.class
            .getField("sorted").getGenericType();
        Map<String, String> unsorted = new LinkedHashMap<String, String>();
        unsorted.put("z", "last");
        unsorted.put("a", "first");
        Object sortedValue = mapConverter.fromConfig(java.util.SortedMap.class, unsorted, sortedMapType);
        check("SortedMap fields receive an assignable sorted implementation",
            sortedValue instanceof java.util.SortedMap
                && "a".equals(((java.util.SortedMap<?, ?>) sortedValue).firstKey()));

        Map<String, Object> nested = new LinkedHashMap<String, Object>();
        nested.put("values", source);
        ConfigSection section = ConfigSection.convertFromMap(nested);
        Map<?, ?> raw = (Map<?, ?>) mapConverter.fromConfig(Map.class, section, null);
        check("raw map fields receive ordinary recursively converted maps",
            raw.get("values") instanceof Map
                && ((Map<?, ?>) raw.get("values")).get("child") instanceof Map);

        try {
            mapConverter.fromConfig(Map.class, "not a map", configMapType);
            check("map converter rejects scalar values with a descriptive exception", false);
        } catch (IllegalArgumentException expected) {
            check("map converter reports a scalar/map type mismatch",
                expected.getMessage().contains("Expected a map value"));
        }

        ParameterizedType noDefaultMapType = (ParameterizedType) MapConfigHolder.class
            .getField("noDefaultMap").getGenericType();
        try {
            mapConverter.fromConfig(NoDefaultMap.class, source, noDefaultMapType);
            check("map converter does not silently return an incompatible fallback", false);
        } catch (IllegalArgumentException expected) {
            check("map converter identifies an unconstructible target type",
                expected.getMessage().contains(NoDefaultMap.class.getName()));
        }
    }

    private static void testMapConfigSerializationDoesNotMutateSource() throws Exception {
        InternalConverter converters = new InternalConverter();
        io.github.haswellcore.util.config.converter.Map mapConverter =
            new io.github.haswellcore.util.config.converter.Map(converters);
        MapperDerivedConfig child = new MapperDerivedConfig();
        child.base_value = "nested";

        Map<String, Object> nested = new LinkedHashMap<String, Object>();
        nested.put("child", child);
        java.util.List<Object> list = new java.util.ArrayList<Object>();
        list.add(child);

        Map<String, Object> source = new LinkedHashMap<String, Object>();
        source.put("direct", child);
        source.put("nested", nested);
        source.put("list", list);
        source.put("null-value", null);

        Map<?, ?> serialized = (Map<?, ?>) mapConverter.toConfig(Map.class, source, null);
        check("map serialization returns a detached mapping", serialized != source);
        check("map serialization leaves root, nested map, and list values untouched",
            source.get("direct") == child && source.get("nested") == nested && source.get("list") == list
                && nested.get("child") == child && list.get(0) == child);
        check("map serialization converts nested configs into mappings",
            serialized.get("direct") instanceof Map
                && ((Map<?, ?>) serialized.get("nested")).get("child") instanceof Map
                && ((java.util.List<?>) serialized.get("list")).get(0) instanceof Map);
        check("map serialization preserves null-valued keys",
            serialized.containsKey("null-value") && serialized.get("null-value") == null);
    }

    private static final class NonPublicYamlConfig extends YamlConfig {
        protected int protectedNumber = 11;
        int packageNumber = 12;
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
        public java.util.List<? extends StaticNestedYamlConfig> wildcardConfigs;
        public java.util.Set<? extends StaticNestedYamlConfig> wildcardConfigSet;
    }

    public static final class NoDefaultCollectionHolder {
        public NoDefaultList<String> list;
        public NoDefaultSet<String> set;
    }

    public static final class NoDefaultList<E> extends java.util.ArrayList<E> {
        public NoDefaultList(String ignored) {
        }
    }

    public static final class NoDefaultSet<E> extends LinkedHashSet<E> {
        public NoDefaultSet(String ignored) {
        }
    }

    public static final class NullableConfigFields extends YamlConfig {
        public java.util.List<String> items;
        public java.util.Set<String> labels;
        public Map<String, Object> properties;
        public StaticNestedYamlConfig nested;
    }

    public static final class CollectionYamlConfig extends YamlConfig {
        public java.util.List<String> items = Collections.singletonList("default");
        public java.util.Set<String> labels = Collections.singleton("default");
        public Map<String, Object> properties = Collections.emptyMap();
    }

    public static final class ArrayYamlConfig extends YamlConfig {
        public String[] values = new String[]{"default"};
    }

    public static final class MapConfigHolder {
        public Map<String, StaticNestedYamlConfig> configs;
        public Map<String, ? extends StaticNestedYamlConfig> wildcardConfigs;
        public java.util.SortedMap<String, String> sorted;
        public Map raw;
        public NoDefaultMap<String, Object> noDefaultMap;
    }

    public static final class NoDefaultMap<K, V> extends LinkedHashMap<K, V> {
        public NoDefaultMap(String ignored) {
        }
    }

    public static final class ReloadHookYamlConfig extends YamlConfig {
        public String value = "default";
        private transient int updateCalls;

        ReloadHookYamlConfig(String filename) {
            super(filename);
        }

        @Override
        public void update(ConfigSection section) {
            updateCalls++;
            section.set("value", "normalized-by-update");
        }
    }

    public static final class PathCollisionYamlConfig extends YamlConfig {
        @Path("node")
        public String scalar = "value";
        @Path("node.child")
        public String child = "nested";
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
