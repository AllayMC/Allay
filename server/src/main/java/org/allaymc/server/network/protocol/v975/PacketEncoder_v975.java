package org.allaymc.server.network.protocol.v975;

import org.allaymc.server.network.protocol.ProtocolData;
import org.allaymc.server.network.protocol.v944.PacketEncoder_v944;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataDrivenUIShowScreenPacket;

import java.util.Objects;

/**
 * {@code PacketEncoder_v975} adapts data-driven UI screen packets and
 * data-store property names for protocol v975 (MCBE 1.26.20) and newer clients
 * while inheriting all other encodings from {@code PacketEncoder_v944}.
 *
 * <p>
 * Starting in v975, Bedrock scopes each DDUI screen's data-store property by
 * form instance identifier. {@code encodeDataDrivenUIShowScreen} populates
 * {@code dataInstanceId} with {@code formId}, and
 * {@code resolveDataStoreProperty} appends {@code "_" + formId} (using unsigned
 * 32-bit decimal formatting matching the wire {@code formId}) so outbound
 * data-store writes and inbound {@code ServerboundDataStorePacket} updates use
 * the exact property name expected by the client.
 */
public class PacketEncoder_v975 extends PacketEncoder_v944 {
    /**
     * Creates the v975 encoder using the supplied protocol data. The parent
     * constructor retains that exact bundle and builds definition lookups;
     * callers must supply the data prepared for the selected protocol.
     */
    public PacketEncoder_v975(ProtocolData data) {
        super(data);
    }

    /**
     * Appends the unsigned decimal {@code formId} suffix to {@code propertyName}
     * as required by v975 and newer DDUI clients. Rejects a {@code null}
     * {@code propertyName} rather than concatenating literal {@code "null"}.
     *
     * @throws NullPointerException if {@code propertyName} is {@code null}
     */
    @Override
    public String resolveDataStoreProperty(String propertyName, int formId) {
        return Objects.requireNonNull(propertyName, "propertyName") + "_" + Integer.toUnsignedString(formId);
    }

    /**
     * Creates a screen-open request setting both {@code formId} and
     * {@code dataInstanceId} to the supplied form identifier. The inherited
     * encoder validates {@code screenId} and preserves no server-side form state.
     */
    @Override
    public ClientboundDataDrivenUIShowScreenPacket encodeDataDrivenUIShowScreen(String screenId, int formId) {
        var packet = super.encodeDataDrivenUIShowScreen(screenId, formId);
        // v975+ clients bind the screen to a per-instance data-store property
        // keyed by dataInstanceId matching the form's suffixed property name.
        packet.setDataInstanceId(formId);
        return packet;
    }
}
