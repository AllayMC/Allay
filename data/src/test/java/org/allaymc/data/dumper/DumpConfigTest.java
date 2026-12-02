package org.allaymc.data.dumper;

import org.allaymc.server.network.ProtocolInfo;
import org.cloudburstmc.protocol.bedrock.codec.v2193.Bedrock_v2193;
import org.cloudburstmc.protocol.bedrock.codec.v2225.Bedrock_v2225;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code DumpConfigTest} verifies CLI argument parsing, codec lookup, and
 * domain validation enforced by {@code DumpConfig}.
 */
class DumpConfigTest {
    /**
     * Verifies that parsing an empty argument array selects the documented
     * localhost RakNet defaults and latest international codec. Also ensures
     * the default output directory stays outside tracked resources and enables
     * all four dump targets.
     */
    @Test
    void parseArgsUsesSafeDefaultsWhenNoOptionsSupplied() {
        var config = DumpConfig.parseArgs(new String[0]);

        assertEquals(DumpConfig.DEFAULT_HOST, config.host());
        assertEquals(DumpConfig.DEFAULT_PORT, config.port());
        assertEquals(DumpConfig.Transport.RAKNET, config.transport());
        assertEquals(ProtocolInfo.getLatestCodec().getProtocolVersion(), config.codec().getProtocolVersion());
        assertEquals(DumpConfig.DEFAULT_PLAYER_NAME, config.playerName());
        assertEquals(DumpConfig.DEFAULT_OUTPUT_DIR, config.outputDir());
        assertEquals(EnumSet.allOf(DumpConfig.DumpTarget.class), config.targets());
        assertEquals(DumpConfig.DEFAULT_TIMEOUT, config.timeout());
    }

    /**
     * Verifies that both {@code --key=value} and split {@code --key value} CLI
     * forms populate every configuration field accurately. Covers NetherNet
     * transport selection, explicit protocol lookup, custom player names, and
     * target filtering.
     */
    @Test
    void parseArgsSupportsInlineAndSplitOptions() {
        var config = DumpConfig.parseArgs(new String[]{
                "--host=192.168.1.50",
                "--port", "19134",
                "--transport=nethernet",
                "--protocol=2193",
                "--player", "ProbeBot",
                "--output=data/resources",
                "--targets=block_properties,voxel_shapes",
                "--timeout=45"
        });

        assertEquals("192.168.1.50", config.host());
        assertEquals(19134, config.port());
        assertEquals(DumpConfig.Transport.NETHERNET, config.transport());
        assertEquals(Bedrock_v2193.CODEC, config.codec());
        assertEquals("ProbeBot", config.playerName());
        assertEquals(Path.of("data/resources"), config.outputDir());
        assertEquals(Set.of(DumpConfig.DumpTarget.BLOCK_PROPERTIES, DumpConfig.DumpTarget.VOXEL_SHAPES), config.targets());
        assertEquals(Duration.ofSeconds(45), config.timeout());
    }

    /**
     * Verifies that {@code DumpConfig.resolveCodec} maps known international
     * protocol numbers to their built-in codecs. Also confirms that unknown
     * protocol numbers fail immediately with {@code IllegalArgumentException}.
     */
    @Test
    void resolveCodecHandlesKnownAndUnknownProtocols() {
        assertEquals(Bedrock_v2193.CODEC, DumpConfig.resolveCodec(2193));
        assertEquals(Bedrock_v2225.CODEC, DumpConfig.resolveCodec(2225));
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.resolveCodec(999999));
    }

    /**
     * Verifies that invalid ports, transports, targets, timeouts, and unknown
     * flags are rejected during argument parsing. Each malformed input must
     * fail fast before any network transport is initialized.
     */
    @Test
    void parseArgsRejectsInvalidOptionValues() {
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.parseArgs(new String[]{"--port=0"}));
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.parseArgs(new String[]{"--port=70000"}));
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.parseArgs(new String[]{"--transport=tcp"}));
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.parseArgs(new String[]{"--targets=unknown"}));
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.parseArgs(new String[]{"--timeout=0"}));
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.parseArgs(new String[]{"--unknown=1"}));
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.parseArgs(new String[]{"positional"}));
        assertThrows(IllegalArgumentException.class, () -> DumpConfig.parseArgs(new String[]{"--host"}));
    }

    /**
     * Verifies that {@code --help} and {@code -h} flags trigger usage display
     * without requiring other CLI options. Also checks that the generated usage
     * text documents primary transport and target flags.
     */
    @Test
    void helpDetectionAndUsageTextWork() {
        assertTrue(DumpConfig.isHelpRequested(new String[]{"--help"}));
        assertTrue(DumpConfig.isHelpRequested(new String[]{"--host=127.0.0.1", "-h"}));
        assertFalse(DumpConfig.isHelpRequested(new String[]{"--host=127.0.0.1"}));
        assertTrue(DumpConfig.usage().contains("--transport"));
        assertTrue(DumpConfig.usage().contains("--targets"));
    }
}
