package org.allaymc.server.network.protocol.v2193;

import io.netty.buffer.Unpooled;
import org.allaymc.server.network.protocol.ClientVariant;
import org.allaymc.server.network.protocol.Protocol;
import org.allaymc.server.network.protocol.ProtocolRegistry;
import org.allaymc.server.registry.InternalRegistries;
import org.allaymc.testutils.AllayTestExtension;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;
import org.cloudburstmc.protocol.bedrock.packet.VoxelShapesPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code ProtocolV2193BlockPropertiesAndVoxelShapesTest} verifies protocol
 * v2193+ vanilla data-driven block property merging and voxel-shape packet
 * encoding across protocol version boundaries.
 */
@ExtendWith(AllayTestExtension.class)
class ProtocolV2193BlockPropertiesAndVoxelShapesTest {
    /**
     * Merges a vanilla block-property list with custom block properties where
     * one custom entry shares a vanilla block identifier. The custom definition
     * must replace the same-name vanilla entry in place while non-conflicting
     * custom blocks append without creating duplicate names.
     */
    @Test
    void mergeBlockPropertiesLetsCustomDefinitionsOverrideMatchingVanillaNames() {
        var vanillaFirst = new BlockPropertyData("minecraft:white_wool_slab", NbtMap.builder().putInt("source", 1).build());
        var vanillaSecond = new BlockPropertyData("minecraft:red_shrub", NbtMap.builder().putInt("source", 1).build());
        var customOverride = new BlockPropertyData("minecraft:white_wool_slab", NbtMap.builder().putInt("source", 2).build());
        var customExtra = new BlockPropertyData("allay:custom_block", NbtMap.builder().putInt("source", 2).build());

        var merged = Protocol_v2193.mergeBlockProperties(
                List.of(vanillaFirst, vanillaSecond),
                List.of(customOverride, customExtra)
        );

        assertEquals(3, merged.size());
        assertSame(customOverride, merged.get(0));
        assertSame(vanillaSecond, merged.get(1));
        assertSame(customExtra, merged.get(2));
    }

    /**
     * Compares advertised block properties between protocol v2169 and protocols
     * v2193 and v2225 from the default registry. Pre-v2193 protocols must omit
     * vanilla data-driven blocks, whereas v2193 and v2225 must include all
     * bundled vanilla entries alongside any custom definitions.
     */
    @Test
    void v2193AndNewerAdvertiseBundledVanillaBlockPropertiesWhileOlderProtocolsOmitThem() {
        var registry = ProtocolRegistry.getDefault();
        var pre2193 = requireProtocol(registry, 2169);
        var v2193 = requireProtocol(registry, 2193);
        var v2225 = requireProtocol(registry, 2225);

        int vanillaCount = InternalRegistries.VANILLA_BLOCK_PROPERTIES.getContent().size();
        assertEquals(98, vanillaCount);

        assertFalse(hasBlockProperty(pre2193.getData().blockProperties(), "minecraft:white_wool_slab"));
        assertFalse(hasBlockProperty(pre2193.getData().blockProperties(), "minecraft:red_shrub"));

        for (var protocol : List.of(v2193, v2225)) {
            var properties = protocol.getData().blockProperties();
            assertTrue(properties.size() >= vanillaCount, protocol::toString);
            assertTrue(hasBlockProperty(properties, "minecraft:white_wool_slab"), protocol::toString);
            assertTrue(hasBlockProperty(properties, "minecraft:black_concrete_stairs"), protocol::toString);
            assertTrue(hasBlockProperty(properties, "minecraft:red_shrub"), protocol::toString);
            assertTrue(hasBlockProperty(properties, "minecraft:shelf_mushroom"), protocol::toString);
        }
    }

    /**
     * Encodes {@code VoxelShapesPacket} across v2169, v2193, and v2225 and
     * round-trips the v2193 and v2225 packets through their wire codecs.
     * Pre-v2193 must remain empty, v2193+ must carry the full vanilla catalog
     * with zero custom shapes, and mutating one returned packet must not affect
     * subsequent calls.
     */
    @Test
    void v2193AndNewerEncodeFreshVanillaVoxelShapesThatRoundTripCleanly() {
        var registry = ProtocolRegistry.getDefault();
        var pre2193Packet = requireProtocol(registry, 2169).getEncoder().encodeVoxelShapes().iterator().next();
        assertTrue(pre2193Packet.getShapes().isEmpty());
        assertTrue(pre2193Packet.getNameMap().isEmpty());
        assertEquals(0, pre2193Packet.getCustomShapeCount());

        var expectedCatalog = InternalRegistries.VANILLA_VOXEL_SHAPES.getContent();
        for (int version : List.of(2193, 2225)) {
            var protocol = requireProtocol(registry, version);
            var first = protocol.getEncoder().encodeVoxelShapes().iterator().next();
            assertEquals(expectedCatalog.shapes().size(), first.getShapes().size(), protocol::toString);
            assertEquals(expectedCatalog.nameMap().size(), first.getNameMap().size(), protocol::toString);
            assertEquals(0, first.getCustomShapeCount(), protocol::toString);

            // Verify wire round-trip through the protocol's actual serializer.
            var codec = protocol.getCodec();
            var helper = codec.createHelper();
            var buf = Unpooled.buffer();
            try {
                codec.tryEncode(helper, buf, first);
                var decoded = (VoxelShapesPacket) codec.tryDecode(helper, buf, 337);
                assertEquals(first.getShapes(), decoded.getShapes(), protocol::toString);
                assertEquals(first.getNameMap(), decoded.getNameMap(), protocol::toString);
                assertEquals(0, decoded.getCustomShapeCount(), protocol::toString);
            } finally {
                buf.release();
            }

            // Mutate the returned packet and confirm subsequent encodes stay intact.
            first.getShapes().clear();
            first.getNameMap().clear();
            var second = protocol.getEncoder().encodeVoxelShapes().iterator().next();
            assertNotSame(first, second);
            assertEquals(expectedCatalog.shapes().size(), second.getShapes().size(), protocol::toString);
            assertEquals(expectedCatalog.nameMap().size(), second.getNameMap().size(), protocol::toString);
        }
    }

    /**
     * Resolves an international protocol by version number from {@code registry}
     * and fails the test immediately if it is absent.
     */
    private static Protocol requireProtocol(ProtocolRegistry registry, int version) {
        var protocol = registry.resolve(ClientVariant.INTERNATIONAL, version);
        assertNotNull(protocol, () -> "Missing international protocol v" + version);
        return protocol;
    }

    /**
     * Returns whether {@code properties} contains an entry with the exact block
     * identifier {@code name}.
     */
    private static boolean hasBlockProperty(List<BlockPropertyData> properties, String name) {
        return properties.stream().anyMatch(property -> property.name().equals(name));
    }
}
