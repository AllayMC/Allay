package org.allaymc.server.network;

import com.google.common.base.Preconditions;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.*;
import io.netty.channel.nio.NioIoHandler;
import io.netty.handler.codec.MessageToMessageCodec;
import lombok.SneakyThrows;
import org.allaymc.api.message.TrKeys;
import org.allaymc.api.server.Server;
import org.allaymc.server.AllayServer;
import org.allaymc.server.ServerSettings;
import org.allaymc.server.eventbus.event.network.NettyPipelineInitEvent;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannel;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.config.NetherChannelOption;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPServerSignaling;
import org.cloudburstmc.netty.channel.nethernet.signaling.PongData;
import org.cloudburstmc.netty.util.nethernet.OperatorIdentity;
import org.cloudburstmc.netty.util.nethernet.TokenTrust;
import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.BedrockServerSession;
import org.cloudburstmc.protocol.bedrock.PacketDirection;
import org.cloudburstmc.protocol.bedrock.codec.v2225.Bedrock_v2225;
import org.cloudburstmc.protocol.bedrock.netty.BedrockBatchWrapper;
import org.cloudburstmc.protocol.bedrock.netty.codec.FrameIdCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.CompressionCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.NoopCompression;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.SimpleCompressionStrategy;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec_v3;
import org.cloudburstmc.protocol.bedrock.netty.initializer.BedrockServerInitializer;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class AllayNetherNetInterface extends AllayNetworkInterface {

    private static final int BEDROCK_COMPRESSION_RAK_VERSION = 11;

    private final Server server;

    private volatile EventLoopGroup eventLoopGroup;
    private volatile Channel serverChannel;
    private volatile NetherNetHTTPServerSignaling signaling;
    private volatile String motd;
    private volatile String subMotd;
    private final String nonce = String.format("%016x", new SecureRandom().nextLong());
    private volatile int maxPlayerCount;
    private volatile int playerCount;

    public AllayNetherNetInterface(Server server) {
        this.server = server;
    }

    @Override
    public boolean supportsProtocolVersion(int protocolVersion) {
        return protocolVersion >= Bedrock_v2225.CODEC.getProtocolVersion();
    }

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

        int lastRakNetPort = networkSettings.enablev6() ? Math.max(networkSettings.port(), networkSettings.portv6()) : networkSettings.port();
        int mediaPort = nethernetSettings.mediaPort() == 0 ? lastRakNetPort + 1 : nethernetSettings.mediaPort();
        Preconditions.checkArgument(mediaPort > 0 && mediaPort <= 65535, "The NetherNet media port must be in the range 1–65535");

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
        String certificate = httpsSettings.certificateFile();
        String privateKey = httpsSettings.privateKeyFile();

        if ((certificate == null || certificate.isBlank()) != (privateKey == null || privateKey.isBlank())) {
            throw new IllegalStateException("Both NetherNet HTTPS certificate and private key must be configured together");
        }

        if (certificate != null && !certificate.isBlank()) {
            signalingBuilder.setHttpsPem(Path.of(certificate).toFile(), Path.of(privateKey).toFile());
        }

        if (!nethernetSettings.advertisedAddresses().isEmpty()) {
            signalingBuilder.setAdvertisedAddresses(nethernetSettings.advertisedAddresses());
        }

        this.signaling = signalingBuilder.build();

        int networkThreadNumber = networkSettings.networkThreadNumber();
        Preconditions.checkArgument(networkThreadNumber >= 0, "networkThreadNumber must be >= 0");
        var threadFactory = new ThreadFactoryBuilder().setNameFormat("NetherNet Server IO #%d").setDaemon(true).build();
        IoHandlerFactory ioHandlerFactory = NioIoHandler.newFactory();
        this.eventLoopGroup = new MultiThreadIoEventLoopGroup(networkThreadNumber, threadFactory, ioHandlerFactory);

        // Bind HTTP signaling and ICE to their respective addresses.
        InetSocketAddress signalingAddress = new InetSocketAddress(networkSettings.ip(), signalingPort);
        InetSocketAddress mediaAddress = new InetSocketAddress(networkSettings.ip(), mediaPort);

        try {
            this.serverChannel = new ServerBootstrap()
                    .group(this.eventLoopGroup)
                    .channelFactory(NetherNetChannelFactory.server(this.signaling))
                    .option(NetherChannelOption.NETHER_SERVER_ICE_ADDRESS, mediaAddress)
                    .childHandler(new AllayNetherNetInitializer())
                    .bind(signalingAddress)
                    .syncUninterruptibly()
                    .channel();
        } catch (Throwable throwable) {
            this.signaling.close();
            this.signaling = null;
            this.eventLoopGroup.shutdownGracefully(0, 1, TimeUnit.SECONDS).syncUninterruptibly();
            this.eventLoopGroup = null;
            throw throwable;
        }

        server.sendTranslatable(TrKeys.ALLAY_NETHERNET_STARTED, signalingAddress, mediaAddress);
    }

    @Override
    public synchronized void shutdown() {
        Channel channel = this.serverChannel;
        this.serverChannel = null;
        if (channel != null) {
            channel.close().syncUninterruptibly();
        }

        EventLoopGroup group = this.eventLoopGroup;
        this.eventLoopGroup = null;
        if (group != null) {
            group.shutdownGracefully(0, 1, TimeUnit.SECONDS).syncUninterruptibly();
        }

        this.signaling = null;
    }

    @Override
    public int getPing(BedrockServerSession session) {
        if (session.getPeer().getChannel() instanceof NetherNetChannel channel) {
            return Math.clamp(channel.getPing(), 0, Integer.MAX_VALUE);
        }
        return -1;
    }

    @Override
    public String getMotd() {
        return this.motd;
    }

    @Override
    public void setMotd(String motd) {
        this.motd = motd;
    }

    @Override
    public String getSubMotd() {
        return this.subMotd;
    }

    @Override
    public void setSubMotd(String subMotd) {
        this.subMotd = subMotd;
    }

    @Override
    public void setMaxPlayerCount(int maxPlayerCount) {
        this.maxPlayerCount = maxPlayerCount;
    }

    @Override
    public void setPlayerCount(int count) {
        this.playerCount = count;
    }

    public String getNonce() {
        return this.nonce;
    }

    private PongData createPongData() {
        var codec = ProtocolInfo.getLatestCodec();
        var defaultWorld = this.server.getWorldPool().getDefaultWorld();
        int gameType = switch (AllayServer.getSettings().genericSettings().defaultGameMode().ordinal()) {
            case 1 -> 1;
            case 2 -> 2;
            default -> 0;
        };

        return new PongData.Builder()
                .setServerName(this.motd == null ? "Allay" : this.motd)
                .setProtocol(codec.getProtocolVersion())
                .setVersion(codec.getMinecraftVersion())
                .setLevelName(defaultWorld.getWorldData().getDisplayName())
                .setGameType(gameType).setPlayerCount(this.playerCount)
                .setMaxPlayerCount(this.maxPlayerCount)
                .setOnlineAuth(AllayServer.getSettings().networkSettings().xboxAuth())
                .setSelfSignedAuth(!AllayServer.getSettings().networkSettings().xboxAuth())
                .setNonce(this.nonce)
                .build();
    }

    private final class AllayNetherNetInitializer extends BedrockServerInitializer {

        @Override
        protected void preInitChannel(Channel channel) throws Exception {
            channel.attr(PacketDirection.ATTRIBUTE).set(PacketDirection.CLIENT_BOUND);

            // Keep the insertion point expected by BedrockPeer's encryption setup.
            // NetherNet does not use the RakNet frame header.
            channel.pipeline().addLast(FrameIdCodec.NAME, new ChannelDuplexHandler());
            channel.pipeline().addLast(NetherNetBatchCodec.NAME, new NetherNetBatchCodec());
            channel.pipeline().addLast(CompressionCodec.NAME, new CompressionCodec(new SimpleCompressionStrategy(new NoopCompression()), false));

            new NettyPipelineInitEvent(channel).call();
        }

        @Override
        protected void initPacketCodec(Channel channel) {
            channel.pipeline().addLast(BedrockPacketCodec.NAME, new BedrockPacketCodec_v3());
        }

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

        @Override
        protected void initSession(BedrockServerSession session) {
            initPlayerSession(session);
        }
    }

    /**
     * Handles Bedrock batch packets over NetherNet.
     *
     * <p>Unlike RakNet, NetherNet does not use the 0xFE frame header.</p>
     */
    private static final class NetherNetBatchCodec extends MessageToMessageCodec<ByteBuf, BedrockBatchWrapper> {

        private static final String NAME = "nethernet-bedrock-batch-codec";

        @Override
        protected void encode(ChannelHandlerContext ctx, BedrockBatchWrapper msg, List<Object> out) {
            ByteBuf compressed = msg.getCompressed();
            if (compressed == null) {
                throw new IllegalStateException("Bedrock batch was not compressed");
            }
            out.add(compressed.retainedSlice());
        }

        @Override
        protected void decode(ChannelHandlerContext ctx, ByteBuf msg, List<Object> out) {
            out.add(BedrockBatchWrapper.newInstance(msg.retainedSlice(), null));
        }
    }
}