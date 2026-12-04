package org.allaymc.server.network.protocol.v2225;

import org.allaymc.server.network.protocol.ClientVariant;
import org.allaymc.server.network.protocol.PacketEncoder;
import org.allaymc.server.network.protocol.ProtocolData;
import org.allaymc.server.network.protocol.v2193.Protocol_v2193;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.v2225.Bedrock_v2225;

/**
 * {@code Protocol_v2225} configures wire protocol 2225 within the international
 * protocol inheritance chain. The {@code Protocol_v2193} implementation
 * supplies processor registrations and payload generation that are not
 * overridden here. Initialization selects the {@code Protocol_v2225}
 * encoder while retaining the exact codec and client distribution supplied at
 * construction.
 */
public class Protocol_v2225 extends Protocol_v2193 {
    /**
     * Creates an uninitialized international protocol using the v2225 codec.
     * The constructor records its identity without building payloads or
     * processors; callers must invoke {@code initialize} after all subtype
     * construction has finished.
     */
    public Protocol_v2225() {
        this(Bedrock_v2225.CODEC, ClientVariant.INTERNATIONAL);
    }

    /**
     * Creates an uninitialized instance retaining the supplied codec and client
     * distribution. Subclasses use this constructor to reuse implementation
     * while keeping their own identity; runtime data is built only by the later
     * initialization call.
     */
    protected Protocol_v2225(BedrockCodec codec, ClientVariant variant) {
        super(codec, variant);
    }

    /**
     * Returns {@code null} so v2225 matches the server's 1.26.60 block baseline
     * using identity block-state hashes without map lookups.
     */
    @Override
    protected String getBlockMappingEpoch() {
        return null;
    }

    /**
     * Returns {@code null} so v2225 matches the server's 1.26.60 item baseline
     * without renames or fallbacks.
     */
    @Override
    protected String getItemMappingEpoch() {
        return null;
    }

    /**
     * Creates the {@code PacketEncoder_v2225} implementation using the exact
     * supplied data instance. The enclosing initialization lifecycle verifies
     * this shared identity before publishing the protocol for connection use.
     */
    @Override
    protected PacketEncoder createEncoder(ProtocolData data) {
        return new PacketEncoder_v2225(data);
    }
}
