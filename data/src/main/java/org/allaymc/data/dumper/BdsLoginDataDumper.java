package org.allaymc.data.dumper;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * {@code BdsLoginDataDumper} provides the command-line entry point for
 * capturing login-time vanilla Bedrock protocol datasets from an offline BDS
 * instance. It parses CLI arguments into a {@code DumpConfig}, runs
 * {@code HeadlessBedrockClient} to collect the requested packets, and writes
 * Allay-compatible NBT and JSON files through {@code LoginDataWriter}.
 *
 * <p>
 * Maintainers run this tool via {@code ./gradlew :data:dumpBdsLoginData} or
 * directly from an IDE whenever adopting a new Bedrock version. Running with
 * {@code --help} prints usage instructions and exits without opening any
 * network sockets.
 */
@Slf4j
public final class BdsLoginDataDumper {
    /**
     * Prevents instantiation of this CLI entry-point class.
     */
    private BdsLoginDataDumper() {
    }

    /**
     * Parses CLI options, captures requested login packets from the target
     * offline Bedrock server, and writes the resulting resource files to disk.
     * Prints usage text and returns normally when {@code --help} or {@code -h}
     * is supplied; validation, network, and I/O failures propagate to fail the
     * invoking Gradle task or process with a non-zero exit code.
     *
     * @param args CLI options formatted as {@code --key=value} or {@code --key value}
     * @throws IOException if writing any dumped resource file fails
     */
    public static void main(String[] args) throws IOException {
        if (DumpConfig.isHelpRequested(args)) {
            System.out.println(DumpConfig.usage());
            return;
        }

        DumpConfig config = DumpConfig.parseArgs(args);
        log.info(
                "Connecting to {}:{} via {} using protocol {} ({}) to dump {}",
                config.host(),
                config.port(),
                config.transport(),
                config.codec().getProtocolVersion(),
                config.codec().getMinecraftVersion(),
                config.targets()
        );

        try {
            var captured = HeadlessBedrockClient.capture(config);
            Map<DumpConfig.DumpTarget, Path> written = LoginDataWriter.writeAll(
                    captured,
                    config.outputDir(),
                    config.targets()
            );

            log.info("Dump finished. Observed {} distinct login packet types.", captured.observedPackets().size());
            for (var entry : written.entrySet()) {
                log.info("  {} -> {}", entry.getKey().cliName(), entry.getValue().toAbsolutePath());
            }
        } catch (IOException | RuntimeException e) {
            // Log through SLF4J before rethrowing so Gradle JavaExec runs surface
            // failure diagnostics even when TerminalConsole suppresses stderr.
            log.error("BDS login data dump failed: {}", e.getMessage(), e);
            throw e;
        }
    }
}
