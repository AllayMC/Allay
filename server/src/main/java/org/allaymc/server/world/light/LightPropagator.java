package org.allaymc.server.world.light;

import org.allaymc.api.world.dimension.DimensionType;
import org.allaymc.server.datastruct.ChunkSectionNibbleArray;
import org.jctools.maps.NonBlockingHashMapLong;

import java.util.Arrays;

/**
 * {@code LightPropagator} updates neighboring block or skylight illumination
 * after sources grow, shrink, or move across height boundaries. Increase waves
 * spread outward only into dimmer neighbors, skip the incoming face, and avoid
 * enqueueing level-one nodes that cannot brighten any adjacent position.
 * Decrease waves clear weaker dependent illumination first, collect surviving
 * neighbors brighter than level one, and then run a single increase refill pass.
 *
 * <p>
 * Each propagator owns its reusable ring queues, mutable dequeue entry, and
 * four-by-four direct-mapped {@link ChunkLightCache}, so callers serialize all
 * operations on one worker thread. Calling {@link #syncEpoch(int)} before
 * propagation clears cached chunk references whenever a chunk has unloaded.
 * Missing chunk containers during traversal raise {@code NullPointerException},
 * which entry points suppress after clearing both queues so no stale positions
 * leak into subsequent tasks.
 *
 * @author daoge_cmd
 */
public class LightPropagator {

    /**
     * Cardinal face displacements in {@code DOWN, UP, NORTH, SOUTH, WEST, EAST}
     * order together with opposite-face indices used to skip parent checks
     * during outward increase propagation.
     */
    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};
    private static final int[] OPPOSITE_FACE = {1, 0, 3, 2, 5, 4};

    /**
     * Horizontal column displacements in south-west-north-east order matching
     * {@link AllayLightEngine}'s five-column skylight height updates.
     */
    private static final int[] HORIZONTAL_DX = {0, -1, 0, 1};
    private static final int[] HORIZONTAL_DZ = {1, 0, -1, 0};

    // minHeight, maxHeight, and skyChannel configure vertical bounds and which
    // light channel array this propagator reads and writes inside ChunkLightData.
    /** Inclusive dimension minimum block height. */
    private final int minHeight;
    /** Inclusive dimension maximum block height. */
    private final int maxHeight;
    /** Selects {@code skyLightInBorder} when {@code true} or {@code blockLight} when {@code false}. */
    private final boolean skyChannel;

    /** Per-worker four-by-four chunk container cache. */
    private final ChunkLightCache cache;
    // lightDecreaseQueue clears weaker dependent values before lightIncreaseQueue
    // spreads surviving brightness. Both queues and entry belong to one
    // serialized propagation worker and remain allocated between calls.
    /** Positions awaiting outward illumination growth. */
    protected final LightUpdateQueue lightIncreaseQueue;
    /** Positions awaiting dependent illumination removal. */
    protected final LightUpdateQueue lightDecreaseQueue;
    /** Reusable tuple populated on each queue poll. */
    protected final LightUpdateQueue.LightUpdateEntry entry;
    // pendingEmitterReseeds and pendingEmitterReseedCount buffer block-light
    // emitters cleared during a decrease wave so their own emission is restored
    // and re-propagated once the brighter borrowed light finishes clearing.
    /** Reusable four-int-per-entry buffer of emitters to restore after decrease. */
    private int[] pendingEmitterReseeds;
    /** Number of emitter entries currently buffered in {@code pendingEmitterReseeds}. */
    private int pendingEmitterReseedCount;
    /**
     * {@code localUnloadEpoch} tracks the last chunk-unload epoch observed by
     * this worker; a mismatch triggers {@code cache.clear()} before traversal.
     */
    private int localUnloadEpoch;

    /**
     * Creates a propagator bound to one channel of the shared chunk-light map
     * using the supplied dimension height bounds. Callers serialize all calls
     * because the ring queues, cache, and dequeue entry are unsynchronized.
     */
    protected LightPropagator(DimensionType dimensionType, NonBlockingHashMapLong<ChunkLightData> chunkMap, boolean skyChannel) {
        this.minHeight = dimensionType.getMinHeight();
        this.maxHeight = dimensionType.getMaxHeight();
        this.skyChannel = skyChannel;
        this.cache = new ChunkLightCache(chunkMap);
        this.lightIncreaseQueue = new LightUpdateQueue();
        this.lightDecreaseQueue = new LightUpdateQueue();
        this.entry = new LightUpdateQueue.LightUpdateEntry();
    }

    /**
     * Invalidates this worker's four-by-four chunk cache whenever the engine's
     * unload epoch has advanced since the previous propagation task.
     */
    void syncEpoch(int currentUnloadEpoch) {
        if (localUnloadEpoch != currentUnloadEpoch) {
            cache.clear();
            localUnloadEpoch = currentUnloadEpoch;
        }
    }

    /**
     * Applies a block-change emission or attenuation update at {@code (x, y, z)}
     * using the channel's current stored illumination. When both stored light
     * and {@code newEmission} are zero, opaque blocks return immediately and
     * transparent blocks refill directly from brighter neighbors without
     * running a full decrease wave.
     *
     * <p>
     * Any {@code NullPointerException} caused by concurrent chunk removal is
     * suppressed after clearing pending queue entries so later tasks observe
     * empty queues.
     */
    public void updateFromBlockChange(int x, int y, int z, int newEmission, int currentUnloadEpoch) {
        syncEpoch(currentUnloadEpoch);
        try {
            ChunkLightData chunk = cache.getByBlock(x, z);
            int sectionIdx = (y - minHeight) >> 4;
            int idx = ChunkSectionNibbleArray.calculateIndex(x & 15, y & 15, z & 15);
            ChunkSectionNibbleArray lightSection = selectLightChannel(chunk)[sectionIdx];
            int oldLight = lightSection.get(idx);

            if (oldLight == 0 && newEmission == 0) {
                int dampening = chunk.lightDampening[sectionIdx].get(idx);
                if (dampening >= 15) {
                    // Position already has zero light and blocks all incoming light,
                    // so neither outward clearing nor neighbor refill can change anything.
                    return;
                }
                int maxNeighborLight = findMaxNeighborLight(chunk, x, y, z);
                int incomingLight = maxNeighborLight - Math.max(1, dampening);
                if (incomingLight > 0) {
                    lightSection.set(idx, incomingLight);
                    if (incomingLight > 1) {
                        lightIncreaseQueue.add(x, y, z, incomingLight, LightUpdateQueue.NO_FROM_FACE);
                        propagateIncrease();
                        lightIncreaseQueue.trimIfOversized();
                    }
                }
                return;
            }

            applyLightChange(lightSection, idx, x, y, z, oldLight, newEmission);
        } catch (NullPointerException ignored) {
            // Concurrent chunk removal can drop channel containers mid-traversal;
            // clear both queues so abandoned entries do not leak into future work.
            clearPendingWork();
        }
    }

    /**
     * Applies a source value and propagates the difference through adjacent
     * blocks. Callers serialize calls and keep {@code oldLightValue} and
     * {@code newLightValue} from {@code 0} through {@code 15}; a greater value
     * runs increase propagation, while an equal or smaller value clears
     * dependent illumination before refilling surviving brightness.
     *
     * <p>
     * Any {@code NullPointerException} during traversal is suppressed after
     * clearing both queues, leaving partial writes in place without rollback.
     */
    public void setLightAndPropagate(int x, int y, int z, int oldLightValue, int newLightValue) {
        try {
            ChunkLightData chunk = cache.getByBlock(x, z);
            int sectionIdx = (y - minHeight) >> 4;
            int idx = ChunkSectionNibbleArray.calculateIndex(x & 15, y & 15, z & 15);
            ChunkSectionNibbleArray lightSection = selectLightChannel(chunk)[sectionIdx];
            applyLightChange(lightSection, idx, x, y, z, oldLightValue, newLightValue);
        } catch (NullPointerException ignored) {
            // Concurrent chunk removal can drop channel containers mid-traversal;
            // clear both queues so abandoned entries do not leak into future work.
            clearPendingWork();
        }
    }

    /**
     * Seeds a batch of block-light emitters encoded as four integers per entry
     * ({@code x, y, z, emission}) and runs one combined increase wave across
     * all seeded positions. Callers supply {@code seedCount * 4 <= seeds.length}.
     */
    void propagateBlockSeeds(int[] seeds, int seedCount, int currentUnloadEpoch) {
        syncEpoch(currentUnloadEpoch);
        try {
            int limit = seedCount << 2;
            for (int i = 0; i < limit; i += 4) {
                int x = seeds[i];
                int y = seeds[i + 1];
                int z = seeds[i + 2];
                int emission = seeds[i + 3];
                ChunkLightData chunk = cache.getByBlock(x, z);
                int sectionIdx = (y - minHeight) >> 4;
                int idx = ChunkSectionNibbleArray.calculateIndex(x & 15, y & 15, z & 15);
                ChunkSectionNibbleArray lightSection = selectLightChannel(chunk)[sectionIdx];
                if (lightSection.get(idx) < emission) {
                    lightSection.set(idx, emission);
                }
                if (emission > 1) {
                    lightIncreaseQueue.add(x, y, z, emission, LightUpdateQueue.NO_FROM_FACE);
                }
            }
            if (!lightIncreaseQueue.isEmpty()) {
                propagateIncrease();
                lightIncreaseQueue.trimIfOversized();
            }
        } catch (NullPointerException ignored) {
            // Concurrent chunk removal can drop channel containers mid-traversal;
            // clear both queues so abandoned entries do not leak into future work.
            clearPendingWork();
        }
    }

    /**
     * Seeds all exposed skylight border intervals for one chunk in a single
     * batch and runs one increase propagation pass. {@code columnRanges} stores
     * inclusive {@code [startY, endY]} pairs for all 256 columns in X-major
     * order; columns with {@code startY > endY} are skipped.
     */
    void propagateSkyChunkColumns(int chunkX, int chunkZ, short[] columnRanges, int currentUnloadEpoch) {
        syncEpoch(currentUnloadEpoch);
        try {
            ChunkLightData chunk = cache.getByChunk(chunkX, chunkZ);
            ChunkSectionNibbleArray[] skySections = chunk.skyLightInBorder;
            int baseX = chunkX << 4;
            int baseZ = chunkZ << 4;
            for (int lx = 0; lx < 16; lx++) {
                int worldX = baseX + lx;
                int xOffset = lx << 4;
                for (int lz = 0; lz < 16; lz++) {
                    int pairBase = (xOffset | lz) << 1;
                    int startY = columnRanges[pairBase];
                    int endY = columnRanges[pairBase + 1];
                    if (startY > endY) {
                        continue;
                    }
                    int worldZ = baseZ + lz;
                    for (int y = startY; y <= endY; y++) {
                        skySections[(y - minHeight) >> 4].set(lx, y & 15, lz, 15);
                        lightIncreaseQueue.add(worldX, y, worldZ, 15, LightUpdateQueue.NO_FROM_FACE);
                    }
                }
            }
            if (!lightIncreaseQueue.isEmpty()) {
                propagateIncrease();
                lightIncreaseQueue.trimIfOversized();
            }
        } catch (NullPointerException ignored) {
            // Concurrent chunk removal can drop channel containers mid-traversal;
            // clear both queues so abandoned entries do not leak into future work.
            clearPendingWork();
        }
    }

    /**
     * Processes a skylight height-boundary shift for {@code (x, z)} and its
     * four horizontal neighbors in one coordinated pass. All obsolete full-light
     * sources within {@code [minY, maxY]} across the five columns are cleared
     * together before draining the decrease wave, after which all replacement
     * source intervals in {@code fiveColumnRanges} are seeded prior to one
     * combined increase pass.
     *
     * <p>
     * Batching all removals ahead of a single refill pass eliminates the
     * quadratic clear-and-refill oscillation caused by per-block sky removal
     * tasks. {@code fiveColumnRanges} holds five inclusive {@code [startY, endY]}
     * pairs ordered as center, south, west, north, east.
     */
    void updateSkyHeightRange(int x, int z, int minY, int maxY, short[] fiveColumnRanges, int currentUnloadEpoch) {
        syncEpoch(currentUnloadEpoch);
        try {
            int clampedMin = Math.max(minY, minHeight);
            int clampedMax = Math.min(maxY, maxHeight);
            if (clampedMin <= clampedMax) {
                enqueueSkyRemovalColumn(x, z, clampedMin, clampedMax);
                for (int dir = 0; dir < 4; dir++) {
                    enqueueSkyRemovalColumn(x + HORIZONTAL_DX[dir], z + HORIZONTAL_DZ[dir], clampedMin, clampedMax);
                }
                if (!lightDecreaseQueue.isEmpty()) {
                    drainDecreaseQueue();
                }
            }

            // Seed all replacement border sources after clearing obsolete paths so
            // one combined increase pass resolves both surviving and new skylight.
            enqueueSkySeedColumn(x, z, fiveColumnRanges[0], fiveColumnRanges[1]);
            for (int dir = 0; dir < 4; dir++) {
                int pairBase = (dir + 1) << 1;
                enqueueSkySeedColumn(
                        x + HORIZONTAL_DX[dir],
                        z + HORIZONTAL_DZ[dir],
                        fiveColumnRanges[pairBase],
                        fiveColumnRanges[pairBase + 1]
                );
            }

            if (!lightIncreaseQueue.isEmpty()) {
                propagateIncrease();
            }
            lightDecreaseQueue.trimIfOversized();
            lightIncreaseQueue.trimIfOversized();
        } catch (NullPointerException ignored) {
            // Concurrent chunk removal can drop channel containers mid-traversal;
            // clear both queues so abandoned entries do not leak into future work.
            clearPendingWork();
        }
    }

    /**
     * Applies one position's transition from {@code oldLightValue} to
     * {@code newLightValue} and runs the corresponding increase or
     * decrease-then-refill propagation passes.
     */
    private void applyLightChange(ChunkSectionNibbleArray lightSection, int idx, int x, int y, int z, int oldLightValue, int newLightValue) {
        if (newLightValue > oldLightValue) {
            lightSection.set(idx, newLightValue);
            if (newLightValue > 1) {
                lightIncreaseQueue.add(x, y, z, newLightValue, LightUpdateQueue.NO_FROM_FACE);
                propagateIncrease();
                lightIncreaseQueue.trimIfOversized();
            }
            return;
        }

        if (oldLightValue != 0) {
            lightSection.set(idx, 0);
        }
        lightDecreaseQueue.add(x, y, z, oldLightValue, LightUpdateQueue.NO_FROM_FACE);
        drainDecreaseQueue();
        restoreClearedEmitters();
        if (newLightValue > 0) {
            // Restore a nonzero replacement source after clearing the old brighter
            // wave so surviving neighbors and the new weaker emission both refill.
            lightSection.set(idx, newLightValue);
            if (newLightValue > 1) {
                lightIncreaseQueue.add(x, y, z, newLightValue, LightUpdateQueue.NO_FROM_FACE);
            }
        }
        if (!lightIncreaseQueue.isEmpty()) {
            propagateIncrease();
        }
        lightDecreaseQueue.trimIfOversized();
        lightIncreaseQueue.trimIfOversized();
    }

    /**
     * Clears any level-15 sky border sources in column {@code (x, z)} between
     * {@code minY} and {@code maxY} inclusive and queues them for decrease
     * traversal.
     */
    private void enqueueSkyRemovalColumn(int x, int z, int minY, int maxY) {
        ChunkLightData chunk = cache.getByBlock(x, z);
        if (chunk == null) {
            return;
        }
        ChunkSectionNibbleArray[] skySections = chunk.skyLightInBorder;
        int lx = x & 15;
        int lz = z & 15;
        for (int y = minY; y <= maxY; y++) {
            ChunkSectionNibbleArray section = skySections[(y - minHeight) >> 4];
            int idx = ChunkSectionNibbleArray.calculateIndex(lx, y & 15, lz);
            if (section.get(idx) == 15) {
                section.set(idx, 0);
                lightDecreaseQueue.add(x, y, z, 15, LightUpdateQueue.NO_FROM_FACE);
            }
        }
    }

    /**
     * Sets level-15 sky border sources in column {@code (x, z)} across the
     * inclusive range {@code [startY, endY]} and enqueues them for increase
     * propagation. Ranges with {@code startY > endY} perform no work.
     */
    private void enqueueSkySeedColumn(int x, int z, int startY, int endY) {
        if (startY > endY) {
            return;
        }
        ChunkLightData chunk = cache.getByBlock(x, z);
        if (chunk == null) {
            return;
        }
        ChunkSectionNibbleArray[] skySections = chunk.skyLightInBorder;
        int lx = x & 15;
        int lz = z & 15;
        for (int y = startY; y <= endY; y++) {
            skySections[(y - minHeight) >> 4].set(lx, y & 15, lz, 15);
            lightIncreaseQueue.add(x, y, z, 15, LightUpdateQueue.NO_FROM_FACE);
        }
    }

    /**
     * Returns the brightest stored illumination among valid cardinal neighbors
     * of {@code (x, y, z)}, reusing {@code centerChunk} for in-chunk faces.
     */
    private int findMaxNeighborLight(ChunkLightData centerChunk, int x, int y, int z) {
        int maxLight = 0;
        int cx = x >> 4;
        int cz = z >> 4;
        ChunkSectionNibbleArray[] centerLight = selectLightChannel(centerChunk);
        for (int face = 0; face < 6; face++) {
            int ox = x + DX[face];
            int oy = y + DY[face];
            int oz = z + DZ[face];
            if (oy < minHeight || oy > maxHeight) {
                continue;
            }
            int ncx = ox >> 4;
            int ncz = oz >> 4;
            ChunkSectionNibbleArray[] neighborLight = (ncx == cx && ncz == cz)
                    ? centerLight
                    : selectLightChannel(cache.getByChunk(ncx, ncz));
            int value = neighborLight[(oy - minHeight) >> 4].get(ox & 15, oy & 15, oz & 15);
            if (value > maxLight) {
                maxLight = value;
            }
        }
        return maxLight;
    }

    /**
     * Spreads queued brightness into neighbors that the current position can
     * brighten. Every propagation step loses at least one level, or the
     * neighbor's greater dampening, so neighbors already meeting
     * {@code currentLight - 1} are skipped without reading dampening and newly
     * brightened level-one nodes are not enqueued.
     *
     * <p>
     * Skipping each dequeued node's incoming {@code fromFace} avoids rechecking
     * its brighter parent, and resolving {@code centerChunk} once per node
     * avoids repeated cache lookups for in-chunk neighbors.
     */
    protected void propagateIncrease() {
        while (!lightIncreaseQueue.isEmpty()) {
            lightIncreaseQueue.poll(this.entry);
            int x = this.entry.x;
            int y = this.entry.y;
            int z = this.entry.z;
            int currentLight = this.entry.lightValue;
            int skipFace = this.entry.fromFace;
            int threshold = currentLight - 1;

            int cx = x >> 4;
            int cz = z >> 4;
            ChunkLightData centerChunk = cache.getByChunk(cx, cz);
            ChunkSectionNibbleArray[] centerLight = selectLightChannel(centerChunk);
            ChunkSectionNibbleArray[] centerDampening = centerChunk.lightDampening;

            for (int face = 0; face < 6; face++) {
                if (face == skipFace) {
                    continue;
                }
                int ox = x + DX[face];
                int oy = y + DY[face];
                int oz = z + DZ[face];
                if (oy < minHeight || oy > maxHeight) {
                    continue;
                }

                int ncx = ox >> 4;
                int ncz = oz >> 4;
                ChunkSectionNibbleArray[] neighborLightChannel;
                ChunkSectionNibbleArray[] neighborDampeningChannel;
                if (ncx == cx && ncz == cz) {
                    neighborLightChannel = centerLight;
                    neighborDampeningChannel = centerDampening;
                } else {
                    ChunkLightData neighborChunk = cache.getByChunk(ncx, ncz);
                    neighborLightChannel = selectLightChannel(neighborChunk);
                    neighborDampeningChannel = neighborChunk.lightDampening;
                }

                int sectionIdx = (oy - minHeight) >> 4;
                int idx = ChunkSectionNibbleArray.calculateIndex(ox & 15, oy & 15, oz & 15);
                ChunkSectionNibbleArray lightSection = neighborLightChannel[sectionIdx];
                int neighborLightValue = lightSection.get(idx);
                if (neighborLightValue >= threshold) {
                    // Every step loses at least one light level, so this neighbor
                    // already matches or exceeds any contribution from the current entry.
                    continue;
                }
                int dampening = neighborDampeningChannel[sectionIdx].get(idx);
                int newNeighborLightValue = currentLight - Math.max(1, dampening);
                if (newNeighborLightValue > neighborLightValue) {
                    lightSection.set(idx, newNeighborLightValue);
                    // Level-one light cannot brighten any neighbor after minimum
                    // attenuation of one, so omit it from the frontier queue.
                    if (newNeighborLightValue > 1) {
                        lightIncreaseQueue.add(ox, oy, oz, newNeighborLightValue, OPPOSITE_FACE[face]);
                    }
                }
            }
        }
    }

    /**
     * Clears illumination that depends on queued positions whose brightness
     * has decreased, restores any block-light emitters cleared along the way,
     * and then refills surviving brightness via {@link #propagateIncrease()}.
     */
    protected void propagateDecrease() {
        drainDecreaseQueue();
        restoreClearedEmitters();
        // Refill cleared positions only after the removal wave finishes, using
        // surviving bright neighbors as seeds rather than reintroducing removed paths.
        propagateIncrease();
    }

    /**
     * Drains {@code lightDecreaseQueue}, zeroing nonzero neighbors weaker than
     * each dequeued value and queueing surviving neighbors brighter than level
     * one into {@code lightIncreaseQueue} for subsequent refill. For block
     * light, cleared positions that still emit light themselves are buffered so
     * their own emission is restored before the refill wave runs.
     */
    private void drainDecreaseQueue() {
        while (!lightDecreaseQueue.isEmpty()) {
            lightDecreaseQueue.poll(this.entry);
            int x = this.entry.x;
            int y = this.entry.y;
            int z = this.entry.z;
            int currentLight = this.entry.lightValue;

            int cx = x >> 4;
            int cz = z >> 4;
            ChunkLightData centerChunk = cache.getByChunk(cx, cz);
            ChunkSectionNibbleArray[] centerLight = selectLightChannel(centerChunk);

            for (int face = 0; face < 6; face++) {
                int ox = x + DX[face];
                int oy = y + DY[face];
                int oz = z + DZ[face];
                if (oy < minHeight || oy > maxHeight) {
                    continue;
                }

                int ncx = ox >> 4;
                int ncz = oz >> 4;
                ChunkLightData neighborChunk = (ncx == cx && ncz == cz) ? centerChunk : cache.getByChunk(ncx, ncz);
                ChunkSectionNibbleArray[] neighborLightChannel = (ncx == cx && ncz == cz)
                        ? centerLight
                        : selectLightChannel(neighborChunk);

                int sectionIdx = (oy - minHeight) >> 4;
                int idx = ChunkSectionNibbleArray.calculateIndex(ox & 15, oy & 15, oz & 15);
                ChunkSectionNibbleArray lightSection = neighborLightChannel[sectionIdx];
                int currentNeighborLightValue = lightSection.get(idx);
                if (currentNeighborLightValue != 0 && currentNeighborLightValue < currentLight) {
                    lightSection.set(idx, 0);
                    lightDecreaseQueue.add(ox, oy, oz, currentNeighborLightValue, LightUpdateQueue.NO_FROM_FACE);
                    if (!skyChannel) {
                        ChunkSectionNibbleArray emissionSection = neighborChunk.lightEmission[sectionIdx];
                        if (!emissionSection.isEmpty()) {
                            int emission = emissionSection.get(idx);
                            if (emission > 0) {
                                // Buffer active emitters cleared by a brighter source's removal so
                                // they re-seed illumination once the decrease wave finishes.
                                recordEmitterReseed(ox, oy, oz, emission);
                            }
                        }
                    }
                } else if (currentNeighborLightValue >= currentLight && currentNeighborLightValue > 1) {
                    // Only neighbors above level one can propagate illumination back
                    // into cleared positions; zero and level-one neighbors cannot.
                    lightIncreaseQueue.add(ox, oy, oz, currentNeighborLightValue, LightUpdateQueue.NO_FROM_FACE);
                }
            }
        }
    }

    /**
     * Appends one cleared block-light emitter into {@code pendingEmitterReseeds}
     * for restoration after the current decrease wave drains.
     */
    private void recordEmitterReseed(int x, int y, int z, int emission) {
        if (pendingEmitterReseeds == null) {
            pendingEmitterReseeds = new int[16 << 2];
        } else if ((pendingEmitterReseedCount << 2) == pendingEmitterReseeds.length) {
            pendingEmitterReseeds = Arrays.copyOf(pendingEmitterReseeds, pendingEmitterReseeds.length << 1);
        }
        int base = pendingEmitterReseedCount << 2;
        pendingEmitterReseeds[base] = x;
        pendingEmitterReseeds[base + 1] = y;
        pendingEmitterReseeds[base + 2] = z;
        pendingEmitterReseeds[base + 3] = emission;
        pendingEmitterReseedCount++;
    }

    /**
     * Restores every emitter recorded during the preceding decrease wave and
     * enqueues those above level one for outward refill propagation.
     */
    private void restoreClearedEmitters() {
        if (pendingEmitterReseedCount == 0) {
            return;
        }
        int limit = pendingEmitterReseedCount << 2;
        pendingEmitterReseedCount = 0;
        for (int i = 0; i < limit; i += 4) {
            int x = pendingEmitterReseeds[i];
            int y = pendingEmitterReseeds[i + 1];
            int z = pendingEmitterReseeds[i + 2];
            int emission = pendingEmitterReseeds[i + 3];
            ChunkLightData chunk = cache.getByBlock(x, z);
            ChunkSectionNibbleArray lightSection = selectLightChannel(chunk)[(y - minHeight) >> 4];
            int idx = ChunkSectionNibbleArray.calculateIndex(x & 15, y & 15, z & 15);
            if (lightSection.get(idx) < emission) {
                lightSection.set(idx, emission);
            }
            if (emission > 1) {
                lightIncreaseQueue.add(x, y, z, emission, LightUpdateQueue.NO_FROM_FACE);
            }
        }
    }

    /**
     * Clears both propagation queues and any buffered emitter reseeds after an
     * aborted pass.
     */
    private void clearPendingWork() {
        lightIncreaseQueue.clear();
        lightDecreaseQueue.clear();
        pendingEmitterReseedCount = 0;
    }

    /**
     * Returns the section array for this propagator's configured light channel
     * from {@code chunk}.
     */
    private ChunkSectionNibbleArray[] selectLightChannel(ChunkLightData chunk) {
        return skyChannel ? chunk.skyLightInBorder : chunk.blockLight;
    }
}
