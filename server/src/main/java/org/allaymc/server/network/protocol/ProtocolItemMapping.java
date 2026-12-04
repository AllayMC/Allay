package org.allaymc.server.network.protocol;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.allaymc.api.item.type.ItemType;
import org.allaymc.api.registry.Registries;
import org.allaymc.api.utils.identifier.Identifier;

import java.util.Map;
import java.util.Objects;

/**
 * {@code ProtocolItemMapping} adapts server-baseline vanilla items to older
 * Bedrock protocols by renaming legacy identifiers and supplying fallback item
 * types for items absent in the target version. Lookups are indexed by server
 * item runtime ID so packet encoding, creative inventory filtering, and recipe
 * filtering operate in constant time without allocating identifier strings.
 *
 * <p>
 * Custom plugin items are never present in the vanilla rename or fallback maps
 * and therefore remain supported and unchanged across every protocol. The
 * shared {@link #IDENTITY} instance leaves every item supported under its
 * baseline identifier.
 */
public final class ProtocolItemMapping {

    /**
     * {@code IDENTITY} treats every registered item as supported under its
     * baseline identifier and is used by protocols matching the server baseline.
     */
    public static final ProtocolItemMapping IDENTITY = new ProtocolItemMapping(
            Int2ObjectMaps.emptyMap(),
            Int2ObjectMaps.emptyMap()
    );

    // Both maps are keyed by ItemType.getRuntimeId() after resolving string
    // identifiers against Registries.ITEMS at protocol initialization time.
    /** Map of server item runtime ID to legacy client identifier name. */
    private final Int2ObjectMap<String> renamedByRuntimeId;
    /** Map of unsupported server item runtime ID to supported fallback item type. */
    private final Int2ObjectMap<ItemType<?>> fallbackByRuntimeId;

    /**
     * Creates an immutable item mapping from pre-indexed runtime-ID maps.
     */
    ProtocolItemMapping(
            Int2ObjectMap<String> renamedByRuntimeId,
            Int2ObjectMap<ItemType<?>> fallbackByRuntimeId
    ) {
        this.renamedByRuntimeId = renamedByRuntimeId.isEmpty()
                ? Int2ObjectMaps.emptyMap()
                : Int2ObjectMaps.unmodifiable(new Int2ObjectOpenHashMap<>(renamedByRuntimeId));
        this.fallbackByRuntimeId = fallbackByRuntimeId.isEmpty()
                ? Int2ObjectMaps.emptyMap()
                : Int2ObjectMaps.unmodifiable(new Int2ObjectOpenHashMap<>(fallbackByRuntimeId));
    }

    /**
     * Resolves string-keyed rename and fallback tables against
     * {@link Registries#ITEMS} into an immutable runtime-ID-indexed mapping.
     * Unrecognized server identifiers are ignored so older mapping tables do
     * not fail if an optional item is absent, while any missing fallback target
     * throws {@code IllegalStateException}.
     */
    public static ProtocolItemMapping fromIdentifierMaps(
            Map<String, String> renamedByName,
            Map<String, String> fallbackByName
    ) {
        Objects.requireNonNull(renamedByName, "renamedByName");
        Objects.requireNonNull(fallbackByName, "fallbackByName");
        if (renamedByName.isEmpty() && fallbackByName.isEmpty()) {
            return IDENTITY;
        }

        var renamed = new Int2ObjectOpenHashMap<String>(renamedByName.size());
        for (var entry : renamedByName.entrySet()) {
            var itemType = Registries.ITEMS.get(new Identifier(entry.getKey()));
            if (itemType != null) {
                renamed.put(itemType.getRuntimeId(), entry.getValue());
            }
        }

        var fallbacks = new Int2ObjectOpenHashMap<ItemType<?>>(fallbackByName.size());
        for (var entry : fallbackByName.entrySet()) {
            var sourceType = Registries.ITEMS.get(new Identifier(entry.getKey()));
            if (sourceType == null) {
                continue;
            }
            var targetType = Registries.ITEMS.get(new Identifier(entry.getValue()));
            if (targetType == null) {
                throw new IllegalStateException(
                        "Missing fallback item type " + entry.getValue() + " for " + entry.getKey()
                );
            }
            fallbacks.put(sourceType.getRuntimeId(), targetType);
        }

        return new ProtocolItemMapping(renamed, fallbacks);
    }

    /**
     * Returns whether this mapping performs no item renames or fallbacks.
     */
    public boolean isIdentity() {
        return renamedByRuntimeId.isEmpty() && fallbackByRuntimeId.isEmpty();
    }

    /**
     * Returns whether {@code itemType} exists natively in the target protocol.
     * Custom items and renamed vanilla items return {@code true}; newly
     * introduced vanilla items present in the fallback table return
     * {@code false}.
     */
    public boolean isSupported(ItemType<?> itemType) {
        if (fallbackByRuntimeId.isEmpty()) {
            return true;
        }
        return !fallbackByRuntimeId.containsKey(itemType.getRuntimeId());
    }

    /**
     * Returns the wire identifier name advertised for {@code itemType} in the
     * target protocol, applying legacy renames when configured.
     */
    public String getNetworkIdentifier(ItemType<?> itemType) {
        if (renamedByRuntimeId.isEmpty()) {
            return itemType.getIdentifier().toString();
        }
        var renamed = renamedByRuntimeId.get(itemType.getRuntimeId());
        return renamed != null ? renamed : itemType.getIdentifier().toString();
    }

    /**
     * Returns the supported fallback {@link ItemType} for an unsupported item,
     * or {@code itemType} unchanged when it is already supported by the target
     * protocol.
     */
    public ItemType<?> resolveFallback(ItemType<?> itemType) {
        if (fallbackByRuntimeId.isEmpty()) {
            return itemType;
        }
        var fallback = fallbackByRuntimeId.get(itemType.getRuntimeId());
        return fallback != null ? fallback : itemType;
    }

    /**
     * Returns the number of renamed vanilla items in this mapping.
     */
    public int renamedCount() {
        return renamedByRuntimeId.size();
    }

    /**
     * Returns the number of downgraded fallback vanilla items in this mapping.
     */
    public int fallbackCount() {
        return fallbackByRuntimeId.size();
    }
}
