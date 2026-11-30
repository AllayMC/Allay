package org.allaymc.server.network.protocol.v2225;

import org.allaymc.server.network.protocol.ProtocolData;
import org.allaymc.server.network.protocol.v2193.PacketEncoder_v2193;

public class PacketEncoder_v2225 extends PacketEncoder_v2193 {
    /**
     * Creates the v2225 encoder using the supplied protocol data. The parent
     * constructor retains that exact bundle and builds definition lookups;
     * callers must supply the data prepared for the selected protocol.
     */
    public PacketEncoder_v2225(ProtocolData data) {
        super(data);
    }
}