package io.github.haswellcore.util;

import net.minecraft.world.ChunkCoordIntPair;
import org.bukkit.craftbukkit.v1_7_R4.util.LongHash;
import org.bukkit.craftbukkit.v1_7_R4.util.LongHashSet;

import java.util.AbstractSet;
import java.util.Iterator;

/**
 * Unboxed chunk-coordinate queue with a {@code Set<Long>} view compatible with Forge's
 * {@code ChunkProviderServer.chunksToUnload} field.
 *
 * <p>Adapted from Pétrus Pradella's implementation in
 * <a href="https://github.com/AutoArchives/cruciblemc-crucible/commit/f924c23ed3cab9a55e8917621163d60fa83385ec">AutoArchives/Crucible</a>
 * (GPL-3.0); HaswellCore keeps the project's GPL-3.0 license and verifies the vanilla-key
 * conversion against Minecraft 1.7.10.</p>
 *
 * <p>The Set methods use vanilla {@link ChunkCoordIntPair#chunkXZ2Int(int, int)} keys so
 * mods and Mixins compiled against Forge see the expected field descriptor and key format.
 * The coordinate overloads and {@link #popFirst()} use Bukkit's unboxed {@link LongHash}
 * representation for Crucible's internal chunk maps.</p>
 */
public final class ChunkKeySet extends AbstractSet<Long> {
    private final LongHashSet keys = new LongHashSet();

    public boolean add(int x, int z) {
        return this.keys.add(x, z);
    }

    public boolean contains(int x, int z) {
        return this.keys.contains(x, z);
    }

    public void remove(int x, int z) {
        this.keys.remove(x, z);
    }

    /** Removes and returns one Bukkit {@link LongHash} key; call {@link #isEmpty()} first. */
    public long popFirst() {
        return this.keys.popFirst();
    }

    @Override
    public int size() {
        return this.keys.size();
    }

    @Override
    public boolean isEmpty() {
        return this.keys.isEmpty();
    }

    @Override
    public void clear() {
        this.keys.clear();
    }

    @Override
    public boolean add(Long vanillaKey) {
        if (vanillaKey == null) {
            throw new NullPointerException("vanillaKey");
        }
        return this.keys.add(toLongHash(vanillaKey.longValue()));
    }

    @Override
    public boolean contains(Object vanillaKey) {
        return vanillaKey instanceof Long && this.keys.contains(toLongHash(((Long) vanillaKey).longValue()));
    }

    @Override
    public boolean remove(Object vanillaKey) {
        return vanillaKey instanceof Long && this.keys.remove(toLongHash(((Long) vanillaKey).longValue()));
    }

    @Override
    public Iterator<Long> iterator() {
        @SuppressWarnings("unchecked")
        final Iterator<Long> iterator = this.keys.iterator();
        return new Iterator<Long>() {
            @Override
            public boolean hasNext() {
                return iterator.hasNext();
            }

            @Override
            public Long next() {
                long key = iterator.next().longValue();
                return Long.valueOf(ChunkCoordIntPair.chunkXZ2Int(LongHash.msw(key), LongHash.lsw(key)));
            }

            @Override
            public void remove() {
                iterator.remove();
            }
        };
    }

    /** Converts vanilla's x-low/z-high 32-bit key into Bukkit's x-high/z-low key. */
    private static long toLongHash(long vanillaKey) {
        return LongHash.toLong((int) vanillaKey, (int) (vanillaKey >>> 32));
    }
}
