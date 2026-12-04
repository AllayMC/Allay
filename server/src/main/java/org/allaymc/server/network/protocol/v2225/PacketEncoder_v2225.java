package org.allaymc.server.network.protocol.v2225;

import org.allaymc.api.world.dimension.DimensionType;
import org.allaymc.server.network.protocol.ProtocolData;
import org.allaymc.server.network.protocol.v2193.PacketEncoder_v2193;
import org.cloudburstmc.protocol.bedrock.data.definitions.DimensionDefinition;

/**
 * {@code PacketEncoder_v2225} supplies protocol v2225 dimension cloud settings
 * on top of the inherited {@code PacketEncoder_v2193} mappings. Its inherited
 * encoder already populates each dimension's identifier, height limits,
 * generator, type, pack identity, and default biome.
 *
 * <p> {@code encodeDimensionDefinition} extends each inherited definition with
 * the cloud-layer height and cloud-rendering flag configured on the
 * {@link DimensionType}, so custom dimensions and altered built-in dimensions
 * transmit their configured cloud behavior instead of defaulting to disabled
 * clouds or fixed identifier rules.
 */
public class PacketEncoder_v2225 extends PacketEncoder_v2193 {

    /**
     * Creates the v2225 encoder using the supplied protocol data. The parent
     * constructor retains that exact bundle and builds definition lookups;
     * callers must supply the data prepared for the selected protocol.
     */
    public PacketEncoder_v2225(ProtocolData data) {
        super(data);
    }

    /**
     * Extends an inherited dimension definition with the cloud-height and
     * cloud-rendering settings configured on {@code dimensionType} for protocol
     * v2225. Every field populated by earlier encoders is preserved while
     * {@code dimensionType.getCloudHeight()} and
     * {@code dimensionType.renderClouds()} supply the v2225 cloud parameters.
     */
    @Override
    protected DimensionDefinition encodeDimensionDefinition(DimensionType dimensionType) {
        var definition = super.encodeDimensionDefinition(dimensionType);
        // Copy every inherited v2193 field while reading cloud settings from
        // the dimension type so custom and altered dimensions advertise their
        // configured cloud height and visibility.
        return new DimensionDefinition(
                definition.id(),
                definition.maximumHeight(),
                definition.minimumHeight(),
                definition.generatorType(),
                definition.dimensionType(),
                definition.packId(),
                definition.defaultBiome(),
                dimensionType.getCloudHeight(),
                dimensionType.renderClouds()
        );
    }
}
