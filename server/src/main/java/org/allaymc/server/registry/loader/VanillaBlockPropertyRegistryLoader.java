package org.allaymc.server.registry.loader;

import org.allaymc.api.registry.RegistryLoader;
import org.allaymc.api.utils.Utils;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtUtils;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * {@code VanillaBlockPropertyRegistryLoader} reads vanilla data-driven block
 * definitions from the bundled {@code block_properties.nbt} resource and wraps
 * each entry as a {@code BlockPropertyData} keyed by its block identifier.
 * Preserving exact NBT scalar types such as {@code TAG_Byte} and
 * {@code TAG_Float} is required because v2193+ Bedrock clients parse those
 * vanilla definitions from {@code StartGamePacket} to resolve geometry and
 * material instances for data-driven blocks.
 *
 * <p>
 * Entries are retained in a {@code LinkedHashMap} so the source NBT iteration
 * order stays deterministic across runs while protocol initialization overlays
 * custom block definitions with matching identifiers. Any missing resource,
 * decompression failure, or malformed compound entry aborts bootstrap via
 * {@code AssertionError} rather than advertising an incomplete block catalog.
 */
public class VanillaBlockPropertyRegistryLoader implements RegistryLoader<Void, Map<String, BlockPropertyData>> {
    /** Bundled GZIP-compressed big-endian NBT resource name containing vanilla data-driven blocks. */
    private static final String RESOURCE_NAME = "block_properties.nbt";

    /**
     * Loads the bundled {@code block_properties.nbt} resource into an ordered
     * mutable map keyed by block identifier. Resource, decompression, or schema
     * failures abort loading with {@code AssertionError}.
     *
     * @throws AssertionError if {@code block_properties.nbt} cannot be read or contains invalid entries
     */
    @Override
    public Map<String, BlockPropertyData> load(Void unused) {
        try (var stream = Utils.getResource(RESOURCE_NAME)) {
            return loadFromStream(stream);
        } catch (Exception e) {
            throw new AssertionError("Failed to load " + RESOURCE_NAME, e);
        }
    }

    /**
     * Reads GZIP-compressed big-endian NBT from {@code stream} and builds an
     * ordered map of vanilla {@code BlockPropertyData} entries keyed by block
     * identifier. Rejects a {@code null} stream, a non-compound root tag, blank
     * block names, or non-compound entry payloads.
     *
     * @param stream input stream supplying GZIP-compressed big-endian NBT data
     * @return mutable map preserving NBT entry order from block identifier to property data
     * @throws IOException if GZIP decompression or NBT decoding fails
     * @throws IllegalArgumentException if the root tag or any block entry has an unexpected type
     */
    public static Map<String, BlockPropertyData> loadFromStream(InputStream stream) throws IOException {
        Objects.requireNonNull(stream, "stream");
        try (var reader = NbtUtils.createGZIPReader(new BufferedInputStream(stream))) {
            Object rootTag = reader.readTag();
            if (!(rootTag instanceof NbtMap root)) {
                throw new IllegalArgumentException(
                        "Expected compound root tag in " + RESOURCE_NAME + ", got "
                                + (rootTag == null ? "null" : rootTag.getClass().getSimpleName())
                );
            }
            var result = new LinkedHashMap<String, BlockPropertyData>(root.size());
            for (var entry : root.entrySet()) {
                String blockName = entry.getKey();
                if (blockName == null || blockName.isBlank()) {
                    throw new IllegalArgumentException("Blank block identifier in " + RESOURCE_NAME);
                }
                if (!(entry.getValue() instanceof NbtMap properties)) {
                    throw new IllegalArgumentException(
                            "Expected compound properties for '" + blockName + "' in " + RESOURCE_NAME
                    );
                }
                result.put(blockName, new BlockPropertyData(blockName, properties));
            }
            return result;
        }
    }
}
