package org.allaymc.data.dumper;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioDatagramChannel;
import org.cloudburstmc.math.vector.Vector2f;
import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.math.vector.Vector3i;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.netty.channel.raknet.RakChannelFactory;
import org.cloudburstmc.netty.channel.raknet.config.RakChannelOption;
import org.cloudburstmc.protocol.bedrock.BedrockPong;
import org.cloudburstmc.protocol.bedrock.BedrockServerSession;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.v2193.Bedrock_v2193;
import org.cloudburstmc.protocol.bedrock.data.AuthoritativeMovementMode;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;
import org.cloudburstmc.protocol.bedrock.data.ChatRestrictionLevel;
import org.cloudburstmc.protocol.bedrock.data.EduSharedUriResource;
import org.cloudburstmc.protocol.bedrock.data.GamePublishSetting;
import org.cloudburstmc.protocol.bedrock.data.GameType;
import org.cloudburstmc.protocol.bedrock.data.NetworkPermissions;
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm;
import org.cloudburstmc.protocol.bedrock.data.PlayerPermission;
import org.cloudburstmc.protocol.bedrock.data.SerializableVoxelShape;
import org.cloudburstmc.protocol.bedrock.data.SpawnBiomeType;
import org.cloudburstmc.protocol.bedrock.data.TrimMaterial;
import org.cloudburstmc.protocol.bedrock.data.TrimPattern;
import org.cloudburstmc.protocol.bedrock.data.WorldType;
import org.cloudburstmc.protocol.bedrock.data.biome.BiomeDefinitionData;
import org.cloudburstmc.protocol.bedrock.data.biome.BiomeDefinitions;
import org.cloudburstmc.protocol.bedrock.netty.initializer.BedrockServerInitializer;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacketHandler;
import org.cloudburstmc.protocol.bedrock.packet.BiomeDefinitionListPacket;
import org.cloudburstmc.protocol.bedrock.packet.DisconnectPacket;
import org.cloudburstmc.protocol.bedrock.packet.LoginPacket;
import org.cloudburstmc.protocol.bedrock.packet.NetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.PacketSignal;
import org.cloudburstmc.protocol.bedrock.packet.PlayStatusPacket;
import org.cloudburstmc.protocol.bedrock.packet.RequestNetworkSettingsPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackClientResponsePacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePackStackPacket;
import org.cloudburstmc.protocol.bedrock.packet.ResourcePacksInfoPacket;
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket;
import org.cloudburstmc.protocol.bedrock.packet.TrimDataPacket;
import org.cloudburstmc.protocol.bedrock.packet.VoxelShapesPacket;
import org.cloudburstmc.protocol.bedrock.util.OptionalBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code HeadlessBedrockClientTest} verifies end-to-end RakNet login capture
 * against an in-process mock Bedrock server covering full dataset capture,
 * server disconnect handling, and missing-target timeout diagnostics.
 */
class HeadlessBedrockClientTest {
    /**
     * Verifies that {@code HeadlessBedrockClient.capture} completes a full
     * unencrypted RakNet login handshake and captures all four vanilla
     * datasets. Also checks that {@code LoginDataWriter.writeAll} persists all
     * four output files cleanly.
     */
    @Test
    void capturesAllTargetsOverUnencryptedRakNet(@TempDir Path tempDir) throws Exception {
        try (var mockServer = MockBedrockServer.start(Bedrock_v2193.CODEC, false, false)) {
            var config = new DumpConfig(
                    "127.0.0.1",
                    mockServer.port(),
                    DumpConfig.Transport.RAKNET,
                    Bedrock_v2193.CODEC,
                    "TestDumper",
                    tempDir,
                    EnumSet.allOf(DumpConfig.DumpTarget.class),
                    Duration.ofSeconds(15)
            );

            var captured = HeadlessBedrockClient.capture(config);
            assertNotNull(captured.blockProperties());
            assertEquals(1, captured.blockProperties().size());
            assertEquals("minecraft:white_wool_slab", captured.blockProperties().getFirst().name());
            assertNotNull(captured.voxelShapes());
            assertEquals(1, captured.voxelShapes().shapes().size());
            assertEquals(0, captured.voxelShapes().nameMap().get("minecraft:unit_cube"));
            assertNotNull(captured.trimData());
            assertEquals(1, captured.trimData().patterns().size());
            assertEquals(1, captured.trimData().materials().size());
            assertNotNull(captured.biomeDefinitions());
            assertTrue(captured.biomeDefinitions().definitions().containsKey("minecraft:plains"));

            var written = LoginDataWriter.writeAll(captured, tempDir, config.targets());
            assertEquals(4, written.size());
            for (var file : written.values()) {
                assertTrue(Files.exists(file), "Missing output file " + file);
            }
        }
    }

    /**
     * Verifies that {@code HeadlessBedrockClient.capture} fails immediately
     * when the server disconnects the client during login. Ensures the raised
     * exception preserves the server kick message instead of waiting for a
     * timeout.
     */
    @Test
    void failsImmediatelyOnServerDisconnect(@TempDir Path tempDir) throws Exception {
        try (var mockServer = MockBedrockServer.start(Bedrock_v2193.CODEC, true, false)) {
            var config = new DumpConfig(
                    "127.0.0.1",
                    mockServer.port(),
                    DumpConfig.Transport.RAKNET,
                    Bedrock_v2193.CODEC,
                    "TestDumper",
                    tempDir,
                    EnumSet.of(DumpConfig.DumpTarget.BLOCK_PROPERTIES),
                    Duration.ofSeconds(15)
            );

            var exception = assertThrows(IllegalStateException.class, () -> HeadlessBedrockClient.capture(config));
            assertTrue(exception.getMessage().contains("Mock server rejected login"), exception.getMessage());
        }
    }

    /**
     * Verifies that {@code HeadlessBedrockClient.capture} times out cleanly
     * when the server omits a requested login packet. Confirms the error
     * message lists both missing targets and packets already observed.
     */
    @Test
    void reportsMissingTargetsWhenCaptureTimesOut(@TempDir Path tempDir) throws Exception {
        try (var mockServer = MockBedrockServer.start(Bedrock_v2193.CODEC, false, true)) {
            var config = new DumpConfig(
                    "127.0.0.1",
                    mockServer.port(),
                    DumpConfig.Transport.RAKNET,
                    Bedrock_v2193.CODEC,
                    "TestDumper",
                    tempDir,
                    EnumSet.of(DumpConfig.DumpTarget.BLOCK_PROPERTIES, DumpConfig.DumpTarget.TRIM_DATA),
                    Duration.ofSeconds(2)
            );

            var exception = assertThrows(IllegalStateException.class, () -> HeadlessBedrockClient.capture(config));
            assertTrue(exception.getMessage().contains("Timed out"), exception.getMessage());
            assertTrue(exception.getMessage().contains("TRIM_DATA"), exception.getMessage());
            assertTrue(exception.getMessage().contains("START_GAME"), exception.getMessage());
        }
    }

    /**
     * {@code MockBedrockServer} hosts a minimal in-process RakNet server on an
     * ephemeral localhost port that replies with deterministic login packets for
     * end-to-end headless client tests.
     */
    private static final class MockBedrockServer implements AutoCloseable {
        /** Netty event-loop group serving the mock RakNet listener. */
        private final EventLoopGroup group;
        /** Bound localhost UDP server channel. */
        private final Channel channel;
        /** Ephemeral UDP port assigned by the operating system. */
        private final int port;

        /**
         * Stores the started server channel, worker group, and bound port.
         */
        private MockBedrockServer(EventLoopGroup group, Channel channel, int port) {
            this.group = group;
            this.channel = channel;
            this.port = port;
        }

        /**
         * Starts a mock RakNet Bedrock server bound to {@code 127.0.0.1:0} using
         * the specified codec and handshake behavior.
         */
        private static MockBedrockServer start(BedrockCodec codec, boolean disconnectOnLogin, boolean omitTrimData) {
            var threadFactory = new ThreadFactoryBuilder().setNameFormat("Mock BDS #%d").setDaemon(true).build();
            var group = new MultiThreadIoEventLoopGroup(1, threadFactory, NioIoHandler.newFactory());
            var pong = new BedrockPong()
                    .edition("MCPE")
                    .motd("Mock BDS")
                    .subMotd("Test")
                    .playerCount(0)
                    .maximumPlayerCount(10)
                    .protocolVersion(codec.getProtocolVersion())
                    .version(codec.getMinecraftVersion())
                    .gameType("Survival");

            var channel = new ServerBootstrap()
                    .group(group)
                    .channelFactory(RakChannelFactory.server(NioDatagramChannel.class))
                    .option(RakChannelOption.RAK_ADVERTISEMENT, pong.toByteBuf())
                    .childHandler(new BedrockServerInitializer() {
                        @Override
                        protected void initSession(BedrockServerSession session) {
                            session.setCodec(codec);
                            session.setPacketHandler(new MockSessionHandler(session, codec, disconnectOnLogin, omitTrimData));
                        }
                    })
                    .bind(new InetSocketAddress("127.0.0.1", 0))
                    .syncUninterruptibly()
                    .channel();
            int port = ((InetSocketAddress) channel.localAddress()).getPort();
            return new MockBedrockServer(group, channel, port);
        }

        /**
         * Returns the ephemeral UDP port bound by this mock server.
         */
        private int port() {
            return port;
        }

        /**
         * Closes the mock server channel and shuts down its Netty event loop.
         */
        @Override
        public void close() {
            try {
                channel.close().awaitUninterruptibly(2, TimeUnit.SECONDS);
            } finally {
                group.shutdownGracefully(0, 1, TimeUnit.SECONDS).awaitUninterruptibly(2, TimeUnit.SECONDS);
            }
        }
    }

    /**
     * {@code MockSessionHandler} drives the server half of the Bedrock login and
     * resource-pack flow and emits deterministic sample join datasets.
     */
    private static final class MockSessionHandler implements BedrockPacketHandler {
        /** Server session connected to the headless client under test. */
        private final BedrockServerSession session;
        /** Protocol codec selected for this mock server session. */
        private final BedrockCodec codec;
        /** Whether the server disconnects immediately upon receiving login. */
        private final boolean disconnectOnLogin;
        /** Whether the server omits {@code TrimDataPacket} to exercise timeout reporting. */
        private final boolean omitTrimData;

        /**
         * Creates a mock session handler bound to {@code session}.
         */
        private MockSessionHandler(
                BedrockServerSession session,
                BedrockCodec codec,
                boolean disconnectOnLogin,
                boolean omitTrimData
        ) {
            this.session = session;
            this.codec = codec;
            this.disconnectOnLogin = disconnectOnLogin;
            this.omitTrimData = omitTrimData;
        }

        /**
         * Responds to {@code RequestNetworkSettingsPacket} with ZLIB compression.
         */
        @Override
        public PacketSignal handle(RequestNetworkSettingsPacket packet) {
            var response = new NetworkSettingsPacket();
            response.setCompressionThreshold(1);
            response.setCompressionAlgorithm(PacketCompressionAlgorithm.ZLIB);
            session.sendPacketImmediately(response);
            session.setCompression(PacketCompressionAlgorithm.ZLIB);
            return PacketSignal.HANDLED;
        }

        /**
         * Handles {@code LoginPacket} by either disconnecting or advancing
         * straight to {@code LOGIN_SUCCESS}.
         */
        @Override
        public PacketSignal handle(LoginPacket packet) {
            if (disconnectOnLogin) {
                var disconnect = new DisconnectPacket();
                disconnect.setKickMessage("Mock server rejected login");
                session.sendPacketImmediately(disconnect);
                return PacketSignal.HANDLED;
            }
            sendLoginSuccessAndResourcePackInfo();
            return PacketSignal.HANDLED;
        }

        /**
         * Advances the resource-pack handshake and emits the join dataset burst
         * once the client reports {@code COMPLETED}.
         */
        @Override
        public PacketSignal handle(ResourcePackClientResponsePacket packet) {
            if (packet.getStatus() == ResourcePackClientResponsePacket.Status.HAVE_ALL_PACKS) {
                var stack = new ResourcePackStackPacket();
                stack.setGameVersion(codec.getMinecraftVersion());
                session.sendPacketImmediately(stack);
            } else if (packet.getStatus() == ResourcePackClientResponsePacket.Status.COMPLETED) {
                sendJoinDatasets();
            }
            return PacketSignal.HANDLED;
        }

        /**
         * Sends {@code PlayStatus(LOGIN_SUCCESS)} followed by an empty
         * {@code ResourcePacksInfoPacket}.
         */
        private void sendLoginSuccessAndResourcePackInfo() {
            var playStatus = new PlayStatusPacket();
            playStatus.setStatus(PlayStatusPacket.Status.LOGIN_SUCCESS);
            session.sendPacketImmediately(playStatus);

            var packsInfo = new ResourcePacksInfoPacket();
            packsInfo.setWorldTemplateId(new UUID(0, 0));
            packsInfo.setWorldTemplateVersion("");
            session.sendPacketImmediately(packsInfo);
        }

        /**
         * Emits sample {@code VoxelShapesPacket}, {@code StartGamePacket},
         * {@code BiomeDefinitionListPacket}, and optionally {@code TrimDataPacket}.
         */
        private void sendJoinDatasets() {
            var voxelShapes = new VoxelShapesPacket();
            voxelShapes.setShapes(List.of(new SerializableVoxelShape(
                    new SerializableVoxelShape.SerializableCells((short) 1, (short) 1, (short) 1, List.of((short) 1)),
                    List.of(0.0f, 1.0f),
                    List.of(0.0f, 1.0f),
                    List.of(0.0f, 1.0f)
            )));
            voxelShapes.setNameMap(Map.of("minecraft:unit_cube", 0));
            voxelShapes.setCustomShapeCount(0);
            session.sendPacketImmediately(voxelShapes);

            session.sendPacketImmediately(buildStartGamePacket());

            var biomePacket = new BiomeDefinitionListPacket();
            biomePacket.setBiomes(new BiomeDefinitions(Map.of(
                    "minecraft:plains",
                    new BiomeDefinitionData(
                            null, 0.8f, 0.4f, 0f, 0f, 0f, 0f, 0f, 0.125f, 0.05f,
                            new Color(68, 175, 245, 255), true, List.of("plains", "overworld"), null
                    )
            )));
            session.sendPacketImmediately(biomePacket);

            if (!omitTrimData) {
                var trimPacket = new TrimDataPacket();
                trimPacket.getPatterns().add(new TrimPattern("minecraft:ward_armor_trim_smithing_template", "ward"));
                trimPacket.getMaterials().add(new TrimMaterial("quartz", "§h", "minecraft:quartz"));
                session.sendPacketImmediately(trimPacket);
            }
        }

        /**
         * Builds a minimal valid {@code StartGamePacket} carrying one sample
         * data-driven block property entry for v2193 serialization.
         */
        private StartGamePacket buildStartGamePacket() {
            var packet = new StartGamePacket();
            packet.setUniqueEntityId(1L);
            packet.setRuntimeEntityId(1L);
            packet.setPlayerGameType(GameType.SURVIVAL);
            packet.setPlayerPosition(Vector3f.from(0, 64, 0));
            packet.setRotation(Vector2f.ZERO);
            packet.setSeed(0L);
            packet.setSpawnBiomeType(SpawnBiomeType.DEFAULT);
            packet.setCustomBiomeName("plains");
            packet.setDimensionId(0);
            packet.setGeneratorId(1);
            packet.setLevelGameType(GameType.SURVIVAL);
            packet.setDifficulty(1);
            packet.setDefaultSpawn(Vector3i.from(0, 64, 0));
            packet.setEditorWorldType(WorldType.NON_EDITOR);
            packet.setEducationProductionId("");
            packet.setXblBroadcastMode(GamePublishSetting.PUBLIC);
            packet.setPlatformBroadcastMode(GamePublishSetting.PUBLIC);
            packet.setDefaultPlayerPermission(PlayerPermission.MEMBER);
            packet.setVanillaVersion(codec.getMinecraftVersion());
            packet.setEduSharedUriResource(EduSharedUriResource.EMPTY);
            packet.setForceExperimentalGameplay(OptionalBoolean.empty());
            packet.setChatRestrictionLevel(ChatRestrictionLevel.NONE);
            packet.setLevelId("mock");
            packet.setLevelName("Mock Level");
            packet.setPremiumWorldTemplateId("");
            packet.setMultiplayerCorrelationId("");
            packet.setServerEngine("MockBDS");
            packet.setPlayerPropertyData(NbtMap.EMPTY);
            packet.setWorldTemplateId(new UUID(0, 0));
            packet.setAuthoritativeMovementMode(AuthoritativeMovementMode.SERVER_WITH_REWIND);
            packet.setNetworkPermissions(NetworkPermissions.DEFAULT);
            packet.setServerId("");
            packet.setWorldId("");
            packet.setScenarioId("");
            packet.setOwnerId("");
            packet.getBlockProperties().add(new BlockPropertyData(
                    "minecraft:white_wool_slab",
                    NbtMap.builder().putBoolean("is_double", false).build()
            ));
            return packet;
        }
    }
}
