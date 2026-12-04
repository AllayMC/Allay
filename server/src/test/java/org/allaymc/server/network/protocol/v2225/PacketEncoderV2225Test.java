package org.allaymc.server.network.protocol.v2225;

import io.netty.buffer.Unpooled;
import org.allaymc.api.registry.DoubleKeyMappedRegistry;
import org.allaymc.api.registry.Registries;
import org.allaymc.api.utils.identifier.Identifier;
import org.allaymc.api.world.dimension.DimensionType;
import org.allaymc.api.world.dimension.DimensionTypes;
import org.allaymc.server.network.protocol.ClientVariant;
import org.allaymc.server.network.protocol.ProtocolRegistry;
import org.allaymc.testutils.AllayTestExtension;
import org.cloudburstmc.protocol.bedrock.packet.DimensionDataPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code PacketEncoderV2225Test} verifies that protocol v2225 dimension
 * encoding reads cloud settings from {@link DimensionType} and preserves them
 * across codec round trips.
 */
@ExtendWith(AllayTestExtension.class)
class PacketEncoderV2225Test {

    /**
     * Encodes built-in and custom dimension types directly through the v2225
     * encoder. Built-in dimensions must retain their vanilla cloud defaults,
     * while custom dimensions must emit their configured cloud height and
     * cloud-rendering flag without altering inherited fields.
     */
    @Test
    void encodesCloudSettingsFromDimensionTypes() {
        var protocol = ProtocolRegistry.getDefault().resolve(ClientVariant.INTERNATIONAL, 2225);
        var encoder = assertInstanceOf(PacketEncoder_v2225.class, protocol.getEncoder());

        var overworld = encoder.encodeDimensionDefinition(DimensionTypes.OVERWORLD);
        var nether = encoder.encodeDimensionDefinition(DimensionTypes.NETHER);
        var end = encoder.encodeDimensionDefinition(DimensionTypes.THE_END);
        var customSky = encoder.encodeDimensionDefinition(new StubDimensionType(
                1000, new Identifier("allay:sky"), 0, 383, 256, true
        ));
        var customCavern = encoder.encodeDimensionDefinition(new StubDimensionType(
                1001, new Identifier("allay:cavern"), -64, 127, 0, false
        ));

        assertEquals(DimensionType.DEFAULT_CLOUD_HEIGHT, overworld.cloudHeight());
        assertTrue(overworld.renderClouds());
        assertEquals("minecraft:plains", overworld.defaultBiome());

        assertEquals(0, nether.cloudHeight());
        assertFalse(nether.renderClouds());
        assertEquals("minecraft:hell", nether.defaultBiome());

        assertEquals(0, end.cloudHeight());
        assertFalse(end.renderClouds());
        assertEquals("minecraft:the_end", end.defaultBiome());

        assertEquals(256, customSky.cloudHeight());
        assertTrue(customSky.renderClouds());
        assertEquals("minecraft:plains", customSky.defaultBiome());
        assertEquals(1000, customSky.dimensionType());

        assertEquals(0, customCavern.cloudHeight());
        assertFalse(customCavern.renderClouds());
        assertEquals("minecraft:plains", customCavern.defaultBiome());
        assertEquals(1001, customCavern.dimensionType());
    }

    /**
     * Encodes {@link DimensionDataPacket} from a temporary dimension registry
     * containing custom and altered built-in dimensions, then round-trips it
     * through the v2225 codec. Decoded definitions must match the configured
     * cloud heights, including negative heights, and cloud-rendering flags.
     */
    @Test
    @SuppressWarnings("unchecked")
    void v2225CodecRoundTripsDimensionDataWithCustomCloudSettings() {
        var protocol = ProtocolRegistry.getDefault().resolve(ClientVariant.INTERNATIONAL, 2225);
        assertInstanceOf(PacketEncoder_v2225.class, protocol.getEncoder());

        var originalRegistry = Registries.DIMENSIONS;
        var dimensions = new LinkedHashMap<Integer, DimensionType>();
        dimensions.put(1, new StubDimensionType(1, new Identifier("minecraft:nether"), 0, 255, 0, false));
        dimensions.put(1000, new StubDimensionType(1000, new Identifier("allay:high_clouds"), -64, 319, 320, true));
        dimensions.put(1001, new StubDimensionType(1001, new Identifier("allay:low_clouds"), -128, 127, -32, true));
        dimensions.put(1002, new StubDimensionType(1002, new Identifier("allay:no_clouds"), 0, 255, 0, false));

        var dimensionRegistry = mock(DoubleKeyMappedRegistry.class);
        when(dimensionRegistry.getContent()).thenReturn(new DoubleKeyMappedRegistry.MapPair<>(dimensions, Map.of()));

        DimensionDataPacket packet;
        try {
            // Install the temporary registry only while encoding so other tests
            // keep observing the server's initialized dimension registry.
            Registries.DIMENSIONS = dimensionRegistry;
            packet = protocol.getEncoder().encodeDimensionData();
        } finally {
            Registries.DIMENSIONS = originalRegistry;
        }

        assertEquals(4, packet.getDefinitions().size());
        var codec = protocol.getCodec();
        var helper = codec.createHelper();
        var buffer = Unpooled.buffer();
        try {
            codec.tryEncode(helper, buffer, packet);
            int packetId = codec.getPacketDefinition(DimensionDataPacket.class).id();
            var decoded = assertInstanceOf(DimensionDataPacket.class, codec.tryDecode(helper, buffer, packetId));
            assertEquals(packet.getDefinitions(), decoded.getDefinitions());
            assertEquals(0, decoded.getDefinitions().get(0).cloudHeight());
            assertFalse(decoded.getDefinitions().get(0).renderClouds());
            assertEquals(320, decoded.getDefinitions().get(1).cloudHeight());
            assertTrue(decoded.getDefinitions().get(1).renderClouds());
            assertEquals(-32, decoded.getDefinitions().get(2).cloudHeight());
            assertTrue(decoded.getDefinitions().get(2).renderClouds());
            assertEquals(0, decoded.getDefinitions().get(3).cloudHeight());
            assertFalse(decoded.getDefinitions().get(3).renderClouds());
        } finally {
            // Release the temporary codec buffer regardless of serialization or assertion outcomes.
            buffer.release();
        }
    }

    /**
     * {@code StubDimensionType} provides a minimal {@link DimensionType} test
     * fixture with explicit height bounds and cloud settings.
     *
     * @param id           numeric dimension identifier
     * @param identifier   namespaced dimension identifier
     * @param minHeight    inclusive minimum block height
     * @param maxHeight    inclusive maximum block height
     * @param cloudHeight  configured cloud-layer height
     * @param renderClouds configured cloud-rendering switch
     */
    private record StubDimensionType(
            int id,
            Identifier identifier,
            int minHeight,
            int maxHeight,
            int cloudHeight,
            boolean renderClouds
    ) implements DimensionType {
        /**
         * Returns the fixture's numeric dimension identifier.
         */
        @Override
        public int getId() {
            return id;
        }

        /**
         * Returns the fixture's namespaced dimension identifier.
         */
        @Override
        public Identifier getIdentifier() {
            return identifier;
        }

        /**
         * Returns the fixture's inclusive minimum block height.
         */
        @Override
        public int getMinHeight() {
            return minHeight;
        }

        /**
         * Returns the fixture's inclusive maximum block height.
         */
        @Override
        public int getMaxHeight() {
            return maxHeight;
        }

        /**
         * Returns whether skylight is enabled for this fixture.
         */
        @Override
        public boolean hasSkyLight() {
            return true;
        }

        /**
         * Returns whether beds work in this fixture.
         */
        @Override
        public boolean bedWorks() {
            return true;
        }

        /**
         * Returns whether respawn anchors work in this fixture.
         */
        @Override
        public boolean respawnAnchorWorks() {
            return false;
        }

        /**
         * Returns whether water evaporates in this fixture.
         */
        @Override
        public boolean waterEvaporates() {
            return false;
        }

        /**
         * Returns the fixture's configured cloud-layer height.
         */
        @Override
        public int getCloudHeight() {
            return cloudHeight;
        }

        /**
         * Returns the fixture's configured cloud-rendering flag.
         */
        @Override
        public boolean renderClouds() {
            return renderClouds;
        }
    }
}
