package net.minecraftforge.cauldron;

import io.github.haswellcore.bootstrap.HaswellCoreRuntimeCompat;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import org.bukkit.inventory.InventoryHolder;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class CauldronUtils {
    private static boolean deobfuscated = false;

    public static boolean isOverridingUpdateEntity(Class<? extends TileEntity> c) {
        Class clazz = null;
        String method = deobfuscatedEnvironment() ? "updateEntity" : "func_145845_h"; // updateEntity
        try {
            clazz = c.getMethod(method).getDeclaringClass();
        } catch (Throwable e) {
            //e.printStackTrace(); no need for spam
        }

        return clazz != TileEntity.class;
    }

    public static boolean canTileEntityUpdate(Class<? extends TileEntity> c) {
        boolean canUpdate = false;
        try {
            Constructor<? extends TileEntity> ctor = c.getConstructor();
            TileEntity te = ctor.newInstance();
            canUpdate = te.canUpdate();
        } catch (Throwable e) {
            // ignore
        }
        return canUpdate;
    }

    public static <T> void dumpAndSortClassList(List<Class<? extends T>> classList) {
        List<String> sortedClassList = new ArrayList<String>();
        for (Class clazz : classList) {
            sortedClassList.add(clazz.getName());
        }
        Collections.sort(sortedClassList);
        if (MinecraftServer.tileEntityConfig.enableTECanUpdateWarning.getValue()) {
            for (String aSortedClassList : sortedClassList) {
                MinecraftServer.getServer().logInfo("Detected TE " + aSortedClassList + " with canUpdate set to true and no updateEntity override!. This is NOT good, please report to mod author as this can hurt performance.");
            }
        }
    }

    private static void restoreWorldLevelDat(File worldLevelDat, java.nio.file.Path previousMetadata)
            throws IOException {
        if (previousMetadata != null) {
            java.nio.file.Files.copy(previousMetadata, worldLevelDat.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } else {
            java.nio.file.Files.deleteIfExists(worldLevelDat.toPath());
        }
    }

    /**
     * Copies the container metadata into the legacy world directory before moving it. Doing the
     * metadata write after the move could strand the only world copy at the new path if that write
     * failed, while the next launch would mistake the partial migration for a completed one.
     */
    static void moveWorldWithLevelDat(File oldWorld, File newWorld, File sourceLevelDat) throws IOException {
        if (!oldWorld.isDirectory()) {
            throw new IOException("Missing source world directory: " + oldWorld);
        }
        if (!sourceLevelDat.isFile()) {
            throw new IOException("Missing source level.dat: " + sourceLevelDat);
        }
        if (newWorld.exists()) {
            throw new IOException("Migration destination already exists: " + newWorld);
        }

        File worldLevelDat = new File(oldWorld, "level.dat");
        if (worldLevelDat.exists() && !worldLevelDat.isFile()) {
            throw new IOException("World level.dat destination is not a file: " + worldLevelDat);
        }

        java.nio.file.Path stagedMetadata = null;
        java.nio.file.Path previousMetadata = null;
        boolean preserveBackup = false;
        try {
            stagedMetadata = java.nio.file.Files.createTempFile(oldWorld.toPath(),
                    ".haswellcore-level-dat-", ".tmp");
            java.nio.file.Files.copy(sourceLevelDat.toPath(), stagedMetadata,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);

            if (worldLevelDat.isFile()) {
                previousMetadata = java.nio.file.Files.createTempFile(oldWorld.toPath(),
                        ".haswellcore-level-dat-backup-", ".tmp");
                java.nio.file.Files.copy(worldLevelDat.toPath(), previousMetadata,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            try {
                java.nio.file.Files.move(stagedMetadata, worldLevelDat.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                stagedMetadata = null;
            } catch (IOException installFailure) {
                try {
                    restoreWorldLevelDat(worldLevelDat, previousMetadata);
                } catch (IOException restoreFailure) {
                    installFailure.addSuppressed(restoreFailure);
                    preserveBackup = previousMetadata != null;
                }
                throw installFailure;
            }

            try {
                com.google.common.io.Files.move(oldWorld, newWorld);
            } catch (IOException moveFailure) {
                // If a move implementation threw after renaming, return the world directory to
                // its source path before restoring its previous level.dat.
                if (!oldWorld.exists() && newWorld.isDirectory()) {
                    try {
                        com.google.common.io.Files.move(newWorld, oldWorld);
                    } catch (IOException directoryRestoreFailure) {
                        moveFailure.addSuppressed(directoryRestoreFailure);
                        preserveBackup = previousMetadata != null;
                        throw moveFailure;
                    }
                }
                // A failed move must not leave the source's level.dat replaced by the copy that
                // was staged for migration. Keep the backup if restoration itself fails.
                try {
                    restoreWorldLevelDat(worldLevelDat, previousMetadata);
                } catch (IOException restoreFailure) {
                    moveFailure.addSuppressed(restoreFailure);
                    preserveBackup = previousMetadata != null;
                }
                throw moveFailure;
            }
        } finally {
            if (stagedMetadata != null) {
                try {
                    java.nio.file.Files.deleteIfExists(stagedMetadata);
                } catch (IOException ignored) {
                    // A leftover staging file is harmless; do not hide the migration failure.
                }
            }
            if (previousMetadata != null && !preserveBackup) {
                File backupRoot = oldWorld.isDirectory() ? oldWorld : newWorld;
                try {
                    java.nio.file.Files.deleteIfExists(backupRoot.toPath().resolve(previousMetadata.getFileName()));
                } catch (IOException ignored) {
                    // The world and its new level.dat are already in place; a backup can be cleaned up later.
                }
            }
        }
    }

    public static boolean migrateWorlds(String worldType, String oldWorldContainer, String newWorldContainer, String worldName) {
        boolean result = true;
        File newWorld = new File(new File(newWorldContainer), worldName);
        File oldWorld = new File(new File(oldWorldContainer), worldName);

        if ((!newWorld.isDirectory()) && (oldWorld.isDirectory())) {
            MinecraftServer.getServer().logInfo("---- Migration of old " + worldType + " folder required ----");
            MinecraftServer.getServer().logInfo("HaswellCore has moved back to using the Forge World structure, your " + worldType + " folder will be moved to a new location in order to operate correctly.");
            MinecraftServer.getServer().logInfo("We will move this folder for you, but it will mean that you need to move it back should you wish to stop using Cauldron in the future.");
            MinecraftServer.getServer().logInfo("Attempting to move " + oldWorld + " to " + newWorld + "...");

            if (newWorld.exists()) {
                MinecraftServer.getServer().logSevere("A file or folder already exists at " + newWorld + "!");
                MinecraftServer.getServer().logInfo("---- Migration of old " + worldType + " folder failed ----");
                result = false;
            } else if (newWorld.getParentFile().mkdirs() || newWorld.getParentFile().exists()) {
                // Stage level.dat in the source directory so a failed copy cannot strand the world at the destination.
                try {
                    moveWorldWithLevelDat(oldWorld, newWorld,
                            new File(oldWorld.getParentFile(), "level.dat"));
                } catch (IOException exception) {
                    MinecraftServer.getServer().logSevere("Unable to move world data and level.dat safely.");
                    exception.printStackTrace();
                    result = false;
                }

                if (result) {
                    MinecraftServer.getServer().logInfo("Success! To restore " + worldType + " in the future, simply move " + newWorld + " to " + oldWorld);
                    MinecraftServer.getServer().logInfo("---- Migration of old " + worldType + " folder complete ----");
                } else {
                    MinecraftServer.getServer().logSevere("---- Migration of old " + worldType + " folder failed ----");
                }
            } else {
                MinecraftServer.getServer().logSevere("Could not create the parent directory for " + newWorld);
                result = false;
            }
        }
        return result;
    }

    public static InventoryHolder getOwner(TileEntity tileentity) {
        org.bukkit.block.BlockState state = tileentity.worldObj.getWorld().getBlockAt(tileentity.xCoord, tileentity.yCoord, tileentity.zCoord).getState();

        if (state instanceof InventoryHolder) {
            return (InventoryHolder) state;
        }

        return null;
    }

    public static boolean deobfuscatedEnvironment() {
        Boolean forgeDecision = HaswellCoreRuntimeCompat.getForgeDeobfuscatedEnvironment();
        if (forgeDecision != null) {
            // The class-byte probe below is unreliable after mods and transformers have added
            // their own resources: an MCP-named World.class can be visible even though FML
            // still needs to remap the runtime's obfuscated Minecraft classes. Keep the field
            // name selected by Forge's launch-time decision, not by the later classpath state.
            deobfuscated = forgeDecision.booleanValue();
            return deobfuscated;
        }

        try {
            // Older launch paths may not publish Forge's decision; preserve the original probe
            // as a compatibility fallback for those environments.
            byte[] bs = ((LaunchClassLoader) CauldronUtils.class.getClassLoader()).getClassBytes("net.minecraft.world.World");
            if (bs != null) {
                deobfuscated = true;
            }
        } catch (IOException e1) {
        }
        return deobfuscated;
    }
}
