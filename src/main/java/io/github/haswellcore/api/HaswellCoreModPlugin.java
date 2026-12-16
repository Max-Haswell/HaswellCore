package io.github.haswellcore.api;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventException;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.InvalidDescriptionException;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginLoader;
import org.bukkit.plugin.PluginLogger;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.TimedRegisteredListener;

import com.avaje.ebean.EbeanServer;
import com.google.common.base.Charsets;

/**
 * HaswellCore (HC-06): ready-to-use base class for Bukkit plugins that live inside a
 * Forge mod instead of a jar in {@code plugins/}.
 *
 * <p>A mod extends this class, overrides {@link #onEnable()} / {@link #onDisable()} (and
 * optionally {@link #onLoad()}, {@link #onCommand}), and registers the instance through
 * {@link HaswellCoreAPI#registerModPlugin(Plugin)}. The plugin then behaves like a normal
 * Bukkit plugin: it is visible in {@code /plugins}, has a working {@code registerEvents}
 * (the stub {@link ModPluginLoader} scans {@code @EventHandler} methods exactly like
 * {@code JavaPluginLoader} does), a per-plugin {@code config.yml} under
 * {@code plugins/<Name>/}, a prefixed logger, and the full enable/disable lifecycle with
 * {@link PluginEnableEvent} / {@link PluginDisableEvent} fired around it.</p>
 *
 * <p>Public contract for mods: the overridden hooks and the inherited Bukkit plugin API
 * must keep working across core updates.</p>
 */
public class HaswellCoreModPlugin implements Plugin {

    /** Programmatic description of this mod plugin; never null after construction. */
    private final PluginDescriptionFile description;
    /** Stub loader giving this plugin a working Bukkit lifecycle. */
    private final ModPluginLoader loader = new ModPluginLoader();
    private File dataFolder;
    private File configFile;

    private FileConfiguration config;
    private PluginLogger logger;
    private boolean isEnabled;
    private boolean naggable;

    public HaswellCoreModPlugin() {
        this("HaswellModPlugin", "1.0");
    }

    /**
     * @param name plugin name - also the {@code /plugins} entry and the data folder name.
     * @param version version string shown by {@code /version}/plugins. The description's
     *     informational main-class field is set to the name: a mod plugin has no jar main
     *     class, and nothing in the injected-plugin path reads it.
     */
    public HaswellCoreModPlugin(String name, String version) {
        this(new PluginDescriptionFile(name, version, name));
    }

    /**
     * @param description programmatic description; its name becomes the {@code /plugins}
     *     entry and the data folder name, its version is shown in {@code /version}/plugins.
     */
    public HaswellCoreModPlugin(PluginDescriptionFile description) {
        if (description == null) {
            throw new IllegalArgumentException("description must not be null");
        }
        this.description = description;
        // Keep the paths unresolved until the plugin API is first used. FML constructs mod
        // instances before the dedicated server parses its options, so resolving here would
        // create a fallback plugins/ directory before --plugins is known.
    }

    /**
     * The server's plugins folder, resolved the same way {@code CraftServer} resolves it
     * (the {@code plugins} option), with a {@code plugins/} fallback for the rare case the
     * option is not available yet.
     */
    private static File pluginsFolder() {
        try {
            Object value = net.minecraft.server.MinecraftServer.options.valueOf("plugins");
            if (value instanceof File) {
                return (File) value;
            }
        } catch (Throwable ignored) {
            // Options not initialized yet (server still bootstrapping).
        }
        return new File("plugins");
    }

    /**
     * Re-resolves the folder because Forge constructs mod instances before server options
     * are parsed. If an early call used the fallback, switch to the configured directory
     * as soon as it becomes available and discard any config cached from the old location.
     */
    private synchronized File resolveDataFolder() {
        File resolved = new File(pluginsFolder(), description.getName());
        if (dataFolder == null || !dataFolder.equals(resolved)) {
            dataFolder = resolved;
            configFile = new File(resolved, "config.yml");
            config = null;
        }
        if (!dataFolder.exists()) {
            // Best effort; config saving retries implicitly through saveResource.
            dataFolder.mkdirs();
        }
        return dataFolder;
    }

    @Override
    public File getDataFolder() {
        return resolveDataFolder();
    }

    @Override
    public PluginDescriptionFile getDescription() {
        return description;
    }

    @Override
    public String getName() {
        return description.getName();
    }

    @Override
    public Server getServer() {
        // Mod instances are often constructed during FML preInit, before CraftServer exists.
        // Resolve the live Bukkit server when the plugin API is used instead of freezing null
        // into the instance at construction time.
        return Bukkit.getServer();
    }

    @Override
    public PluginLoader getPluginLoader() {
        return loader;
    }

    /**
     * Convenience for code that expects a {@code JavaPlugin}-style handle: the mod's own
     * class loader (the one that loaded this plugin subclass).
     */
    public ClassLoader getClassLoader() {
        return getClass().getClassLoader();
    }

    @Override
    public boolean isEnabled() {
        return isEnabled;
    }

    /**
     * Lifecycle switch mirroring {@code JavaPlugin#setEnabled}: flips the enabled flag and
     * calls {@link #onEnable()} / {@link #onDisable()}. Driven by the plugin manager through
     * the stub loader - mods never call this directly.
     */
    private void setEnabled(final boolean enabled) {
        if (isEnabled != enabled) {
            isEnabled = enabled;
            if (isEnabled) {
                onEnable();
            } else {
                onDisable();
            }
        }
    }

    /** Mod override point - called once after {@link HaswellCoreAPI#registerModPlugin}. */
    @Override
    public void onEnable() {
        // Nothing to do by default.
    }

    /** Mod override point - called on disable and on {@code uninjectModPlugin}. */
    @Override
    public void onDisable() {
        // Nothing to do by default.
    }

    /** Mod override point - called by {@link HaswellCoreAPI#registerModPlugin} before the plugin is enabled. */
    @Override
    public void onLoad() {
        // Nothing to do by default.
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return null;
    }

    @Override
    public Logger getLogger() {
        PluginLogger current = logger;
        if (current == null) {
            current = new PluginLogger(this);
            logger = current;
        }
        return current;
    }

    @Override
    public FileConfiguration getConfig() {
        resolveDataFolder();
        if (config == null) {
            reloadConfig();
        }
        return config;
    }

    @Override
    public void reloadConfig() {
        resolveDataFolder();
        // HC-06 review: always re-read the file - a reload that only loads when the field
        // is null never sees edits made while the plugin was running.
        config = YamlConfiguration.loadConfiguration(configFile);
        InputStream defaults = getResource("config.yml");
        if (defaults != null) {
            try {
                YamlConfiguration defConfig = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(defaults, Charsets.UTF_8));
                config.setDefaults(defConfig);
            } finally {
                closeQuietly(defaults);
            }
        }
    }

    @Override
    public void saveConfig() {
        resolveDataFolder();
        // HC-06 review: saveConfig() before getConfig() used to NPE on the null field.
        if (config == null) {
            reloadConfig();
        }
        try {
            config.save(configFile);
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not save config to " + configFile, ex);
        }
    }

    @Override
    public void saveDefaultConfig() {
        resolveDataFolder();
        if (!configFile.exists()) {
            saveResource("config.yml", false);
        }
    }

    @Override
    public void saveResource(String resourcePath, boolean replace) {
        if (resourcePath == null || resourcePath.equals("")) {
            throw new IllegalArgumentException("ResourcePath cannot be null or empty");
        }
        resourcePath = resourcePath.replace('\\', '/');
        File currentDataFolder = resolveDataFolder();
        // HC-06 review: resource paths come from mod code - refuse anything that escapes
        // the data folder through "..", so a broken or malicious mod cannot write over
        // the server root.
        java.nio.file.Path root = currentDataFolder.toPath().toAbsolutePath().normalize();
        java.nio.file.Path resolved = root.resolve(resourcePath).normalize();
        if (!resolved.startsWith(root)) {
            getLogger().severe("Refusing to save resource outside the data folder: " + resourcePath);
            return;
        }
        Path destination;
        try {
            destination = resolveResourceDestination(resolved);
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not resolve resource destination " + resolved, ex);
            return;
        }
        File outFile = destination.toFile();
        File outParent = outFile.getParentFile();
        if (outParent == null) {
            getLogger().severe("Could not determine parent directory for " + outFile);
            return;
        }
        try {
            Files.createDirectories(outParent.toPath());
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not create directory " + outParent, ex);
            return;
        }
        if (!outFile.exists() || replace) {
            InputStream in = getResource(resourcePath);
            if (in != null) {
                File temporaryFile = null;
                try {
                    Set<PosixFilePermission> permissions = null;
                    if (Files.exists(destination)) {
                        try {
                            permissions = Files.getPosixFilePermissions(destination);
                        } catch (IOException unsupported) {
                            // POSIX permissions are not available on every filesystem.
                        } catch (UnsupportedOperationException unsupported) {
                            // POSIX permissions are not available on every filesystem.
                        }
                    }

                    // Write beside the resolved destination so failures leave the previous
                    // resource intact and an existing symlink continues to point to its target.
                    temporaryFile = Files.createTempFile(outParent.toPath(), "hccore-", ".tmp").toFile();
                    try (InputStream input = in; OutputStream out = Files.newOutputStream(temporaryFile.toPath())) {
                        byte[] buf = new byte[8192];
                        int length;
                        while ((length = input.read(buf)) != -1) {
                            out.write(buf, 0, length);
                        }
                    }
                    if (permissions != null) {
                        try {
                            Files.setPosixFilePermissions(temporaryFile.toPath(), permissions);
                        } catch (IOException ignored) {
                            // Keep the staged file's defaults if the filesystem cannot copy the old mode.
                        } catch (UnsupportedOperationException ignored) {
                            // POSIX permissions are not available on every filesystem.
                        }
                    }
                    if (replace) {
                        replaceResourceFile(temporaryFile.toPath(), destination);
                    } else {
                        // No REPLACE_EXISTING: if another writer created the file after the
                        // initial check, preserve it and report the race instead of overwriting.
                        Files.move(temporaryFile.toPath(), destination);
                    }
                    temporaryFile = null;
                } catch (FileAlreadyExistsException anotherWriterWon) {
                    getLogger().warning("Could not save " + outFile.getName() + " to " + outFile
                            + " because " + outFile.getName() + " already exists.");
                } catch (IOException ex) {
                    getLogger().log(Level.SEVERE, "Could not save resource " + resourcePath + " to " + outFile, ex);
                } finally {
                    // Close the resource even when creating or writing the temporary file fails.
                    closeQuietly(in);
                    if (temporaryFile != null) {
                        temporaryFile.delete();
                    }
                }
            } else {
                getLogger().severe("The resource " + resourcePath + " does not exist");
            }
        } else {
            getLogger().warning("Could not save " + outFile.getName() + " to " + outFile
                    + " because " + outFile.getName() + " already exists.");
        }
    }

    private static Path resolveResourceDestination(Path path) throws IOException {
        Path destination = path.toAbsolutePath().normalize();
        Set<Path> visited = new HashSet<Path>();
        while (Files.isSymbolicLink(destination)) {
            if (!visited.add(destination)) {
                throw new IOException("Symbolic link loop in plugin resource destination: " + destination);
            }
            Path link = Files.readSymbolicLink(destination);
            destination = link.isAbsolute() ? link : destination.getParent().resolve(link);
            destination = destination.toAbsolutePath().normalize();
        }
        return destination;
    }

    private static void replaceResourceFile(Path temporary, Path destination) throws IOException {
        try {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException unsupported) {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Resolves a resource next to the mod classes (inside the mod jar), so a mod can ship
     * a default {@code config.yml} the same way a jar plugin does.
     */
    @Override
    public InputStream getResource(String filename) {
        if (filename == null) {
            throw new IllegalArgumentException("Filename cannot be null");
        }
        return getClass().getClassLoader().getResourceAsStream(filename);
    }

    @Override
    public boolean isNaggable() {
        return naggable;
    }

    @Override
    public void setNaggable(boolean canNag) {
        naggable = canNag;
    }

    @Override
    public EbeanServer getDatabase() {
        return null; // mod plugins carry no database
    }

    @Override
    public ChunkGenerator getDefaultWorldGenerator(String worldName, String id) {
        return null;
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        try {
            if (closeable != null) {
                closeable.close();
            }
        } catch (IOException ignored) {
            // Nothing useful to do.
        }
    }

    /**
     * Stub {@link PluginLoader} giving a mod plugin the lifecycle Bukkit expects from file
     * plugins: enable/disable through the manager fire {@link PluginEnableEvent} /
     * {@link PluginDisableEvent}, and {@code createRegisteredListeners} builds listeners by
     * scanning {@code @EventHandler} methods exactly like {@code JavaPluginLoader} does for
     * jar plugins (same signature validation, same {@code TimedRegisteredListener} handling,
     * same exception wrapping).
     */
    private static final class ModPluginLoader implements PluginLoader {

        @Override
        public Plugin loadPlugin(File file) throws InvalidPluginException {
            throw new InvalidPluginException("Mod plugins are injected programmatically and have no plugin file");
        }

        @Override
        public PluginDescriptionFile getPluginDescription(File file) throws InvalidDescriptionException {
            throw new InvalidDescriptionException("Mod plugins are injected programmatically and have no plugin file");
        }

        @Override
        public Pattern[] getPluginFileFilters() {
            return new Pattern[0];
        }

        @Override
        public Map<Class<? extends Event>, Set<RegisteredListener>> createRegisteredListeners(Listener listener, Plugin plugin) {
            if (listener == null || plugin == null) {
                throw new IllegalArgumentException("Listener and plugin must not be null");
            }
            Map<Class<? extends Event>, Set<RegisteredListener>> ret =
                    new HashMap<Class<? extends Event>, Set<RegisteredListener>>();
            Set<Method> methods = new HashSet<Method>();
            for (Method method : listener.getClass().getMethods()) {
                methods.add(method);
            }
            for (Method method : listener.getClass().getDeclaredMethods()) {
                methods.add(method);
            }
            boolean useTimings = plugin.getServer().getPluginManager().useTimings();
            for (final Method method : methods) {
                final EventHandler eh = method.getAnnotation(EventHandler.class);
                if (eh == null) {
                    continue;
                }
                final Class<?> checkClass;
                if (method.getParameterTypes().length != 1
                        || !Event.class.isAssignableFrom(checkClass = method.getParameterTypes()[0])) {
                    plugin.getLogger().severe(plugin.getDescription().getFullName()
                            + " attempted to register an invalid EventHandler method signature \""
                            + method.toGenericString() + "\" in " + listener.getClass());
                    continue;
                }
                final Class<? extends Event> eventClass = checkClass.asSubclass(Event.class);
                method.setAccessible(true);
                Set<RegisteredListener> eventSet = ret.get(eventClass);
                if (eventSet == null) {
                    eventSet = new HashSet<RegisteredListener>();
                    ret.put(eventClass, eventSet);
                }
                EventExecutor executor = new EventExecutor() {
                    @Override
                    public void execute(Listener listener, Event event) throws EventException {
                        try {
                            if (!eventClass.isAssignableFrom(event.getClass())) {
                                return;
                            }
                            method.invoke(listener, event);
                        } catch (InvocationTargetException ex) {
                            throw new EventException(ex.getCause());
                        } catch (Throwable t) {
                            throw new EventException(t);
                        }
                    }
                };
                if (useTimings) {
                    eventSet.add(new TimedRegisteredListener(listener, executor, eh.priority(), plugin, eh.ignoreCancelled(), eventClass)); // HaswellCore (HC-09)
                } else {
                    eventSet.add(new RegisteredListener(listener, executor, eh.priority(), plugin, eh.ignoreCancelled(), eventClass)); // HaswellCore (HC-09)
                }
            }
            return ret;
        }

        @Override
        public void enablePlugin(Plugin plugin) {
            if (!(plugin instanceof HaswellCoreModPlugin)) {
                throw new IllegalArgumentException("Plugin is not associated with this PluginLoader");
            }
            if (!plugin.isEnabled()) {
                plugin.getLogger().info("Enabling " + plugin.getDescription().getFullName());
                try {
                    ((HaswellCoreModPlugin) plugin).setEnabled(true);
                } catch (Throwable ex) {
                    Bukkit.getServer().getLogger().log(Level.SEVERE,
                            "Error occurred while enabling " + plugin.getDescription().getFullName()
                                    + " (Is it up to date?)", ex);
                }
                // Same ordering as JavaPluginLoader: onEnable first, then the event.
                Bukkit.getServer().getPluginManager().callEvent(new PluginEnableEvent(plugin));
            }
        }

        @Override
        public void disablePlugin(Plugin plugin) {
            if (!(plugin instanceof HaswellCoreModPlugin)) {
                throw new IllegalArgumentException("Plugin is not associated with this PluginLoader");
            }
            if (plugin.isEnabled()) {
                plugin.getLogger().info("Disabling " + plugin.getDescription().getFullName());
                // Same ordering as JavaPluginLoader: event first, then onDisable.
                try {
                    Bukkit.getServer().getPluginManager().callEvent(new PluginDisableEvent(plugin));
                } finally {
                    try {
                        ((HaswellCoreModPlugin) plugin).setEnabled(false);
                    } catch (Throwable ex) {
                        Bukkit.getServer().getLogger().log(Level.SEVERE,
                                "Error occurred while disabling " + plugin.getDescription().getFullName()
                                        + " (Is it up to date?)", ex);
                    } finally {
                        // JavaPluginLoader performs these cleanup steps after onDisable. Mod
                        // plugins use a different loader, so the manager cannot do them for us.
                        // Nest finally blocks so one failing cleanup does not leak the rest.
                        final Server server = plugin.getServer();
                        try {
                            server.getScheduler().cancelTasks(plugin);
                        } finally {
                            try {
                                server.getServicesManager().unregisterAll(plugin);
                            } finally {
                                try {
                                    HandlerList.unregisterAll(plugin);
                                } finally {
                                    try {
                                        server.getMessenger().unregisterIncomingPluginChannel(plugin);
                                    } finally {
                                        server.getMessenger().unregisterOutgoingPluginChannel(plugin);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}