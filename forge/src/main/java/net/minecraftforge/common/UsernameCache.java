package net.minecraftforge.common;

import static com.google.common.base.Preconditions.checkNotNull;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.common.base.Charsets;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Maps;
import com.google.common.io.Files;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import cpw.mods.fml.relauncher.FMLInjectionData;

/**
 * Caches player's last known usernames
 * <p>
 * Modders should use {@link #getLastKnownUsername(UUID)} to determine a players
 * last known username.<br>
 * For convenience, {@link #getMap()} is provided to get an immutable copy of
 * the caches underlying map.
 */
public final class UsernameCache {

    private static Map<UUID, String> map = Maps.newHashMap();
    private static final Object CACHE_LOCK = new Object();
    private static volatile long saveGeneration;

    private static final Charset charset = Charsets.UTF_8;

    private static final File saveFile = new File( /* The minecraft dir */(File) FMLInjectionData.data()[6], "usernamecache.json");
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    private static final Logger log = LogManager.getLogger(UsernameCache.class);

    private UsernameCache() {}

    /**
     * Set a player's current username
     * 
     * @param uuid
     *            the player's {@link java.util.UUID UUID}
     * @param username
     *            the player's username
     */
    protected static void setUsername(UUID uuid, String username)
    {
        checkNotNull(uuid);
        checkNotNull(username);

        synchronized (CACHE_LOCK)
        {
            if (username.equals(map.get(uuid))) return;
            map.put(uuid, username);
        }
        save();
    }

    /**
     * Remove a player's username from the cache
     * 
     * @param uuid
     *            the player's {@link java.util.UUID UUID}
     * @return if the cache contained the user
     */
    protected static boolean removeUsername(UUID uuid)
    {
        checkNotNull(uuid);

        boolean removed;
        synchronized (CACHE_LOCK)
        {
            removed = map.remove(uuid) != null;
        }
        if (removed)
        {
            save();
        }
        return removed;
    }

    /**
     * Get the player's last known username
     * <p>
     * <b>May be <code>null</code></b>
     * 
     * @param uuid
     *            the player's {@link java.util.UUID UUID}
     * @return the player's last known username, or <code>null</code> if the
     *         cache doesn't have a record of the last username
     */
    @Nullable
    public static String getLastKnownUsername(UUID uuid)
    {
        checkNotNull(uuid);
        synchronized (CACHE_LOCK)
        {
            return map.get(uuid);
        }
    }

    /**
     * Check if the cache contains the given player's username
     * 
     * @param uuid
     *            the player's {@link java.util.UUID UUID}
     * @return if the cache contains a username for the given player
     */
    public static boolean containsUUID(UUID uuid)
    {
        checkNotNull(uuid);
        synchronized (CACHE_LOCK)
        {
            return map.containsKey(uuid);
        }
    }

    /**
     * Get an immutable copy of the cache's underlying map
     * 
     * @return the map
     */
    public static Map<UUID, String> getMap()
    {
        synchronized (CACHE_LOCK)
        {
            return ImmutableMap.copyOf(map);
        }
    }

    /**
     * Save the cache to file
     */
    protected static void save()
    {
        final String data;
        final long generation;
        synchronized (CACHE_LOCK)
        {
            data = gson.toJson(map);
            generation = ++saveGeneration;
        }
        new SaveThread(data, generation).start();
    }

    /**
     * Load the cache from file
     */
    protected static void load()
    {
        synchronized (CACHE_LOCK)
        {
            if (!saveFile.exists()) return;

            try
            {
                String json = Files.toString(saveFile, charset);
                Type type = new TypeToken<Map<UUID, String>>() {}.getType();
                map = gson.fromJson(json, type);
            }
            catch (JsonSyntaxException e)
            {
                log.error("Could not parse username cache file as valid json, deleting file", e);
                saveFile.delete();
            }
            catch (IOException e)
            {
                // A transient read error does not prove the cache is corrupt; keep the file for recovery.
                log.error("Failed to read username cache file from disk; leaving it untouched", e);
            }
            finally
            {
                // Can sometimes occur when the json file is malformed
                if (map == null)
                {
                    map = Maps.newHashMap();
                }
            }
        }
    }

    static void writeAtomically(String data, File target) throws IOException
    {
        byte[] contents = data.getBytes(charset);
        Path destination = resolveSaveTarget(target.toPath());
        Path parent = destination.getParent();
        if (parent == null)
        {
            throw new IOException("Username cache file has no parent directory: " + target);
        }
        java.nio.file.Files.createDirectories(parent);

        Set<PosixFilePermission> permissions = null;
        if (java.nio.file.Files.exists(destination))
        {
            try
            {
                permissions = java.nio.file.Files.getPosixFilePermissions(destination);
            }
            catch (IOException unsupported)
            {
                // POSIX permissions are not available on every filesystem.
            }
            catch (UnsupportedOperationException unsupported)
            {
                // POSIX permissions are not available on every filesystem.
            }
        }

        Path stagedFile = java.nio.file.Files.createTempFile(parent, "usernamecache-", ".tmp");
        boolean moved = false;
        try
        {
            java.nio.file.Files.write(stagedFile, contents);
            if (permissions != null)
            {
                try
                {
                    java.nio.file.Files.setPosixFilePermissions(stagedFile, permissions);
                }
                catch (IOException failedToCopyPermissions)
                {
                    log.warn("Failed to preserve permissions on username cache %s: %s",
                            destination, failedToCopyPermissions.getMessage());
                }
                catch (UnsupportedOperationException unsupported)
                {
                    // The target filesystem does not support POSIX permissions.
                }
            }
            replaceCacheFile(stagedFile, destination);
            moved = true;
        }
        finally
        {
            if (!moved)
            {
                java.nio.file.Files.deleteIfExists(stagedFile);
            }
        }
    }

    private static Path resolveSaveTarget(Path path) throws IOException
    {
        Path destination = path.toAbsolutePath().normalize();
        Set<Path> visited = new HashSet<Path>();
        while (java.nio.file.Files.isSymbolicLink(destination))
        {
            if (!visited.add(destination))
            {
                throw new IOException("Symbolic link loop in username cache path: " + destination);
            }
            Path link = java.nio.file.Files.readSymbolicLink(destination);
            destination = link.isAbsolute() ? link : destination.getParent().resolve(link);
            destination = destination.toAbsolutePath().normalize();
        }
        return destination;
    }

    static void replaceCacheFile(Path stagedFile, Path destination) throws IOException
    {
        try
        {
            java.nio.file.Files.move(stagedFile, destination, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        }
        catch (AtomicMoveNotSupportedException | FileAlreadyExistsException unsupported)
        {
            java.nio.file.Files.move(stagedFile, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Used for saving the {@link com.google.gson.Gson#toJson(Object) Gson}
     * representation of the cache to disk
     */
    private static class SaveThread extends Thread {

        /** The data that will be saved to disk */
        private final String data;
        private final long generation;

        public SaveThread(String data, long generation)
        {
            this.data = data;
            this.generation = generation;
        }

        @Override
        public void run()
        {
            try
            {
                synchronized (saveFile)
                {
                    // Older snapshots may be scheduled after newer ones; never overwrite the latest cache.
                    if (generation != saveGeneration) return;
                    writeAtomically(data, saveFile);
                }
            }
            catch (IOException e)
            {
                log.error("Failed to save username cache to file!", e);
            }
        }
    }
}