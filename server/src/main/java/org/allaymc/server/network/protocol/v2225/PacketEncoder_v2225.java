package org.allaymc.server.network.protocol.v2225;

import org.allaymc.server.network.protocol.ProtocolData;
import org.allaymc.server.network.protocol.v2193.PacketEncoder_v2193;
import org.cloudburstmc.protocol.bedrock.data.definitions.DimensionDefinition;
import org.cloudburstmc.protocol.bedrock.packet.DimensionDataPacket;

/**
 * {@code PacketEncoder_v2225} supplies protocol v2225 dimension cloud settings
 * on top of the inherited {@code PacketEncoder_v2193} mappings. Its inherited
 * encoder already populates each dimension's identifier, height limits,
 * generator, type, pack identity, and default biome.
 *
 * <p> {@code encodeDimensionData} rebuilds each inherited definition so the
 * v2225 serializer writes the expected cloud height and cloud-rendering flag
 * instead of defaulting every dimension to disabled clouds. Nether and End
 * disable clouds at height {@code 0}, while Overworld and custom dimensions
 * enable clouds at height {@code 192}.
 */
public class PacketEncoder_v2225 extends PacketEncoder_v2193 {

    /**
     * {@code OVERWORLD_CLOUD_HEIGHT} is the vanilla Overworld cloud-layer height
     * sent in v2225 dimension definitions when cloud rendering is enabled.
     */
    private static final int OVERWORLD_CLOUD_HEIGHT = 192;

    /**
     * Creates the v2225 encoder using the supplied protocol data. The parent
     * constructor retains that exact bundle and builds definition lookups;
     * callers must supply the data prepared for the selected protocol.
     */
    public PacketEncoder_v2225(ProtocolData data) {
        super(data);
    }

    /**
     * Builds inherited dimension entries with the cloud-height and
     * cloud-rendering settings required by v2225. The returned packet preserves
     * definition order and every inherited field while populating the v2225
     * cloud parameters.
     *
     * <p> {@code "minecraft:nether"} and {@code "minecraft:the_end"} disable
     * cloud rendering with height {@code 0}. Every other dimension identifier,
     * including altered Overworld bounds and custom dimensions, enables clouds
     * at height {@code 192}.
     */
    @Override
    public DimensionDataPacket encodeDimensionData() {
        var packet = super.encodeDimensionData();
        // Preserve inherited v2193 fields while populating v2225 cloud settings
        // so altered Overworld or custom dimensions do not lose cloud rendering.
        packet.getDefinitions().replaceAll(PacketEncoder_v2225::withCloudSettings);
        return packet;
    }

    /**
     * Copies a dimension definition with protocol v2225 cloud settings derived
     * from its identifier. {@code "minecraft:nether"} and
     * {@code "minecraft:the_end"} disable clouds at height {@code 0}; all other
     * dimensions enable clouds at {@code OVERWORLD_CLOUD_HEIGHT}.
     */
    static DimensionDefinition withCloudSettings(DimensionDefinition definition) {
        boolean renderClouds = !"minecraft:nether".equals(definition.id())
                && !"minecraft:the_end".equals(definition.id());
        return new DimensionDefinition(
                definition.id(),
                definition.maximumHeight(),
                definition.minimumHeight(),
                definition.generatorType(),
                definition.dimensionType(),
                definition.packId(),
                definition.defaultBiome(),
                renderClouds ? OVERWORLD_CLOUD_HEIGHT : 0,
                renderClouds
        );
    }
}
