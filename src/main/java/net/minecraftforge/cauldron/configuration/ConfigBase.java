package net.minecraftforge.cauldron.configuration;

import io.github.haswellcore.HaswellCoreConfigs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import org.bukkit.command.Command;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public abstract class ConfigBase {
    protected final File configFile;
    protected final String commandName;

    /* ======================================================================== */

    protected YamlConfiguration config;
    protected int version;
    protected Map<String, Command> commands;
    protected Map<String, Setting> settings = new HashMap<String, Setting>();

    /* ======================================================================== */

    public ConfigBase(String fileName, String commandName) {
        this.configFile = new File(fileName);
        this.config = YamlConfiguration.loadConfiguration(configFile);
        this.commandName = commandName;
        this.commands = new HashMap<String, Command>();
        this.addCommands();
    }

    protected abstract void addCommands();

    public Map<String, Setting> getSettings() {
        return settings;
    }

    /**
     * Return a registered setting or create a typed setting for a scalar value already
     * present in the configuration. Unknown and non-scalar values are not writable through
     * the simple Cauldron commands.
     */
    public Setting getOrCreateSetting(String path) {
        Setting setting = settings.get(path);
        if (setting != null || !isSet(path)) {
            return setting;
        }

        if (isBoolean(path)) {
            setting = new BoolSetting(this, path, getBoolean(path, false), "");
        } else if (isInt(path)) {
            setting = new IntSetting(this, path, getInt(path, 1), "");
        }

        if (setting != null) {
            settings.put(path, setting);
            load();
        }
        return setting;
    }

    public void registerCommands() {
        for (Map.Entry<String, Command> entry : commands.entrySet()) {
            MinecraftServer.getServer().server.getCommandMap().register(entry.getKey(), this.commandName, entry.getValue());
        }
    }

    public void save() {
        try {
            config.save(configFile);
        } catch (IOException ex) {
            MinecraftServer.getServer().logSevere("Could not save " + configFile);
            ex.printStackTrace();
        }
    }

    public void saveWorldConfigs() {
        for (int i = 0; i < MinecraftServer.getServer().worlds.size(); ++i) {
            WorldServer worldserver = MinecraftServer.getServer().worlds.get(i);

            if (worldserver != null) {
                if (worldserver.cauldronConfig != null) {
                    worldserver.cauldronConfig.save();
                }
                if (worldserver.tileentityConfig != null) {
                    worldserver.tileentityConfig.save();
                }
                if (worldserver.sushchestvoConfig != null) {
                    worldserver.sushchestvoConfig.save();
                }
            }
        }
    }

    protected abstract void load();

    public void set(String path, Object val) {
        config.set(path, val);
    }

    public boolean isSet(String path) {
        return getMigratedValue(path) != null || config.isSet(path);
    }

    public boolean isInt(String path) {
        Object migrated = getMigratedValue(path);
        return migrated instanceof Number || config.isInt(path);
    }

    public boolean isBoolean(String path) {
        Object migrated = getMigratedValue(path);
        return migrated instanceof Boolean || config.isBoolean(path);
    }

    public boolean getBoolean(String path) {
        Object migrated = getMigratedValue(path);
        return migrated instanceof Boolean ? (Boolean) migrated : config.getBoolean(path);
    }

    public boolean getBoolean(String path, boolean def) {
        return getBoolean(path, def, true);
    }

    public boolean getBoolean(String path, boolean def, boolean useDefault) {
        Object migrated = getMigratedValue(path);
        if (migrated instanceof Boolean) {
            return (Boolean) migrated;
        }
        if (useDefault) {
            config.addDefault(path, def);
        }
        return config.getBoolean(path, def);
    }

    public int getInt(String path) {
        Object migrated = getMigratedValue(path);
        return migrated instanceof Number ? ((Number) migrated).intValue() : config.getInt(path);
    }

    public int getInt(String path, int def) {
        Object migrated = getMigratedValue(path);
        if (migrated instanceof Number) {
            return ((Number) migrated).intValue();
        }
        config.addDefault(path, def);
        return config.getInt(path, config.getInt(path));
    }

    private <T> List getList(String path, T def) {
        config.addDefault(path, def);
        return config.getList(path, config.getList(path));
    }

    public String getString(String path, String def) {
        return getString(path, def, true);
    }

    public String getString(String path, String def, boolean useDefault) {
        Object migrated = getMigratedValue(path);
        if (migrated instanceof String) {
            return (String) migrated;
        }
        if (useDefault) {
            config.addDefault(path, def);
        }
        return config.getString(path, def);
    }

    private Object getMigratedValue(String path) {
        return this instanceof CauldronConfig ? HaswellCoreConfigs.configs.getMigratedCauldronValue(path) : null;
    }

    public String getFakePlayer(String className, String defaultName) {
        return getString("fake-players." + className + ".username", defaultName);
    }
}
