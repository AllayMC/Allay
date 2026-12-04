package org.allaymc.server;

import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.world.WorldData;
import org.allaymc.api.world.chunk.Chunk;
import org.allaymc.api.world.data.Weather;
import org.allaymc.api.world.dimension.DimensionType;
import org.allaymc.api.world.dimension.DimensionTypes;
import org.allaymc.server.world.chunk.AllayUnsafeChunk;
import org.allaymc.server.world.light.AllayLightEngine;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;

import java.util.concurrent.TimeUnit;

/**
 * {@code LightEngineJMHTest} measures the latency and allocation behavior of
 * {@link AllayLightEngine} across block-light propagation, skylight updates,
 * full-chunk initialization, and read queries. Separate preloaded engines
 * isolate each mutable workload so repeated invocations start from a stable
 * lighting state, while chunk-load benchmarks reuse immutable chunk fixtures
 * against fresh engine instances.
 *
 * @author daoge_cmd
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@Warmup(iterations = 3, time = 2, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 2, timeUnit = TimeUnit.SECONDS)
@Threads(1)
@Fork(1)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class LightEngineJMHTest {

    /**
     * Spatial radii and fixed heights defining the preloaded benchmark regions
     * and terrain fixtures across End and Overworld scenarios.
     */
    private static final int REGION_RADIUS = 2;
    private static final int CHUNK_LOAD_RADIUS = 1;
    private static final int END_FLOOR_Y = 0;
    private static final int OVERWORLD_FLOOR_Y = 64;
    private static final int OVERWORLD_ROOF_Y = 80;
    private static final int OVERWORLD_HIGH_BLOCK_Y = 100;

    // endSingleLightEngine, endOverlapLightEngine, endObstacleLightEngine,
    // endBatchLightEngine, endDarknessEngine, overworldSkyEngine,
    // overworldRoofEngine, and overworldQueryEngine isolate each benchmark's
    // mutable lighting state so repeated invocations within one JMH trial never
    // interfere across scenarios.
    /** End engine with a flat opaque floor for single-source block-light toggles. */
    private AllayLightEngine endSingleLightEngine;
    /** End engine with four surrounding emitters for decrease-and-refill waves. */
    private AllayLightEngine endOverlapLightEngine;
    /** End engine with one fixed emitter for obstacle shadow toggles. */
    private AllayLightEngine endObstacleLightEngine;
    /** End engine with a flat floor for burst multi-block update workloads. */
    private AllayLightEngine endBatchLightEngine;
    /** End engine with no emitters for unlit non-emitting block changes. */
    private AllayLightEngine endDarknessEngine;
    /** Overworld engine with flat ground for skylight height-map shifts. */
    private AllayLightEngine overworldSkyEngine;
    /** Overworld engine with an opaque roof for fixed-height skylight toggles. */
    private AllayLightEngine overworldRoofEngine;
    /** Overworld engine combining sky, roof, and block light for read queries. */
    private AllayLightEngine overworldQueryEngine;

    // overworldLoadChunks and endLoadChunks hold pre-built three-by-three
    // chunk fixtures reused read-only across invocations so chunk-load
    // benchmarks exclude block placement and palette construction costs.
    /** Three-by-three Overworld chunk fixture with undulating surface and lit cave. */
    private Chunk[] overworldLoadChunks;
    /** Three-by-three End chunk fixture with undulating terrain and emitters. */
    private Chunk[] endLoadChunks;

    /**
     * Initializes server registries, preloaded lighting engines, and reusable
     * chunk fixtures once per JMH trial. All chunk loading, terrain building,
     * and baseline queue draining finish before any benchmark method runs.
     */
    @Setup(Level.Trial)
    public void setup() {
        Allay.initI18n();
        Allay.initAllay();

        endSingleLightEngine = createFlatEngine(DimensionTypes.THE_END, END_FLOOR_Y);
        endOverlapLightEngine = createFlatEngine(DimensionTypes.THE_END, END_FLOOR_Y);
        endOverlapLightEngine.onBlockChange(-4, 1, 0, 14, 0);
        endOverlapLightEngine.onBlockChange(4, 1, 0, 14, 0);
        endOverlapLightEngine.onBlockChange(0, 1, -4, 14, 0);
        endOverlapLightEngine.onBlockChange(0, 1, 4, 14, 0);
        endOverlapLightEngine.handleUpdateInAllQueues();

        endObstacleLightEngine = createFlatEngine(DimensionTypes.THE_END, END_FLOOR_Y);
        endObstacleLightEngine.onBlockChange(0, 1, 0, 15, 0);
        endObstacleLightEngine.handleUpdateInAllQueues();

        endBatchLightEngine = createFlatEngine(DimensionTypes.THE_END, END_FLOOR_Y);
        endDarknessEngine = createFlatEngine(DimensionTypes.THE_END, END_FLOOR_Y);

        overworldSkyEngine = createFlatEngine(DimensionTypes.OVERWORLD, OVERWORLD_FLOOR_Y);
        overworldRoofEngine = createOverworldRoofEngine();
        overworldQueryEngine = createOverworldRoofEngine();
        overworldQueryEngine.onBlockChange(0, OVERWORLD_FLOOR_Y + 2, 0, 15, 0);
        overworldQueryEngine.handleUpdateInAllQueues();

        overworldLoadChunks = buildOverworldChunkRegion(CHUNK_LOAD_RADIUS);
        endLoadChunks = buildEndChunkRegion(CHUNK_LOAD_RADIUS);
    }

    /**
     * Shuts down every preloaded lighting engine at the end of the trial so all
     * channel queues are closed and no pending state lingers past benchmark
     * completion.
     */
    @TearDown(Level.Trial)
    public void tearDown() {
        endSingleLightEngine.shutdown();
        endOverlapLightEngine.shutdown();
        endObstacleLightEngine.shutdown();
        endBatchLightEngine.shutdown();
        endDarknessEngine.shutdown();
        overworldSkyEngine.shutdown();
        overworldRoofEngine.shutdown();
        overworldQueryEngine.shutdown();
    }

    /**
     * Measures placing and removing a single level-15 block-light emitter on a
     * flat End floor. Each half drains all update queues synchronously to time
     * full outward increase and full decrease propagation without skylight.
     */
    @Benchmark
    public void blockLightPlaceAndRemoveSingle() {
        endSingleLightEngine.onBlockChange(0, 1, 0, 15, 0);
        endSingleLightEngine.handleUpdateInAllQueues();
        endSingleLightEngine.onBlockChange(0, 1, 0, 0, 0);
        endSingleLightEngine.handleUpdateInAllQueues();
    }

    /**
     * Measures placing and removing a central level-15 emitter surrounded by
     * four overlapping level-14 emitters in the End. Removing the central
     * source exercises decrease traversal followed by surviving-neighbor refill.
     */
    @Benchmark
    public void blockLightOverlappingRefill() {
        endOverlapLightEngine.onBlockChange(0, 1, 0, 15, 0);
        endOverlapLightEngine.handleUpdateInAllQueues();
        endOverlapLightEngine.onBlockChange(0, 1, 0, 0, 0);
        endOverlapLightEngine.handleUpdateInAllQueues();
    }

    /**
     * Measures placing and removing a fully opaque obstacle two blocks from an
     * active level-15 emitter in the End. Both transitions drain queues to
     * capture shadow casting and subsequent light refill around the block.
     */
    @Benchmark
    public void blockLightObstacleToggle() {
        endObstacleLightEngine.onBlockChange(2, 1, 0, 0, 15);
        endObstacleLightEngine.handleUpdateInAllQueues();
        endObstacleLightEngine.onBlockChange(2, 1, 0, 0, 0);
        endObstacleLightEngine.handleUpdateInAllQueues();
    }

    /**
     * Measures enqueuing and draining a burst of sixty-four emitter placements
     * across a four-by-four-by-four region followed by sixty-four removals.
     * This workload captures channel submission, lambda allocation, and
     * batched block-light propagation overhead.
     */
    @Benchmark
    public void blockLightBatchUpdate() {
        for (int x = 0; x < 4; x++) {
            for (int y = 1; y <= 4; y++) {
                for (int z = 0; z < 4; z++) {
                    endBatchLightEngine.onBlockChange(x, y, z, 15, 0);
                }
            }
        }
        endBatchLightEngine.handleUpdateInAllQueues();

        for (int x = 0; x < 4; x++) {
            for (int y = 1; y <= 4; y++) {
                for (int z = 0; z < 4; z++) {
                    endBatchLightEngine.onBlockChange(x, y, z, 0, 0);
                }
            }
        }
        endBatchLightEngine.handleUpdateInAllQueues();
    }

    /**
     * Measures placing and removing a non-emitting opaque block in complete
     * darkness in the End. Both changes carry zero block light and expose
     * unnecessary propagation work on ordinary unlit terrain edits.
     */
    @Benchmark
    public void darknessNoOpBlockChange() {
        endDarknessEngine.onBlockChange(0, 1, 0, 0, 15);
        endDarknessEngine.handleUpdateInAllQueues();
        endDarknessEngine.onBlockChange(0, 1, 0, 0, 0);
        endDarknessEngine.handleUpdateInAllQueues();
    }

    /**
     * Measures placing and removing an opaque block thirty-six blocks above a
     * flat Overworld surface. Each change shifts the skylight height map,
     * queues column-range source removals, and recalculates affected borders.
     */
    @Benchmark
    public void skyLightHeightChangeRoof() {
        overworldSkyEngine.onBlockChange(0, OVERWORLD_HIGH_BLOCK_Y, 0, 0, 15);
        overworldSkyEngine.handleUpdateInAllQueues();
        overworldSkyEngine.onBlockChange(0, OVERWORLD_HIGH_BLOCK_Y, 0, 0, 0);
        overworldSkyEngine.handleUpdateInAllQueues();
    }

    /**
     * Measures placing and removing an opaque block underneath an existing
     * Overworld roof where the column's skylight height stays unchanged. Both
     * transitions exercise local skylight attenuation updates and refill.
     */
    @Benchmark
    public void skyLightUnderRoofToggle() {
        overworldRoofEngine.onBlockChange(0, OVERWORLD_FLOOR_Y + 6, 0, 0, 15);
        overworldRoofEngine.handleUpdateInAllQueues();
        overworldRoofEngine.onBlockChange(0, OVERWORLD_FLOOR_Y + 6, 0, 0, 0);
        overworldRoofEngine.handleUpdateInAllQueues();
    }

    /**
     * Measures loading a three-by-three Overworld chunk region and draining
     * full-chunk lighting for the center chunk. The measurement covers chunk
     * material scanning, height-map building, block-light seeding, and skylight
     * propagation on undulating terrain with a lit underground cave.
     */
    @Benchmark
    public void chunkLoadAndCalculateOverworld(Blackhole blackhole) {
        var engine = new AllayLightEngine(DimensionTypes.OVERWORLD, "bench_overworld", () -> WorldData.TIME_NOON, () -> Weather.CLEAR);
        for (var chunk : overworldLoadChunks) {
            engine.onChunkLoad(chunk);
        }
        engine.handleUpdateInAllQueues();
        blackhole.consume(engine.getInternalLight(0, OVERWORLD_FLOOR_Y + 2, 0));
        engine.shutdown();
    }

    /**
     * Measures loading a three-by-three End chunk region and draining
     * full-chunk lighting for the center chunk without skylight. Comparing this
     * result against Overworld loading isolates skylight initialization cost.
     */
    @Benchmark
    public void chunkLoadAndCalculateTheEnd(Blackhole blackhole) {
        var engine = new AllayLightEngine(DimensionTypes.THE_END, "bench_end", () -> 0, () -> Weather.CLEAR);
        for (var chunk : endLoadChunks) {
            engine.onChunkLoad(chunk);
        }
        engine.handleUpdateInAllQueues();
        blackhole.consume(engine.getBlockLight(0, 55, 0));
        engine.shutdown();
    }

    /**
     * Measures two hundred fifty-six {@code getInternalLight} queries spanning
     * four Overworld chunks across sky-exposed, roof-shadowed, and block-lit
     * coordinates. The accumulated result passes to {@code blackhole} to
     * prevent dead-code elimination while exposing query and boxing overhead.
     */
    @Benchmark
    public void lightQueryOverworld(Blackhole blackhole) {
        int sum = 0;
        for (int x = -8; x < 8; x++) {
            for (int z = -8; z < 8; z++) {
                int y = ((x + z) & 1) == 0 ? OVERWORLD_FLOOR_Y + 2 : OVERWORLD_ROOF_Y + 5;
                sum += overworldQueryEngine.getInternalLight(x, y, z);
            }
        }
        blackhole.consume(sum);
    }

    /**
     * Creates an unstarted lighting engine populated with a five-by-five chunk
     * region containing a single solid stone floor at {@code floorY}. Writing
     * the floor directly into each chunk initializes material dampening and
     * skylight height maps during chunk load without queueing per-block
     * changes, and all queues are drained before returning.
     */
    private static AllayLightEngine createFlatEngine(DimensionType dimensionType, int floorY) {
        var stone = BlockTypes.STONE.getDefaultState();
        var engine = new AllayLightEngine(dimensionType, "bench_" + dimensionType.getIdentifier().path(), () -> WorldData.TIME_NOON, () -> Weather.CLEAR);
        for (int cx = -REGION_RADIUS; cx <= REGION_RADIUS; cx++) {
            for (int cz = -REGION_RADIUS; cz <= REGION_RADIUS; cz++) {
                var unsafeChunk = AllayUnsafeChunk.builder().voidChunk(cx, cz, dimensionType);
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        unsafeChunk.setBlockState(lx, floorY, lz, stone);
                    }
                }
                engine.onChunkLoad(unsafeChunk.toSafeChunk());
            }
        }
        engine.handleUpdateInAllQueues();
        return engine;
    }

    /**
     * Creates an Overworld engine with a flat floor at {@code OVERWORLD_FLOOR_Y}
     * and an eleven-by-eleven opaque roof centered at {@code OVERWORLD_ROOF_Y}.
     * Queues are drained so skylight border propagation under the roof is
     * settled prior to measurement.
     */
    private static AllayLightEngine createOverworldRoofEngine() {
        var engine = createFlatEngine(DimensionTypes.OVERWORLD, OVERWORLD_FLOOR_Y);
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                engine.onBlockChange(x, OVERWORLD_ROOF_Y, z, 0, 15);
            }
        }
        engine.handleUpdateInAllQueues();
        return engine;
    }

    /**
     * Builds a square grid of realistic Overworld chunks around the origin for
     * chunk-load benchmarks. Each chunk contains solid underground stone, a
     * five-block-tall cave band with periodic glowstone emitters, and
     * undulating terrain across chunk boundaries.
     */
    private static Chunk[] buildOverworldChunkRegion(int radius) {
        var stone = BlockTypes.STONE.getDefaultState();
        var air = BlockTypes.AIR.getDefaultState();
        var glowstone = BlockTypes.GLOWSTONE.getDefaultState();
        int side = radius * 2 + 1;
        var chunks = new Chunk[side * side];
        int index = 0;

        for (int cx = -radius; cx <= radius; cx++) {
            for (int cz = -radius; cz <= radius; cz++) {
                var unsafeChunk = AllayUnsafeChunk.builder().voidChunk(cx, cz, DimensionTypes.OVERWORLD);
                for (int lx = 0; lx < 16; lx++) {
                    int worldX = (cx << 4) + lx;
                    for (int lz = 0; lz < 16; lz++) {
                        int worldZ = (cz << 4) + lz;
                        int surfaceY = 62 + Math.floorMod(worldX * 3 + worldZ * 5, 7);
                        for (int y = DimensionTypes.OVERWORLD.getMinHeight(); y <= surfaceY; y++) {
                            unsafeChunk.setBlockState(lx, y, lz, stone);
                        }
                        // Carve a realistic cave layer below the surface so chunk
                        // loading processes mixed underground dampening and emitters.
                        for (int y = 40; y <= 44; y++) {
                            unsafeChunk.setBlockState(lx, y, lz, air);
                        }
                        if (Math.floorMod(worldX, 12) == 0 && Math.floorMod(worldZ, 12) == 0) {
                            unsafeChunk.setBlockState(lx, 40, lz, glowstone);
                        }
                    }
                }
                chunks[index++] = unsafeChunk.toSafeChunk();
            }
        }
        return chunks;
    }

    /**
     * Builds a square grid of End chunks around the origin with undulating end
     * stone terrain and periodic glowstone emitters. Reusing these immutable
     * chunks isolates lighting initialization from chunk construction cost.
     */
    private static Chunk[] buildEndChunkRegion(int radius) {
        var endStone = BlockTypes.END_STONE.getDefaultState();
        var glowstone = BlockTypes.GLOWSTONE.getDefaultState();
        int side = radius * 2 + 1;
        var chunks = new Chunk[side * side];
        int index = 0;

        for (int cx = -radius; cx <= radius; cx++) {
            for (int cz = -radius; cz <= radius; cz++) {
                var unsafeChunk = AllayUnsafeChunk.builder().voidChunk(cx, cz, DimensionTypes.THE_END);
                for (int lx = 0; lx < 16; lx++) {
                    int worldX = (cx << 4) + lx;
                    for (int lz = 0; lz < 16; lz++) {
                        int worldZ = (cz << 4) + lz;
                        int surfaceY = 49 + Math.floorMod(worldX * 3 + worldZ * 5, 7);
                        for (int y = DimensionTypes.THE_END.getMinHeight(); y <= surfaceY; y++) {
                            unsafeChunk.setBlockState(lx, y, lz, endStone);
                        }
                        if (Math.floorMod(worldX, 12) == 0 && Math.floorMod(worldZ, 12) == 0) {
                            unsafeChunk.setBlockState(lx, surfaceY + 1, lz, glowstone);
                        }
                    }
                }
                chunks[index++] = unsafeChunk.toSafeChunk();
            }
        }
        return chunks;
    }
}
