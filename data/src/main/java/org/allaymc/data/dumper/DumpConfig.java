package org.allaymc.data.dumper;

import org.allaymc.server.network.ProtocolInfo;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.v1001.Bedrock_v1001;
import org.cloudburstmc.protocol.bedrock.codec.v2168.Bedrock_v2168_hotfix4;
import org.cloudburstmc.protocol.bedrock.codec.v2169.Bedrock_v2169;
import org.cloudburstmc.protocol.bedrock.codec.v2193.Bedrock_v2193;
import org.cloudburstmc.protocol.bedrock.codec.v2225.Bedrock_v2225;
import org.cloudburstmc.protocol.bedrock.codec.v818.Bedrock_v818;
import org.cloudburstmc.protocol.bedrock.codec.v819.Bedrock_v819;
import org.cloudburstmc.protocol.bedrock.codec.v827.Bedrock_v827;
import org.cloudburstmc.protocol.bedrock.codec.v844.Bedrock_v844;
import org.cloudburstmc.protocol.bedrock.codec.v859.Bedrock_v859;
import org.cloudburstmc.protocol.bedrock.codec.v860.Bedrock_v860;
import org.cloudburstmc.protocol.bedrock.codec.v898.Bedrock_v898;
import org.cloudburstmc.protocol.bedrock.codec.v924.Bedrock_v924;
import org.cloudburstmc.protocol.bedrock.codec.v944.Bedrock_v944;
import org.cloudburstmc.protocol.bedrock.codec.v975.Bedrock_v975;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * {@code DumpConfig} holds the validated connection, codec, output, and capture
 * settings for one run of the headless BDS login dumper. All fields are
 * normalized at construction so downstream transport, authentication, and file
 * writers never need to recheck ranges or resolve CLI strings.
 *
 * <p>
 * The default output directory points to {@code data/build/bds-dump} rather
 * than {@code data/resources} so an exploratory run cannot overwrite curated
 * repository assets unless callers explicitly pass {@code --output=data/resources}.
 * Codec resolution uses a fixed table of international codecs so the tool can
 * run standalone without initializing server registries.
 *
 * @param host target server hostname or IP address
 * @param port target server UDP/HTTP port in range {@code 1..65535}
 * @param transport network transport selected for connecting to BDS
 * @param codec Bedrock protocol codec negotiated with the target server
 * @param playerName offline player name placed in the login JWT
 * @param outputDir destination directory where dumped resource files are written
 * @param targets non-empty set of login datasets to capture and write
 * @param timeout maximum duration allowed for connect, login, and packet capture
 */
public record DumpConfig(
        String host,
        int port,
        Transport transport,
        BedrockCodec codec,
        String playerName,
        Path outputDir,
        Set<DumpTarget> targets,
        Duration timeout
) {
    /** Default target host for a local Bedrock Dedicated Server instance. */
    public static final String DEFAULT_HOST = "127.0.0.1";
    /** Default target port for a local Bedrock Dedicated Server instance. */
    public static final int DEFAULT_PORT = 19132;
    /** Default offline player name used in self-signed login tokens. */
    public static final String DEFAULT_PLAYER_NAME = "AllayDumper";
    /** Default output directory outside tracked repository resources. */
    public static final Path DEFAULT_OUTPUT_DIR = Path.of("data/build/bds-dump");
    /** Default total capture timeout in seconds. */
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    // BUILTIN_CODECS indexes supported international codecs by protocol number so
    // CLI runs can choose a wire version without bootstrapping server registries.
    /** Supported international codecs indexed by protocol version number. */
    private static final Map<Integer, BedrockCodec> BUILTIN_CODECS = buildCodecMap();

    /**
     * Validates all configuration fields and copies {@code targets} into an
     * unmodifiable set. Rejects blank hosts or player names, out-of-range ports,
     * empty target sets, and non-positive timeouts so invalid states cannot reach
     * the client session.
     *
     * @throws NullPointerException if a required object parameter is {@code null}
     * @throws IllegalArgumentException if any value violates its domain constraint
     */
    public DumpConfig {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(transport, "transport");
        Objects.requireNonNull(codec, "codec");
        Objects.requireNonNull(playerName, "playerName");
        Objects.requireNonNull(outputDir, "outputDir");
        Objects.requireNonNull(targets, "targets");
        Objects.requireNonNull(timeout, "timeout");

        host = host.trim();
        if (host.isEmpty()) {
            throw new IllegalArgumentException("Host cannot be blank");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Port must be in range 1..65535, got " + port);
        }
        playerName = playerName.trim();
        if (playerName.isEmpty()) {
            throw new IllegalArgumentException("Player name cannot be blank");
        }
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("At least one dump target must be selected");
        }
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("Timeout must be positive, got " + timeout);
        }
        targets = Collections.unmodifiableSet(EnumSet.copyOf(targets));
    }

    /**
     * {@code Transport} identifies the network transport used to reach the target
     * Bedrock server.
     */
    public enum Transport {
        /** Standard RakNet UDP transport used by traditional BDS and pre-1.26.60 clients. */
        RAKNET,
        /** WebRTC NetherNet transport over HTTP/HTTPS signaling used by 1.26.60+ BDS. */
        NETHERNET;

        /**
         * Resolves a case-insensitive CLI transport name into a {@code Transport}
         * constant. Rejects unrecognized names with a message listing valid values.
         *
         * @throws IllegalArgumentException if {@code raw} does not name a supported transport
         */
        public static Transport parse(String raw) {
            Objects.requireNonNull(raw, "transport");
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "raknet" -> RAKNET;
                case "nethernet" -> NETHERNET;
                default -> throw new IllegalArgumentException(
                        "Unsupported transport '" + raw + "' (expected: raknet, nethernet)"
                );
            };
        }
    }

    /**
     * {@code DumpTarget} enumerates the vanilla login datasets that the dumper can
     * capture and serialize into Allay resource files.
     */
    public enum DumpTarget {
        /** Vanilla data-driven block definitions from {@code StartGamePacket}. */
        BLOCK_PROPERTIES("block_properties", "block_properties.nbt"),
        /** Vanilla named voxel shapes from {@code VoxelShapesPacket}. */
        VOXEL_SHAPES("voxel_shapes", "voxel_shapes.json"),
        /** Armor trim patterns and materials from {@code TrimDataPacket}. */
        TRIM_DATA("trim_data", "trim_data.json"),
        /** Stripped biome metadata from {@code BiomeDefinitionListPacket}. */
        BIOME_DEFINITIONS("biome_definitions", "biome_definitions.json");

        /** CLI selector token for this target. */
        private final String cliName;
        /** Output file name written inside the configured output directory. */
        private final String fileName;

        /**
         * Creates a dump target binding its CLI selector token to its output file
         * name.
         */
        DumpTarget(String cliName, String fileName) {
            this.cliName = cliName;
            this.fileName = fileName;
        }

        /**
         * Returns the lowercase CLI token identifying this target.
         */
        public String cliName() {
            return cliName;
        }

        /**
         * Returns the default resource file name written for this target.
         */
        public String fileName() {
            return fileName;
        }

        /**
         * Resolves a comma-separated list of target names into an immutable set.
         * Accepts {@code "all"} to select every target; rejects empty strings or
         * unknown tokens so typos fail immediately before connecting.
         *
         * @throws IllegalArgumentException if the list is empty or contains an unknown target
         */
        public static Set<DumpTarget> parseList(String raw) {
            Objects.requireNonNull(raw, "targets");
            var trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                throw new IllegalArgumentException("Targets list cannot be empty");
            }
            if ("all".equalsIgnoreCase(trimmed)) {
                return Collections.unmodifiableSet(EnumSet.allOf(DumpTarget.class));
            }
            var result = EnumSet.noneOf(DumpTarget.class);
            for (var part : trimmed.split(",")) {
                var token = part.trim().toLowerCase(Locale.ROOT);
                if (token.isEmpty()) {
                    continue;
                }
                result.add(parseSingle(token));
            }
            if (result.isEmpty()) {
                throw new IllegalArgumentException("Targets list cannot be empty");
            }
            return Collections.unmodifiableSet(result);
        }

        /**
         * Resolves one normalized target token to its enum constant.
         *
         * @throws IllegalArgumentException if no target matches {@code token}
         */
        private static DumpTarget parseSingle(String token) {
            for (var target : values()) {
                if (target.cliName.equals(token)) {
                    return target;
                }
            }
            throw new IllegalArgumentException(
                    "Unknown dump target '" + token + "' (expected: block_properties, voxel_shapes, trim_data, biome_definitions, or all)"
            );
        }
    }

    /**
     * Parses command-line arguments of the form {@code --key=value} or
     * {@code --key value} into a validated {@code DumpConfig}. Unspecified options
     * retain their built-in defaults, and unknown options or malformed numeric
     * values fail fast with {@code IllegalArgumentException}.
     *
     * <p>
     * Callers check {@link #isHelpRequested(String[])} before invoking this parser
     * if they want {@code --help} or {@code -h} to print usage without throwing.
     *
     * @param args raw CLI arguments supplied to {@code main}
     * @return validated configuration for the dumper run
     * @throws IllegalArgumentException if any option is unknown or invalid
     */
    public static DumpConfig parseArgs(String[] args) {
        Objects.requireNonNull(args, "args");
        String host = DEFAULT_HOST;
        int port = DEFAULT_PORT;
        Transport transport = Transport.RAKNET;
        BedrockCodec codec = ProtocolInfo.getLatestCodec();
        String playerName = DEFAULT_PLAYER_NAME;
        Path outputDir = DEFAULT_OUTPUT_DIR;
        Set<DumpTarget> targets = EnumSet.allOf(DumpTarget.class);
        Duration timeout = DEFAULT_TIMEOUT;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!arg.startsWith("--")) {
                throw new IllegalArgumentException("Unexpected positional argument: " + arg);
            }
            String key;
            String value;
            int eq = arg.indexOf('=');
            if (eq >= 0) {
                key = arg.substring(2, eq);
                value = arg.substring(eq + 1);
            } else {
                key = arg.substring(2);
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("Missing value for option --" + key);
                }
                value = args[++i];
            }

            switch (key) {
                case "host" -> host = value;
                case "port" -> port = parseIntOption("port", value);
                case "transport" -> transport = Transport.parse(value);
                case "protocol" -> codec = resolveCodec(parseIntOption("protocol", value));
                case "player" -> playerName = value;
                case "output" -> outputDir = Path.of(value);
                case "targets" -> targets = DumpTarget.parseList(value);
                case "timeout" -> timeout = Duration.ofSeconds(parseIntOption("timeout", value));
                default -> throw new IllegalArgumentException("Unknown option: --" + key);
            }
        }

        return new DumpConfig(host, port, transport, codec, playerName, outputDir, targets, timeout);
    }

    /**
     * Returns whether the argument array requests usage help via {@code --help}
     * or {@code -h}.
     */
    public static boolean isHelpRequested(String[] args) {
        for (var arg : args) {
            if ("--help".equals(arg) || "-h".equals(arg)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves a supported international {@code BedrockCodec} by its numeric
     * protocol version. Unknown versions fail with an error listing all supported
     * version numbers so callers can pick a valid codec.
     *
     * @throws IllegalArgumentException if no built-in codec matches {@code protocolVersion}
     */
    public static BedrockCodec resolveCodec(int protocolVersion) {
        var codec = BUILTIN_CODECS.get(protocolVersion);
        if (codec == null) {
            throw new IllegalArgumentException(
                    "Unsupported protocol version " + protocolVersion + "; supported versions: " + BUILTIN_CODECS.keySet()
            );
        }
        return codec;
    }

    /**
     * Returns human-readable CLI usage instructions listing every supported option
     * and its default value.
     */
    public static String usage() {
        return """
                Usage: BdsLoginDataDumper [options]
                  --host=<host>          Target BDS hostname or IP (default: %s)
                  --port=<port>          Target BDS port (default: %d)
                  --transport=<mode>     Transport: raknet | nethernet (default: raknet)
                  --protocol=<version>   Bedrock protocol version (default: %d)
                  --player=<name>        Offline player name (default: %s)
                  --output=<dir>         Output directory (default: %s)
                  --targets=<list>       Comma-separated targets or 'all':
                                         block_properties, voxel_shapes, trim_data, biome_definitions
                  --timeout=<seconds>    Max seconds to wait for capture (default: %d)
                  --help, -h             Print this usage help
                """.formatted(
                DEFAULT_HOST,
                DEFAULT_PORT,
                ProtocolInfo.getLatestCodec().getProtocolVersion(),
                DEFAULT_PLAYER_NAME,
                DEFAULT_OUTPUT_DIR,
                DEFAULT_TIMEOUT.toSeconds()
        );
    }

    /**
     * Parses a decimal integer option value and attaches the option name on
     * format failure.
     *
     * @throws IllegalArgumentException if {@code raw} is not a valid base-10 integer
     */
    private static int parseIntOption(String optionName, String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid integer for --" + optionName + ": " + raw, e);
        }
    }

    /**
     * Builds the ordered lookup table of built-in international Bedrock codecs
     * keyed by protocol version.
     */
    private static Map<Integer, BedrockCodec> buildCodecMap() {
        var codecs = List.of(
                Bedrock_v818.CODEC,
                Bedrock_v819.CODEC,
                Bedrock_v827.CODEC,
                Bedrock_v844.CODEC,
                Bedrock_v859.CODEC,
                Bedrock_v860.CODEC,
                Bedrock_v898.CODEC,
                Bedrock_v924.CODEC,
                Bedrock_v944.CODEC,
                Bedrock_v975.CODEC,
                Bedrock_v1001.CODEC,
                Bedrock_v2168_hotfix4.CODEC,
                Bedrock_v2169.CODEC,
                Bedrock_v2193.CODEC,
                Bedrock_v2225.CODEC
        );
        var map = new LinkedHashMap<Integer, BedrockCodec>(codecs.size());
        for (var codec : codecs) {
            map.put(codec.getProtocolVersion(), codec);
        }
        return Collections.unmodifiableMap(map);
    }
}
