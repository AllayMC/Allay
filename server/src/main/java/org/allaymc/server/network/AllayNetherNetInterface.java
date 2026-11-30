package org.allaymc.server.network;

import com.google.common.base.Preconditions;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import io.netty.channel.nio.NioIoHandler;
import io.netty.handler.codec.MessageToMessageCodec;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.allaymc.api.message.TrKeys;
import org.allaymc.api.server.Server;
import org.allaymc.server.AllayServer;
import org.allaymc.server.ServerSettings;
import org.allaymc.server.eventbus.event.network.NettyPipelineInitEvent;
import org.allaymc.server.player.AllayLoginData;
import org.allaymc.server.player.AllayPlayer;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannel;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChildChannel;
import org.cloudburstmc.netty.channel.nethernet.config.NetherChannelOption;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPServerSignaling;
import org.cloudburstmc.netty.channel.nethernet.signaling.PongData;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.netty.util.nethernet.TokenTrust;
import org.cloudburstmc.netty.util.nethernet.TransportIdentityBinding;
import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.BedrockServerSession;
import org.cloudburstmc.protocol.bedrock.PacketDirection;
import org.cloudburstmc.protocol.bedrock.netty.BedrockBatchWrapper;
import org.cloudburstmc.protocol.bedrock.netty.codec.FrameIdCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.CompressionCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.NoopCompression;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.SimpleCompressionStrategy;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec_v3;
import org.cloudburstmc.protocol.bedrock.netty.initializer.BedrockServerInitializer;
import org.cloudburstmc.protocol.bedrock.util.EncryptionUtils;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * {@code AllayNetherNetInterface} accepts Bedrock sessions over
 * NetherNet WebRTC data channels using HTTP/HTTPS signaling and UDP ICE media.
 * Startup loads or creates the operator identity, builds the signaling service,
 * and binds the Netty server channel; failures during bind release both
 * signaling and event-loop resources before rethrowing. {@code start} and
 * {@code shutdown} synchronize lifecycle transitions, while advertisement fields
 * use volatile reads so signaling status callbacks observe updates without
 * blocking on the server thread.
 *
 * <p>
 * NetherNet frames Bedrock batches without the RakNet {@code 0xFE} header byte,
 * so {@code NetherNetBatchCodec} is installed under {@code FrameIdCodec.NAME}.
 * Because WebRTC DTLS already encrypts the transport and Bedrock clients answer
 * Bedrock encryption handshakes in plaintext over NetherNet,
 * {@link #supportsNetworkEncryption()} returns {@code false} so login skips
 * Bedrock-layer encryption. Login verification instead binds each accepted
 * {@code NetherNetChildChannel} to the login chain's public key through
 * {@code TransportIdentityBinding} so replayed chains cannot be attached to
 * another signaling session.
 */
@Slf4j
public class AllayNetherNetInterface extends AllayNetworkInterface {

    /**
     * {@code BEDROCK_COMPRESSION_RAK_VERSION} selects protocol profile {@code 11}
     * in {@code BedrockPeer}, enabling modern prefixed compression strategies
     * after network-settings negotiation.
     */
    private static final int BEDROCK_COMPRESSION_RAK_VERSION = 11;

    /** Owning server instance queried for worlds, player counts, and logs. */
    private final Server server;
    /** Random 64-bit hex nonce advertised in HTTP status pong responses. */
    private final String nonce = String.format("%016x", new SecureRandom().nextLong());

    // eventLoopGroup, serverChannel, and signaling are created during start and
    // cleared under the instance monitor during shutdown or bind-failure cleanup.
    /** Netty event-loop group serving NetherNet channels while active. */
    private volatile EventLoopGroup eventLoopGroup;
    /** Bound NetherNet server channel accepting WebRTC child sessions. */
    private volatile Channel serverChannel;
    /** HTTP/HTTPS signaling service handling SDP offers and status pings. */
    private volatile NetherNetHTTPServerSignaling signaling;

    // motd, subMotd, maxPlayerCount, and playerCount are published via volatile
    // writes from server or plugin threads and read asynchronously by signaling status callbacks.
    /** Primary server title advertised in NetherNet pong payloads. */
    private volatile String motd;
    /** Secondary level/sub-MOTD label advertised in NetherNet pong payloads. */
    private volatile String subMotd;
    /** Maximum advertised player slot count. */
    private volatile int maxPlayerCount;
    /** Currently advertised online player count. */
    private volatile int playerCount;

    /**
     * Creates an unstarted NetherNet transport retaining the supplied server
     * reference and a freshly generated random status nonce. Startup initializes
     * advertisement values, signaling, and Netty resources.
     */
    public AllayNetherNetInterface(Server server) {
        this.server = server;
    }

    /**
     * Returns {@code false} because NetherNet sessions are already encrypted by
     * WebRTC DTLS. Bedrock clients answer {@code ServerToClientHandshakePacket}
     * in plaintext over NetherNet, so skipping Bedrock-layer encryption avoids
     * cipher mismatch failures while {@link #verifyLoginIdentity} binds the login
     * chain to the signaling session.
     */
    @Override
    public boolean supportsNetworkEncryption() {
        return false;
    }

    /**
     * Verifies that the login chain's identity public key matches the validated
     * signaling identity bound to this player's {@code NetherNetChildChannel}.
     * Unexpected channel types, key parse errors, or binding mismatches log a
     * warning and return {@code false} so the login processor disconnects the
     * client as unauthenticated.
     */
    @Override
    public boolean verifyLoginIdentity(AllayPlayer player, AllayLoginData loginData) {
        var peer = player.getSession().getPeer();
        if (!(peer.getChannel() instanceof NetherNetChildChannel channel)) {
            log.warn("Rejected NetherNet login from {}: unexpected network channel", player.getSocketAddress());
            return false;
        }

        try {
            var clientKey = EncryptionUtils.parseKey(loginData.getIdentityPublicKey());
            var mismatch = TransportIdentityBinding.mismatch(channel, clientKey);
            if (mismatch != null) {
                log.warn("Rejected NetherNet login from {}: {}", player.getSocketAddress(), mismatch);
                return false;
            }
            return true;
        } catch (Exception exception) {
            log.warn("Failed to bind the NetherNet identity to the Login chain from {}", player.getSocketAddress(), exception);
            return false;
        }
    }

    /**
     * Starts NetherNet HTTP/HTTPS signaling and binds the UDP ICE media endpoint
     * from current server settings. Calling this method while the server channel
     * is already open returns immediately without rebinding.
     *
     * <p>
     * Port values of {@code 0} select automatic defaults: signaling reuses
     * {@code networkSettings.port()}, and media selects one port above the
     * highest configured RakNet port when RakNet is enabled or reuses the
     * signaling port number when RakNet is disabled. Invalid ports, partial
     * HTTPS PEM configuration, or negative thread counts fail before binding.
     * Any bind failure closes the signaling service and shuts down the created
     * event-loop group before propagating the exception.
     */
    @Override
    @SneakyThrows
    public synchronized void start() {
        if (this.serverChannel != null && this.serverChannel.isOpen()) {
            return;
        }

        ServerSettings settings = AllayServer.getSettings();
        ServerSettings.NetworkSettings networkSettings = settings.networkSettings();
        ServerSettings.GenericSettings genericSettings = settings.genericSettings();
        ServerSettings.NetworkSettings.Transport transportSettings = networkSettings.transport();
        ServerSettings.NetworkSettings.Transport.Nethernet nethernetSettings = transportSettings.nethernet();
        ServerSettings.NetworkSettings.Transport.Nethernet.Https httpsSettings = nethernetSettings.https();

        int signalingPort = nethernetSettings.signalingPort() == 0 ? networkSettings.port() : nethernetSettings.signalingPort();
        Preconditions.checkArgument(signalingPort > 0 && signalingPort <= 65535, "The NetherNet signaling port must be in the range 1–65535");

        int mediaPort;
        if (nethernetSettings.mediaPort() != 0) {
            mediaPort = nethernetSettings.mediaPort();
        } else if (transportSettings.raknet().enable()) {
            // Avoid colliding with RakNet's UDP listeners by picking the next port above them.
            int lastRakNetPort = networkSettings.enablev6() ? Math.max(networkSettings.port(), networkSettings.portv6()) : networkSettings.port();
            mediaPort = lastRakNetPort + 1;
        } else {
            // Without RakNet, UDP on the signaling port number does not collide with TCP signaling.
            mediaPort = signalingPort;
        }
        Preconditions.checkArgument(
                mediaPort > 0 && mediaPort <= 65535,
                "The NetherNet media port must be in the range 1–65535 (configure transport.nethernet.media-port explicitly if automatic selection overflows)"
        );

        String certificate = httpsSettings.certificateFile();
        String privateKey = httpsSettings.privateKeyFile();
        if ((certificate == null || certificate.isBlank()) != (privateKey == null || privateKey.isBlank())) {
            throw new IllegalStateException("Both NetherNet HTTPS certificate and private key must be configured together");
        }

        int networkThreadNumber = networkSettings.networkThreadNumber();
        Preconditions.checkArgument(networkThreadNumber >= 0, "networkThreadNumber must be >= 0");

        // Validate addresses before allocating signaling or event-loop resources.
        InetSocketAddress signalingAddress = new InetSocketAddress(networkSettings.ip(), signalingPort);
        InetSocketAddress mediaAddress = new InetSocketAddress(networkSettings.ip(), mediaPort);

        this.motd = genericSettings.motd();
        this.subMotd = genericSettings.subMotd();
        this.maxPlayerCount = genericSettings.maxPlayerCount();
        this.playerCount = this.server.getPlayerManager().getPlayerCount();

        OperatorIdentity identity = OperatorIdentity.fromPemOrCreate(Path.of(nethernetSettings.identityFile()).toFile(), nethernetSettings.identityDomain());
        NetherNetHTTPServerSignaling.Builder signalingBuilder = new NetherNetHTTPServerSignaling
                .Builder()
                .setIdentity(identity)
                .setTokenTrust(networkSettings.xboxAuth() ? TokenTrust.MINECRAFT_AUTH : TokenTrust.ANY)
                .setMotdProvider((host, remoteAddress, client) -> createPongData());

        if (certificate != null && !certificate.isBlank()) {
            signalingBuilder.setHttpsPem(Path.of(certificate).toFile(), Path.of(privateKey).toFile());
        }

        var advertisedAddresses = nethernetSettings.advertisedAddresses();
        if (advertisedAddresses != null && !advertisedAddresses.isEmpty()) {
            signalingBuilder.setAdvertisedAddresses(advertisedAddresses);
        }

        try {
            this.signaling = signalingBuilder.build();
            var threadFactory = new ThreadFactoryBuilder().setNameFormat("NetherNet Server IO #%d").setDaemon(true).build();
            IoHandlerFactory ioHandlerFactory = NioIoHandler.newFactory();
            this.eventLoopGroup = new MultiThreadIoEventLoopGroup(networkThreadNumber, threadFactory, ioHandlerFactory);
            this.serverChannel = new ServerBootstrap()
                    .group(this.eventLoopGroup)
                    .channelFactory(NetherNetChannelFactory.server(this.signaling))
                    .option(NetherChannelOption.NETHER_SERVER_ICE_ADDRESS, mediaAddress)
                    .childHandler(new AllayNetherNetInitializer())
                    .bind(signalingAddress)
                    .syncUninterruptibly()
                    .channel();
        } catch (Throwable throwable) {
            // Release both signaling and I/O threads if setup or binding fails so no
            // listener or background executor leaks across retries.
            closeResources(null, this.signaling, this.eventLoopGroup);
            this.signaling = null;
            this.eventLoopGroup = null;
            throw throwable;
        }

        server.sendTranslatable(TrKeys.ALLAY_NETHERNET_STARTED, signalingAddress, mediaAddress);
    }

    /**
     * Closes the active NetherNet server channel, signaling service, and Netty
     * event-loop group in order. All three references are cleared before closing
     * and cleaned up inside nested {@code finally} blocks so a failure in one
     * stage does not leak subsequent resources.
     */
    @Override
    public synchronized void shutdown() {
        Channel channel = this.serverChannel;
        NetherNetHTTPServerSignaling currentSignaling = this.signaling;
        EventLoopGroup group = this.eventLoopGroup;
        this.serverChannel = null;
        this.signaling = null;
        this.eventLoopGroup = null;
        closeResources(channel, currentSignaling, group);
    }

    /**
     * Releases the supplied channel, signaling instance, and event-loop group in
     * shutdown order. Nested {@code finally} blocks ensure later cleanup stages
     * still execute even if an earlier close throws, and any {@code null}
     * argument is skipped.
     */
    static void closeResources(Channel channel, NetherNetHTTPServerSignaling signaling, EventLoopGroup group) {
        try {
            if (channel != null) {
                channel.close().syncUninterruptibly();
            }
        } finally {
            try {
                // Close signaling explicitly as an idempotent fallback in case
                // channel closing skipped or failed before doClose ran.
                if (signaling != null) {
                    signaling.close();
                }
            } finally {
                if (group != null) {
                    group.shutdownGracefully(0, 1, TimeUnit.SECONDS).syncUninterruptibly();
                }
            }
        }
    }

    /**
     * Returns the NetherNet channel's measured round-trip latency in milliseconds,
     * clamped to a non-negative integer value. Sessions not backed by a
     * {@code NetherNetChannel} return {@code -1}.
     */
    @Override
    public int getPing(BedrockServerSession session) {
        if (session.getPeer().getChannel() instanceof NetherNetChannel channel) {
            return Math.clamp(channel.getPing(), 0, Integer.MAX_VALUE);
        }
        return -1;
    }

    /**
     * Returns the current primary server title advertised in NetherNet status
     * responses.
     */
    @Override
    public String getMotd() {
        return this.motd;
    }

    /**
     * Updates the primary server title read by subsequent NetherNet status
     * responses.
     */
    @Override
    public void setMotd(String motd) {
        this.motd = motd;
    }

    /**
     * Returns the secondary server label advertised as the level name in
     * NetherNet status responses when non-blank.
     */
    @Override
    public String getSubMotd() {
        return this.subMotd;
    }

    /**
     * Updates the secondary server label read by subsequent NetherNet status
     * responses.
     */
    @Override
    public void setSubMotd(String subMotd) {
        this.subMotd = subMotd;
    }

    /**
     * Updates the advertised maximum player count read by subsequent NetherNet
     * status responses.
     */
    @Override
    public void setMaxPlayerCount(int maxPlayerCount) {
        this.maxPlayerCount = maxPlayerCount;
    }

    /**
     * Updates the advertised online player count read by subsequent NetherNet
     * status responses.
     */
    @Override
    public void setPlayerCount(int count) {
        this.playerCount = count;
    }

    /**
     * Returns the random hex nonce advertised by this transport's HTTP status
     * responses.
     */
    public String getNonce() {
        return this.nonce;
    }

    /**
     * Builds the NetherNet status advertisement snapshot from current server
     * metadata and volatile advertisement fields. Uses {@code subMotd} when
     * non-blank, falling back to the default world's display name or
     * {@code "Bedrock level"} when no default world is loaded.
     */
    PongData createPongData() {
        var codec = ProtocolInfo.getLatestCodec();
        var settings = AllayServer.getSettings();
        var levelName = this.subMotd;
        if (levelName == null || levelName.isBlank()) {
            var worldPool = this.server.getWorldPool();
            var defaultWorld = worldPool != null ? worldPool.getDefaultWorld() : null;
            levelName = defaultWorld != null ? defaultWorld.getWorldData().getDisplayName() : "Bedrock level";
        }
        int gameType = switch (settings.genericSettings().defaultGameMode()) {
            case CREATIVE -> 1;
            case ADVENTURE -> 2;
            default -> 0;
        };

        return new PongData.Builder()
                .setServerName(this.motd == null ? "Allay" : this.motd)
                .setProtocol(codec.getProtocolVersion())
                .setVersion(codec.getMinecraftVersion())
                .setLevelName(levelName)
                .setGameType(gameType)
                .setPlayerCount(this.playerCount)
                .setMaxPlayerCount(this.maxPlayerCount)
                .setOnlineAuth(settings.networkSettings().xboxAuth())
                .setSelfSignedAuth(!settings.networkSettings().xboxAuth())
                .setNonce(this.nonce)
                .build();
    }

    /**
     * {@code AllayNetherNetInitializer} configures accepted NetherNet child
     * channels with headerless batch framing, initial no-op compression, v3
     * packet headers, and profile-11 compression negotiation.
     */
    final class AllayNetherNetInitializer extends BedrockServerInitializer {

        /**
         * Installs headerless batch framing under {@code FrameIdCodec.NAME} and
         * initial uncompressed batch handling before dispatching
         * {@code NettyPipelineInitEvent}. Registering the batch codec under
         * {@code FrameIdCodec.NAME} guarantees later encryption handlers sit
         * after {@code ByteBuf}-to-{@code BedrockBatchWrapper} conversion.
         */
        @Override
        protected void preInitChannel(Channel channel) throws Exception {
            channel.attr(PacketDirection.ATTRIBUTE).set(PacketDirection.CLIENT_BOUND);

            // Register NetherNetBatchCodec under FrameIdCodec.NAME so
            // BedrockPeer.enableEncryption inserts its encryption handlers
            // after ByteBuf <-> BedrockBatchWrapper conversion.
            channel.pipeline().addLast(FrameIdCodec.NAME, new NetherNetBatchCodec());
            channel.pipeline().addLast(CompressionCodec.NAME, new CompressionCodec(new SimpleCompressionStrategy(new NoopCompression()), false));

            new NettyPipelineInitEvent(channel).call();
        }

        /**
         * Installs the version-three Bedrock packet codec required by modern
         * Bedrock clients connecting over NetherNet.
         */
        @Override
        protected void initPacketCodec(Channel channel) {
            channel.pipeline().addLast(BedrockPacketCodec.NAME, new BedrockPacketCodec_v3());
        }

        /**
         * Creates a {@code BedrockPeer} pinned to RakNet profile {@code 11} so
         * compression strategy selection matches current Bedrock clients without
         * querying RakNet channel options.
         */
        @Override
        protected BedrockPeer createPeer(Channel channel) {
            // Cloudburst uses the RakNet version to select the compression strategy.
            // Use profile 11 to match the compression formats supported by current Bedrock clients.
            return new BedrockPeer(channel, this::createSession) {
                @Override
                public int getRakVersion() {
                    return BEDROCK_COMPRESSION_RAK_VERSION;
                }
            };
        }

        /**
         * Passes each accepted Bedrock session through the shared player
         * admission flow.
         */
        @Override
        protected void initSession(BedrockServerSession session) {
            initPlayerSession(session);
        }
    }

    /**
     * {@code NetherNetBatchCodec} converts between raw NetherNet {@code ByteBuf}
     * frames and {@code BedrockBatchWrapper} payloads without prepending or
     * stripping RakNet's {@code 0xFE} frame header.
     */
    static final class NetherNetBatchCodec extends MessageToMessageCodec<ByteBuf, BedrockBatchWrapper> {

        /**
         * Emits the compressed batch buffer slice for an outbound Bedrock batch.
         * Throws {@code IllegalStateException} when upstream handlers did not
         * populate the compressed buffer.
         */
        @Override
        protected void encode(ChannelHandlerContext ctx, BedrockBatchWrapper msg, List<Object> out) {
            ByteBuf compressed = msg.getCompressed();
            if (compressed == null) {
                throw new IllegalStateException("Bedrock batch was not compressed");
            }
            out.add(compressed.retainedSlice());
        }

        /**
         * Wraps an inbound NetherNet batch payload in a {@code BedrockBatchWrapper}
         * backed by a retained buffer slice. Retaining the slice gives downstream
         * decryption and decompression handlers an independent reference count.
         */
        @Override
        protected void decode(ChannelHandlerContext ctx, ByteBuf msg, List<Object> out) {
            out.add(BedrockBatchWrapper.newInstance(msg.retainedSlice(), null));
        }
    }
}
