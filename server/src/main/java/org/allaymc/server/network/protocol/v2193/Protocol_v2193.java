package org.allaymc.server.network.protocol.v2193;

import org.allaymc.server.network.protocol.ClientVariant;
import org.allaymc.server.network.protocol.PacketEncoder;
import org.allaymc.server.network.protocol.ProtocolData;
import org.allaymc.server.network.protocol.v2169.Protocol_v2169;
import org.allaymc.server.registry.InternalRegistries;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.v2193.Bedrock_v2193;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * {@code Protocol_v2193} configures wire protocol 2193 within the international
 * protocol inheritance chain. The {@code Protocol_v2169} implementation
 * supplies processor registrations and payload generation that are not
 * overridden here, while this layer merges vanilla data-driven block properties
 * with custom block definitions for {@code StartGamePacket} advertisement.
 * Initialization selects {@code PacketEncoder_v2193} while retaining the exact
 * codec and client distribution supplied at construction.
 *
 * <p>
 * Starting in 1.26.50 (v2193), clients require vanilla data-driven block
 * definitions in {@code StartGamePacket.blockProperties} to resolve textures
 * and geometry for blocks such as wool and concrete slabs and stairs. Merging
 * vanilla entries first and overlaying custom definitions by block identifier
 * ensures custom blocks override same-name vanilla entries without emitting
 * duplicate names.
 */
public class Protocol_v2193 extends Protocol_v2169 {
    /**
     * Creates an uninitialized international protocol using the v2193 codec.
     * The constructor records its identity without building payloads or
     * processors; callers must invoke {@code initialize} after all subtype
     * construction has finished.
     */
    public Protocol_v2193() {
        this(Bedrock_v2193.CODEC, ClientVariant.INTERNATIONAL);
    }

    /**
     * Creates an uninitialized instance retaining the supplied codec and client
     * distribution. Subclasses use this constructor to reuse implementation
     * while keeping their own identity; runtime data is built only by the later
     * initialization call.
     */
    protected Protocol_v2193(BedrockCodec codec, ClientVariant variant) {
        super(codec, variant);
    }

    /**
     * Builds the advertised block-property catalog by combining vanilla
     * data-driven block definitions with custom block definitions. Vanilla
     * entries retain their resource order, and any custom block sharing a
     * vanilla identifier replaces the vanilla entry in place while additional
     * custom blocks follow in lexicographic order.
     */
    @Override
    protected List<BlockPropertyData> createBlockProperties() {
        var vanillaRegistry = InternalRegistries.VANILLA_BLOCK_PROPERTIES;
        var vanillaProperties = vanillaRegistry != null
                ? vanillaRegistry.getContent().values()
                : List.<BlockPropertyData>of();
        return mergeBlockProperties(vanillaProperties, createCustomBlockProperties());
    }

    /**
     * Merges vanilla and custom block-property entries into an unmodifiable
     * list keyed by {@code BlockPropertyData.name()}. Vanilla entries preserve
     * iteration order, and custom entries replace same-name vanilla entries or
     * append in custom list order without producing duplicate identifiers.
     */
    static List<BlockPropertyData> mergeBlockProperties(
            Collection<BlockPropertyData> vanillaProperties,
            List<BlockPropertyData> customProperties
    ) {
        var merged = new LinkedHashMap<String, BlockPropertyData>(vanillaProperties.size() + customProperties.size());
        for (var property : vanillaProperties) {
            merged.put(property.name(), property);
        }
        // Apply custom definitions after vanilla entries so plugins overriding a
        // vanilla block identifier replace its StartGame entry instead of duplicating it.
        for (var property : customProperties) {
            merged.put(property.name(), property);
        }
        return List.copyOf(merged.values());
    }

    /**
     * Selects the 1.26.50 ({@code v2193}) block-state hash downgrade epoch for
     * v2193 clients.
     */
    @Override
    protected String getBlockMappingEpoch() {
        return "v2193";
    }

    /**
     * Selects the 1.26.50 ({@code v2193}) item rename and fallback epoch for
     * v2193 clients.
     */
    @Override
    protected String getItemMappingEpoch() {
        return "v2193";
    }

    /**
     * Creates the {@code PacketEncoder_v2193} implementation using the exact
     * supplied data instance. The enclosing initialization lifecycle verifies
     * this shared identity before publishing the protocol for connection use.
     */
    @Override
    protected PacketEncoder createEncoder(ProtocolData data) {
        return new PacketEncoder_v2193(data);
    }
}
