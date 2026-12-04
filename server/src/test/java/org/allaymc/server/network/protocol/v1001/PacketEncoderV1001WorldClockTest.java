package org.allaymc.server.network.protocol.v1001;

import io.netty.buffer.Unpooled;
import org.allaymc.api.world.World;
import org.allaymc.api.world.WorldData;
import org.allaymc.api.world.gamerule.GameRule;
import org.allaymc.api.player.Player;
import org.allaymc.server.network.protocol.ClientVariant;
import org.allaymc.server.network.protocol.Protocol;
import org.allaymc.server.network.protocol.ProtocolRegistry;
import org.allaymc.server.world.gamerule.AllayGameRules;
import org.allaymc.testutils.AllayTestExtension;
import org.cloudburstmc.protocol.bedrock.data.clock.InitializeRegistryData;
import org.cloudburstmc.protocol.bedrock.data.clock.SyncStateData;
import org.cloudburstmc.protocol.bedrock.packet.SetTimePacket;
import org.cloudburstmc.protocol.bedrock.packet.SyncWorldClocksPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * {@code PacketEncoderV1001WorldClockTest} verifies world-clock packet encoding
 * across the v975/v1001 boundary, wire round-tripping of both clock payloads,
 * and daylight-cycle rule synchronization.
 */
@ExtendWith(AllayTestExtension.class)
class PacketEncoderV1001WorldClockTest {
    /**
     * Encodes time updates on v975 and v1001+ protocols for both initial
     * registration and subsequent sync states. Protocols before v1001 must emit
     * {@code SetTimePacket}, while v1001 through v2225 must emit
     * {@code SyncWorldClocksPacket} with the vanilla Overworld clock ID, six
     * time markers on initialization, and accurate pause flags afterward.
     */
    @Test
    void encodesLegacySetTimeBeforeV1001AndSyncWorldClocksFromV1001Onward() {
        var registry = ProtocolRegistry.getDefault();
        var pre1001 = requireProtocol(registry, 975);
        var legacyInit = assertInstanceOf(SetTimePacket.class, pre1001.getEncoder().encodeTime(1234, true, true));
        var legacySync = assertInstanceOf(SetTimePacket.class, pre1001.getEncoder().encodeTime(5678, false, false));
        assertEquals(1234, legacyInit.getTime());
        assertEquals(5678, legacySync.getTime());

        for (int version : List.of(1001, 2168, 2193, 2225)) {
            var protocol = requireProtocol(registry, version);

            var initPacket = assertInstanceOf(
                    SyncWorldClocksPacket.class,
                    protocol.getEncoder().encodeTime(6000, true, true)
            );
            var initData = assertInstanceOf(InitializeRegistryData.class, initPacket.getData());
            assertEquals(1, initData.clockData().size(), protocol::toString);
            var clock = initData.clockData().getFirst();
            assertEquals(7194480507151251734L, clock.id(), protocol::toString);
            assertEquals(PacketEncoder_v1001.OVERWORLD_CLOCK_ID, clock.id(), protocol::toString);
            assertEquals(PacketEncoder_v1001.OVERWORLD_CLOCK_NAME, clock.name(), protocol::toString);
            assertEquals(6000, clock.time(), protocol::toString);
            assertTrue(clock.paused(), protocol::toString);
            assertEquals(6, clock.timeMarkers().size(), protocol::toString);
            assertEquals(
                    List.of(
                            2625810911898139949L,
                            4918950784056990566L,
                            6827470627776846754L,
                            -7184653752370368672L,
                            -4807795260250801598L,
                            -1781951082890426794L
                    ),
                    clock.timeMarkers().stream().map(marker -> marker.id()).toList(),
                    protocol::toString
            );
            assertRoundTrip(protocol, initPacket);

            var syncPacket = assertInstanceOf(
                    SyncWorldClocksPacket.class,
                    protocol.getEncoder().encodeTime(13000, false, false)
            );
            var syncData = assertInstanceOf(SyncStateData.class, syncPacket.getData());
            assertEquals(1, syncData.clockData().size(), protocol::toString);
            var state = syncData.clockData().getFirst();
            assertEquals(PacketEncoder_v1001.OVERWORLD_CLOCK_ID, state.clockId(), protocol::toString);
            assertEquals(13000, state.time(), protocol::toString);
            assertFalse(state.paused(), protocol::toString);
            assertRoundTrip(protocol, syncPacket);
        }
    }

    /**
     * Toggles {@link GameRule#DO_DAYLIGHT_CYCLE} through {@code AllayGameRules}
     * on a mocked world with one connected viewer. Updating that rule must push
     * both a game-rule update and a time sync so v1001+ clients update their
     * world-clock pause flag immediately, while unrelated rules skip time sync.
     */
    @Test
    void togglingDoDaylightCycleBroadcastsTimeUpdateForWorldClockPauseState() {
        var world = mock(World.class);
        var worldData = mock(WorldData.class);
        var player = mock(Player.class);
        when(world.getWorldData()).thenReturn(worldData);
        when(worldData.getTimeOfDay()).thenReturn(4200);
        when(world.getPlayers()).thenReturn(Set.of(player));

        var gameRules = new AllayGameRules();
        gameRules.setWorld(world);

        gameRules.set(GameRule.DO_DAYLIGHT_CYCLE, false);
        verify(player, times(1)).viewGameRules(gameRules);
        verify(player, times(1)).viewTime(4200);

        gameRules.set(GameRule.DO_WEATHER_CYCLE, false);
        verify(player, times(2)).viewGameRules(gameRules);
        verify(player, times(1)).viewTime(4200);
    }

    /**
     * Serializes and deserializes a {@code SyncWorldClocksPacket} through
     * {@code protocol}'s codec and asserts payload equality with no unread bytes.
     */
    private static void assertRoundTrip(Protocol protocol, SyncWorldClocksPacket packet) {
        var codec = protocol.getCodec();
        var helper = codec.createHelper();
        var buf = Unpooled.buffer();
        try {
            codec.tryEncode(helper, buf, packet);
            var decoded = assertInstanceOf(SyncWorldClocksPacket.class, codec.tryDecode(helper, buf, 344));
            assertEquals(packet.getData(), decoded.getData(), protocol::toString);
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
