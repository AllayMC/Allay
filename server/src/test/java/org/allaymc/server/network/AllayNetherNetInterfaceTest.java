package org.allaymc.server.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.Future;
import org.allaymc.api.player.GameMode;
import org.allaymc.api.player.PlayerManager;
import org.allaymc.api.server.Server;
import org.allaymc.api.world.World;
import org.allaymc.api.world.WorldData;
import org.allaymc.api.world.WorldPool;
import org.allaymc.server.AllayServer;
import org.allaymc.server.ServerSettings;
import org.allaymc.server.player.AllayLoginData;
import org.allaymc.server.player.AllayPlayer;
import org.allaymc.testutils.AllayTestExtension;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPServerSignaling;
import org.cloudburstmc.netty.channel.nethernet.signaling.PongData;
import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.BedrockServerSession;
import org.cloudburstmc.protocol.bedrock.netty.BedrockBatchWrapper;
import org.cloudburstmc.protocol.bedrock.netty.codec.FrameIdCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.encryption.BedrockEncryptionDecoder;
import org.cloudburstmc.protocol.bedrock.netty.codec.encryption.BedrockEncryptionEncoder;
import org.cloudburstmc.protocol.bedrock.util.EncryptionUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * {@code AllayNetherNetInterfaceTest} verifies NetherNet pipeline framing,
 * encryption opt-out, identity verification, pong data generation, and
 * fault-tolerant resource cleanup.
 */
@ExtendWith(AllayTestExtension.class)
class AllayNetherNetInterfaceTest {

    /**
     * Initializes two NetherNet pipelines with {@code preInitChannel} and
     * inserts Bedrock AES-CTR encryption handlers after {@code FrameIdCodec.NAME}
     * exactly as {@code BedrockPeer.enableEncryption} does. Outbound batches
     * must be encrypted with an eight-byte trailer rather than passed through
     * in plaintext, and the matching inbound pipeline must decrypt the exact
     * original payload.
     */
    @Test
    void shouldEncryptAndDecryptBatchesThroughNetherNetPipeline() throws Exception {
        var server = mock(Server.class);
        var netherNet = new AllayNetherNetInterface(server);
        var initializer = netherNet.new AllayNetherNetInitializer();
        byte[] keyBytes = new byte[32];
        for (int i = 0; i < keyBytes.length; i++) {
            keyBytes[i] = (byte) (i + 1);
        }
        SecretKey secretKey = new SecretKeySpec(keyBytes, "AES");
        byte[] plaintext = "allay-nethernet-encrypted-batch".getBytes(StandardCharsets.UTF_8);

        EmbeddedChannel outboundChannel = new EmbeddedChannel();
        EmbeddedChannel inboundChannel = new EmbeddedChannel();
        ByteBuf encryptedFrame = null;
        BedrockBatchWrapper decodedBatch = null;
        try {
            initializer.preInitChannel(outboundChannel);
            initializer.preInitChannel(inboundChannel);

            // Mirror BedrockPeer.enableEncryption's exact handler placement.
            outboundChannel.pipeline().addAfter(
                    FrameIdCodec.NAME,
                    BedrockEncryptionEncoder.NAME,
                    new BedrockEncryptionEncoder(secretKey, EncryptionUtils.createCipher(true, true, secretKey))
            );
            inboundChannel.pipeline().addAfter(
                    FrameIdCodec.NAME,
                    BedrockEncryptionDecoder.NAME,
                    new BedrockEncryptionDecoder(secretKey, EncryptionUtils.createCipher(true, false, secretKey))
            );

            BedrockBatchWrapper outboundBatch = BedrockBatchWrapper.newInstance(null, Unpooled.wrappedBuffer(plaintext));
            assertTrue(outboundChannel.writeOutbound(outboundBatch));

            encryptedFrame = outboundChannel.readOutbound();
            assertNotNull(encryptedFrame);
            assertEquals(plaintext.length + 8, encryptedFrame.readableBytes());

            byte[] encryptedBytes = new byte[encryptedFrame.readableBytes()];
            encryptedFrame.getBytes(encryptedFrame.readerIndex(), encryptedBytes);
            assertFalse(Arrays.equals(plaintext, Arrays.copyOf(encryptedBytes, plaintext.length)));

            assertTrue(inboundChannel.writeInbound(encryptedFrame.retain()));
            decodedBatch = inboundChannel.readInbound();
            assertNotNull(decodedBatch);
            assertNotNull(decodedBatch.getUncompressed());

            byte[] decryptedBytes = new byte[decodedBatch.getUncompressed().readableBytes()];
            decodedBatch.getUncompressed().getBytes(decodedBatch.getUncompressed().readerIndex(), decryptedBytes);
            assertArrayEquals(plaintext, decryptedBytes);
        } finally {
            // Release all retained Netty buffers and embedded channels even on assertion failure.
            if (decodedBatch != null) {
                decodedBatch.release();
            }
            if (encryptedFrame != null) {
                encryptedFrame.release();
            }
            outboundChannel.finishAndReleaseAll();
            inboundChannel.finishAndReleaseAll();
        }
    }

    /**
     * Checks that NetherNet opts out of Bedrock-layer packet encryption while
     * RakNet keeps it enabled. NetherNet already rides WebRTC DTLS and real
     * clients reply to Bedrock encryption handshakes in plaintext.
     */
    @Test
    void shouldDisableBedrockNetworkEncryptionForNetherNet() {
        var server = mock(Server.class);
        var netherNet = new AllayNetherNetInterface(server);
        var rakNet = new AllayRakNetInterface(server);

        assertFalse(netherNet.supportsNetworkEncryption());
        assertTrue(rakNet.supportsNetworkEncryption());
    }

    /**
     * Supplies a player whose peer channel is not a {@code NetherNetChildChannel}.
     * Login identity verification must reject the mismatched transport channel
     * by returning {@code false}.
     */
    @Test
    void shouldRejectLoginIdentityWhenChannelIsNotNetherNet() {
        var netherNet = new AllayNetherNetInterface(mock(Server.class));
        var player = mock(AllayPlayer.class);
        var session = mock(BedrockServerSession.class);
        var peer = mock(BedrockPeer.class);
        var channel = new EmbeddedChannel();
        try {
            when(player.getSession()).thenReturn(session);
            when(player.getSocketAddress()).thenReturn(InetSocketAddress.createUnresolved("127.0.0.1", 19132));
            when(session.getPeer()).thenReturn(peer);
            when(peer.getChannel()).thenReturn(channel);

            assertFalse(netherNet.verifyLoginIdentity(player, mock(AllayLoginData.class)));
        } finally {
            // Close the temporary embedded channel after the verification check completes.
            channel.finishAndReleaseAll();
        }
    }

    /**
     * Exercises {@code createPongData} across explicit {@code subMotd}, missing
     * default world, loaded default world, and distinct default game modes.
     * Status snapshots must preserve non-blank {@code subMotd}, fall back safely
     * to {@code "Bedrock level"} when no world exists, and map game modes
     * explicitly rather than relying on enum ordinals.
     */
    @Test
    void shouldBuildPongDataWithSubMotdFallbackAndExplicitGameModes() {
        var server = mock(Server.class);
        var worldPool = mock(WorldPool.class);
        var defaultWorld = mock(World.class);
        var worldData = mock(WorldData.class);
        when(server.getWorldPool()).thenReturn(worldPool);

        var netherNet = new AllayNetherNetInterface(server);
        netherNet.setMotd("Allay NetherNet");
        netherNet.setSubMotd("Custom SubMotd");
        netherNet.setPlayerCount(3);
        netherNet.setMaxPlayerCount(20);

        var settings = mock(ServerSettings.class);
        var genericSettings = mock(ServerSettings.GenericSettings.class);
        var networkSettings = mock(ServerSettings.NetworkSettings.class);
        when(settings.genericSettings()).thenReturn(genericSettings);
        when(settings.networkSettings()).thenReturn(networkSettings);
        when(networkSettings.xboxAuth()).thenReturn(false);

        try (MockedStatic<AllayServer> allayServer = mockStatic(AllayServer.class)) {
            allayServer.when(AllayServer::getSettings).thenReturn(settings);

            when(genericSettings.defaultGameMode()).thenReturn(GameMode.CREATIVE);
            var withSubMotd = netherNet.createPongData();
            assertEquals("Allay NetherNet", withSubMotd.serverName());
            assertEquals("Custom SubMotd", withSubMotd.levelName());
            assertEquals(1, withSubMotd.gameType());
            assertEquals(3, withSubMotd.playerCount());
            assertEquals(20, withSubMotd.maxPlayerCount());
            assertEquals(netherNet.getNonce(), withSubMotd.nonce());
            assertFalse(withSubMotd.onlineAuth());
            assertTrue(withSubMotd.selfSignedAuth());

            netherNet.setSubMotd("   ");
            when(worldPool.getDefaultWorld()).thenReturn(null);
            when(genericSettings.defaultGameMode()).thenReturn(GameMode.ADVENTURE);
            var withoutWorld = netherNet.createPongData();
            assertEquals("Bedrock level", withoutWorld.levelName());
            assertEquals(2, withoutWorld.gameType());

            when(worldPool.getDefaultWorld()).thenReturn(defaultWorld);
            when(defaultWorld.getWorldData()).thenReturn(worldData);
            when(worldData.getDisplayName()).thenReturn("Survival Realm");
            when(genericSettings.defaultGameMode()).thenReturn(GameMode.SURVIVAL);
            var withWorld = netherNet.createPongData();
            assertEquals("Survival Realm", withWorld.levelName());
            assertEquals(0, withWorld.gameType());
        }
    }

    /**
     * Simulates a failure while closing the server channel during shutdown.
     * {@code closeResources} must still close the signaling service and shut
     * down the Netty event-loop group before propagating the exception.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void shouldCloseSignalingAndEventLoopWhenChannelCloseFails() {
        var channel = mock(Channel.class);
        var signaling = mock(NetherNetHTTPServerSignaling.class);
        var group = mock(EventLoopGroup.class);
        Future shutdownFuture = mock(Future.class);

        when(channel.close()).thenThrow(new RuntimeException("channel close failed"));
        when(group.shutdownGracefully(0, 1, TimeUnit.SECONDS)).thenReturn(shutdownFuture);

        assertThrows(RuntimeException.class, () -> AllayNetherNetInterface.closeResources(channel, signaling, group));

        verify(signaling).close();
        verify(group).shutdownGracefully(0, 1, TimeUnit.SECONDS);
        verify(shutdownFuture).syncUninterruptibly();
    }

    /**
     * Starts an {@code AllayNetherNetInterface} against loopback ephemeral ports
     * with a {@code null} advertised-address list and queries its live HTTP
     * {@code /v1/join} endpoint. The response must return HTTP {@code 200} with
     * a valid {@code PongData} payload under the aligned Netty 4.2 runtime, and
     * shutdown must release the listener cleanly.
     */
    @Test
    void shouldServeHttpStatusPongOverAlignedNettyPipeline(@TempDir Path tempDir) throws Exception {
        int signalingPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            signalingPort = socket.getLocalPort();
        }
        int mediaPort;
        try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            mediaPort = socket.getLocalPort();
        }

        var realSettings = AllayServer.getSettings();
        int expectedGameType = switch (realSettings.genericSettings().defaultGameMode()) {
            case CREATIVE -> 1;
            case ADVENTURE -> 2;
            default -> 0;
        };
        boolean expectedXboxAuth = realSettings.networkSettings().xboxAuth();

        var server = mock(Server.class);
        var playerManager = mock(PlayerManager.class);
        when(server.getPlayerManager()).thenReturn(playerManager);
        when(playerManager.getPlayerCount()).thenReturn(2);

        var settings = mock(ServerSettings.class);
        var genericSettings = mock(ServerSettings.GenericSettings.class);
        var networkSettings = mock(ServerSettings.NetworkSettings.class);
        var transport = mock(ServerSettings.NetworkSettings.Transport.class);
        var raknet = mock(ServerSettings.NetworkSettings.Transport.Raknet.class);
        var nethernetSettings = mock(ServerSettings.NetworkSettings.Transport.Nethernet.class);
        var httpsSettings = mock(ServerSettings.NetworkSettings.Transport.Nethernet.Https.class);

        when(settings.genericSettings()).thenReturn(genericSettings);
        when(settings.networkSettings()).thenReturn(networkSettings);
        when(genericSettings.motd()).thenReturn("Allay HTTP Test");
        when(genericSettings.subMotd()).thenReturn("HTTP World");
        when(genericSettings.maxPlayerCount()).thenReturn(16);

        when(networkSettings.ip()).thenReturn("127.0.0.1");
        when(networkSettings.port()).thenReturn(signalingPort);
        when(networkSettings.xboxAuth()).thenReturn(false);
        when(networkSettings.networkThreadNumber()).thenReturn(1);
        when(networkSettings.transport()).thenReturn(transport);
        when(transport.raknet()).thenReturn(raknet);
        when(transport.nethernet()).thenReturn(nethernetSettings);
        when(nethernetSettings.signalingPort()).thenReturn(signalingPort);
        when(nethernetSettings.mediaPort()).thenReturn(mediaPort);
        when(nethernetSettings.identityFile()).thenReturn(tempDir.resolve("identity.pem").toString());
        when(nethernetSettings.identityDomain()).thenReturn("AllayTest");
        when(nethernetSettings.advertisedAddresses()).thenReturn(null);
        when(nethernetSettings.https()).thenReturn(httpsSettings);
        when(httpsSettings.certificateFile()).thenReturn(null);
        when(httpsSettings.privateKeyFile()).thenReturn(null);

        var netherNet = new AllayNetherNetInterface(server);
        try (MockedStatic<AllayServer> allayServer = mockStatic(AllayServer.class)) {
            allayServer.when(AllayServer::getSettings).thenReturn(settings);
            netherNet.start();

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + signalingPort + "/v1/join"))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(200, response.statusCode());
            PongData pong = PongData.fromJson(response.body());
            assertEquals("Allay HTTP Test", pong.serverName());
            assertEquals("HTTP World", pong.levelName());
            assertEquals(2, pong.playerCount());
            assertEquals(16, pong.maxPlayerCount());
            assertEquals(expectedGameType, pong.gameType());
            assertEquals(netherNet.getNonce(), pong.nonce());
            assertEquals(expectedXboxAuth, pong.onlineAuth());
            assertEquals(!expectedXboxAuth, pong.selfSignedAuth());
        } finally {
            // Always close the test NetherNet signaling listener and event-loop group.
            netherNet.shutdown();
        }
    }
}
