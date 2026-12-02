package org.allaymc.data.dumper;

import com.google.gson.JsonParser;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtUtils;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;
import org.cloudburstmc.protocol.bedrock.data.SerializableVoxelShape;
import org.cloudburstmc.protocol.bedrock.data.TrimMaterial;
import org.cloudburstmc.protocol.bedrock.data.TrimPattern;
import org.cloudburstmc.protocol.bedrock.data.biome.BiomeDefinitionData;
import org.cloudburstmc.protocol.bedrock.data.biome.BiomeDefinitions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.io.BufferedInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code LoginDataWriterTest} verifies lossless NBT and structured JSON output
 * produced by {@code LoginDataWriter} for all four supported dump targets.
 */
class LoginDataWriterTest {
    /**
     * Verifies that {@code writeBlockProperties} writes a GZIP-compressed NBT
     * compound preserving source block entry ordering. Also checks that scalar
     * {@code Byte} and {@code Float} tag types round-trip without JSON precision
     * or type loss.
     */
    @Test
    void writeBlockPropertiesPreservesExactNbtTypesAndOrder(@TempDir Path tempDir) throws Exception {
        var slabNbt = NbtMap.builder()
                .putCompound("vanilla_block_data", NbtMap.builder()
                        .putCompound("block_archetype", NbtMap.builder()
                                .putBoolean("is_double", true)
                                .putString("type", "slab_block")
                                .build())
                        .putInt("block_id", 1436)
                        .putFloat("translucency", 0.8f)
                        .build())
                .build();
        var shrubNbt = NbtMap.builder()
                .putInt("molangVersion", 13)
                .build();

        Path output = tempDir.resolve("block_properties.nbt");
        LoginDataWriter.writeBlockProperties(List.of(
                new BlockPropertyData("minecraft:white_wool_double_slab", slabNbt),
                new BlockPropertyData("minecraft:red_shrub", shrubNbt)
        ), output);

        try (var reader = NbtUtils.createGZIPReader(new BufferedInputStream(Files.newInputStream(output)))) {
            var root = (NbtMap) reader.readTag();
            assertEquals(List.of("minecraft:white_wool_double_slab", "minecraft:red_shrub"), List.copyOf(root.keySet()));
            var readSlab = root.getCompound("minecraft:white_wool_double_slab");
            var vanillaData = readSlab.getCompound("vanilla_block_data");
            assertInstanceOf(Byte.class, vanillaData.getCompound("block_archetype").get("is_double"));
            assertEquals((byte) 1, vanillaData.getCompound("block_archetype").getByte("is_double"));
            assertInstanceOf(Float.class, vanillaData.get("translucency"));
            assertEquals(0.8f, vanillaData.getFloat("translucency"));
        }
    }

    /**
     * Verifies that {@code writeVoxelShapes} writes structured CRLF JSON with
     * preserved shape ordering and exact cell storage arrays. Also confirms
     * that {@code nameMap} keys are emitted in deterministic sorted order.
     */
    @Test
    void writeVoxelShapesWritesStructuredDeterministicJson(@TempDir Path tempDir) throws Exception {
        var unitCube = new SerializableVoxelShape(
                new SerializableVoxelShape.SerializableCells((short) 1, (short) 1, (short) 1, List.of((short) 1)),
                List.of(0.0f, 1.0f),
                List.of(0.0f, 1.0f),
                List.of(0.0f, 1.0f)
        );
        var nameMap = new LinkedHashMap<String, Integer>();
        nameMap.put("minecraft:unit_cube", 0);
        nameMap.put("minecraft:empty", 0);

        Path output = tempDir.resolve("voxel_shapes.json");
        LoginDataWriter.writeVoxelShapes(List.of(unitCube), nameMap, output);

        String raw = Files.readString(output);
        assertTrue(raw.contains("\r\n"), "Expected CRLF line endings");
        var root = JsonParser.parseString(raw).getAsJsonObject();
        var shapes = root.getAsJsonArray("shapes");
        assertEquals(1, shapes.size());
        var cells = shapes.get(0).getAsJsonObject().getAsJsonObject("cells");
        assertEquals(1, cells.get("xSize").getAsInt());
        assertEquals(1, cells.getAsJsonArray("storage").get(0).getAsInt());
        assertEquals(List.of("minecraft:empty", "minecraft:unit_cube"),
                List.copyOf(root.getAsJsonObject("nameMap").keySet()));
    }

    /**
     * Verifies that {@code writeTrimData} and {@code writeBiomeDefinitions}
     * emit the JSON layouts consumed by Allay's existing trim and biome
     * loaders. Confirms RGBA color objects, unwrapped tag lists, and explicit
     * {@code null} chunk generation data.
     */
    @Test
    void writeTrimAndBiomeFilesMatchAllayLoaderSchemas(@TempDir Path tempDir) throws Exception {
        var trimPath = tempDir.resolve("trim_data.json");
        LoginDataWriter.writeTrimData(
                List.of(new TrimPattern("minecraft:ward_armor_trim_smithing_template", "ward")),
                List.of(new TrimMaterial("quartz", "§h", "minecraft:quartz")),
                trimPath
        );

        var trimRoot = JsonParser.parseString(Files.readString(trimPath)).getAsJsonObject();
        assertEquals("ward", trimRoot.getAsJsonArray("patterns").get(0).getAsJsonObject().get("patternId").getAsString());
        assertEquals("§h", trimRoot.getAsJsonArray("materials").get(0).getAsJsonObject().get("color").getAsString());

        var biomeData = new BiomeDefinitionData(
                null,
                0.5f,
                0.5f,
                0.0f,
                0.0f,
                0.0f,
                0.0f,
                0.0f,
                -1.8f,
                0.1f,
                new Color(23, 135, 212, 165),
                true,
                List.of("deep", "ocean"),
                null
        );
        var biomePath = tempDir.resolve("biome_definitions.json");
        LoginDataWriter.writeBiomeDefinitions(new BiomeDefinitions(Map.of("minecraft:deep_ocean", biomeData)), biomePath);

        var biomeRoot = JsonParser.parseString(Files.readString(biomePath)).getAsJsonObject();
        var ocean = biomeRoot.getAsJsonObject("minecraft:deep_ocean");
        assertTrue(ocean.get("id").isJsonNull());
        assertTrue(ocean.get("chunkGenData").isJsonNull());
        var color = ocean.getAsJsonObject("mapWaterColor");
        assertEquals(165, color.get("a").getAsInt());
        assertEquals(23, color.get("r").getAsInt());
        assertEquals(135, color.get("g").getAsInt());
        assertEquals(212, color.get("b").getAsInt());
        assertEquals(2, ocean.getAsJsonArray("tags").size());
    }

    /**
     * Verifies that {@code writeAll} writes only the files requested in the
     * target set. Also checks that requesting a target absent from the
     * captured snapshot fails with {@code IllegalStateException}.
     */
    @Test
    void writeAllValidatesPresenceOfRequestedTargets(@TempDir Path tempDir) throws Exception {
        var partial = new HeadlessBedrockClient.CapturedLoginData(
                List.of(new BlockPropertyData("minecraft:red_shrub", NbtMap.EMPTY)),
                null,
                null,
                null,
                List.of()
        );

        var written = LoginDataWriter.writeAll(partial, tempDir, Set.of(DumpConfig.DumpTarget.BLOCK_PROPERTIES));
        assertEquals(Set.of(DumpConfig.DumpTarget.BLOCK_PROPERTIES), written.keySet());
        assertTrue(Files.exists(tempDir.resolve("block_properties.nbt")));
        assertFalse(Files.exists(tempDir.resolve("voxel_shapes.json")));

        assertThrows(IllegalStateException.class, () ->
                LoginDataWriter.writeAll(partial, tempDir, Set.of(DumpConfig.DumpTarget.VOXEL_SHAPES)));
    }
}
