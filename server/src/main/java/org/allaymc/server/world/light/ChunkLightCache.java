package org.allaymc.server.world.light;

import org.allaymc.api.utils.hash.HashUtils;
import org.jctools.maps.NonBlockingHashMapLong;

import java.util.Arrays;

/**
 * {@code ChunkLightCache} provides a sixteen-slot, four-by-four direct-mapped
 * cache over the engine's chunk-light map for one serialized worker thread.
 * Because light propagation spans at most fifteen blocks from a source, a
 * four-by-four chunk window eliminates concurrent hash-map lookups even across
 * chunk borders and corners.
 *
 * <p>
 * The cache is unsynchronized and must never be shared across threads. Callers
 * invalidate entries on unload or clear the cache when the engine's unload
 * epoch advances so stale chunk containers are not retained after removal or
 * reload.
 *
 * @author daoge_cmd
 */
final class ChunkLightCache {

    /**
     * Direct-mapped four-by-four grid geometry indexing chunk coordinates into
     * sixteen cache slots.
     */
    private static final int AXIS_MASK = 3;
    private static final int CACHE_SIZE = 16;

    /** Backing concurrent chunk-light map queried on cache misses. */
    private final NonBlockingHashMapLong<ChunkLightData> map;
    // keys and values hold parallel direct-mapped slots indexed by
    // ((chunkX & AXIS_MASK) << 2) | (chunkZ & AXIS_MASK). A slot is valid only
    // when values[slot] is non-null and keys[slot] matches the packed chunk key.
    /** Packed chunk coordinate keys for each direct-mapped slot. */
    private final long[] keys = new long[CACHE_SIZE];
    /** Cached chunk light containers matching {@code keys}, or {@code null}. */
    private final ChunkLightData[] values = new ChunkLightData[CACHE_SIZE];

    /**
     * Creates an empty four-by-four cache backed by {@code map} for a single
     * serialized light worker.
     */
    ChunkLightCache(NonBlockingHashMapLong<ChunkLightData> map) {
        this.map = map;
    }

    /**
     * Returns the light container for chunk coordinates {@code (chunkX, chunkZ)},
     * consulting the backing map on a miss and caching non-{@code null} results.
     * Missing chunks return {@code null} without evicting an unrelated slot.
     */
    ChunkLightData getByChunk(int chunkX, int chunkZ) {
        int slot = ((chunkX & AXIS_MASK) << 2) | (chunkZ & AXIS_MASK);
        long hash = HashUtils.hashXZ(chunkX, chunkZ);
        ChunkLightData cached = values[slot];
        if (cached != null && keys[slot] == hash) {
            return cached;
        }
        ChunkLightData loaded = map.get(hash);
        if (loaded != null) {
            // Cache only present chunks so a later chunk load can be observed
            // without waiting for an unrelated eviction.
            keys[slot] = hash;
            values[slot] = loaded;
        }
        return loaded;
    }

    /**
     * Returns the light container for the chunk containing block coordinates
     * {@code (x, z)}, or {@code null} when unregistered.
     */
    ChunkLightData getByBlock(int x, int z) {
        return getByChunk(x >> 4, z >> 4);
    }

    /**
     * Removes the cached entry for chunk coordinates {@code (chunkX, chunkZ)}
     * if currently resident in its direct-mapped slot.
     */
    void invalidate(int chunkX, int chunkZ) {
        int slot = ((chunkX & AXIS_MASK) << 2) | (chunkZ & AXIS_MASK);
        if (values[slot] != null && keys[slot] == HashUtils.hashXZ(chunkX, chunkZ)) {
            values[slot] = null;
        }
    }

    /**
     * Clears every cached slot so subsequent lookups observe freshly loaded or
     * removed chunks from {@code map}.
     */
    void clear() {
        Arrays.fill(values, null);
    }
}
