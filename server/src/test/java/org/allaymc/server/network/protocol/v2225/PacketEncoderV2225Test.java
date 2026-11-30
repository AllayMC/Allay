package org.allaymc.server.network.protocol.v2225;

import io.netty.buffer.Unpooled;
import org.allaymc.server.network.protocol.ClientVariant;
import org.allaymc.server.network.protocol.ProtocolRegistry;
import org.allaymc.testutils.AllayTestExtension;
import org.cloudburstmc.protocol.bedrock.data.definitions.DimensionDefinition;
import org.cloudburstmc.protocol.bedrock.packet.DimensionDataPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code PacketEncoderV2225Test} verifies v2225 dimension cloud settings and
 * wire round-trip compatibility with the resolved Bedrock v2225 codec.
 */
@ExtendWith(AllayTestExtension.class)
class PacketEncoderV2225Test {

    /**
     * Applies v2225 cloud settings to Overworld, Nether, End, and custom
     * dimension definitions. Overworld and custom dimensions must enable clouds
     * at height {@code 192}, while Nether and End must disable clouds at height
     * {@code 0} without altering inherited fields.
     */
    @Test
    void appliesExpectedCloudSettingsPerDimensionIdentifier() {
        var packId = UUID.randomUUID();
        var customPackId = UUID.randomUUID();
        var overworld = PacketEncoder_v2225.withCloudSettings(
                new DimensionDefinition("minecraft:overworld", 320, -64, 1, 0, packId, "minecraft:plains")
        );
        var nether = PacketEncoder_v2225.withCloudSettings(
                new DimensionDefinition("minecraft:nether", 128, 0, 2, 1, packId, "minecraft:hell")
        );
        var end = PacketEncoder_v2225.withCloudSettings(
                new DimensionDefinition("minecraft:the_end", 256, 0, 3, 2, packId, "minecraft:the_end")
        );
        var custom = PacketEncoder_v2225.withCloudSettings(
                new DimensionDefinition("allay:sky", 384, 0, 4, 3, customPackId, "minecraft:plains")
        );

        assertEquals(192, overworld.cloudHeight());
        assertTrue(overworld.renderClouds());
        assertEquals("minecraft:plains", overworld.defaultBiome());

        assertEquals(0, nether.cloudHeight());
        assertFalse(nether.renderClouds());
        assertEquals("minecraft:hell", nether.defaultBiome());

        assertEquals(0, end.cloudHeight());
        assertFalse(end.renderClouds());
        assertEquals("minecraft:the_end", end.defaultBiome());

        assertEquals(192, custom.cloudHeight());
        assertTrue(custom.renderClouds());
        assertEquals(customPackId, custom.packId());
    }

    /**
     * Resolves protocol v2225 from the registry and round-trips a dimension
     * packet containing v2225 cloud settings through its codec. The decoded
     * definitions must retain both cloud height and cloud rendering flags.
     */
    @Test
    void v2225CodecRoundTripsDimensionDataWithCloudSettings() {
        var protocol = ProtocolRegistry.getDefault().resolve(ClientVariant.INTERNATIONAL, 2225);
        assertInstanceOf(PacketEncoder_v2225.class, protocol.getEncoder());

        var packet = protocol.getEncoder().encodeDimensionData();
        var zeroPackId = new UUID(0, 0);
        packet.getDefinitions().add(PacketEncoder_v2225.withCloudSettings(
                new DimensionDefinition("allay:cloud_test", 320, -64, 1, 0, zeroPackId, "minecraft:plains")
        ));
        packet.getDefinitions().add(PacketEncoder_v2225.withCloudSettings(
                new DimensionDefinition("minecraft:nether", 128, 0, 2, 1, zeroPackId, "minecraft:hell")
        ));

        var codec = protocol.getCodec();
        var helper = codec.createHelper();
        var buffer = Unpooled.buffer();
        try {
            codec.tryEncode(helper, buffer, packet);
            int packetId = codec.getPacketDefinition(DimensionDataPacket.class).id();
            var decoded = assertInstanceOf(DimensionDataPacket.class, codec.tryDecode(helper, buffer, packetId));
            assertEquals(packet.getDefinitions(), decoded.getDefinitions());
        } finally {
            // Release the temporary codec buffer regardless of serialization or assertion outcomes.
            buffer.release();
        }
    }
}
