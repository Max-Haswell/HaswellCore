package org.spigotmc;

import co.aikar.timings.MinecraftTimings;
import co.aikar.timings.Timing;
import gnu.trove.set.TByteSet;
import gnu.trove.set.hash.TByteHashSet;

import java.util.ArrayList;
import java.util.List;

public class AntiXray {

    private static final Timing update = MinecraftTimings.antiXrayUpdateTimer;
    private static final Timing obfuscate = MinecraftTimings.antiXrayObfuscateTimer;
    /*========================================================================*/
    // Used to keep track of which blocks to obfuscate
    private final boolean[] obfuscateBlocks = new boolean[Short.MAX_VALUE];
    // Used to select a random replacement ore
    private final byte[] replacementOres;

    public AntiXray(SpigotWorldConfig config) {
        List<Integer> hiddenBlocks = supportedBlockIds(config.hiddenBlocks);
        List<Integer> replaceBlocks = supportedBlockIds(config.replaceBlocks);

        // Set all listed blocks as true to be obfuscated. The wire format this class edits stores
        // the low byte of each block ID first; extended IDs need a different serializer and are
        // deliberately ignored here rather than wrapping into an unrelated vanilla block.
        List<Integer> blocksToObfuscate = config.engineMode == 2 ? replaceBlocks : hiddenBlocks;
        for (int id : blocksToObfuscate) {
            if (net.minecraft.block.Block.getBlockById(id) != null) {
                obfuscateBlocks[id] = true;
            }
        }

        // Build the replacement list from valid, non-tile-entity hidden blocks.
        TByteSet blocks = new TByteHashSet();
        for (int id : hiddenBlocks) {
            net.minecraft.block.Block block = net.minecraft.block.Block.getBlockById(id);
            if (block != null && !block.hasTileEntity()) {
                blocks.add((byte) id);
            }
        }
        replacementOres = blocks.toArray();
    }

    private static List<Integer> supportedBlockIds(List<?> configured) {
        List<Integer> ids = new ArrayList<Integer>();
        if (configured == null) {
            return ids;
        }

        for (Object value : configured) {
            if (!(value instanceof Number)) {
                continue;
            }

            Number number = (Number) value;
            long id = number.longValue();
            if (id >= 0 && id <= 255 && number.doubleValue() == (double) id) {
                ids.add((int) id);
            }
        }
        return ids;
    }

    private static boolean isLoaded(net.minecraft.world.World world, int x, int y, int z, int radius) {
        return world.blockExists(x, y, z)
                || (radius > 0
                && (isLoaded(world, x + 1, y, z, radius - 1)
                || isLoaded(world, x - 1, y, z, radius - 1)
                || isLoaded(world, x, y + 1, z, radius - 1)
                || isLoaded(world, x, y - 1, z, radius - 1)
                || isLoaded(world, x, y, z + 1, radius - 1)
                || isLoaded(world, x, y, z - 1, radius - 1)));
    }

    private static boolean hasTransparentBlockAdjacent(net.minecraft.world.World world, int x, int y, int z, int radius) {
        // Treat unloaded/out-of-world positions as transparent instead of asking getBlock to load
        // them; this deliberately fails open at chunk borders rather than generating void chunks.
        if (!world.blockExists(x, y, z)) {
            return true;
        }
        return !world.getBlock(x, y, z).isNormalCube() /* isSolidBlock */
                || (radius > 0
                && (hasTransparentBlockAdjacent(world, x + 1, y, z, radius - 1)
                || hasTransparentBlockAdjacent(world, x - 1, y, z, radius - 1)
                || hasTransparentBlockAdjacent(world, x, y + 1, z, radius - 1)
                || hasTransparentBlockAdjacent(world, x, y - 1, z, radius - 1)
                || hasTransparentBlockAdjacent(world, x, y, z + 1, radius - 1)
                || hasTransparentBlockAdjacent(world, x, y, z - 1, radius - 1)));
    }

    /**
     * Starts the timings handler, then updates all blocks within the set radius
     * of the given coordinate, revealing them if they are hidden ores.
     */
    public void updateNearbyBlocks(net.minecraft.world.World world, int x, int y, int z) {
        SpigotWorldConfig config = world.getSpigotConfig();
        if (config != null && config.antiXray) {
            update.startTiming();
            updateNearbyBlocks(world, x, y, z, 2, false); // 2 is the radius, we shouldn't change it as that would make it exponentially slower
            update.stopTiming();
        }
    }

    /**
     * Removes all non exposed ores from the chunk buffer.
     */
    public void obfuscate(int chunkX, int chunkZ, int bitmask, byte[] buffer, net.minecraft.world.World world) {
        obfuscate(chunkX, chunkZ, bitmask, buffer, 0, buffer == null ? 0 : buffer.length, world);
    }

    /** Obfuscates one chunk's payload inside a possibly shared bulk-packet buffer. */
    public void obfuscate(int chunkX, int chunkZ, int bitmask, byte[] buffer, int offset, int length, net.minecraft.world.World world) {
        if (buffer == null || offset < 0 || length < 0 || offset > buffer.length || length > buffer.length - offset) {
            return;
        }

        SpigotWorldConfig config = world.getSpigotConfig();
        if (config != null && config.antiXray) {
            obfuscate.startTiming();
            // Initial radius to search around for air
            int initialRadius = 1;
            // Which block in the buffer we are looking at, anywhere from 0 to 16^4
            int index = offset;
            int endIndex = offset + length;
            // The iterator marking which random replacement block we should use next
            int randomOre = 0;

            // Chunk corner X and Z blocks
            int startX = chunkX << 4;
            int startZ = chunkZ << 4;

            // Chunks can have up to 16 sections
            for (int i = 0; i < 16; i++) {
                // If the bitmask indicates this chunk is sent...
                if ((bitmask & 1 << i) != 0) {
                    // Work through all blocks in the chunk, y,z,x
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                // Do not let a short chunk payload run into the following chunk in a bulk packet.
                                if (index >= endIndex) {
                                    continue;
                                }
                                // Grab the block ID in the buffer.
                                // TODO: extended IDs are not yet supported
                                int blockId = buffer[index] & 0xFF;
                                // Check if the block should be obfuscated
                                if (obfuscateBlocks[blockId]) {
                                    // TODO: Don't really understand this, but if radius is not 0 and the world isn't loaded, bail out
                                    if (initialRadius != 0 && !isLoaded(world, startX + x, (i << 4) + y, startZ + z, initialRadius)) {
                                        continue;
                                    }
                                    // On the otherhand, if radius is 0, or the nearby blocks are all non air, we can obfuscate
                                    if (initialRadius == 0 || !hasTransparentBlockAdjacent(world, startX + x, (i << 4) + y, startZ + z, initialRadius)) {
                                        switch (config.engineMode) {
                                            case 1:
                                                // Replace with stone
                                                buffer[index] = 1;
                                                break;
                                            case 2:
                                                // An empty/invalid hide list is valid YAML, but cannot supply replacements.
                                                if (replacementOres.length == 0) {
                                                    break;
                                                }
                                                // Replace with a random configured hidden block.
                                                if (randomOre >= replacementOres.length) {
                                                    randomOre = 0;
                                                }
                                                buffer[index] = replacementOres[randomOre++];
                                                break;
                                        }
                                    }
                                }

                                index++;
                            }
                        }
                    }
                }
            }
            obfuscate.stopTiming();
        }
    }

    private void updateNearbyBlocks(net.minecraft.world.World world, int x, int y, int z, int radius, boolean updateSelf) {
        // If the block in question is loaded
        if (world.blockExists(x, y, z)) {
            // Get block id
            net.minecraft.block.Block block = world.getBlock(x, y, z);

            // See if it needs update
            if (updateSelf && obfuscateBlocks[net.minecraft.block.Block.getIdFromBlock(block)]) {
                // Send the update
                world.markBlockForUpdate(x, y, z);
            }

            // Check other blocks for updates
            if (radius > 0) {
                updateNearbyBlocks(world, x + 1, y, z, radius - 1, true);
                updateNearbyBlocks(world, x - 1, y, z, radius - 1, true);
                updateNearbyBlocks(world, x, y + 1, z, radius - 1, true);
                updateNearbyBlocks(world, x, y - 1, z, radius - 1, true);
                updateNearbyBlocks(world, x, y, z + 1, radius - 1, true);
                updateNearbyBlocks(world, x, y, z - 1, radius - 1, true);
            }
        }
    }
}
