package org.allaymc.data.dumper;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioDatagramChannel;
import io.netty.handler.codec.MessageToMessageCodec;
import lombok.extern.slf4j.Slf4j;
import org.cloudburstmc.netty.channel.nethernet.NetherNetChannelFactory;
import org.cloudburstmc.netty.channel.nethernet.config.NetherChannelOption;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetHTTPClientSignaling;
import org.cloudburstmc.netty.channel.raknet.RakChannelFactory;
import org.cloudburstmc.netty.channel.raknet.config.RakChannelOption;
import org.cloudburstmc.protocol.bedrock.BedrockClientSession;
import org.cloudburstmc.protocol.bedrock.BedrockPeer;
import org.cloudburstmc.protocol.bedrock.PacketDirection;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.v407.serializer.PacketViolationWarningSerializer_v407;
import org.cloudburstmc.protocol.bedrock.codec.v818.serializer.LoginSerializer_v818;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;
import org.cloudburstmc.protocol.bedrock.data.PacketRecipient;
import org.cloudburstmc.protocol.bedrock.data.SerializableVoxelShape;
import org.cloudburstmc.protocol.bedrock.data.TrimMaterial;
import org.cloudburstmc.protocol.bedrock.data.TrimPattern;
import org.cloudburstmc.protocol.bedrock.data.auth.AuthPayload;
import org.cloudburstmc.protocol.bedrock.data.auth.TokenPayload;
import org.cloudburstmc.protocol.bedrock.data.biome.BiomeDefinitions;
import org.cloudburstmc.protocol.bedrock.netty.BedrockBatchWrapper;
import org.cloudburstmc.protocol.bedrock.netty.codec.FrameIdCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.CompressionCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.NoopCompression;
import org.cloudburstmc.protocol.bedrock.netty.codec.compression.SimpleCompressionStrategy;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec_v3;
import org.cloudburstmc.protocol.bedrock.netty.initializer.BedrockClientInitializer;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacketHandler;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacketType;
import org.cloudburstmc.protocol.bedrock.packet.BiomeDefinitionListPacket;
import org.cloudburstmc.protocol.bedrock.packet.ClientToServerHandshakePacket;
import org.cloudburstmc.protocol.bedrock.packet.DisconnectPacket;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.cloudburstmc.protocol.bedrock.packet.NetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.PacketSignal;
import org.cloudburstmc.protocol.bedrock.packet.PacketViolationWarningPacket;
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket;
import org.cloudburstmc.protocol.bedrock.packet.ServerToClientHandshakePacket;
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket;
import org.cloudburstmc.protocol.bedrock.packet.TrimDataPacket;
import org.cloudburstmc.protocol.bedrock.packet.VoxelShapesPacket;
import org.jose4j.json.JsonUtil;

import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * {@code HeadlessBedrockClient} connects to an offline Bedrock server over
 * RakNet or NetherNet, drives the Bedrock login and resource-pack handshake to
 * completion, and captures the requested join-time protocol datasets. Callers
 * supply a validated {@code DumpConfig} and receive an immutable
 * {@code CapturedLoginData} snapshot once every requested target packet has
 * arrived.
 *
 * <p>
 * The client coordinates asynchronous Netty I/O callbacks against a caller-bound
 * deadline through a single {@code CompletableFuture}. Both successful capture
 * and error paths close the Netty channel and shut down the dedicated
 * event-loop group before returning, so failed or timed-out runs cannot leave
 * dangling sockets or non-daemon threads. NetherNet channels install headerless
 * batch framing and skip Bedrock-layer encryption because WebRTC DTLS already
 * encrypts that transport.
 */
@Slf4j
public final class HeadlessBedrockClient {
    /** RakNet protocol profile enabling modern prefixed compression strategies. */
    private static final int RAKNET_PROTOCOL_VERSION = 11;
    /** Packet ID of {@code PacketViolationWarningPacket} used when BDS reports malformed packets. */
    private static final int PACKET_VIOLATION_WARNING_ID = 156;
    /** Dummy JSON certificate chain expected by BDS alongside OIDC {@code TokenPayload} logins. */
    private static final String DUMMY_CERTIFICATE_CHAIN_JSON = "{\"chain\":[\"\"]}";
    /** Login serializer supplying a dummy certificate chain when sending OIDC {@code TokenPayload}. */
    private static final LoginSerializer_v818 BDS_COMPAT_LOGIN_SERIALIZER = new LoginSerializer_v818() {
        @Override
        protected String writeAuthJwt(AuthPayload payload) {
            if (payload instanceof TokenPayload tokenPayload) {
                var object = new LinkedHashMap<String, Object>(3);
                object.put("AuthenticationType", tokenPayload.getAuthType().ordinal() - 1);
                // Official BDS parses the Certificate JSON string even for OIDC TokenPayload logins
                // and rejects an empty string with MALFORMED_PACKET ("Connection Request invalid").
                object.put("Certificate", DUMMY_CERTIFICATE_CHAIN_JSON);
                object.put("Token", tokenPayload.getToken());
                return JsonUtil.toJson(object);
            }
            return super.writeAuthJwt(payload);
        }
    };

    /**
     * Prevents instantiation of this stateless client runner.
     */
    private HeadlessBedrockClient() {
    }

    /**
     * {@code VoxelShapesData} retains the ordered voxel shapes and name lookup
     * captured from one {@code VoxelShapesPacket}.
     *
     * @param shapes ordered voxel shape geometry entries
     * @param nameMap mapping from vanilla shape identifier to list index
     * @param customShapeCount custom shape count advertised by the packet
     */
    public record VoxelShapesData(
            List<SerializableVoxelShape> shapes,
            Map<String, Integer> nameMap,
            int customShapeCount
    ) {
        /**
         * Copies the captured shape list and name map into unmodifiable containers.
         */
        public VoxelShapesData {
            shapes = List.copyOf(Objects.requireNonNull(shapes, "shapes"));
            nameMap = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(nameMap, "nameMap")));
        }
    }

    /**
     * {@code TrimData} retains the armor trim patterns and materials captured from
     * one {@code TrimDataPacket}.
     *
     * @param patterns captured armor trim patterns
     * @param materials captured armor trim materials
     */
    public record TrimData(
            List<TrimPattern> patterns,
            List<TrimMaterial> materials
    ) {
        /**
         * Copies both trim collections into unmodifiable lists.
         */
        public TrimData {
            patterns = List.copyOf(Objects.requireNonNull(patterns, "patterns"));
            materials = List.copyOf(Objects.requireNonNull(materials, "materials"));
        }
    }

    /**
     * {@code CapturedLoginData} bundles the datasets collected during one headless
     * login session together with the ordered set of packet types observed before
     * capture completed. Optional dataset components remain {@code null} when not
     * received.
     *
     * @param blockProperties vanilla data-driven block properties from {@code StartGamePacket}
     * @param voxelShapes voxel shapes payload from {@code VoxelShapesPacket}
     * @param trimData armor trim catalog from {@code TrimDataPacket}
     * @param biomeDefinitions structured biome definitions from {@code BiomeDefinitionListPacket}
     * @param observedPackets distinct packet types received during the session in arrival order
     */
    public record CapturedLoginData(
            List<BlockPropertyData> blockProperties,
            VoxelShapesData voxelShapes,
            TrimData trimData,
            BiomeDefinitions biomeDefinitions,
            List<BedrockPacketType> observedPackets
    ) {
        /**
         * Copies non-{@code null} captured lists into unmodifiable containers.
         */
        public CapturedLoginData {
            blockProperties = blockProperties == null ? null : List.copyOf(blockProperties);
            observedPackets = List.copyOf(Objects.requireNonNull(observedPackets, "observedPackets"));
        }
    }

    /**
     * Connects to the server described by {@code config}, performs an offline
     * login handshake, and blocks until every target in {@code config.targets()}
     * is captured or the configured timeout expires. Closes the network channel
     * and shuts down the Netty event-loop group on both normal completion and
     * error paths.
     *
     * <p>
     * Failures during connect, handshake rejection, server disconnect, or timeout
     * are reported as {@code IllegalStateException} containing the negotiated
     * protocol number, observed packets, and missing target list so codec or
     * server configuration issues can be diagnosed directly from the error.
     *
     * @param config validated target server, transport, codec, and timeout settings
     * @return immutable snapshot containing every requested login dataset
     * @throws IllegalStateException if connection, login, or packet capture fails
     */
    public static CapturedLoginData capture(DumpConfig config) {
        Objects.requireNonNull(config, "config");

        var keyPair = OfflineAuthHelper.generateKeyPair();
        var captureState = new CaptureState(config, keyPair);
        var threadFactory = new ThreadFactoryBuilder()
                .setNameFormat("Allay BDS Dumper IO #%d")
                .setDaemon(true)
                .build();
        EventLoopGroup eventLoopGroup = new MultiThreadIoEventLoopGroup(1, threadFactory, NioIoHandler.newFactory());
        Channel channel = null;

        try {
            var remoteAddress = new InetSocketAddress(config.host(), config.port());
            var bootstrap = createBootstrap(config, eventLoopGroup, captureState);
            ChannelFuture connectFuture = bootstrap.connect(remoteAddress);

            // Wait bounded by the configured timeout so an unreachable UDP or HTTP
            // endpoint fails cleanly instead of blocking indefinitely on connect.
            if (!connectFuture.await(config.timeout().toMillis(), TimeUnit.MILLISECONDS)) {
                connectFuture.cancel(true);
                throw new IllegalStateException(
                        "Timed out connecting to " + remoteAddress + " via " + config.transport()
                                + " after " + config.timeout().toSeconds() + "s"
                );
            }
            if (!connectFuture.isSuccess()) {
                throw new IllegalStateException(
                        "Failed to connect to " + remoteAddress + " via " + config.transport(),
                        connectFuture.cause()
                );
            }
            channel = connectFuture.channel();

            return captureState.resultFuture().get(config.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new IllegalStateException(
                    "Timed out after " + config.timeout().toSeconds() + "s waiting for login packets from "
                            + config.host() + ":" + config.port() + " (protocol " + config.codec().getProtocolVersion()
                            + "); missing targets: " + captureState.missingTargets()
                            + "; observed packets: " + captureState.observedPacketsSnapshot(),
                    e
            );
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof IllegalStateException ise) {
                throw ise;
            }
            throw new IllegalStateException("BDS login capture failed: " + cause.getMessage(), cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while capturing BDS login data", e);
        } catch (CompletionException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new IllegalStateException("BDS login capture failed: " + cause.getMessage(), cause);
        } finally {
            // Release channel and event loop in nested blocks so a channel close
            // error never skips shutting down the Netty worker thread pool.
            closeNettyResources(channel, eventLoopGroup);
        }
    }

    /**
     * Builds a Netty client {@code Bootstrap} configured for either RakNet or
     * NetherNet using the shared capture state.
     */
    private static Bootstrap createBootstrap(
            DumpConfig config,
            EventLoopGroup eventLoopGroup,
            CaptureState captureState
    ) {
        int timeoutMs = (int) Math.min(config.timeout().toMillis(), Integer.MAX_VALUE);
        var bootstrap = new Bootstrap().group(eventLoopGroup);
        if (config.transport() == DumpConfig.Transport.RAKNET) {
            return bootstrap
                    .channelFactory(RakChannelFactory.client(NioDatagramChannel.class))
                    .option(RakChannelOption.RAK_PROTOCOL_VERSION, RAKNET_PROTOCOL_VERSION)
                    .option(RakChannelOption.RAK_GUID, ThreadLocalRandom.current().nextLong())
                    .option(RakChannelOption.RAK_CONNECT_TIMEOUT, (long) timeoutMs)
                    .handler(new RakNetClientInitializer(captureState));
        }

        // NetherNet HTTP signaling negotiates WebRTC ICE/DTLS in a single offer/answer
        // exchange; default HttpSignalingSettings probes HTTPS and falls back to HTTP.
        return bootstrap
                .channelFactory(NetherNetChannelFactory.client(NetherNetHTTPClientSignaling::new))
                .option(NetherChannelOption.NETHER_CLIENT_HANDSHAKE_TIMEOUT_MS, timeoutMs)
                .handler(new NetherNetClientInitializer(captureState));
    }

    /**
     * Closes the active client channel and shuts down the event-loop group in
     * nested {@code finally} blocks so neither resource leaks when the other throws.
     */
    private static void closeNettyResources(Channel channel, EventLoopGroup eventLoopGroup) {
        try {
            if (channel != null && channel.isOpen()) {
                channel.close().awaitUninterruptibly(2, TimeUnit.SECONDS);
            }
        } finally {
            eventLoopGroup.shutdownGracefully(0, 1, TimeUnit.SECONDS).awaitUninterruptibly(2, TimeUnit.SECONDS);
        }
    }

    /**
     * {@code RakNetClientInitializer} initializes a RakNet client channel with
     * standard Bedrock framing and binds the capture handler when the primary
     * session opens.
     */
    private static final class RakNetClientInitializer extends BedrockClientInitializer {
        /** Shared capture state attached to the negotiated client session. */
        private final CaptureState captureState;

        /**
         * Creates a RakNet initializer forwarding new sessions to {@code captureState}.
         */
        private RakNetClientInitializer(CaptureState captureState) {
            this.captureState = captureState;
        }

        /**
         * Configures the session codec and packet handler, then starts the login
         * handshake immediately.
         */
        @Override
        protected void initSession(BedrockClientSession session) {
            captureState.attachAndStart(session);
        }
    }

    /**
     * {@code NetherNetClientInitializer} initializes a NetherNet client channel
     * with headerless batch framing, v3 packet codecs, and a profile-11 peer so
     * compression negotiation matches modern Bedrock servers over WebRTC.
     */
    private static final class NetherNetClientInitializer extends BedrockClientInitializer {
        /** Shared capture state attached to the negotiated client session. */
        private final CaptureState captureState;

        /**
         * Creates a NetherNet initializer forwarding new sessions to {@code captureState}.
         */
        private NetherNetClientInitializer(CaptureState captureState) {
            this.captureState = captureState;
        }

        /**
         * Installs headerless batch framing and initial uncompressed batch handling
         * without querying RakNet-only channel options.
         */
        @Override
        protected void preInitChannel(Channel channel) {
            channel.attr(PacketDirection.ATTRIBUTE).set(PacketDirection.SERVER_BOUND);
            // Register headerless batch framing under FrameIdCodec.NAME because
            // NetherNet transports Bedrock batches without RakNet's 0xFE prefix byte.
            channel.pipeline().addLast(FrameIdCodec.NAME, new NetherNetBatchCodec());
            channel.pipeline().addLast(
                    CompressionCodec.NAME,
                    new CompressionCodec(new SimpleCompressionStrategy(new NoopCompression()), false)
            );
        }

        /**
         * Installs the version-three Bedrock packet codec used by modern NetherNet
         * servers.
         */
        @Override
        protected void initPacketCodec(Channel channel) {
            channel.pipeline().addLast(BedrockPacketCodec.NAME, new BedrockPacketCodec_v3());
        }

        /**
         * Creates a {@code BedrockPeer} reporting RakNet profile {@code 11} so
         * compression strategy selection works without RakNet channel options.
         */
        @Override
        protected BedrockPeer createPeer(Channel channel) {
            return new BedrockPeer(channel, this::createSession) {
                @Override
                public int getRakVersion() {
                    return RAKNET_PROTOCOL_VERSION;
                }
            };
        }

        /**
         * Configures the session codec and packet handler, then starts the login
         * handshake immediately.
         */
        @Override
        protected void initSession(BedrockClientSession session) {
            captureState.attachAndStart(session);
        }
    }

    /**
     * {@code NetherNetBatchCodec} translates between raw NetherNet {@code ByteBuf}
     * frames and {@code BedrockBatchWrapper} instances without RakNet's
     * {@code 0xFE} header byte.
     */
    private static final class NetherNetBatchCodec extends MessageToMessageCodec<ByteBuf, BedrockBatchWrapper> {
        /**
         * Emits the compressed payload slice of an outbound Bedrock batch.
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
         * Wraps an inbound NetherNet buffer slice in a {@code BedrockBatchWrapper}
         * for downstream decompression and packet decoding.
         */
        @Override
        protected void decode(ChannelHandlerContext ctx, ByteBuf msg, List<Object> out) {
            out.add(BedrockBatchWrapper.newInstance(msg.retainedSlice(), null));
        }
    }

    /**
     * {@code CaptureState} owns the login handshake state machine and collected
     * packet payloads for one headless client connection. All packet callbacks run
     * on the session's single Netty event-loop thread, while synchronized accessors
     * let the caller thread read diagnostic snapshots on timeout without races.
     */
    private static final class CaptureState implements BedrockPacketHandler {
        /** Validated configuration governing codec, transport, and required targets. */
        private final DumpConfig config;
        /** Session P-384 key pair used to sign login tokens and derive ECDH keys. */
        private final KeyPair keyPair;
        /** Future completed once all requested targets arrive or the session fails. */
        private final CompletableFuture<CapturedLoginData> resultFuture = new CompletableFuture<>();
        /** Distinct packet types observed during login in arrival order. */
        private final Set<BedrockPacketType> observedPackets = new LinkedHashSet<>();

        // The following fields are mutated on the Netty event loop under the
        // instance monitor so timeout diagnostics on the caller thread see consistent state.
        /** Active client session assigned when the channel becomes active. */
        private BedrockClientSession session;
        /** Captured data-driven block properties from {@code StartGamePacket}. */
        private List<BlockPropertyData> blockProperties;
        /** Captured voxel shapes payload from {@code VoxelShapesPacket}. */
        private VoxelShapesData voxelShapes;
        /** Captured trim catalog from {@code TrimDataPacket}. */
        private TrimData trimData;
        /** Captured biome definitions from {@code BiomeDefinitionListPacket}. */
        private BiomeDefinitions biomeDefinitions;

        /**
         * Creates capture state bound to the supplied configuration and session
         * key pair.
         */
        private CaptureState(DumpConfig config, KeyPair keyPair) {
            this.config = config;
            this.keyPair = keyPair;
        }

        /**
         * Returns the completion future settled when capture finishes or fails.
         */
        private CompletableFuture<CapturedLoginData> resultFuture() {
            return resultFuture;
        }

        /**
         * Attaches the configured codec and packet handler to {@code session} and
         * sends the initial {@code RequestNetworkSettingsPacket}.
         */
        private synchronized void attachAndStart(BedrockClientSession session) {
            this.session = session;
            session.setCodec(createClientCodec(config.codec()));
            session.setPacketHandler(this);

            var request = new RequestNetworkSettingsPacket();
            request.setProtocolVersion(config.codec().getProtocolVersion());
            session.sendPacketImmediately(request);
        }

        /**
         * Adapts the configured protocol codec for acting as a Bedrock client
         * against official BDS. Supplies the dummy certificate chain required by
         * BDS alongside OIDC {@code TokenPayload} logins on v818+ and permits
         * decoding server-sent {@code PacketViolationWarningPacket} diagnostics.
         */
        private static BedrockCodec createClientCodec(BedrockCodec baseCodec) {
            var builder = baseCodec.toBuilder();
            // Permit decoding server-to-client violation warnings so BDS rejection
            // reasons surface cleanly instead of failing as unexpected direction errors.
            if (baseCodec.getPacketDefinition(PacketViolationWarningPacket.class) != null) {
                builder.deregisterPacket(PacketViolationWarningPacket.class)
                        .registerPacket(
                                PacketViolationWarningPacket::new,
                                PacketViolationWarningSerializer_v407.INSTANCE,
                                PACKET_VIOLATION_WARNING_ID,
                                PacketRecipient.BOTH
                        );
            }
            if (baseCodec.getProtocolVersion() >= 818) {
                builder.updateSerializer(LoginPacket.class, BDS_COMPAT_LOGIN_SERIALIZER);
            }
            return builder.build();
        }

        /**
         * Records each inbound packet type before dispatching to the packet's
         * typed handler method so timeout diagnostics always list received traffic.
         */
        @Override
        public PacketSignal handlePacket(BedrockPacket packet) {
            synchronized (this) {
                observedPackets.add(packet.getPacketType());
            }
            return BedrockPacketHandler.super.handlePacket(packet);
        }

        /**
         * Applies the server-negotiated compression algorithm and sends the
         * self-signed offline {@code LoginPacket}.
         */
        @Override
        public PacketSignal handle(NetworkSettingsPacket packet) {
            session.setCompression(packet.getCompressionAlgorithm());
            String serverAddress = config.host() + ":" + config.port();
            var loginPacket = OfflineAuthHelper.createLoginPacket(
                    keyPair,
                    config.codec(),
                    config.playerName(),
                    serverAddress
            );
            session.sendPacketImmediately(loginPacket);
            return PacketSignal.HANDLED;
        }

        /**
         * Completes Bedrock-layer encryption when negotiated over RakNet and
         * acknowledges with {@code ClientToServerHandshakePacket}. Over NetherNet,
         * answers in plaintext because WebRTC DTLS already encrypts the channel.
         */
        @Override
        public PacketSignal handle(ServerToClientHandshakePacket packet) {
            try {
                // Skip Bedrock-layer AES encryption on NetherNet because WebRTC DTLS
                // already secures the transport and clients reply in plaintext there.
                if (config.transport() == DumpConfig.Transport.RAKNET) {
                    var secretKey = OfflineAuthHelper.deriveHandshakeSecret(keyPair.getPrivate(), packet.getJwt());
                    session.enableEncryption(secretKey);
                }
                session.sendPacketImmediately(new ClientToServerHandshakePacket());
            } catch (Exception e) {
                fail("Failed to complete encryption handshake: " + e.getMessage(), e);
            }
            return PacketSignal.HANDLED;
        }

        /**
         * Rejects failed login play-status values immediately instead of waiting
         * for the capture timeout.
         */
        @Override
        public PacketSignal handle(PlayStatusPacket packet) {
            var status = packet.getStatus();
            if (status != PlayStatusPacket.Status.LOGIN_SUCCESS && status != PlayStatusPacket.Status.PLAYER_SPAWN) {
                fail("Server rejected login with PlayStatus " + status, null);
            }
            return PacketSignal.HANDLED;
        }

        /**
         * Accepts the server's resource pack advertisement so BDS advances to
         * {@code ResourcePackStackPacket}.
         */
        @Override
        public PacketSignal handle(ResourcePacksInfoPacket packet) {
            var response = new ResourcePackClientResponsePacket();
            response.setStatus(ResourcePackClientResponsePacket.Status.HAVE_ALL_PACKS);
            session.sendPacketImmediately(response);
            return PacketSignal.HANDLED;
        }

        /**
         * Completes the resource-pack phase so BDS begins sending the join packet
         * burst ({@code VoxelShapesPacket}, {@code StartGamePacket}, etc.).
         */
        @Override
        public PacketSignal handle(ResourcePackStackPacket packet) {
            var response = new ResourcePackClientResponsePacket();
            response.setStatus(ResourcePackClientResponsePacket.Status.COMPLETED);
            session.sendPacketImmediately(response);
            return PacketSignal.HANDLED;
        }

        /**
         * Captures voxel shapes and checks whether all requested targets are ready.
         */
        @Override
        public PacketSignal handle(VoxelShapesPacket packet) {
            synchronized (this) {
                var shapes = packet.getShapes() != null ? packet.getShapes() : List.<SerializableVoxelShape>of();
                var nameMap = packet.getNameMap() != null ? packet.getNameMap() : Map.<String, Integer>of();
                this.voxelShapes = new VoxelShapesData(shapes, nameMap, packet.getCustomShapeCount());
            }
            log.info("Captured VoxelShapesPacket ({} shapes, {} names)",
                    voxelShapes.shapes().size(), voxelShapes.nameMap().size());
            checkCompletion();
            return PacketSignal.HANDLED;
        }

        /**
         * Captures vanilla data-driven block properties from {@code StartGamePacket}
         * and checks whether all requested targets are ready.
         */
        @Override
        public PacketSignal handle(StartGamePacket packet) {
            synchronized (this) {
                this.blockProperties = List.copyOf(packet.getBlockProperties());
            }
            log.info("Captured StartGamePacket ({} blockProperties entries)", blockProperties.size());
            checkCompletion();
            return PacketSignal.HANDLED;
        }

        /**
         * Captures armor trim patterns and materials from {@code TrimDataPacket}
         * and checks whether all requested targets are ready.
         */
        @Override
        public PacketSignal handle(TrimDataPacket packet) {
            synchronized (this) {
                this.trimData = new TrimData(packet.getPatterns(), packet.getMaterials());
            }
            log.info("Captured TrimDataPacket ({} patterns, {} materials)",
                    trimData.patterns().size(), trimData.materials().size());
            checkCompletion();
            return PacketSignal.HANDLED;
        }

        /**
         * Captures structured biome definitions from
         * {@code BiomeDefinitionListPacket} and checks whether all requested
         * targets are ready.
         */
        @Override
        public PacketSignal handle(BiomeDefinitionListPacket packet) {
            if (packet.getBiomes() == null) {
                fail("Received BiomeDefinitionListPacket without structured biomes (protocol "
                        + config.codec().getProtocolVersion() + " may be too old)", null);
                return PacketSignal.HANDLED;
            }
            synchronized (this) {
                this.biomeDefinitions = packet.getBiomes();
            }
            log.info("Captured BiomeDefinitionListPacket ({} biomes)", biomeDefinitions.definitions().size());
            checkCompletion();
            return PacketSignal.HANDLED;
        }

        /**
         * Fails capture immediately when BDS reports a protocol violation
         * warning so the exact server rejection type, severity, packet ID, and
         * context survive before the connection closes. Always returns
         * {@code PacketSignal.HANDLED} after recording the terminal failure.
         */
        @Override
        public PacketSignal handle(PacketViolationWarningPacket packet) {
            fail("Server reported packet violation (type=" + packet.getType()
                    + ", severity=" + packet.getSeverity()
                    + ", packetId=" + packet.getPacketCauseId()
                    + ", context=" + packet.getContext() + ")", null);
            return PacketSignal.HANDLED;
        }

        /**
         * Fails capture immediately when the server sends a disconnect packet
         * before all target datasets have arrived.
         */
        @Override
        public PacketSignal handle(DisconnectPacket packet) {
            fail("Server disconnected client (reason=" + packet.getReason()
                    + ", message=" + packet.getKickMessage() + ")", null);
            return PacketSignal.HANDLED;
        }

        /**
         * Fails an unfinished capture if the transport closes unexpectedly before
         * all requested targets have been captured.
         */
        @Override
        public void onDisconnect(String reason) {
            if (!resultFuture.isDone()) {
                fail("Disconnected before capture completed: " + reason, null);
            }
        }

        /**
         * Completes the capture future and closes the session once every target
         * requested in {@code config.targets()} has been received.
         */
        private void checkCompletion() {
            CapturedLoginData completed;
            synchronized (this) {
                if (!missingTargets().isEmpty()) {
                    return;
                }
                completed = new CapturedLoginData(
                        blockProperties,
                        voxelShapes,
                        trimData,
                        biomeDefinitions,
                        new ArrayList<>(observedPackets)
                );
            }
            if (resultFuture.complete(completed)) {
                closeSessionQuietly("Dump completed");
            }
        }

        /**
         * Completes the capture future exceptionally with diagnostic context and
         * closes the active session without propagating close failures.
         */
        private void fail(String message, Throwable cause) {
            String detail = message + " (protocol=" + config.codec().getProtocolVersion()
                    + ", missingTargets=" + missingTargets()
                    + ", observedPackets=" + observedPacketsSnapshot() + ")";
            var failure = cause == null
                    ? new IllegalStateException(detail)
                    : new IllegalStateException(detail, cause);
            if (resultFuture.completeExceptionally(failure)) {
                closeSessionQuietly("Dump failed");
            }
        }

        /**
         * Closes the attached session if still connected, ignoring close errors
         * because the caller already received the terminal capture outcome.
         */
        private void closeSessionQuietly(String reason) {
            var currentSession = this.session;
            if (currentSession != null && currentSession.isConnected()) {
                try {
                    currentSession.close(reason);
                } catch (Exception ignored) {
                    // Terminal capture state is already published; suppress secondary
                    // transport close errors so the original outcome is preserved.
                }
            }
        }

        /**
         * Returns the subset of configured targets that have not yet arrived.
         */
        private synchronized Set<DumpConfig.DumpTarget> missingTargets() {
            var missing = EnumSet.noneOf(DumpConfig.DumpTarget.class);
            for (var target : config.targets()) {
                boolean present = switch (target) {
                    case BLOCK_PROPERTIES -> blockProperties != null;
                    case VOXEL_SHAPES -> voxelShapes != null;
                    case TRIM_DATA -> trimData != null;
                    case BIOME_DEFINITIONS -> biomeDefinitions != null;
                };
                if (!present) {
                    missing.add(target);
                }
            }
            return missing;
        }

        /**
         * Returns a snapshot of observed packet types in arrival order for error
         * diagnostics.
         */
        private synchronized List<BedrockPacketType> observedPacketsSnapshot() {
            return new ArrayList<>(observedPackets);
        }
    }
}
