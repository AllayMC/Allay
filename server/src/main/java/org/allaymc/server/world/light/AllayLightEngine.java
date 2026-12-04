package org.allaymc.server.world.light;

import com.google.common.base.Preconditions;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.allaymc.api.math.MathUtils;
import org.allaymc.api.utils.hash.HashUtils;
import org.allaymc.api.world.Dimension;
import org.allaymc.api.world.chunk.Chunk;
import org.allaymc.api.world.chunk.OperationType;
import org.allaymc.api.world.chunk.UnsafeChunk;
import org.allaymc.api.world.data.Weather;
import org.allaymc.api.world.dimension.DimensionType;
import org.allaymc.api.world.light.LightEngine;
import org.allaymc.server.AllayServer;
import org.allaymc.server.concurrent.Channel;
import org.allaymc.server.concurrent.ChannelWorker;
import org.allaymc.server.datastruct.ChunkSectionNibbleArray;
import org.allaymc.server.world.chunk.AllayChunkSection;
import org.allaymc.server.world.chunk.HeightMap;
import org.jctools.maps.NonBlockingHashMapLong;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.VisibleForTesting;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * {@code AllayLightEngine} maintains dimension illumination from chunk
 * snapshots and queued block changes. One worker reads chunk material
 * properties through palette-level scans and schedules batched block-light and
 * skylight propagation tasks over single-consumer channels. A chunk waits for
 * its surrounding three-by-three region before full light seeding, allowing
 * propagation to consult neighboring material data. Backlog limiting requeues
 * full-chunk seeding work; its completion callback means that source work was
 * submitted, rather than that the downstream propagation channels have drained.
 *
 * <p>
 * All per-chunk lighting channels and optional skylight height maps live inside
 * one {@link ChunkLightData} container stored in a single primitive-keyed
 * concurrent map, eliminating boxed chunk keys and ensuring atomic publication
 * on chunk load. Each worker keeps an isolated four-by-four
 * {@link ChunkLightCache} synchronized against unloads via {@code unloadEpoch},
 * while external light queries read the concurrent map directly and reuse a
 * single-word cached skylight attenuation value per {@code (time, weather)}
 * pair. {@link #shutdown()} cancels all channels and joins started workers so
 * background propagation stops before dimension storage closes.
 *
 * @author daoge_cmd
 */
public class AllayLightEngine implements LightEngine {

    /**
     * Cardinal and horizontal block offsets used by the chunk worker when
     * inspecting neighbor emissions and skylight height boundaries.
     */
    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};
    private static final int[] HORIZONTAL_DX = {0, -1, 0, 1};
    private static final int[] HORIZONTAL_DZ = {1, 0, -1, 0};

    /**
     * Initial scratch buffer sizes for per-section palette extraction and
     * per-chunk emitter batching on the single chunk worker thread.
     */
    private static final int INITIAL_PALETTE_SCRATCH_SIZE = 64;
    private static final int INITIAL_BLOCK_SEED_CAPACITY = 64;

    // dimensionType, minHeight, maxHeight, minSectionY, sectionCount, and
    // hasSkyLight cache immutable dimension bounds for hot indexing paths.
    /** Dimension identity and vertical section bounds. */
    protected final DimensionType dimensionType;
    /** Cached inclusive dimension minimum block height. */
    protected final int minHeight;
    /** Cached inclusive dimension maximum block height. */
    protected final int maxHeight;
    /** Cached minimum absolute section Y coordinate. */
    protected final int minSectionY;
    /** Cached total number of vertical chunk sections. */
    protected final int sectionCount;
    /** Cached flag indicating whether this dimension computes skylight. */
    protected final boolean hasSkyLight;

    /** World name included in worker diagnostics. */
    protected final String worldName;
    /**
     * {@code started} ensures {@link #startTick()} launches at most one worker
     * set for the single-consumer light channels.
     */
    protected final AtomicBoolean started;
    /**
     * {@code workers} retains started {@link ChannelWorker} handles so
     * {@link #shutdown()} can cancel and join every background worker.
     */
    protected final List<ChannelWorker<Runnable>> workers;
    /** Primitive supplier of current world time in game ticks. */
    protected final IntSupplier timeSupplier;
    /** Supplier of current world weather state. */
    protected final Supplier<Weather> weatherSupplier;
    /**
     * {@code maxUpdateCount} limits full-chunk source submission using the
     * total queued task count; exceeding it requeues that chunk's calculation
     * attempt.
     */
    protected final int maxUpdateCount;
    /** Thread policy for calculation worker creation. */
    protected final boolean useVirtualThread;

    // chunkAndBlockUpdateQueue publishes batched source work to
    // blockLightUpdateQueue and, when present, skyLightUpdateQueue. Each worker
    // consumes its own channel; submission does not wait for downstream drain.
    /** Channel for material snapshots and block change decisions. */
    protected final Channel<Runnable> chunkAndBlockUpdateQueue;
    /** Channel for block illumination propagation tasks. */
    protected final Channel<Runnable> blockLightUpdateQueue;
    /** Optional channel for skylight propagation tasks. */
    protected final Channel<Runnable> skyLightUpdateQueue;

    /**
     * {@code chunkLightData} maps packed chunk hashes to their complete
     * {@link ChunkLightData} container; entry presence defines chunk
     * registration without a separate boxed key set.
     */
    protected final NonBlockingHashMapLong<ChunkLightData> chunkLightData;
    /**
     * {@code awaitingLightCalculationChunks} records primitive chunk hashes
     * waiting for neighbor readiness; owned exclusively by the chunk worker.
     */
    protected final LongSet awaitingLightCalculationChunks;
    /** Per-chunk-worker four-by-four chunk container cache. */
    protected final ChunkLightCache chunkWorkerCache;
    /** Propagator consumed by the block-light worker. */
    protected final LightPropagator blockLightPropagator;
    /** Optional propagator consumed by the skylight worker. */
    protected final LightPropagator skyLightPropagator;

    /**
     * {@code unloadEpoch} increments on the chunk worker whenever a chunk is
     * unloaded so propagation workers clear stale cache entries before running
     * subsequent tasks.
     */
    private volatile int unloadEpoch;
    /**
     * {@code cachedSkylightReductionState} packs {@code (time, weatherOrdinal,
     * reduction)} in one {@code long} so repeated skylight queries avoid
     * recomputing celestial trigonometry within the same tick and weather.
     */
    private volatile long cachedSkylightReductionState = -1L;
    /**
     * {@code paletteLightScratch} is reused on the single chunk worker thread
     * during {@code addChunk} to map each section's palette entries once per
     * distinct block state.
     */
    private byte[] paletteLightScratch = new byte[INITIAL_PALETTE_SCRATCH_SIZE];

    /**
     * Creates an unstarted engine using a dimension's bounds and live world
     * suppliers. The configured update limit controls later source submission,
     * and callers invoke {@code startTick} separately to begin queue
     * consumers.
     */
    public AllayLightEngine(Dimension dimension, boolean useVirtualThread) {
        this(
                dimension.getDimensionType(),
                dimension.getWorld().getName(),
                dimension.getWorld().getWorldData()::getTimeOfDay,
                dimension.getWorld()::getWeather,
                AllayServer.getSettings().worldSettings().maxLightUpdateCountPerDimension(),
                useVirtualThread
        );
    }

    /**
     * Creates an unstarted engine with explicit environment suppliers for
     * synchronous tests. The update limit uses {@code Integer.MAX_VALUE} and
     * worker selection uses platform threads, avoiding ordinary backlog
     * throttling while tests drain queues themselves.
     */
    @VisibleForTesting
    public AllayLightEngine(DimensionType dimensionType, String worldName, IntSupplier timeSupplier, Supplier<Weather> weatherSupplier) {
        this(dimensionType, worldName, timeSupplier, weatherSupplier, Integer.MAX_VALUE, false);
    }

    /**
     * Creates empty channel maps, propagation state, and queues for the
     * supplied dimension. Sky-specific state is allocated only when skylight
     * exists; suppliers and maps remain shared, and this constructor does not
     * start workers or validate the update limit.
     */
    protected AllayLightEngine(DimensionType dimensionType, String worldName, IntSupplier timeSupplier, Supplier<Weather> weatherSupplier, int maxUpdateCount, boolean useVirtualThread) {
        this.dimensionType = dimensionType;
        this.minHeight = dimensionType.getMinHeight();
        this.maxHeight = dimensionType.getMaxHeight();
        this.minSectionY = dimensionType.minSectionY();
        this.sectionCount = dimensionType.chunkSectionCount();
        this.hasSkyLight = dimensionType.hasSkyLight();
        this.worldName = worldName;
        this.started = new AtomicBoolean(false);
        this.workers = new ArrayList<>(3);
        this.timeSupplier = timeSupplier;
        this.weatherSupplier = weatherSupplier;
        this.maxUpdateCount = maxUpdateCount;
        this.useVirtualThread = useVirtualThread;
        this.chunkAndBlockUpdateQueue = Channel.unbounded();
        this.blockLightUpdateQueue = Channel.unbounded();
        this.chunkLightData = new NonBlockingHashMapLong<>();
        // The chunk decision queue owns waiting membership exclusively, so an
        // unsynchronized primitive LongOpenHashSet avoids both locking and boxing.
        this.awaitingLightCalculationChunks = new LongOpenHashSet();
        this.chunkWorkerCache = new ChunkLightCache(chunkLightData);
        this.blockLightPropagator = new LightPropagator(dimensionType, chunkLightData, false);
        if (this.hasSkyLight) {
            this.skyLightUpdateQueue = Channel.unbounded();
            this.skyLightPropagator = new LightPropagator(dimensionType, chunkLightData, true);
        } else {
            this.skyLightUpdateQueue = null;
            this.skyLightPropagator = null;
        }
    }

    /**
     * Returns the integer skylight attenuation derived from time and weather.
     * Rain reduces one daylight factor and thunder reduces a second, while the
     * celestial angle supplies a clamped day-night factor through the
     * approximate cosine helper. The final floating-point result is truncated
     * to an integer.
     *
     * <p>
     * The two weather factors multiply the daylight contribution before its
     * complement is scaled by eleven. This makes weather darken the daytime
     * result while the night extreme already reaches the maximum reduction, as
     * exercised by the light-engine regression samples.
     */
    @VisibleForTesting
    public static int calculateSkylightReduction(long time, Weather weather) {
        // Weather scales daylight before the eleven-level complement is truncated;
        // night already reaches the upper reduction bound in the sampled cycle.
        double d = 1.0 - ((weather != Weather.CLEAR ? 1 : 0) * 5.0) / 16.0;
        double e = 1.0 - ((weather == Weather.THUNDER ? 1 : 0) * 5.0) / 16.0;
        double f = 0.5 + 2.0 * Math.clamp(MathUtils.fastCos(calculateCelestialAngle(time) * 6.2831855), -0.25, 0.25);
        return (int) ((1.0 - f * d * e) * 11.0);
    }

    /**
     * Returns a smoothed celestial cycle fraction from world time in ticks.
     * The calculation first wraps a {@code 24000}-tick day after a
     * quarter-cycle shift, so repeated days use the same underlying phase. A
     * cosine curve then contributes one part to two parts of that wrapped
     * linear phase.
     *
     * <p>
     * This weighted result drives environmental skylight reduction rather than
     * changing stored propagation data. The arithmetic uses floating-point
     * conversion of the supplied time, so callers should not assume exact
     * integer tick distinctions remain visible at arbitrarily large elapsed
     * times.
     */
    @VisibleForTesting
    public static double calculateCelestialAngle(long time) {
        // Wrap ticks into one day after shifting the celestial origin by a
        // quarter cycle, then smooth that phase without changing elapsed time.
        double d = frac(((double) time) / 24000.0 - 0.25);
        double e = 0.5 - Math.cos(d * Math.PI) / 2.0;
        return (d * 2.0 + e) / 3.0F;
    }

    /**
     * Returns the supplied value minus its integer floor for cycle wrapping.
     * Callers use finite values within the floor helper's representable range;
     * this helper does not validate exceptional floating-point inputs.
     */
    protected static double frac(double value) {
        return value - (double) lfloor(value);
    }

    /**
     * Returns the mathematical floor for finite values within the
     * representable long range. The cast truncates toward zero, so negative
     * fractional values need one further decrement; exceptional or
     * out-of-range inputs are not validated.
     */
    protected static long lfloor(double value) {
        long l = (long) value;
        return value < (double) l ? l - 1L : l;
    }

    /**
     * Packs emission in the low nibble and dampening in the high nibble.
     * Callers supply values from {@code 0} through {@code 15}; the checks
     * reject values reaching {@code 16} but do not reject negative inputs.
     */
    protected static byte packLightData(@Range(from = 0, to = 16) int lightEmission, @Range(from = 0, to = 16) int lightDampening) {
        Preconditions.checkArgument(lightEmission < 16, "lightEmission must be less than 16");
        Preconditions.checkArgument(lightDampening < 16, "lightDampening must be less than 16");
        // Keep emission in the low nibble and dampening in the high nibble
        // so queued block decisions retain both material properties in one byte.
        return (byte) (lightEmission | (lightDampening << 4));
    }

    /**
     * Returns the unsigned emission nibble from the packed light byte.
     */
    protected static byte unpackLightEmission(byte data) {
        return (byte) (data & 0x0F);
    }

    /**
     * Returns the unsigned dampening nibble from the packed light byte.
     */
    protected static byte unpackLightDampening(byte data) {
        return (byte) ((data >> 4) & 0x0F);
    }

    /**
     * Starts separate workers for chunk decisions, block propagation, and
     * optional sky propagation. Duplicate invocations are rejected with
     * {@link IllegalStateException} so two workers never consume the same
     * single-consumer channel, and calls after {@link #shutdown()} are ignored.
     *
     * <p>
     * Worker names include the world and dimension identity. Starting workers
     * begins asynchronous consumption without waiting for already buffered
     * updates to finish; {@link #shutdown()} later cancels and joins all
     * workers recorded here.
     */
    public void startTick() {
        Preconditions.checkState(this.started.compareAndSet(false, true), "Light engine for %s:%s is already started", worldName, dimensionType.getIdentifier());
        if (chunkAndBlockUpdateQueue.isClosed()) {
            return;
        }
        var dimensionName = worldName + ":" + dimensionType.getIdentifier();
        startCalculatingWorker("Light Calculating Thread (Chunk & Block) #" + dimensionName, chunkAndBlockUpdateQueue);
        startCalculatingWorker("Light Calculating Thread (Block Light) #" + dimensionName, blockLightUpdateQueue);
        if (hasSkyLight) {
            startCalculatingWorker("Light Calculating Thread (Sky Light) #" + dimensionName, skyLightUpdateQueue);
        }
    }

    /**
     * Cancels all light channels to reject new updates and discard pending
     * propagation work, then interrupts and joins every started calculation
     * worker. Returning from this method establishes that no background light
     * worker is still executing against dimension nibble arrays or storage.
     */
    public void shutdown() {
        // Cancel upstream and downstream channels before joining workers so an
        // in-flight chunk decision task cannot enqueue fresh propagation work
        // that keeps downstream workers alive during shutdown.
        chunkAndBlockUpdateQueue.cancel();
        blockLightUpdateQueue.cancel();
        if (skyLightUpdateQueue != null) {
            skyLightUpdateQueue.cancel();
        }
        for (var worker : workers) {
            worker.shutdownNow();
        }
        for (var worker : workers) {
            worker.join();
        }
    }

    /**
     * Launches one named {@link ChannelWorker} consuming {@code channel} under
     * the configured thread policy and records it for {@link #shutdown()}.
     */
    protected void startCalculatingWorker(String name, Channel<Runnable> channel) {
        workers.add(ChannelWorker.start(name, useVirtualThread, channel, Runnable::run));
    }

    /**
     * Runs currently buffered tasks in {@code channel} without waiting for
     * additional submissions. Callers must own {@code channel}'s single-consumer
     * context; task exceptions propagate and leave later entries buffered.
     */
    protected void handleUpdateUninterruptibleIn(Channel<Runnable> channel) {
        channel.drainAll(Runnable::run);
    }

    /**
     * Drains chunk decisions, block propagation, and optional sky propagation
     * synchronously in that order. Tests use an unstarted engine so these
     * drains do not race worker consumers; backlog retries can otherwise keep
     * the first drain busy before downstream channels are reached.
     */
    @VisibleForTesting
    public void handleUpdateInAllQueues() {
        handleUpdateUninterruptibleIn(chunkAndBlockUpdateQueue);
        handleUpdateUninterruptibleIn(blockLightUpdateQueue);
        if (hasSkyLight) {
            handleUpdateUninterruptibleIn(skyLightUpdateQueue);
        }
    }

    /**
     * Copies a chunk's first-layer material properties into a new
     * {@link ChunkLightData} container and publishes it atomically in
     * {@code chunkLightData}. Uniform sections resolve block properties once
     * via {@code Palette.oneEntryOnly()}, while mixed sections precompute a
     * per-palette lookup table so each block reads packed material nibbles
     * without repeated block-state data map lookups.
     *
     * <p>
     * Sections are scanned top-down so skylight height captures the first block
     * above the highest dampening material in each column. Publishing one
     * completed container makes all channel arrays visible simultaneously to
     * readiness checks and concurrent readers.
     */
    protected void addChunk(UnsafeChunk chunk) {
        var chunkLightDampening = createNibbleArrays();
        var chunkLightEmission = createNibbleArrays();
        HeightMap chunkLightHeightMap = hasSkyLight ? new HeightMap((short) minHeight) : null;
        short[] heights = chunkLightHeightMap != null ? chunkLightHeightMap.getHeights() : null;
        int remainingUnsetColumns = hasSkyLight ? 256 : 0;

        for (int sectionIdx = sectionCount - 1; sectionIdx >= 0; sectionIdx--) {
            int sectionY = minSectionY + sectionIdx;
            var section = (AllayChunkSection) chunk.getSection(sectionY);
            var palette = section.blockLayers()[0];

            if (palette.oneEntryOnly()) {
                var blockStateData = palette.getFirstEntry().getBlockStateData();
                int ld = blockStateData.lightDampening();
                int le = blockStateData.lightEmission();
                if (ld != 0) {
                    chunkLightDampening[sectionIdx].fill(ld);
                    if (remainingUnsetColumns > 0) {
                        // Top block of this uniform solid section sits at (sectionY << 4) + 15,
                        // so the first exposed sky position above it is +16.
                        short exposedY = (short) ((sectionY << 4) + 16);
                        for (int i = 0; i < 256; i++) {
                            if (heights[i] == minHeight) {
                                heights[i] = exposedY;
                                remainingUnsetColumns--;
                            }
                        }
                    }
                }
                if (le != 0) {
                    chunkLightEmission[sectionIdx].fill(le);
                }
                continue;
            }

            // Precompute packed (dampening, emission) once per distinct palette entry
            // rather than resolving BlockStateData 4,096 times inside the block loop.
            int paletteSize = palette.paletteSize();
            if (paletteLightScratch.length < paletteSize) {
                paletteLightScratch = new byte[Math.max(paletteSize, paletteLightScratch.length << 1)];
            }
            boolean hasAnyDampening = false;
            boolean hasAnyEmission = false;
            for (int i = 0; i < paletteSize; i++) {
                var blockStateData = palette.getPaletteEntry(i).getBlockStateData();
                int ld = blockStateData.lightDampening();
                int le = blockStateData.lightEmission();
                paletteLightScratch[i] = (byte) (le | (ld << 4));
                if (ld != 0) {
                    hasAnyDampening = true;
                }
                if (le != 0) {
                    hasAnyEmission = true;
                }
            }
            if (!hasAnyDampening && !hasAnyEmission) {
                continue;
            }

            ChunkSectionNibbleArray dampArray = chunkLightDampening[sectionIdx];
            ChunkSectionNibbleArray emitArray = chunkLightEmission[sectionIdx];
            int baseY = sectionY << 4;
            for (int x = 0; x < 16; x++) {
                int xBase = x << 8;
                int hmRow = x << 4;
                for (int z = 0; z < 16; z++) {
                    int colBase = xBase | (z << 4);
                    int hmIdx = hmRow | z;
                    boolean needSkyHeight = remainingUnsetColumns > 0 && heights[hmIdx] == minHeight;
                    for (int ly = 15; ly >= 0; ly--) {
                        byte packed = paletteLightScratch[palette.getPaletteIndex(colBase | ly)];
                        if (packed == 0) {
                            continue;
                        }
                        int ld = (packed >>> 4) & 0x0F;
                        int le = packed & 0x0F;
                        if (ld != 0) {
                            dampArray.set(x, ly, z, ld);
                            if (needSkyHeight) {
                                heights[hmIdx] = (short) (baseY + ly + 1);
                                needSkyHeight = false;
                                remainingUnsetColumns--;
                            }
                        }
                        if (le != 0) {
                            emitArray.set(x, ly, z, le);
                        }
                    }
                }
            }
        }

        var data = new ChunkLightData(
                chunkLightDampening,
                chunkLightEmission,
                createNibbleArrays(),
                hasSkyLight ? createNibbleArrays() : null,
                chunkLightHeightMap
        );
        long hash = HashUtils.hashXZ(chunk.getX(), chunk.getZ());
        // Publish one fully initialized container so readers and readiness checks
        // observe all channels atomically without a separate chunk-membership set.
        chunkLightData.put(hash, data);
        chunkWorkerCache.invalidate(chunk.getX(), chunk.getZ());
    }

    /**
     * Submits batched full-chunk block-light and optional skylight source work,
     * or requeues the attempt when backlog exceeds {@code maxUpdateCount}.
     * Retry processing rechecks surrounding chunk membership because load and
     * unload decisions can change readiness while this attempt waits.
     *
     * <p>
     * Block-light seeding skips sections whose emission nibble array is empty
     * and submits all surviving seeds for the chunk in one batch task. Skylight
     * seeding runs once across the chunk's 256 columns and submits all exposed
     * border intervals in one batch task. {@code afterCalculated} runs after
     * submission rather than after downstream propagation drains.
     */
    protected void tryCalculateChunkLightAt(int chunkX, int chunkZ, Runnable afterCalculated) {
        if (this.getQueuedUpdateCount() > maxUpdateCount) {
            // Defer full source scans when downstream queues exceed the limit.
            // Retrying in the chunk queue lets propagation consumers reduce their
            // backlog without dropping this chunk's requested scan.
            chunkAndBlockUpdateQueue.trySend(() -> {
                // Queue waiting does not reserve the surrounding region. Recheck
                // membership so a removed neighbor prevents a scan from assuming
                // that its material channel data still exists.
                if (canCalculateLightInChunk(chunkX, chunkZ)) {
                    tryCalculateChunkLightAt(chunkX, chunkZ, afterCalculated);
                }
            });
            return;
        }

        ChunkLightData centerData = chunkWorkerCache.getByChunk(chunkX, chunkZ);
        if (centerData == null) {
            return;
        }

        collectAndSubmitBlockLightSeeds(chunkX, chunkZ, centerData);
        if (hasSkyLight) {
            collectAndSubmitSkyLightSeeds(chunkX, chunkZ, centerData);
        }

        if (afterCalculated != null) {
            afterCalculated.run();
        }
    }

    /**
     * Scans non-empty emission sections in {@code centerData}, applies the
     * neighboring-emission heuristic, writes interior equal-emitter blocks
     * directly, and submits all remaining block-light seeds in one batch task.
     */
    private void collectAndSubmitBlockLightSeeds(int chunkX, int chunkZ, ChunkLightData centerData) {
        int baseX = chunkX << 4;
        int baseZ = chunkZ << 4;
        int[] seeds = null;
        int seedCount = 0;

        for (int sectionIdx = sectionCount - 1; sectionIdx >= 0; sectionIdx--) {
            ChunkSectionNibbleArray emissionSection = centerData.lightEmission[sectionIdx];
            if (emissionSection.isEmpty()) {
                continue;
            }
            int baseY = (minSectionY + sectionIdx) << 4;
            ChunkSectionNibbleArray blockLightSection = centerData.blockLight[sectionIdx];

            for (int ly = 15; ly >= 0; ly--) {
                int worldY = baseY + ly;
                for (int lx = 0; lx < 16; lx++) {
                    int worldX = baseX + lx;
                    for (int lz = 0; lz < 16; lz++) {
                        int le = emissionSection.get(lx, ly, lz);
                        if (le == 0) {
                            continue;
                        }
                        int worldZ = baseZ + lz;
                        int minNeighborEmission = 15;
                        boolean suppressed = false;
                        for (int face = 0; face < 6; face++) {
                            int nx = worldX + DX[face];
                            int ny = worldY + DY[face];
                            int nz = worldZ + DZ[face];
                            if (ny < minHeight || ny > maxHeight) {
                                continue;
                            }
                            int ncx = nx >> 4;
                            int ncz = nz >> 4;
                            ChunkLightData neighborData = (ncx == chunkX && ncz == chunkZ)
                                    ? centerData
                                    : chunkWorkerCache.getByChunk(ncx, ncz);
                            int neighborEmission = neighborData.lightEmission[(ny - minHeight) >> 4].get(nx & 15, ny & 15, nz & 15);
                            if (neighborEmission > le) {
                                // A brighter material emitter suppresses this seed under the
                                // neighboring-emission heuristic; propagation still applies dampening.
                                suppressed = true;
                                break;
                            }
                            if (neighborEmission < minNeighborEmission) {
                                minNeighborEmission = neighborEmission;
                            }
                        }

                        if (suppressed) {
                            continue;
                        }
                        if (minNeighborEmission == le) {
                            // Equal neighboring emitters can assign local light directly without
                            // queueing redundant propagation from inside an emitter cluster.
                            blockLightSection.set(lx, ly, lz, le);
                            continue;
                        }
                        if (seeds == null) {
                            seeds = new int[INITIAL_BLOCK_SEED_CAPACITY << 2];
                        } else if ((seedCount << 2) == seeds.length) {
                            seeds = Arrays.copyOf(seeds, seeds.length << 1);
                        }
                        int offset = seedCount << 2;
                        seeds[offset] = worldX;
                        seeds[offset + 1] = worldY;
                        seeds[offset + 2] = worldZ;
                        seeds[offset + 3] = le;
                        seedCount++;
                    }
                }
            }
        }

        if (seedCount > 0) {
            final int[] batchSeeds = seeds;
            final int batchCount = seedCount;
            final int epoch = unloadEpoch;
            blockLightUpdateQueue.trySend(() -> blockLightPropagator.propagateBlockSeeds(batchSeeds, batchCount, epoch));
        }
    }

    /**
     * Computes exposed skylight border intervals once across all 256 columns
     * of {@code (chunkX, chunkZ)} using pre-fetched neighbor height maps and
     * submits one batched task to {@code skyLightUpdateQueue} when any column
     * requires border propagation.
     */
    private void collectAndSubmitSkyLightSeeds(int chunkX, int chunkZ, ChunkLightData centerData) {
        HeightMap centerHM = centerData.lightHeightMap;
        ChunkLightData southData = chunkWorkerCache.getByChunk(chunkX, chunkZ + 1);
        ChunkLightData westData = chunkWorkerCache.getByChunk(chunkX - 1, chunkZ);
        ChunkLightData northData = chunkWorkerCache.getByChunk(chunkX, chunkZ - 1);
        ChunkLightData eastData = chunkWorkerCache.getByChunk(chunkX + 1, chunkZ);
        if (southData == null || westData == null || northData == null || eastData == null) {
            return;
        }
        HeightMap southHM = southData.lightHeightMap;
        HeightMap westHM = westData.lightHeightMap;
        HeightMap northHM = northData.lightHeightMap;
        HeightMap eastHM = eastData.lightHeightMap;

        short[] columnRanges = new short[512];
        boolean hasAnySeed = false;

        for (int lx = 0; lx < 16; lx++) {
            int xOffset = lx << 4;
            for (int lz = 0; lz < 16; lz++) {
                int pairBase = (xOffset | lz) << 1;
                int lightHeight = centerHM.get(lx, lz);
                if (lightHeight > maxHeight) {
                    // Mark empty range when the column is blocked all the way to the ceiling.
                    columnRanges[pairBase] = 1;
                    columnRanges[pairBase + 1] = 0;
                    continue;
                }
                int southH = lz < 15 ? centerHM.get(lx, lz + 1) : southHM.get(lx, 0);
                int northH = lz > 0 ? centerHM.get(lx, lz - 1) : northHM.get(lx, 15);
                int eastH = lx < 15 ? centerHM.get(lx + 1, lz) : eastHM.get(0, lz);
                int westH = lx > 0 ? centerHM.get(lx - 1, lz) : westHM.get(15, lz);
                int maxNeighborH = Math.max(Math.max(southH, northH), Math.max(eastH, westH));
                int endY = Math.min(maxNeighborH, maxHeight);
                columnRanges[pairBase] = (short) lightHeight;
                columnRanges[pairBase + 1] = (short) endY;
                if (lightHeight <= endY) {
                    hasAnySeed = true;
                }
            }
        }

        if (hasAnySeed) {
            final int epoch = unloadEpoch;
            skyLightUpdateQueue.trySend(() -> skyLightPropagator.propagateSkyChunkColumns(chunkX, chunkZ, columnRanges, epoch));
        }
    }

    /**
     * Writes the inclusive skylight seed interval for column {@code (x, z)}
     * into {@code dest} at {@code pairOffset}. Columns blocked above
     * {@code maxHeight} or missing height data produce an empty interval.
     */
    private void writeSkyColumnRange(int x, int z, short[] dest, int pairOffset) {
        ChunkLightData chunk = chunkWorkerCache.getByBlock(x, z);
        if (chunk == null) {
            dest[pairOffset] = 1;
            dest[pairOffset + 1] = 0;
            return;
        }
        int lightHeight = chunk.lightHeightMap.get(x & 15, z & 15);
        if (lightHeight > maxHeight) {
            dest[pairOffset] = 1;
            dest[pairOffset + 1] = 0;
            return;
        }
        int maxNeighborH = getMaxNeighborLightHeight(x, z);
        dest[pairOffset] = (short) lightHeight;
        dest[pairOffset + 1] = (short) Math.min(maxNeighborH, maxHeight);
    }

    /**
     * Returns the greatest source height among available horizontal neighbor
     * columns of {@code (x, z)}, or {@code Integer.MIN_VALUE} when none are
     * loaded.
     */
    protected int getMaxNeighborLightHeight(int x, int z) {
        int max = Integer.MIN_VALUE;
        for (int dir = 0; dir < 4; dir++) {
            int nx = x + HORIZONTAL_DX[dir];
            int nz = z + HORIZONTAL_DZ[dir];
            ChunkLightData neighbor = chunkWorkerCache.getByBlock(nx, nz);
            if (neighbor != null) {
                int h = neighbor.lightHeightMap.get(nx & 15, nz & 15);
                if (h > max) {
                    max = h;
                }
            }
        }
        return max;
    }

    /**
     * Returns whether all nine chunk hashes in the surrounding square are
     * registered in {@code chunkLightData}. This membership test is a readiness
     * observation rather than a reservation, so later removal can invalidate
     * the result.
     */
    protected boolean canCalculateLightInChunk(int chunkX, int chunkZ) {
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                if (!chunkLightData.containsKey(HashUtils.hashXZ(chunkX + i, chunkZ + j))) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Creates zero-valued nibble storage for every section in this dimension.
     */
    protected ChunkSectionNibbleArray[] createNibbleArrays() {
        ChunkSectionNibbleArray[] nibbleArrays = new ChunkSectionNibbleArray[sectionCount];
        for (int i = 0; i < sectionCount; i++) {
            nibbleArrays[i] = new ChunkSectionNibbleArray();
        }
        return nibbleArrays;
    }

    /**
     * Returns the environmental skylight attenuation for the current world
     * time and weather, reusing a packed single-word cache across repeated
     * queries within the same tick and weather state.
     */
    protected int getSkylightReduction() {
        int time = timeSupplier.getAsInt();
        Weather weather = weatherSupplier.get();
        long key = ((long) time << 32) | ((long) weather.ordinal() << 16);
        long cached = cachedSkylightReductionState;
        if ((cached & ~0xFFFFL) == key) {
            return (int) (cached & 0xFFFFL);
        }
        int reduction = calculateSkylightReduction(time, weather);
        // Publish time, weather ordinal, and reduction together in one volatile
        // long so concurrent query threads never observe mismatched fields.
        cachedSkylightReductionState = key | (reduction & 0xFFFFL);
        return reduction;
    }

    /**
     * Returns raw skylight using exposed heights and stored border
     * propagation. A dimension without skylight returns zero, while an
     * unregistered chunk returns full sky illumination. Registered positions
     * at or above the source height also return {@code 15} without indexing a
     * border array.
     *
     * <p>
     * Queries read {@code chunkLightData} directly without touching any
     * worker-local cache, avoiding data races with background workers while
     * still returning a best-effort estimate rather than a snapshot lock.
     */
    @Override
    public int getSkyLight(int x, int y, int z) {
        if (!hasSkyLight) {
            return 0;
        }
        ChunkLightData data = chunkLightData.get(HashUtils.hashXZ(x >> 4, z >> 4));
        if (data == null) {
            // Unregistered chunks use full raw skylight without reading absent
            // border arrays; this fallback is independent of time or weather.
            return 15;
        }
        int lx = x & 15;
        int lz = z & 15;
        if (y >= data.lightHeightMap.get(lx, lz)) {
            return 15;
        }
        return data.skyLightInBorder[(y - minHeight) >> 4].get(lx, y & 15, lz);
    }

    /**
     * Returns stored block illumination or zero for an unregistered chunk.
     * Registered positions require a valid dimension height; lookup reads
     * {@code chunkLightData} directly without boxing chunk keys.
     */
    @Override
    public int getBlockLight(int x, int y, int z) {
        ChunkLightData data = chunkLightData.get(HashUtils.hashXZ(x >> 4, z >> 4));
        if (data == null) {
            return 0;
        }
        return data.blockLight[(y - minHeight) >> 4].get(x & 15, y & 15, z & 15);
    }

    /**
     * Returns the larger of attenuated skylight and block illumination when
     * skylight exists, resolving both channels from a single
     * {@code chunkLightData} lookup. When attenuated skylight already reaches
     * {@code 15}, block light is skipped immediately.
     */
    @Override
    public int getInternalLight(int x, int y, int z) {
        if (!hasSkyLight) {
            return getBlockLight(x, y, z);
        }
        int reduction = getSkylightReduction();
        ChunkLightData data = chunkLightData.get(HashUtils.hashXZ(x >> 4, z >> 4));
        if (data == null) {
            return Math.max(0, 15 - reduction);
        }
        int lx = x & 15;
        int lz = z & 15;
        int rawSky = y >= data.lightHeightMap.get(lx, lz)
                ? 15
                : data.skyLightInBorder[(y - minHeight) >> 4].get(lx, y & 15, lz);
        int internalSky = Math.max(0, rawSky - reduction);
        if (internalSky == 15) {
            return 15;
        }
        int block = data.blockLight[(y - minHeight) >> 4].get(lx, y & 15, lz);
        return Math.max(internalSky, block);
    }

    /**
     * Returns raw skylight reduced by the cached environmental attenuation
     * and clamped at zero. A dimension without skylight returns zero without
     * consulting the environment suppliers.
     */
    @Override
    public int getInternalSkyLight(int x, int y, int z) {
        return hasSkyLight ? Math.max(0, getSkyLight(x, y, z) - getSkylightReduction()) : 0;
    }

    /**
     * Queues a material update and any resulting source propagation while
     * update admission remains active. Callers supply valid dimension
     * coordinates and four-bit emission and dampening values. The queued task
     * discards an update if its chunk is no longer registered, but first
     * preserves changed material data when a registered chunk is still waiting
     * for full calculation.
     *
     * <p>
     * Ready chunks submit one block-light update task after material changes.
     * A dampening change that shifts the column's skylight height submits one
     * batched five-column height-range task to clear obsolete sources and
     * re-seed replacement intervals in a single coordinated propagation pass.
     */
    public void onBlockChange(int x, int y, int z, int le, int ld) {
        if (chunkAndBlockUpdateQueue.isClosed()) {
            return;
        }

        // Capture both material values before queueing so later execution sees
        // the emission and dampening from this change together, rather than
        // rereading whichever block state exists at processing time.
        var packedLightData = packLightData(le, ld);
        chunkAndBlockUpdateQueue.trySend(() -> {
            ChunkLightData chunk = chunkWorkerCache.getByBlock(x, z);
            if (chunk == null) {
                // Chunk removal can win before this queued change is consumed.
                // Discard the material update instead of recreating channels for
                // a chunk that is no longer registered.
                return;
            }

            int lightDampeningValue = unpackLightDampening(packedLightData);
            int lightEmissionValue = unpackLightEmission(packedLightData);
            int lx = x & 15;
            int ly = y & 15;
            int lz = z & 15;
            int sectionIdx = (y - minHeight) >> 4;
            int idx = ChunkSectionNibbleArray.calculateIndex(lx, ly, lz);

            int oldLightHeight = hasSkyLight ? chunk.lightHeightMap.get(lx, lz) : 0;
            int oldBlockDampening = chunk.lightDampening[sectionIdx].get(idx);
            int oldBlockEmission = chunk.lightEmission[sectionIdx].get(idx);

            if (oldBlockDampening != lightDampeningValue) {
                setLightDampening(chunk, lx, y, lz, sectionIdx, idx, lightDampeningValue);
            }

            if (oldBlockEmission != lightEmissionValue) {
                chunk.lightEmission[sectionIdx].set(idx, lightEmissionValue);
            }

            // Keep material changes while a full scan waits for neighbors, but
            // suppress incremental seeds until that scan has been submitted so
            // partial initialization does not add duplicate source work.
            long chunkHash = HashUtils.hashXZ(x >> 4, z >> 4);
            boolean chunkLightCalculated = !awaitingLightCalculationChunks.contains(chunkHash);
            if (!chunkLightCalculated || (oldBlockDampening == lightDampeningValue && oldBlockEmission == lightEmissionValue)) {
                return;
            }

            final int epoch = unloadEpoch;
            blockLightUpdateQueue.trySend(() -> blockLightPropagator.updateFromBlockChange(x, y, z, lightEmissionValue, epoch));
            if (!hasSkyLight || oldBlockDampening == lightDampeningValue) {
                // Emission changes affect block illumination only. Sky sources depend
                // on dampening and source heights, so skip their queue when
                // the changed material cannot alter that contribution.
                return;
            }

            int newLightHeight = chunk.lightHeightMap.get(lx, lz);
            if (newLightHeight == oldLightHeight) {
                // The column source boundary stayed fixed, but local attenuation
                // changed. Let the sky propagator clear or refill this position.
                skyLightUpdateQueue.trySend(() -> skyLightPropagator.updateFromBlockChange(x, y, z, 0, epoch));
            } else {
                int minY = Math.min(oldLightHeight, newLightHeight);
                int maxY = Math.max(oldLightHeight, newLightHeight);
                short[] fiveColumnRanges = new short[10];
                writeSkyColumnRange(x, z, fiveColumnRanges, 0);
                for (int dir = 0; dir < 4; dir++) {
                    writeSkyColumnRange(x + HORIZONTAL_DX[dir], z + HORIZONTAL_DZ[dir], fiveColumnRanges, (dir + 1) << 1);
                }
                skyLightUpdateQueue.trySend(() -> skyLightPropagator.updateSkyHeightRange(x, z, minY, maxY, fiveColumnRanges, epoch));
            }
        });
    }

    /**
     * Queues a chunk material snapshot and full source submission when
     * surrounding chunks are ready. The chunk worker copies material data
     * under the chunk read operation, then either scans the chunk or marks it
     * as waiting for neighbor availability. Closed channels reject new
     * requests.
     *
     * <p>
     * A newly registered chunk can complete the surrounding region for waiting
     * neighbors, so those neighbors are checked as part of the same task.
     * Their waiting markers clear only after their scans submit propagation
     * work, not after downstream illumination has converged; channel retries
     * preserve that callback distinction.
     */
    public void onChunkLoad(Chunk chunk) {
        if (chunkAndBlockUpdateQueue.isClosed()) {
            return;
        }

        chunkAndBlockUpdateQueue.trySend(() -> {
            chunk.applyOperation(this::addChunk, OperationType.READ, OperationType.NONE);

            int chunkX = chunk.getX();
            int chunkZ = chunk.getZ();
            // Full seeding reads neighboring material arrays. Wait for the whole
            // surrounding region rather than attempting propagation into chunks
            // whose channels have not yet been registered.
            if (canCalculateLightInChunk(chunkX, chunkZ)) {
                tryCalculateChunkLightAt(chunkX, chunkZ, null);
            } else {
                awaitingLightCalculationChunks.add(HashUtils.hashXZ(chunkX, chunkZ));
            }

            // This registration can complete a waiting neighbor's surrounding
            // region. Retry only waiting neighbors and clear their markers after
            // source submission, preserving deferred incremental update handling.
            for (int i = -1; i <= 1; i++) {
                for (int j = -1; j <= 1; j++) {
                    if (i == 0 && j == 0) {
                        continue;
                    }

                    int neighborX = chunkX + i;
                    int neighborZ = chunkZ + j;
                    long neighborChunkHash = HashUtils.hashXZ(neighborX, neighborZ);
                    if (awaitingLightCalculationChunks.contains(neighborChunkHash)) {
                        if (canCalculateLightInChunk(neighborX, neighborZ)) {
                            tryCalculateChunkLightAt(neighborX, neighborZ, () -> awaitingLightCalculationChunks.remove(neighborChunkHash));
                        }
                    }
                }
            }
        });
    }

    /**
     * Queues removal of a registered chunk container, advances
     * {@code unloadEpoch} so downstream caches invalidate stale references,
     * and marks loaded neighbors for later recalculation. Shutdown admission
     * rejects new requests.
     *
     * <p>
     * Neighboring loaded chunks lose the complete surrounding region needed
     * for full calculation, so they enter the waiting set and their
     * block-light arrays are reset while retained sky border storage remains
     * intact until recalculated.
     */
    public void onChunkUnload(Chunk chunk) {
        if (chunkAndBlockUpdateQueue.isClosed()) {
            return;
        }

        chunkAndBlockUpdateQueue.trySend(() -> {
            int chunkX = chunk.getX();
            int chunkZ = chunk.getZ();
            long hash = HashUtils.hashXZ(chunkX, chunkZ);
            chunkLightData.remove(hash);
            chunkWorkerCache.invalidate(chunkX, chunkZ);
            // Advance unloadEpoch after map removal so propagation workers clear
            // their four-by-four caches before running any subsequent task.
            unloadEpoch++;
            awaitingLightCalculationChunks.remove(hash);

            // Loaded neighbors now lack a complete surrounding region. Mark them
            // waiting and clear block illumination so a later neighbor registration
            // can submit a fresh full scan instead of applying incremental seeds.
            for (int i = -1; i <= 1; i++) {
                for (int j = -1; j <= 1; j++) {
                    if (i == 0 && j == 0) {
                        continue;
                    }

                    long neighborChunkHash = HashUtils.hashXZ(chunkX + i, chunkZ + j);
                    ChunkLightData neighborData = chunkLightData.get(neighborChunkHash);
                    if (neighborData != null && !awaitingLightCalculationChunks.contains(neighborChunkHash)) {
                        awaitingLightCalculationChunks.add(neighborChunkHash);
                        neighborData.resetBlockLight();
                    }
                }
            }
        });
    }

    /**
     * Returns the sum of queued chunk, block, and optional sky tasks. Counts
     * exclude running work and are read separately, so the result is an
     * approximate concurrent backlog rather than a propagation-completion
     * barrier.
     */
    @Override
    public int getQueuedUpdateCount() {
        return chunkAndBlockUpdateQueue.size() + blockLightUpdateQueue.size() + (skyLightUpdateQueue != null ? skyLightUpdateQueue.size() : 0);
    }

    /**
     * Stores four-bit material dampening into {@code chunk} and updates the
     * column's skylight source height when skylight exists. Removing dampening
     * at or below the current source boundary scans downward from
     * {@code min(currentLightHeight - 1, maxHeight)}, skipping empty sections
     * in constant time; adding a blocker at or above the current height raises
     * the boundary to {@code y + 1}.
     */
    protected void setLightDampening(ChunkLightData chunk, int lx, int y, int lz, int sectionIdx, int idx, int value) {
        chunk.lightDampening[sectionIdx].set(idx, value);
        if (!hasSkyLight) {
            return;
        }

        // A column's first exposed height follows its highest dampening block.
        // Recompute after removal or raise the boundary after a new blocker;
        // source propagation remains a separate queued decision.
        int currentLightHeight = chunk.lightHeightMap.get(lx, lz);
        if (value == 0 && currentLightHeight >= y + 1) {
            short newLightHeight = (short) minHeight;
            int startY = Math.min(currentLightHeight - 1, maxHeight);
            int scanSection = (startY - minHeight) >> 4;
            int ly = startY & 15;
            outer:
            while (scanSection >= 0) {
                ChunkSectionNibbleArray dampSection = chunk.lightDampening[scanSection];
                if (!dampSection.isEmpty()) {
                    for (; ly >= 0; ly--) {
                        if (dampSection.get(lx, ly, lz) != 0) {
                            newLightHeight = (short) (((minSectionY + scanSection) << 4) + ly + 1);
                            break outer;
                        }
                    }
                }
                scanSection--;
                ly = 15;
            }
            chunk.lightHeightMap.set(lx, lz, newLightHeight);
        } else if (value != 0 && currentLightHeight <= y) {
            chunk.lightHeightMap.set(lx, lz, (short) (y + 1));
        }
    }
}
