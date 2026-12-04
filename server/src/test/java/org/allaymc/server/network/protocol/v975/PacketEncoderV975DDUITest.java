package org.allaymc.server.network.protocol.v975;

import io.netty.buffer.Unpooled;
import org.allaymc.api.ddui.type.CustomFormScreen;
import org.allaymc.server.ddui.AllayDDUIScreenSession;
import org.allaymc.server.network.protocol.ClientVariant;
import org.allaymc.server.network.protocol.Protocol;
import org.allaymc.server.network.protocol.ProtocolRegistry;
import org.allaymc.server.player.AllayPlayer;
import org.allaymc.testutils.AllayTestExtension;
import org.cloudburstmc.protocol.bedrock.data.datastore.DataStoreChange;
import org.cloudburstmc.protocol.bedrock.data.datastore.DataStoreUpdate;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataDrivenUIShowScreenPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientboundDataStorePacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * {@code PacketEncoderV975DDUITest} verifies DDUI {@code dataInstanceId}
 * assignment and per-form data-store property suffixing across the v944/v975
 * protocol boundary, including end-to-end session routing.
 */
@ExtendWith(AllayTestExtension.class)
class PacketEncoderV975DDUITest {
    /**
     * Compares DDUI show-screen packets and resolved property names across v944
     * and v975+ protocols, including wire round-trip encoding. Protocol v944
     * must omit {@code dataInstanceId} and property suffixes, whereas v975 and
     * newer must set {@code dataInstanceId = formId} and append {@code "_<formId>"}.
     */
    @Test
    void setsDataInstanceIdAndPropertySuffixFromV975Onward() {
        var registry = ProtocolRegistry.getDefault();
        var v944 = requireProtocol(registry, 944);
        assertEquals("custom_form_data", v944.getEncoder().resolveDataStoreProperty("custom_form_data", 42));
        var show944 = v944.getEncoder().encodeDataDrivenUIShowScreen("minecraft:custom_form", 42);
        assertEquals(42, show944.getFormId());
        assertNull(show944.getDataInstanceId());
        assertShowScreenRoundTrip(v944, show944);

        for (int version : List.of(975, 1001, 2168, 2193, 2225)) {
            var protocol = requireProtocol(registry, version);
            assertEquals("custom_form_data_42", protocol.getEncoder().resolveDataStoreProperty("custom_form_data", 42), protocol::toString);
            var show = protocol.getEncoder().encodeDataDrivenUIShowScreen("minecraft:custom_form", 42);
            assertEquals(42, show.getFormId(), protocol::toString);
            assertEquals(Integer.valueOf(42), show.getDataInstanceId(), protocol::toString);
            assertShowScreenRoundTrip(protocol, show);
        }
    }

    /**
     * Runs a custom-form {@code AllayDDUIScreenSession} against both v944 and
     * v975 viewers, exercising {@code show()}, server-to-client updates, and
     * inbound client data-store updates. On v975 the session must emit and
     * match {@code custom_form_data_<formId>} while rejecting unsuffixed
     * property names; on v944 it must retain unsuffixed {@code custom_form_data}.
     */
    @Test
    void screenSessionAppliesVersionedPropertyNameAcrossShowUpdateAndInboundHandling() {
        var registry = ProtocolRegistry.getDefault();
        assertSessionPropertyFlow(requireProtocol(registry, 944), 9, "custom_form_data", null, "custom_form_data_9");
        assertSessionPropertyFlow(requireProtocol(registry, 975), 9, "custom_form_data_9", 9, "custom_form_data");
    }

    /**
     * Drives one DDUI session on {@code protocol} and checks outbound initial
     * change, show-screen, outbound update, and inbound update matching against
     * expected and mismatched property names.
     */
    private static void assertSessionPropertyFlow(
            Protocol protocol,
            int formId,
            String expectedProperty,
            Integer expectedDataInstanceId,
            String rejectedProperty
    ) {
        var player = mock(AllayPlayer.class);
        when(player.getProtocol()).thenReturn(protocol);

        var received = new AtomicReference<String>();
        var screen = new CustomFormScreen().title("Settings");
        var textField = screen.textField("Name").onChange((session, value) -> received.set(value));

        var session = new AllayDDUIScreenSession(player, formId, screen);
        session.show();

        var sentCaptor = ArgumentCaptor.forClass(BedrockPacket.class);
        verify(player, times(2)).sendPacket(sentCaptor.capture());
        var changePacket = assertInstanceOf(ClientboundDataStorePacket.class, sentCaptor.getAllValues().get(0));
        var change = assertInstanceOf(DataStoreChange.class, changePacket.getUpdates().getFirst());
        assertEquals(expectedProperty, change.getProperty());

        var showPacket = assertInstanceOf(ClientboundDataDrivenUIShowScreenPacket.class, sentCaptor.getAllValues().get(1));
        assertEquals(formId, showPacket.getFormId());
        assertEquals(expectedDataInstanceId, showPacket.getDataInstanceId());

        // Server-side mutation must emit DataStoreUpdate using the same resolved property name.
        session.set(textField, "from-server");
        var allSentCaptor = ArgumentCaptor.forClass(BedrockPacket.class);
        verify(player, times(3)).sendPacket(allSentCaptor.capture());
        var updatePacket = assertInstanceOf(ClientboundDataStorePacket.class, allSentCaptor.getAllValues().get(2));
        var outboundUpdate = assertInstanceOf(DataStoreUpdate.class, updatePacket.getUpdates().getFirst());
        assertEquals(expectedProperty, outboundUpdate.getProperty());

        // Inbound client update with mismatched property name must be ignored.
        var rejectedUpdate = new DataStoreUpdate();
        rejectedUpdate.setDataStoreName("minecraft");
        rejectedUpdate.setProperty(rejectedProperty);
        rejectedUpdate.setPath("layout[0].text");
        rejectedUpdate.setData("wrong-property");
        assertFalse(session.handleDataStoreUpdate(rejectedUpdate));
        assertNull(received.get());

        // Inbound client update with the expected versioned property name must dispatch callback.
        var acceptedUpdate = new DataStoreUpdate();
        acceptedUpdate.setDataStoreName("minecraft");
        acceptedUpdate.setProperty(expectedProperty);
        acceptedUpdate.setPath("layout[0].text");
        acceptedUpdate.setData("from-client");
        assertTrue(session.handleDataStoreUpdate(acceptedUpdate));
        assertEquals("from-client", received.get());
    }

    /**
     * Round-trips {@code ClientboundDataDrivenUIShowScreenPacket} through
     * {@code protocol}'s codec and verifies {@code screenId}, {@code formId},
     * and {@code dataInstanceId} survive intact.
     */
    private static void assertShowScreenRoundTrip(Protocol protocol, ClientboundDataDrivenUIShowScreenPacket packet) {
        var codec = protocol.getCodec();
        var helper = codec.createHelper();
        var buf = Unpooled.buffer();
        try {
            codec.tryEncode(helper, buf, packet);
            var decoded = assertInstanceOf(
                    ClientboundDataDrivenUIShowScreenPacket.class,
                    codec.tryDecode(helper, buf, 333)
            );
            assertEquals(packet.getScreenId(), decoded.getScreenId(), protocol::toString);
            assertEquals(packet.getFormId(), decoded.getFormId(), protocol::toString);
            assertEquals(packet.getDataInstanceId(), decoded.getDataInstanceId(), protocol::toString);
            assertEquals(0, buf.readableBytes(), protocol::toString);
        } finally {
            buf.release();
        }
    }

    /**
     * Resolves an international protocol by version number from {@code registry}
     * and fails immediately if absent.
     */
    private static Protocol requireProtocol(ProtocolRegistry registry, int version) {
        var protocol = registry.resolve(ClientVariant.INTERNATIONAL, version);
        assertNotNull(protocol, () -> "Missing international protocol v" + version);
        return protocol;
    }
}
