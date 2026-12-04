package org.allaymc.server.network.protocol;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.allaymc.api.utils.Utils;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * {@code ProtocolMappingLoader} loads and caches immutable cross-version
 * {@link ProtocolBlockMapping} and {@link ProtocolItemMapping} artifacts from
 * bundled {@code protocol_mappings/} resources. Caching by epoch name lets
 * protocols sharing the same vanilla palette or item set reuse a single
 * immutable table instance across the server.
 *
 * <p>
 * Binary block delta files use the GZIP-compressed {@code ALBM} v1 format:
 * four-byte magic {@link #BLOCK_MAPPING_MAGIC}, two-byte format version
 * {@link #BLOCK_MAPPING_VERSION}, four-byte entry count, and {@code count}
 * big-endian {@code (serverHash, clientHash)} integer pairs. Passing a
 * {@code null} epoch returns the shared identity mapping immediately.
 */
public final class ProtocolMappingLoader {

    /**
     * {@code BLOCK_MAPPING_MAGIC} is the four-byte ASCII magic header
     * {@code "ALBM"} checked at the start of every binary block delta file to
     * reject unrelated payloads.
     */
    public static final int BLOCK_MAPPING_MAGIC = 0x414C424D;
    /**
     * {@code BLOCK_MAPPING_VERSION} identifies the {@code ALBM} binary schema
     * version accepted by this loader; files with any other version fail fast.
     */
    public static final short BLOCK_MAPPING_VERSION = 1;

    // BLOCK_RESOURCE_PREFIX and ITEM_RESOURCE_PREFIX locate bundled epoch
    // mapping files on the server classpath under protocol_mappings/.
    /** Classpath prefix for block hash delta resources. */
    private static final String BLOCK_RESOURCE_PREFIX = "protocol_mappings/blocks/";
    /** Classpath prefix for item mapping JSON resources. */
    private static final String ITEM_RESOURCE_PREFIX = "protocol_mappings/items/";

    // BLOCK_CACHE and ITEM_CACHE store immutable mappings keyed by epoch
    // identifier so inheriting protocols (such as v844 through v924) share one
    // loaded table instead of duplicating entries in memory.
    /** Cached block mappings keyed by epoch name. */
    private static final Map<String, ProtocolBlockMapping> BLOCK_CACHE = new ConcurrentHashMap<>();
    /** Cached item mappings keyed by epoch name. */
    private static final Map<String, ProtocolItemMapping> ITEM_CACHE = new ConcurrentHashMap<>();

    /**
     * Prevents instantiation because all loading and caching helpers are static.
     */
    private ProtocolMappingLoader() {
    }

    /**
     * Returns the cached {@link ProtocolBlockMapping} for {@code epoch}, or
     * {@link ProtocolBlockMapping#IDENTITY} when {@code epoch} is {@code null}.
     * Missing, unreadable, or malformed bundled resources fail initialization
     * immediately by throwing {@code IllegalStateException}.
     */
    public static ProtocolBlockMapping loadBlockMapping(String epoch) {
        if (epoch == null) {
            return ProtocolBlockMapping.IDENTITY;
        }
        return BLOCK_CACHE.computeIfAbsent(epoch, ProtocolMappingLoader::readBlockMappingResource);
    }

    /**
     * Returns the cached {@link ProtocolItemMapping} for {@code epoch}, or
     * {@link ProtocolItemMapping#IDENTITY} when {@code epoch} is {@code null}.
     * Missing, unreadable, or malformed bundled resources fail initialization
     * immediately by throwing {@code IllegalStateException}.
     */
    public static ProtocolItemMapping loadItemMapping(String epoch) {
        if (epoch == null) {
            return ProtocolItemMapping.IDENTITY;
        }
        return ITEM_CACHE.computeIfAbsent(epoch, ProtocolMappingLoader::readItemMappingResource);
    }

    /**
     * Parses a GZIP-compressed {@code ALBM} v1 block delta stream into an
     * immutable {@link ProtocolBlockMapping} and closes the supplied stream.
     * Invalid magic bytes, unsupported format versions, negative entry counts,
     * or truncated payloads throw {@code IOException}.
     */
    static ProtocolBlockMapping loadBlockMapping(InputStream stream) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
            int magic = in.readInt();
            if (magic != BLOCK_MAPPING_MAGIC) {
                throw new IOException("Invalid block mapping magic: 0x" + Integer.toHexString(magic));
            }
            short version = in.readShort();
            if (version != BLOCK_MAPPING_VERSION) {
                throw new IOException("Unsupported block mapping version: " + version);
            }
            int count = in.readInt();
            if (count < 0) {
                throw new IOException("Negative block mapping entry count: " + count);
            }
            var map = new Int2IntOpenHashMap(count);
            for (int i = 0; i < count; i++) {
                int serverHash = in.readInt();
                int clientHash = in.readInt();
                map.put(serverHash, clientHash);
            }
            return new ProtocolBlockMapping(map);
        }
    }

    /**
     * Parses an item mapping JSON reader containing optional {@code renamed}
     * and {@code fallbacks} string maps into an immutable
     * {@link ProtocolItemMapping} indexed against {@code Registries.ITEMS}.
     * Callers retain ownership of closing {@code reader}; missing fallback
     * targets throw {@code IllegalStateException}.
     */
    static ProtocolItemMapping loadItemMapping(Reader reader) {
        var root = JsonParser.parseReader(reader).getAsJsonObject();
        var renamed = parseStringMap(root.getAsJsonObject("renamed"));
        var fallbacks = parseStringMap(root.getAsJsonObject("fallbacks"));
        return ProtocolItemMapping.fromIdentifierMaps(renamed, fallbacks);
    }

    /**
     * Reads and parses the bundled block delta resource for {@code epoch}.
     */
    private static ProtocolBlockMapping readBlockMappingResource(String epoch) {
        String resource = BLOCK_RESOURCE_PREFIX + epoch + ".bin.gz";
        try (var stream = Utils.getResource(resource)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled block mapping resource: " + resource);
            }
            return loadBlockMapping(stream);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load block mapping resource: " + resource, e);
        }
    }

    /**
     * Reads and parses the bundled item mapping JSON resource for {@code epoch}.
     */
    private static ProtocolItemMapping readItemMappingResource(String epoch) {
        String resource = ITEM_RESOURCE_PREFIX + epoch + ".json";
        try (var stream = Utils.getResource(resource)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled item mapping resource: " + resource);
            }
            try (var reader = new InputStreamReader(new BufferedInputStream(stream), StandardCharsets.UTF_8)) {
                return loadItemMapping(reader);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load item mapping resource: " + resource, e);
        }
    }

    /**
     * Extracts a flat string map from {@code object} in JSON member order.
     * When {@code object} is {@code null} or empty, this helper returns an
     * empty unmodifiable map rather than throwing.
     */
    private static Map<String, String> parseStringMap(JsonObject object) {
        if (object == null || object.isEmpty()) {
            return Map.of();
        }
        var map = new LinkedHashMap<String, String>(object.size());
        for (var entry : object.entrySet()) {
            map.put(entry.getKey(), entry.getValue().getAsString());
        }
        return map;
    }
}
