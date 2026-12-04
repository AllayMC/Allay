package org.allaymc.server.registry.loader;

import org.allaymc.server.block.data.VanillaVoxelShapesData;
import org.cloudburstmc.protocol.bedrock.data.SerializableVoxelShape;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code VanillaVoxelShapesRegistryLoaderTest} verifies loading and immutability
 * of the bundled {@code voxel_shapes.json} catalog as well as schema and wire
 * bound validation on invalid inputs.
 */
class VanillaVoxelShapesRegistryLoaderTest {
    /**
     * Loads the bundled {@code voxel_shapes.json} resource and inspects its
     * shapes, name map, and immutability. Every mapped name must resolve to a
     * valid shape index, and attempting to mutate the returned collections or
     * nested shape lists must throw {@code UnsupportedOperationException}.
     */
    @Test
    void loadsBundledVoxelShapesAsImmutableCatalog() {
        var loaded = new VanillaVoxelShapesRegistryLoader().load(null);

        assertEquals(287, loaded.shapes().size());
        assertEquals(220, loaded.nameMap().size());
        assertTrue(loaded.nameMap().containsKey("minecraft:anvil"));

        for (var entry : loaded.nameMap().entrySet()) {
            int index = entry.getValue();
            assertTrue(index >= 0 && index < loaded.shapes().size(), () -> "Out-of-bounds index for " + entry.getKey());
        }

        assertThrows(UnsupportedOperationException.class, () -> loaded.shapes().clear());
        assertThrows(UnsupportedOperationException.class, () -> loaded.nameMap().put("allay:extra", 0));
        var firstShape = loaded.shapes().getFirst();
        assertThrows(UnsupportedOperationException.class, () -> firstShape.xCoordinates().add(1.0f));
        assertThrows(UnsupportedOperationException.class, () -> firstShape.cells().storage().add((short) 1));
    }

    /**
     * Feeds malformed JSON inputs and out-of-range voxel-shape records to the
     * loader and data constructor. Missing sections, out-of-bounds indices,
     * dimensions exceeding an unsigned byte, fractional indices, and non-finite
     * coordinates must all be rejected with {@code IllegalArgumentException}.
     */
    @Test
    void rejectsMalformedJsonAndOutOfRangeWireValues() {
        assertThrows(IllegalArgumentException.class, () -> parseJson("{\"shapes\":[]}"));
        assertThrows(IllegalArgumentException.class, () -> parseJson("{\"nameMap\":{}}"));
        assertThrows(
                IllegalArgumentException.class,
                () -> parseJson("""
                        {
                          "shapes": [{
                            "cells": {"xSize": 1, "ySize": 1, "zSize": 1, "storage": [1]},
                            "xCoordinates": [0.0, 1.0],
                            "yCoordinates": [0.0, 1.0],
                            "zCoordinates": [0.0, 1.0]
                          }],
                          "nameMap": {"minecraft:out_of_range": 1}
                        }
                        """)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> parseJson("""
                        {
                          "shapes": [{
                            "cells": {"xSize": 256, "ySize": 1, "zSize": 1, "storage": [1]},
                            "xCoordinates": [0.0, 1.0],
                            "yCoordinates": [0.0, 1.0],
                            "zCoordinates": [0.0, 1.0]
                          }],
                          "nameMap": {"minecraft:bad_dim": 0}
                        }
                        """)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> parseJson("""
                        {
                          "shapes": [{
                            "cells": {"xSize": 1, "ySize": 1, "zSize": 1, "storage": [1]},
                            "xCoordinates": [0.0, 1.0],
                            "yCoordinates": [0.0, 1.0],
                            "zCoordinates": [0.0, 1.0]
                          }],
                          "nameMap": {"minecraft:fractional": 0.5}
                        }
                        """)
        );

        var nanShape = new SerializableVoxelShape(
                new SerializableVoxelShape.SerializableCells((short) 1, (short) 1, (short) 1, List.of((short) 1)),
                List.of(Float.NaN),
                List.of(0.0f),
                List.of(0.0f)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new VanillaVoxelShapesData(List.of(nanShape), Map.of("minecraft:nan", 0))
        );
    }

    /**
     * Parses a UTF-8 JSON fixture string through
     * {@code VanillaVoxelShapesRegistryLoader.loadFromStream(InputStream)}.
     */
    private static VanillaVoxelShapesData parseJson(String json) {
        return VanillaVoxelShapesRegistryLoader.loadFromStream(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }
}
