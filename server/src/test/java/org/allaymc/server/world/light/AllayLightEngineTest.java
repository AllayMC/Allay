package org.allaymc.server.world.light;

import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.world.WorldData;
import org.allaymc.api.world.chunk.Chunk;
import org.allaymc.api.world.data.Weather;
import org.allaymc.api.world.dimension.DimensionTypes;
import org.allaymc.server.world.chunk.AllayUnsafeChunk;
import org.allaymc.testutils.AllayTestExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@code AllayLightEngineTest} checks propagation, environmental skylight
 * reduction, and packed light properties using synchronously drained update
 * queues.
 *
 * @author daoge_cmd
 */
@ExtendWith(AllayTestExtension.class)
class AllayLightEngineTest {

    /**
     * Loads neighboring void chunks and changes an emitter and an obstacle.
     * The assertions check outward attenuation, illumination around the
     * obstacle, and removal of the source's contribution.
     */
    @Test
    void testBlockLight() {
        var lightService = new AllayLightEngine(DimensionTypes.OVERWORLD, "test_world", () -> WorldData.TIME_NOON, () -> Weather.CLEAR);

        // Load a surrounding region before draining updates so central chunks
        // meet the light engine's neighbor availability requirement for propagation.
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                lightService.onChunkLoad(
                        AllayUnsafeChunk
                                .builder()
                                .voidChunk(x, z, DimensionTypes.OVERWORLD)
                                .toSafeChunk()
                );
            }
        }
        lightService.handleUpdateInAllQueues();

        lightService.onBlockChange(0, 1, 0, 14, 0);
        lightService.handleUpdateInAllQueues();
        assertEquals(14, lightService.getBlockLight(0, 1, 0));
        assertEquals(13, lightService.getBlockLight(1, 1, 0));
        assertEquals(13, lightService.getBlockLight(0, 1, 1));
        assertEquals(13, lightService.getBlockLight(-1, 1, 0));
        assertEquals(13, lightService.getBlockLight(0, 1, -1));
        assertEquals(13, lightService.getBlockLight(0, 2, 0));

        lightService.onBlockChange(2, 1, 0, 0, 15);
        lightService.handleUpdateInAllQueues();
        assertEquals(0, lightService.getBlockLight(2, 1, 0));
        assertEquals(9, lightService.getBlockLight(3, 1, 0));

        lightService.onBlockChange(0, 1, 0, 0, 0);
        lightService.handleUpdateInAllQueues();
        assertEquals(0, lightService.getBlockLight(0, 1, 0));
        assertEquals(0, lightService.getBlockLight(1, 1, 0));
        assertEquals(0, lightService.getBlockLight(0, 1, 1));
        assertEquals(0, lightService.getBlockLight(-1, 1, 0));
        assertEquals(0, lightService.getBlockLight(0, 1, -1));
        assertEquals(0, lightService.getBlockLight(0, 2, 0));

        lightService.shutdown();
    }

    /**
     * Loads neighboring void chunks and changes blocks around a sky-exposed
     * column. The assertions check source height changes, attenuation below a
     * weak obstacle, and complete enclosure of a position.
     */
    @Test
    void testSkyLight() {
        var lightService = new AllayLightEngine(DimensionTypes.OVERWORLD, "test_world", () -> WorldData.TIME_NOON, () -> Weather.CLEAR);

        // Load a surrounding region before draining updates so central chunks
        // meet the light engine's neighbor availability requirement for propagation.
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                lightService.onChunkLoad(
                        AllayUnsafeChunk
                                .builder()
                                .voidChunk(x, z, DimensionTypes.OVERWORLD)
                                .toSafeChunk()
                );
            }
        }
        lightService.handleUpdateInAllQueues();

        lightService.onBlockChange(0, 0, 0, 0, 15);
        lightService.handleUpdateInAllQueues();
        assertEquals(15, lightService.getSkyLight(0, 1, 0));
        assertEquals(15, lightService.getSkyLight(0, 2, 0));
        assertEquals(15, lightService.getSkyLight(0, 100, 0));
        assertEquals(15, lightService.getSkyLight(0, 200, 0));

        lightService.onBlockChange(0, 0, 0, 0, 0);
        lightService.handleUpdateInAllQueues();
        assertEquals(15, lightService.getSkyLight(0, -1, 0));

        lightService.onBlockChange(0, 0, 0, 0, 1);
        lightService.handleUpdateInAllQueues();
        assertEquals(14, lightService.getSkyLight(0, 0, 0));
        assertEquals(14, lightService.getSkyLight(0, -1, 0));
        assertEquals(14, lightService.getSkyLight(0, -2, 0));
        assertEquals(14, lightService.getSkyLight(0, -3, 0));

        // Change multiple heights before draining so queued source removals interact.
        lightService.onBlockChange(0, 0, 0, 0, 15);
        lightService.onBlockChange(0, 1, 0, 0, 15);
        lightService.onBlockChange(0, 2, 0, 0, 15);
        lightService.onBlockChange(0, 1, 0, 0, 0);
        lightService.handleUpdateInAllQueues();
        assertEquals(14, lightService.getSkyLight(0, 1, 0));
        lightService.onBlockChange(0, 0, 0, 0, 0);
        lightService.onBlockChange(0, 2, 0, 0, 0);

        // Enclose the sampled position on all six faces to remove its incoming skylight.
        lightService.onBlockChange(0, 0, 0, 0, 15);
        lightService.onBlockChange(1, 1, 0, 0, 15);
        lightService.onBlockChange(0, 1, 1, 0, 15);
        lightService.onBlockChange(-1, 1, 0, 0, 15);
        lightService.onBlockChange(0, 1, -1, 0, 15);
        lightService.onBlockChange(0, 2, 0, 0, 15);
        lightService.handleUpdateInAllQueues();
        assertEquals(0, lightService.getSkyLight(0, 1, 0));

        lightService.shutdown();
    }

    /**
     * Samples night and transition times under clear, rainy, and thunder
     * weather. The assertions protect the expected integer reduction around
     * the tested boundaries for each environmental state.
     */
    @Test
    void testCalculateSkylightReduction() {
        assertEquals(11, AllayLightEngine.calculateSkylightReduction(13670, Weather.CLEAR));
        assertEquals(11, AllayLightEngine.calculateSkylightReduction(22330, Weather.CLEAR));
        assertEquals(11, AllayLightEngine.calculateSkylightReduction(13670, Weather.RAIN));
        assertEquals(11, AllayLightEngine.calculateSkylightReduction(22330, Weather.RAIN));
        assertEquals(11, AllayLightEngine.calculateSkylightReduction(13670, Weather.THUNDER));
        assertEquals(11, AllayLightEngine.calculateSkylightReduction(22330, Weather.THUNDER));

        assertEquals(10, AllayLightEngine.calculateSkylightReduction(22331, Weather.CLEAR));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(22491, Weather.CLEAR));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(13509, Weather.CLEAR));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(13669, Weather.CLEAR));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(22331, Weather.RAIN));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(22565, Weather.RAIN));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(13436, Weather.RAIN));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(13669, Weather.RAIN));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(22331, Weather.THUNDER));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(22671, Weather.THUNDER));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(13330, Weather.THUNDER));
        assertEquals(10, AllayLightEngine.calculateSkylightReduction(13669, Weather.THUNDER));
    }

    /**
     * Exercises every pair of four-bit emission and dampening values. The test
     * checks that both components round-trip and that either component
     * reaching sixteen is rejected by the packer.
     */
    @Test
    void testLightDataPacking() {
        for (int a = 0; a < 16; a++) {
            for (int b = 0; b < 16; b++) {
                testLightDataPacking(a, b);
            }
        }
        assertThrows(IllegalArgumentException.class, () -> AllayLightEngine.packLightData(16, 0));
        assertThrows(IllegalArgumentException.class, () -> AllayLightEngine.packLightData(0, 16));
    }

    /**
     * Checks that packing preserves the supplied emission and dampening
     * components.
     */
    void testLightDataPacking(int a, int b) {
        var data = AllayLightEngine.packLightData(a, b);
        assertEquals(a, AllayLightEngine.unpackLightEmission(data));
        assertEquals(b, AllayLightEngine.unpackLightDampening(data));
    }

    /**
     * Exercises overlapping block-light emitters across chunk boundaries,
     * downgrading a stronger source to a weaker source, and toggling opaque
     * blocks in darkness. The assertions verify exact surviving refill values
     * and that unlit block edits leave illumination at zero.
     */
    @Test
    void testBlockLightOverlappingDowngradeAndDarkness() {
        var engine = new AllayLightEngine(DimensionTypes.THE_END, "test_end", () -> 0, () -> Weather.CLEAR);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                engine.onChunkLoad(AllayUnsafeChunk.builder().voidChunk(x, z, DimensionTypes.THE_END).toSafeChunk());
            }
        }
        engine.handleUpdateInAllQueues();

        // Darkness no-op block placement and removal must keep all light at zero.
        engine.onBlockChange(0, 10, 0, 0, 15);
        engine.handleUpdateInAllQueues();
        assertEquals(0, engine.getBlockLight(0, 10, 0));
        engine.onBlockChange(0, 10, 0, 0, 0);
        engine.handleUpdateInAllQueues();
        assertEquals(0, engine.getBlockLight(0, 10, 0));

        // Place two overlapping emitters spanning the x=0 chunk boundary.
        engine.onBlockChange(-2, 10, 0, 14, 0);
        engine.onBlockChange(1, 10, 0, 15, 0);
        engine.handleUpdateInAllQueues();
        assertEquals(15, engine.getBlockLight(1, 10, 0));
        assertEquals(14, engine.getBlockLight(0, 10, 0));
        assertEquals(13, engine.getBlockLight(-1, 10, 0));

        // Downgrading the level-15 emitter to level 7 must clear old brighter
        // light while preserving both the weaker emission and surviving refill.
        engine.onBlockChange(1, 10, 0, 7, 0);
        engine.handleUpdateInAllQueues();
        assertEquals(11, engine.getBlockLight(1, 10, 0));
        assertEquals(12, engine.getBlockLight(0, 10, 0));
        assertEquals(13, engine.getBlockLight(-1, 10, 0));

        // Removing the second emitter leaves only the standalone level-7 source at x=1.
        engine.onBlockChange(-2, 10, 0, 0, 0);
        engine.handleUpdateInAllQueues();
        assertEquals(7, engine.getBlockLight(1, 10, 0));
        assertEquals(6, engine.getBlockLight(0, 10, 0));
        assertEquals(5, engine.getBlockLight(-1, 10, 0));
        assertEquals(4, engine.getBlockLight(-2, 10, 0));
        assertEquals(0, engine.getBlockLight(-6, 10, 0));

        engine.shutdown();
    }

    /**
     * Exercises high-altitude Overworld roof placement and removal, translucent
     * material replacement at a fixed sky height, and edits at {@code maxHeight}.
     * The assertions protect batched height-range updates, translucent downward
     * skylight attenuation, and upper build-limit bounds safety.
     */
    @Test
    void testSkyLightRoofTranslucentAndMaxHeight() {
        var engine = new AllayLightEngine(DimensionTypes.OVERWORLD, "test_sky_edges", () -> WorldData.TIME_NOON, () -> Weather.CLEAR);
        var stone = BlockTypes.STONE.getDefaultState();
        for (int cx = -2; cx <= 2; cx++) {
            for (int cz = -2; cz <= 2; cz++) {
                var chunk = AllayUnsafeChunk.builder().voidChunk(cx, cz, DimensionTypes.OVERWORLD);
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        chunk.setBlockState(lx, 64, lz, stone);
                    }
                }
                engine.onChunkLoad(chunk.toSafeChunk());
            }
        }
        engine.handleUpdateInAllQueues();

        // High opaque roof shifts light height from 65 to 101 and casts shadow beneath.
        engine.onBlockChange(0, 100, 0, 0, 15);
        engine.handleUpdateInAllQueues();
        assertEquals(15, engine.getSkyLight(0, 101, 0));
        assertEquals(0, engine.getSkyLight(0, 100, 0));
        assertEquals(14, engine.getSkyLight(0, 99, 0));
        assertEquals(14, engine.getSkyLight(0, 65, 0));

        // Removing the roof restores direct exposed skylight across the column.
        engine.onBlockChange(0, 100, 0, 0, 0);
        engine.handleUpdateInAllQueues();
        assertEquals(15, engine.getSkyLight(0, 99, 0));
        assertEquals(15, engine.getSkyLight(0, 65, 0));

        // Replacing surface stone with dampening-1 material keeps height at 65 while
        // letting skylight attenuate downward into the column.
        engine.onBlockChange(0, 64, 0, 0, 1);
        engine.handleUpdateInAllQueues();
        assertEquals(15, engine.getSkyLight(0, 65, 0));
        assertEquals(14, engine.getSkyLight(0, 64, 0));
        assertEquals(13, engine.getSkyLight(0, 63, 0));

        // Placing and removing a blocker at the dimension maximum must not overflow section indices.
        int maxY = DimensionTypes.OVERWORLD.getMaxHeight();
        engine.onBlockChange(2, maxY, 2, 0, 15);
        engine.handleUpdateInAllQueues();
        assertEquals(0, engine.getSkyLight(2, maxY, 2));
        assertEquals(14, engine.getSkyLight(2, maxY - 1, 2));
        engine.onBlockChange(2, maxY, 2, 0, 0);
        engine.handleUpdateInAllQueues();
        assertEquals(15, engine.getSkyLight(2, maxY, 2));

        engine.shutdown();
    }

    /**
     * Loads a three-by-three Overworld region with uniform solid sections, a
     * carved cave containing glowstone, and undulating terrain, then unloads
     * and reloads the center chunk. The assertions verify palette-based chunk
     * scanning, batched block/sky seeding, and unload cache invalidation.
     */
    @Test
    void testChunkLoadUnloadAndReload() {
        var engine = new AllayLightEngine(DimensionTypes.OVERWORLD, "test_reload", () -> WorldData.TIME_NOON, () -> Weather.CLEAR);
        var stone = BlockTypes.STONE.getDefaultState();
        var air = BlockTypes.AIR.getDefaultState();
        var glowstone = BlockTypes.GLOWSTONE.getDefaultState();
        Chunk centerChunk = null;

        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                var unsafe = AllayUnsafeChunk.builder().voidChunk(cx, cz, DimensionTypes.OVERWORLD);
                for (int lx = 0; lx < 16; lx++) {
                    for (int lz = 0; lz < 16; lz++) {
                        int surfaceY = 62 + ((lx + lz) & 3);
                        for (int y = DimensionTypes.OVERWORLD.getMinHeight(); y <= surfaceY; y++) {
                            unsafe.setBlockState(lx, y, lz, stone);
                        }
                        for (int y = 40; y <= 43; y++) {
                            unsafe.setBlockState(lx, y, lz, air);
                        }
                    }
                }
                if (cx == 0 && cz == 0) {
                    unsafe.setBlockState(8, 40, 8, glowstone);
                    centerChunk = unsafe.toSafeChunk();
                }
                engine.onChunkLoad(unsafe.toSafeChunk());
            }
        }
        engine.handleUpdateInAllQueues();

        // Cave glowstone illuminates the underground chamber while surface stays sky-lit.
        assertEquals(15, engine.getBlockLight(8, 40, 8));
        assertEquals(14, engine.getBlockLight(9, 40, 8));
        assertEquals(0, engine.getSkyLight(8, 41, 8));
        assertEquals(15, engine.getSkyLight(8, 70, 8));

        // Unloading falls back to unregistered defaults and reloading restores full illumination.
        engine.onChunkUnload(centerChunk);
        engine.handleUpdateInAllQueues();
        assertEquals(0, engine.getBlockLight(8, 40, 8));
        assertEquals(15, engine.getSkyLight(8, 41, 8));

        engine.onChunkLoad(centerChunk);
        engine.handleUpdateInAllQueues();
        assertEquals(15, engine.getBlockLight(8, 40, 8));
        assertEquals(14, engine.getBlockLight(9, 40, 8));
        assertEquals(0, engine.getSkyLight(8, 41, 8));
        assertEquals(15, engine.getSkyLight(8, 70, 8));

        engine.shutdown();
    }

    /**
     * Varies the engine's time and weather suppliers while querying effective
     * gameplay light at sky-exposed and block-lit coordinates. The assertions
     * ensure the single-word skylight attenuation cache invalidates cleanly on
     * every time or weather transition.
     */
    @Test
    void testInternalLightDynamicTimeAndWeatherCache() {
        var time = new AtomicInteger(WorldData.TIME_NOON);
        var weather = new AtomicReference<>(Weather.CLEAR);
        var engine = new AllayLightEngine(DimensionTypes.OVERWORLD, "test_env_cache", time::get, weather::get);
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                engine.onChunkLoad(AllayUnsafeChunk.builder().voidChunk(cx, cz, DimensionTypes.OVERWORLD).toSafeChunk());
            }
        }
        engine.handleUpdateInAllQueues();
        engine.onBlockChange(0, 10, 0, 12, 0);
        engine.handleUpdateInAllQueues();

        assertEquals(15, engine.getInternalSkyLight(0, 10, 0));
        assertEquals(15, engine.getInternalLight(0, 10, 0));

        weather.set(Weather.RAIN);
        int expectedRainSky = 15 - AllayLightEngine.calculateSkylightReduction(WorldData.TIME_NOON, Weather.RAIN);
        assertEquals(expectedRainSky, engine.getInternalSkyLight(0, 10, 0));

        time.set(WorldData.TIME_MIDNIGHT);
        weather.set(Weather.CLEAR);
        assertEquals(4, engine.getInternalSkyLight(0, 10, 0));
        // Block light (12) exceeds attenuated night skylight (4) at the emitter.
        assertEquals(12, engine.getInternalLight(0, 10, 0));

        engine.shutdown();
    }
}
