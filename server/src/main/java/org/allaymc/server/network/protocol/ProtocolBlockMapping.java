package org.allaymc.server.network.protocol;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntMaps;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.allaymc.api.block.type.BlockState;

import java.util.Objects;

/**
 * {@code ProtocolBlockMapping} translates server-baseline block-state hashes
 * into client-compatible block-state hashes for older Bedrock protocols. Only
 * states whose wire hash differs from the server baseline occupy entries in the
 * backing table, so unchanged vanilla blocks and all custom plugin blocks pass
 * through unchanged in constant time.
 *
 * <p>
 * Instances are immutable after construction and safe to share concurrently
 * across protocols and encoding threads. The shared {@link #IDENTITY} instance
 * carries an empty map so latest-protocol encoders avoid map lookups entirely.
 */
public final class ProtocolBlockMapping {

    /**
     * {@code IDENTITY} leaves every block-state hash unchanged and is used by
     * protocols matching the server's vanilla feature baseline.
     */
    public static final ProtocolBlockMapping IDENTITY = new ProtocolBlockMapping(Int2IntMaps.EMPTY_MAP);

    /**
     * {@code overrides} holds only {@code serverHash -> clientHash} pairs where
     * the target protocol requires a different wire block-state hash.
     */
    private final Int2IntMap overrides;

    /**
     * Creates a mapping retaining an immutable defensive copy of
     * {@code overrides}. Callers may mutate the supplied map after construction
     * without affecting this mapping, while a {@code null} map throws
     * {@code NullPointerException}.
     */
    public ProtocolBlockMapping(Int2IntMap overrides) {
        Objects.requireNonNull(overrides, "overrides");
        if (overrides.isEmpty()) {
            this.overrides = Int2IntMaps.EMPTY_MAP;
        } else {
            this.overrides = Int2IntMaps.unmodifiable(new Int2IntOpenHashMap(overrides));
        }
    }

    /**
     * Returns whether this mapping performs no block-state hash translations.
     */
    public boolean isIdentity() {
        return overrides.isEmpty();
    }

    /**
     * Returns the number of overridden server block-state hashes in this
     * mapping.
     */
    public int size() {
        return overrides.size();
    }

    /**
     * Translates {@code serverBlockStateHash} to the target protocol's wire
     * block-state hash. States absent from the delta table, including unchanged
     * vanilla states and custom plugin block states, return
     * {@code serverBlockStateHash} unchanged.
     */
    public int toNetworkHash(int serverBlockStateHash) {
        if (overrides.isEmpty()) {
            return serverBlockStateHash;
        }
        return overrides.getOrDefault(serverBlockStateHash, serverBlockStateHash);
    }

    /**
     * Translates {@code blockState}'s baseline hash to the target protocol's
     * wire block-state hash.
     */
    public int toNetworkHash(BlockState blockState) {
        return toNetworkHash(blockState.blockStateHash());
    }
}
