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

    /** Four-byte ASCII magic header {@code "ALBM"} for binary block delta files. */
    public static final int BLOCK_MAPPING_MAGIC = 0x414C424D;
    /** Binary block delta format version supported by this loader. */
    public static final short BLOCK_MAPPING_VERSION = 1;

    /** Classpath directory prefix for bundled block hash delta artifacts. */
    private static final String BLOCK_RESOURCE_PREFIX = "protocol_mappings/blocks/";
    /** Classpath directory prefix for bundled item mapping artifacts. */
    private static final String ITEM_RESOURCE_PREFIX = "protocol_mappings/items/";

    // Cached by epoch identifier so inheriting protocols (for example v844..v924)
    // share one immutable mapping instance instead of duplicating tables.
    /** Shared cache of loaded block mappings keyed by epoch name. */
    private static final Map<String, ProtocolBlockMapping> BLOCK_CACHE = new ConcurrentHashMap<>();
    /** Shared cache of loaded item mappings keyed by epoch name. */
    private static final Map<String, ProtocolItemMapping> ITEM_CACHE = new ConcurrentHashMap<>();

    /**
     * Prevents instantiation because all loading and caching helpers are static.
     */
    private ProtocolMappingLoader() {
    }

    /**
     * Returns the cached {@link ProtocolBlockMapping} for {@code epoch}, or
     * {@link ProtocolBlockMapping#IDENTITY} when {@code epoch} is {@code null}.
     * Missing or malformed bundled resources fail fast with
     * {@code IllegalStateException}.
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
     * Missing or malformed bundled resources fail fast with
     * {@code IllegalStateException}.
     */
    public static ProtocolItemMapping loadItemMapping(String epoch) {
        if (epoch == null) {
            return ProtocolItemMapping.IDENTITY;
        }
        return ITEM_CACHE.computeIfAbsent(epoch, ProtocolMappingLoader::readItemMappingResource);
    }

    /**
     * Parses a GZIP-compressed {@code ALBM} v1 block delta stream into an
     * immutable {@link ProtocolBlockMapping}. Invalid magic bytes, unsupported
     * versions, or negative entry counts throw {@code IOException}.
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
     * Extracts a flat string map from {@code object}, returning an empty map
     * when {@code object} is {@code null}.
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
