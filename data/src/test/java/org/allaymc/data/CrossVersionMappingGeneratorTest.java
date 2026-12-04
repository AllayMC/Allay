package org.allaymc.data;

import org.allaymc.server.network.ProtocolInfo;
import org.allaymc.server.network.protocol.ProtocolBlockMapping;
import org.allaymc.server.network.protocol.ProtocolMappingLoader;
import org.cloudburstmc.nbt.NbtMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code CrossVersionMappingGeneratorTest} verifies constant-default property
 * projection, cascading block and item fallbacks, closest-attribute matching,
 * and {@code ALBM} binary delta round-tripping in
 * {@link CrossVersionMappingGenerator}.
 */
class CrossVersionMappingGeneratorTest {

    /**
     * Generates a block delta map between a synthetic 1.26.40 stair/fence
     * palette and a 1.26.60 palette containing added corner/connection
     * properties and a new wool stair block. Existing states must project back
     * to their exact legacy hashes, and the new wool stair must cascade to
     * white wool.
     */
    @Test
    void projectsAddedPropertiesAndCascadesNewBlockFallbacks() {
        var oldStair = NbtMap.builder()
                .putString("name", "minecraft:oak_stairs")
                .putCompound("states", NbtMap.builder()
                        .putByte("upside_down_bit", (byte) 0)
                        .putInt("weirdo_direction", 1)
                        .build())
                .putInt("version", 0x01156e1a)
                .build();
        var oldWool = NbtMap.builder()
                .putString("name", "minecraft:white_wool")
                .putCompound("states", NbtMap.EMPTY)
                .putInt("version", 0x01156e1a)
                .build();
        var oldInfoUpdate = NbtMap.builder()
                .putString("name", "minecraft:info_update")
                .putCompound("states", NbtMap.EMPTY)
                .putInt("version", 0x01156e1a)
                .build();

        var newStairCorner = NbtMap.builder()
                .putString("name", "minecraft:oak_stairs")
                .putCompound("states", NbtMap.builder()
                        .putString("minecraft:corner", "outer_left")
                        .putByte("upside_down_bit", (byte) 0)
                        .putInt("weirdo_direction", 1)
                        .build())
                .build();
        var newWoolStair = NbtMap.builder()
                .putString("name", "minecraft:white_wool_stairs")
                .putCompound("states", NbtMap.EMPTY)
                .build();

        var fallbacks = new CrossVersionMappingGenerator.FallbackRules(
                "minecraft:info_update",
                "minecraft:paper",
                List.of(new CrossVersionMappingGenerator.PatternRule(null, null, "_wool_stairs", "_wool", null)),
                Map.of(),
                List.of(),
                Map.of()
        );

        var delta = CrossVersionMappingGenerator.generateBlockDelta(
                List.of(newStairCorner, newWoolStair, oldWool),
                List.of(oldStair, oldWool, oldInfoUpdate),
                ProtocolInfo.BLOCK_STATE_UPDATER.getVersion(),
                fallbacks
        );

        int expectedOldStairHash = CrossVersionMappingGenerator.hashState(CrossVersionMappingGenerator.canonical(oldStair));
        int expectedOldWoolHash = CrossVersionMappingGenerator.hashState(CrossVersionMappingGenerator.canonical(oldWool));
        int newStairHash = CrossVersionMappingGenerator.hashState(CrossVersionMappingGenerator.canonical(newStairCorner));
        int newWoolStairHash = CrossVersionMappingGenerator.hashState(CrossVersionMappingGenerator.canonical(newWoolStair));

        assertEquals(expectedOldStairHash, delta.get(newStairHash));
        assertEquals(expectedOldWoolHash, delta.get(newWoolStairHash));
        assertFalse(delta.containsKey(expectedOldWoolHash));
    }

    /**
     * Generates an item mapping for a legacy snapshot containing
     * {@code minecraft:chain} and {@code minecraft:packed_ice} against a newer
     * item set adding {@code minecraft:iron_chain}, {@code minecraft:copper_chain},
     * and {@code minecraft:ice_crystal}. {@code iron_chain} must resolve as a
     * rename to {@code chain}, while {@code copper_chain} and {@code ice_crystal}
     * must map to valid fallbacks.
     */
    @Test
    void detectsRenamedItemsAndResolvesCascadingItemFallbacks() {
        var fallbacks = new CrossVersionMappingGenerator.FallbackRules(
                "minecraft:info_update",
                "minecraft:paper",
                List.of(),
                Map.of(
                        "minecraft:copper_chain", "minecraft:iron_chain",
                        "minecraft:ice_crystal", "minecraft:packed_ice"
                ),
                List.of(),
                Map.of()
        );

        var mapping = CrossVersionMappingGenerator.generateItemMapping(
                Set.of("minecraft:iron_chain", "minecraft:copper_chain", "minecraft:ice_crystal", "minecraft:packed_ice"),
                Set.of("minecraft:chain", "minecraft:item.chain", "minecraft:packed_ice"),
                ProtocolInfo.ITEM_STATE_UPDATER.getVersion(),
                fallbacks
        );

        assertEquals("minecraft:chain", mapping.renamed().get("minecraft:iron_chain"));
        assertEquals("minecraft:iron_chain", mapping.fallbacks().get("minecraft:copper_chain"));
        assertEquals("minecraft:packed_ice", mapping.fallbacks().get("minecraft:ice_crystal"));
        assertFalse(mapping.fallbacks().containsKey("minecraft:packed_ice"));
    }

    /**
     * Writes a binary delta file through {@code writeBlockDelta} and verifies
     * the emitted GZIP {@code ALBM} v1 header and sorted entry layout. Exact
     * pair ordering and identity passthrough guarantees must be preserved.
     */
    @Test
    void roundTripsBinaryBlockDeltaFiles(@TempDir Path tempDir) throws IOException {
        var delta = new TreeMap<Integer, Integer>();
        delta.put(-123456, 789012);
        delta.put(42, -99);

        Path file = tempDir.resolve("test.bin.gz");
        CrossVersionMappingGenerator.writeBlockDelta(file, delta);

        // Read back through DataInputStream matching ProtocolMappingLoader's format.
        try (var in = new java.io.DataInputStream(new java.util.zip.GZIPInputStream(Files.newInputStream(file)))) {
            assertEquals(ProtocolMappingLoader.BLOCK_MAPPING_MAGIC, in.readInt());
            assertEquals(ProtocolMappingLoader.BLOCK_MAPPING_VERSION, in.readShort());
            assertEquals(2, in.readInt());
            assertEquals(-123456, in.readInt());
            assertEquals(789012, in.readInt());
            assertEquals(42, in.readInt());
            assertEquals(-99, in.readInt());
        }
        assertTrue(ProtocolBlockMapping.IDENTITY.isIdentity());
    }

    /**
     * Supplies a conflicting {@code PatternRule} specifying both prefix and
     * suffix replacements and a fallback rule targeting an item absent from
     * {@code latestItems}. Both invalid configurations must fail immediately
     * rather than emitting silently ignored rules or broken server fallbacks.
     */
    @Test
    void rejectsConflictingPatternRulesAndMissingLatestItemFallbacks() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CrossVersionMappingGenerator.PatternRule(
                        "minecraft:a_", "minecraft:b_", "_c", "_d", null
                )
        );

        var brokenFallbacks = new CrossVersionMappingGenerator.FallbackRules(
                "minecraft:info_update",
                "minecraft:legacy_removed_item",
                List.of(),
                Map.of(),
                List.of(),
                Map.of("minecraft:new_item", "minecraft:legacy_removed_item")
        );
        assertThrows(
                IllegalStateException.class,
                () -> CrossVersionMappingGenerator.generateItemMapping(
                        Set.of("minecraft:new_item"),
                        Set.of("minecraft:legacy_removed_item"),
                        ProtocolInfo.ITEM_STATE_UPDATER.getVersion(),
                        brokenFallbacks
                )
        );
    }
}
