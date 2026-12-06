package org.spigotmc;

import com.google.common.base.Throwables;
import io.github.haswellcore.HaswellCoreConfigs;
import io.github.haswellcore.util.HaswellCoreLang;
import gnu.trove.map.hash.TObjectIntHashMap;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

public class SpigotConfig {

    private static final File CONFIG_FILE = new File("spigot.yml");
    private static final String HEADER = "This is the main configuration file for Spigot.\n"
            + "As you can see, there's tons to configure. Some options may impact gameplay, so use\n"
            + "with caution, and make sure you know what each option does before configuring.\n"
            + "\n"
            + "If you need help with the configuration or have any questions related to HaswellCore,\n"
            + "\n"
            + "GitHub: https://github.com/Max-Haswell/Crucible-Haswell\n";
    public static boolean logCommands;
    public static boolean tabComplete;
    public static String whitelistMessage;
    public static String unknownCommandMessage;
    public static String serverFullMessage;
    public static String outdatedClientMessage = HaswellCoreLang.pick(
        "Outdated client! Please use {}", "Устаревший клиент! Пожалуйста, используйте {}");
    public static String outdatedServerMessage = HaswellCoreLang.pick(
        "Outdated server! I'm still on {}", "Устаревший сервер! Всё ещё на {}");
    public static int timeoutTime = 90; // Cauldron - raise to 90
    public static boolean restartOnCrash = false; // HaswellCore - off by default (owner request, v81); the watchdog still dumps all threads on hang
    public static String restartScript = "./start.sh";
    public static String restartMessage;
    public static boolean bungee;
    //HaswellCore note: removed unused config
    //public static boolean lateBind;
    //public static boolean disableStatSaving;
    //public static TObjectIntHashMap<String> forcedStats = new TObjectIntHashMap<String>();
    //public static int playerSample;
    public static int playerShuffle;
    public static int fullMatchRate;
    /*========================================================================*/
    static YamlConfiguration config;
    static int version;
    static Map<String, Command> commands;
    /*========================================================================*/

    public static void init() {
        config = YamlConfiguration.loadConfiguration(CONFIG_FILE);
        HaswellCoreConfigs.configs.migrateSpigotSettings(CONFIG_FILE);
        config.options().header(io.github.haswellcore.util.HaswellCoreLang.translateComment(HEADER));
        config.options().copyDefaults(true);

        commands = new HashMap<String, Command>();

        version = getInt("config-version", 7);
        set("config-version", 7);
        readConfig(SpigotConfig.class, null);
    }

    public static void registerCommands() {
        for (Map.Entry<String, Command> entry : commands.entrySet()) {
            net.minecraft.server.MinecraftServer.getServer().server.getCommandMap().register(entry.getKey(), "Spigot", entry.getValue());
        }

    }

    static void readConfig(Class<?> clazz, Object instance) {
        for (Method method : clazz.getDeclaredMethods()) {
            if (Modifier.isPrivate(method.getModifiers())) {
                if (method.getParameterTypes().length == 0 && method.getReturnType() == Void.TYPE) {
                    try {
                        method.setAccessible(true);
                        method.invoke(instance);
                    } catch (InvocationTargetException ex) {
                        Throwables.propagate(ex.getCause());
                    } catch (Exception ex) {
                        Bukkit.getLogger().log(Level.SEVERE, "Error invoking " + method, ex);
                    }
                }
            }
        }

        try {
            config.save(CONFIG_FILE);
        } catch (IOException ex) {
            Bukkit.getLogger().log(Level.SEVERE, "Could not save " + CONFIG_FILE, ex);
        }
    }

    private static void set(String path, Object val) {
        config.set(path, val);
    }

    private static boolean getBoolean(String path, boolean def) {
        config.addDefault(path, def);
        Object migrated = HaswellCoreConfigs.configs.getMigratedSpigotValue(path);
        return migrated instanceof Boolean ? (Boolean) migrated : config.getBoolean(path, config.getBoolean(path));
    }

    private static int getInt(String path, int def) {
        config.addDefault(path, def);
        Object migrated = HaswellCoreConfigs.configs.getMigratedSpigotValue(path);
        return migrated instanceof Number ? ((Number) migrated).intValue() : config.getInt(path, config.getInt(path));
    }

    private static <T> List getList(String path, T def) {
        config.addDefault(path, def);
        Object migrated = HaswellCoreConfigs.configs.getMigratedSpigotValue(path);
        return migrated instanceof List ? (List) migrated : config.getList(path, config.getList(path));
    }

    private static String getString(String path, String def) {
        config.addDefault(path, def);
        Object migrated = HaswellCoreConfigs.configs.getMigratedSpigotValue(path);
        return migrated instanceof String ? (String) migrated : config.getString(path, config.getString(path));
    }

    private static void logCommands() {
        logCommands = getBoolean("commands.log", true);
    }

    /* Cauldron - temp disable
    private static void replaceCommands()
    {
        if ( config.contains( "replace-commands" ) ) {
            set( "commands.replace-commands", config.getStringList( "replace-commands" ) );
            config.set( "replace-commands", null );
        }
        for ( String command : (List<String>) getList( "commands.replace-commands", Arrays.asList( "setblock", "summon", "testforblock", "tellraw" ) ) )
        {
            SimpleCommandMap.removeFallback( command );
            VanillaCommandWrapper.allowedCommands.add( command );
        }
    }*/

    private static void tabComplete() {
        tabComplete = getBoolean("commands.tab-complete", true);
    }

    private static String transform(String s) {
        return ChatColor.translateAlternateColorCodes('&', s).replaceAll("\\n", "\n");
    }

    private static void messages() {
        if (version < 4) {
            set("messages.outdated-client", outdatedClientMessage);
            set("messages.outdated-server", outdatedServerMessage);
        }

        // HaswellCore: player-facing message defaults follow haswellcore.language, so a Russian
        // install generates Russian kick/join messages instead of English ones. Values an
        // admin already has in spigot.yml always win - only fresh defaults are localized.
        whitelistMessage = transform(getString("messages.whitelist",
            HaswellCoreLang.pick("You are not whitelisted on this server!", "Вы не в белом списке этого сервера!")));
        unknownCommandMessage = transform(getString("messages.unknown-command",
            HaswellCoreLang.pick("Unknown command. Type \"/help\" for help.", "Неизвестная команда. Введите \"/help\" для справки.")));
        serverFullMessage = transform(getString("messages.server-full",
            HaswellCoreLang.pick("The server is full!", "Сервер заполнен!")));
        outdatedClientMessage = transform(getString("messages.outdated-client", outdatedClientMessage));
        outdatedServerMessage = transform(getString("messages.outdated-server", outdatedServerMessage));
    }

    private static void watchdog() {
        timeoutTime = getInt("settings.timeout-time", timeoutTime);
        restartOnCrash = getBoolean("settings.restart-on-crash", restartOnCrash);
        restartScript = getString("settings.restart-script", restartScript);
        restartMessage = transform(getString("messages.restart",
            HaswellCoreLang.pick("Server is restarting", "Сервер перезапускается")));
        commands.put("restart", new RestartCommand("restart"));
        WatchdogThread.doStart(timeoutTime, restartOnCrash);
    }

    private static void bungee() {
        if (version < 4) {
            set("settings.bungeecord", false);
            System.out.println("Oudated config, disabling BungeeCord support!");
        }
        bungee = getBoolean("settings.bungeecord", false);
    }

    private static void nettyThreads() {
        if (version < 7)
            set("settings.netty-threads", -1);
        int count = getInt("settings.netty-threads", -1);
        count = count == -1 ? Runtime.getRuntime().availableProcessors() : count;
        System.setProperty("io.netty.eventLoopThreads", Integer.toString(count));
        // Pre-format: the JUL->log4j bridge hands the template over unexpanded,
        // so a {0} placeholder would reach the console literally.
        Bukkit.getLogger().log(Level.INFO, "Using " + count + " threads for Netty based IO");
    }

    //HaswellCore note: removed unused config
//    private static void lateBind() {
//        lateBind = getBoolean("settings.late-bind", false);
//    }

    //HaswellCore note: removed unused config
//    private static void stats() {
//        disableStatSaving = getBoolean("stats.disable-saving", false);
//
//        if (!config.contains("stats.forced-stats")) {
//            config.createSection("stats.forced-stats");
//        }
//
//        ConfigurationSection section = config.getConfigurationSection("stats.forced-stats");
//        for (String name : section.getKeys(true)) {
//            if (section.isInt(name)) {
//                forcedStats.put(name, section.getInt(name));
//            }
//        }
//
//        if (disableStatSaving && section.getInt("achievement.openInventory", 0) < 1) {
//            Bukkit.getLogger().warning("*** WARNING *** stats.disable-saving is true but stats.forced-stats.achievement.openInventory" +
//                    " isn't set to 1. Disabling stat saving without forcing the achievement may cause it to get stuck on the player's " +
//                    "screen.");
//        }
//    }

    private static void tpsCommand() {
        commands.put("tps", new TicksPerSecondCommand("tps"));
    }

    //HaswellCore note: removed unused config
//    private static void playerSample() {
//        playerSample = getInt("settings.sample-count", 12);
//        System.out.println("Server Ping Player Sample Count: " + playerSample);
//    }

    private static void playerShuffle() {
        playerShuffle = getInt("settings.player-shuffle", 0);
    }

    private static void fullMatchRate() {
        fullMatchRate = getInt("settings.fullMatchRate", 10);
    }

    //thermos start - Add getconfig method to spigot
    public static YamlConfiguration getConfig() {
        return config;
    }
    //thermos end
}
