package org.allaymc.server.registry.loader;

import org.cloudburstmc.nbt.NbtList;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.nbt.NbtUtils;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code VanillaBlockPropertyRegistryLoaderTest} verifies loading of the
 * bundled {@code block_properties.nbt} asset and rejection of malformed NBT
 * inputs.
 */
class VanillaBlockPropertyRegistryLoaderTest {
    /**
     * Loads the bundled {@code block_properties.nbt} resource through the
     * registry loader. The catalog must contain the expected 1.26.50+ vanilla
     * data-driven blocks with non-empty compound payloads matching each key.
     */
    @Test
    void loadsBundledVanillaBlockProperties() {
        var loaded = new VanillaBlockPropertyRegistryLoader().load(null);

        assertEquals(98, loaded.size());
        for (String expectedBlock : List.of(
                "minecraft:white_wool_slab",
                "minecraft:white_wool_double_slab",
                "minecraft:white_wool_stairs",
                "minecraft:black_concrete_slab",
                "minecraft:black_concrete_double_slab",
                "minecraft:black_concrete_stairs",
                "minecraft:red_shrub",
                "minecraft:shelf_mushroom"
        )) {
            var entry = loaded.get(expectedBlock);
            assertNotNull(entry, () -> "Missing vanilla data-driven block " + expectedBlock);
            assertEquals(expectedBlock, entry.name());
            assertFalse(entry.properties().isEmpty(), () -> "Empty NBT properties for " + expectedBlock);
        }
    }

    /**
     * Feeds GZIP-compressed NBT streams with invalid root types, blank block
     * names, and non-compound entry payloads to {@code loadFromStream(InputStream)}.
     * Every invalid archive must fail with {@code IllegalArgumentException}
     * rather than producing partial block property catalogs.
     */
    @Test
    void rejectsMalformedBlockPropertiesStreams() throws IOException {
        byte[] listRoot = gzipNbt(new NbtList<>(NbtType.STRING, List.of("invalid")));
        assertThrows(
                IllegalArgumentException.class,
                () -> VanillaBlockPropertyRegistryLoader.loadFromStream(new ByteArrayInputStream(listRoot))
        );

        byte[] blankKeyRoot = gzipNbt(NbtMap.builder().putCompound("   ", NbtMap.EMPTY).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> VanillaBlockPropertyRegistryLoader.loadFromStream(new ByteArrayInputStream(blankKeyRoot))
        );

        byte[] nonCompoundValueRoot = gzipNbt(NbtMap.builder().putString("minecraft:stone", "bad").build());
        assertThrows(
                IllegalArgumentException.class,
                () -> VanillaBlockPropertyRegistryLoader.loadFromStream(new ByteArrayInputStream(nonCompoundValueRoot))
        );
    }

    /**
     * Serializes an NBT tag into a GZIP-compressed big-endian byte array for
     * stream-loader negative test fixtures.
     */
    private static byte[] gzipNbt(Object tag) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var writer = NbtUtils.createGZIPWriter(out)) {
            writer.writeTag(tag);
        }
        return out.toByteArray();
    }
}
