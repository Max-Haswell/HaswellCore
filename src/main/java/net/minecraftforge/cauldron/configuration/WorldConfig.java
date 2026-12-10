package net.minecraftforge.cauldron.configuration;

import io.github.haswellcore.HaswellCoreConfigs;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Locale;

public class WorldConfig {
    private final String worldName;
    public ConfigBase baseConfig;
    private boolean verbose;

    public WorldConfig(String worldName, ConfigBase configFile) {
        this.worldName = worldName.toLowerCase(Locale.ROOT);
        this.baseConfig = configFile;
        if (this.worldName.contains("dummy")) return;
    }

    public void save() {
        baseConfig.save();
    }

    private void log(String s) {
        if (verbose) {
            MinecraftServer.getServer().logInfo(s);
        }
    }

    public void set(String path, Object val) {
        baseConfig.config.set(path, val);
    }

    public boolean isBoolean(String path) {
        return baseConfig.config.isBoolean(path);
    }

    public boolean getBoolean(String path, boolean def) {
        if (baseConfig.settings.get("world-settings.default." + path) == null) {
            baseConfig.settings.put("world-settings.default." + path, new BoolSetting(baseConfig, "world-settings.default." + path, def, ""));
        }

        baseConfig.config.addDefault("world-settings.default." + path, def);
        Object migrated = getMigratedWorldValue(path);
        return migrated instanceof Boolean ? (Boolean) migrated
            : baseConfig.config.getBoolean("world-settings." + worldName + "." + path, baseConfig.config.getBoolean("world-settings.default." + path));
    }

    private double getDouble(String path, double def) {
        baseConfig.config.addDefault("world-settings.default." + path, def);
        Object migrated = getMigratedWorldValue(path);
        return migrated instanceof Number ? ((Number) migrated).doubleValue()
            : baseConfig.config.getDouble("world-settings." + worldName + "." + path, baseConfig.config.getDouble("world-settings.default." + path));
    }

    public int getInt(String path, int def) {
        if (baseConfig.settings.get("world-settings.default." + path) == null) {
            baseConfig.settings.put("world-settings.default." + path, new IntSetting(baseConfig, "world-settings.default." + path, def, ""));
        }

        baseConfig.config.addDefault("world-settings.default." + path, def);
        Object migrated = getMigratedWorldValue(path);
        return migrated instanceof Number ? ((Number) migrated).intValue()
            : baseConfig.config.getInt("world-settings." + worldName + "." + path, baseConfig.config.getInt("world-settings.default." + path));
    }

    private <T> List getList(String path, T def) {
        baseConfig.config.addDefault("world-settings.default." + path, def);
        Object migrated = getMigratedWorldValue(path);
        return migrated instanceof List ? (List) migrated
            : baseConfig.config.getList("world-settings." + worldName + "." + path, baseConfig.config.getList("world-settings.default." + path));
    }

    private String getString(String path, String def) {
        baseConfig.config.addDefault("world-settings.default." + path, def);
        Object migrated = getMigratedWorldValue(path);
        return migrated instanceof String ? (String) migrated
            : baseConfig.config.getString("world-settings." + worldName + "." + path, baseConfig.config.getString("world-settings.default." + path));
    }

    private Object getMigratedWorldValue(String path) {
        return baseConfig instanceof CauldronConfig
            ? HaswellCoreConfigs.configs.getMigratedCauldronWorldValue(worldName, path)
            : null;
    }
}
