package org.allaymc.server.world.light;

import org.allaymc.server.datastruct.ChunkSectionNibbleArray;
import org.allaymc.server.world.chunk.HeightMap;

/**
 * {@code ChunkLightData} groups all lighting channel arrays and optional
 * skylight height metadata for one registered chunk so lookups retrieve every
 * channel in a single concurrent map read. All array references are final and
 * sized to the owning dimension's section count; {@code skyLightInBorder} and
 * {@code lightHeightMap} remain {@code null} when skylight is disabled.
 *
 * @author daoge_cmd
 */
final class ChunkLightData {

    // lightDampening, lightEmission, blockLight, skyLightInBorder, and
    // lightHeightMap share one chunk registration lifecycle and section
    // indexing relative to dimensionType.getMinHeight().
    /** Section-indexed block attenuation values. */
    final ChunkSectionNibbleArray[] lightDampening;
    /** Section-indexed block emission values. */
    final ChunkSectionNibbleArray[] lightEmission;
    /** Section-indexed propagated block illumination. */
    final ChunkSectionNibbleArray[] blockLight;
    /** Optional section-indexed skylight below exposed heights, or {@code null}. */
    final ChunkSectionNibbleArray[] skyLightInBorder;
    /** Optional first-exposed skylight height per column, or {@code null}. */
    final HeightMap lightHeightMap;

    /**
     * Creates a chunk light container retaining the supplied channel arrays
     * and optional skylight height map without copying. Callers populate
     * initial material data before publishing this container into the engine's
     * chunk map.
     */
    ChunkLightData(ChunkSectionNibbleArray[] lightDampening,
                   ChunkSectionNibbleArray[] lightEmission,
                   ChunkSectionNibbleArray[] blockLight,
                   ChunkSectionNibbleArray[] skyLightInBorder,
                   HeightMap lightHeightMap) {
        this.lightDampening = lightDampening;
        this.lightEmission = lightEmission;
        this.blockLight = blockLight;
        this.skyLightInBorder = skyLightInBorder;
        this.lightHeightMap = lightHeightMap;
    }

    /**
     * Resets every block-light section array to implicit zero without clearing
     * skylight border storage.
     */
    void resetBlockLight() {
        for (ChunkSectionNibbleArray array : blockLight) {
            array.reset();
        }
    }
}
