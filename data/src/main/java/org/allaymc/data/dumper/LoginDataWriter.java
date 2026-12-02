package org.allaymc.data.dumper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import org.allaymc.data.Utils;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtUtils;
import org.cloudburstmc.protocol.bedrock.data.BlockPropertyData;
import org.cloudburstmc.protocol.bedrock.data.SerializableVoxelShape;
import org.cloudburstmc.protocol.bedrock.data.TrimMaterial;
import org.cloudburstmc.protocol.bedrock.data.TrimPattern;
import org.cloudburstmc.protocol.bedrock.data.biome.BiomeDefinitionData;
import org.cloudburstmc.protocol.bedrock.data.biome.BiomeDefinitions;

import java.awt.Color;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * {@code LoginDataWriter} serializes captured Bedrock login payloads into the
 * structured NBT and JSON resource formats consumed by Allay. Each target
 * format preserves the exact wire semantics needed by its downstream loader
 * while keeping JSON outputs deterministic and diff-friendly.
 *
 * <p>
 * Vanilla data-driven block properties are written verbatim as GZIP-compressed
 * big-endian NBT rather than JSON because Bedrock clients rely on exact NBT
 * scalar types such as {@code TAG_Byte} and {@code TAG_Float}. Voxel shapes are
 * written as structured JSON instead of raw wire bytes so future packet field
 * additions do not invalidate stored assets. Trim data and stripped biome
 * definitions match the exact schemas expected by Allay's existing registry
 * loaders.
 */
public final class LoginDataWriter {
    /** Pretty-printing JSON serializer preserving explicit {@code null} fields. */
    private static final Gson PRETTY_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .disableHtmlEscaping()
            .create();

    /**
     * Prevents instantiation of this stateless serialization helper.
     */
    private LoginDataWriter() {
    }

    /**
     * Writes every selected target present in {@code captured} into
     * {@code outputDir}, creating the output directory when absent. Returns the
     * ordered map of written targets and their destination paths; fails if a
     * requested target was not captured by the session.
     *
     * @param captured login datasets captured from the target server
     * @param outputDir destination directory where resource files are written
     * @param targets selected targets to serialize
     * @return map from each written target to its resulting file path
     * @throws IOException if directory creation or file writing fails
     * @throws IllegalStateException if a selected target has no captured payload
     */
    public static Map<DumpConfig.DumpTarget, Path> writeAll(
            HeadlessBedrockClient.CapturedLoginData captured,
            Path outputDir,
            Set<DumpConfig.DumpTarget> targets
    ) throws IOException {
        Objects.requireNonNull(captured, "captured");
        Objects.requireNonNull(outputDir, "outputDir");
        Objects.requireNonNull(targets, "targets");

        Files.createDirectories(outputDir);
        var written = new LinkedHashMap<DumpConfig.DumpTarget, Path>();

        for (var target : DumpConfig.DumpTarget.values()) {
            if (!targets.contains(target)) {
                continue;
            }
            Path destination = outputDir.resolve(target.fileName());
            switch (target) {
                case BLOCK_PROPERTIES -> {
                    var blockProperties = captured.blockProperties();
                    if (blockProperties == null) {
                        throw new IllegalStateException("Missing captured StartGame block properties");
                    }
                    writeBlockProperties(blockProperties, destination);
                }
                case VOXEL_SHAPES -> {
                    var voxelShapes = captured.voxelShapes();
                    if (voxelShapes == null) {
                        throw new IllegalStateException("Missing captured VoxelShapes payload");
                    }
                    writeVoxelShapes(voxelShapes.shapes(), voxelShapes.nameMap(), destination);
                }
                case TRIM_DATA -> {
                    var trimData = captured.trimData();
                    if (trimData == null) {
                        throw new IllegalStateException("Missing captured TrimData payload");
                    }
                    writeTrimData(trimData.patterns(), trimData.materials(), destination);
                }
                case BIOME_DEFINITIONS -> {
                    var biomes = captured.biomeDefinitions();
                    if (biomes == null) {
                        throw new IllegalStateException("Missing captured BiomeDefinitionList payload");
                    }
                    writeBiomeDefinitions(biomes, destination);
                }
            }
            written.put(target, destination);
        }
        return written;
    }

    /**
     * Writes vanilla data-driven block definitions into a GZIP-compressed NBT
     * compound keyed by block identifier while preserving source iteration order.
     * Writes through a sibling temporary file before moving into place so an I/O
     * failure during compression cannot leave a truncated target file behind.
     *
     * @param blockProperties block property entries from {@code StartGamePacket}
     * @param path destination {@code .nbt} file path
     * @throws IOException if the temporary file cannot be written or moved
     */
    public static void writeBlockProperties(List<BlockPropertyData> blockProperties, Path path) throws IOException {
        Objects.requireNonNull(blockProperties, "blockProperties");
        Objects.requireNonNull(path, "path");

        var root = NbtMap.builder();
        for (var entry : blockProperties) {
            root.putCompound(entry.name(), entry.properties());
        }

        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tempFile = Files.createTempFile(parent, path.getFileName().toString(), ".tmp");
        try {
            try (var writer = NbtUtils.createGZIPWriter(new BufferedOutputStream(Files.newOutputStream(tempFile)))) {
                writer.writeTag(root.build());
            }
            // Replace the target only after the GZIP stream closes cleanly so a
            // mid-write failure never leaves a corrupt NBT archive in place.
            Files.move(tempFile, path, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            // Remove the staged temporary archive on failure so retries do not
            // accumulate orphaned partial files inside the output directory.
            Files.deleteIfExists(tempFile);
            throw e;
        }
    }

    /**
     * Writes voxel shapes and their name-to-index map as structured CRLF JSON.
     * Shape indices remain in their original list order because {@code nameMap}
     * references positions in {@code shapes}, while {@code nameMap} entries are
     * sorted by name for deterministic diffs across version updates.
     *
     * @param shapes ordered voxel shape list from {@code VoxelShapesPacket}
     * @param nameMap mapping from shape identifier to index in {@code shapes}
     * @param path destination {@code .json} file path
     * @throws IOException if the target file cannot be written
     */
    public static void writeVoxelShapes(
            List<SerializableVoxelShape> shapes,
            Map<String, Integer> nameMap,
            Path path
    ) throws IOException {
        Objects.requireNonNull(shapes, "shapes");
        Objects.requireNonNull(nameMap, "nameMap");
        Objects.requireNonNull(path, "path");

        var root = new JsonObject();
        var shapesArray = new JsonArray();
        for (var shape : shapes) {
            var shapeObj = new JsonObject();
            var cellsObj = new JsonObject();
            cellsObj.addProperty("xSize", shape.cells().xSize());
            cellsObj.addProperty("ySize", shape.cells().ySize());
            cellsObj.addProperty("zSize", shape.cells().zSize());
            var storageArray = new JsonArray();
            for (short cell : shape.cells().storage()) {
                storageArray.add(cell);
            }
            cellsObj.add("storage", storageArray);
            shapeObj.add("cells", cellsObj);
            shapeObj.add("xCoordinates", toFloatJsonArray(shape.xCoordinates()));
            shapeObj.add("yCoordinates", toFloatJsonArray(shape.yCoordinates()));
            shapeObj.add("zCoordinates", toFloatJsonArray(shape.zCoordinates()));
            shapesArray.add(shapeObj);
        }
        root.add("shapes", shapesArray);

        var nameMapObj = new JsonObject();
        new TreeMap<>(nameMap).forEach(nameMapObj::addProperty);
        root.add("nameMap", nameMapObj);

        writeFormattedJson(path, root);
    }

    /**
     * Writes armor trim patterns and materials in the exact JSON layout consumed
     * by {@code TrimPatternRegistryLoader} and {@code TrimMaterialRegistryLoader}.
     * Preserves the server-advertised ordering of both lists.
     *
     * @param patterns armor trim patterns from {@code TrimDataPacket}
     * @param materials armor trim materials from {@code TrimDataPacket}
     * @param path destination {@code .json} file path
     * @throws IOException if the target file cannot be written
     */
    public static void writeTrimData(
            List<TrimPattern> patterns,
            List<TrimMaterial> materials,
            Path path
    ) throws IOException {
        Objects.requireNonNull(patterns, "patterns");
        Objects.requireNonNull(materials, "materials");
        Objects.requireNonNull(path, "path");

        var root = new JsonObject();
        var patternsArray = new JsonArray();
        for (var pattern : patterns) {
            var obj = new JsonObject();
            obj.addProperty("itemName", pattern.itemName());
            obj.addProperty("patternId", pattern.patternId());
            patternsArray.add(obj);
        }
        root.add("patterns", patternsArray);

        var materialsArray = new JsonArray();
        for (var material : materials) {
            var obj = new JsonObject();
            obj.addProperty("materialId", material.materialId());
            obj.addProperty("color", material.color());
            obj.addProperty("itemName", material.itemName());
            materialsArray.add(obj);
        }
        root.add("materials", materialsArray);

        writeFormattedJson(path, root);
    }

    /**
     * Writes structured biome definitions in the stripped format consumed by
     * {@code BiomeDataRegistryLoader}. Unwraps indexed tag lists to plain strings,
     * expands ARGB map water colors to {@code {a, r, g, b}} objects, and sets
     * {@code chunkGenData} to {@code null} to match Allay's bundled schema.
     *
     * @param biomeDefinitions structured definitions from {@code BiomeDefinitionListPacket}
     * @param path destination {@code .json} file path
     * @throws IOException if the target file cannot be written
     */
    public static void writeBiomeDefinitions(BiomeDefinitions biomeDefinitions, Path path) throws IOException {
        Objects.requireNonNull(biomeDefinitions, "biomeDefinitions");
        Objects.requireNonNull(path, "path");

        var root = new JsonObject();
        var entries = new ArrayList<>(biomeDefinitions.definitions().entrySet());
        entries.sort(Comparator.comparing(Map.Entry::getKey));

        for (var entry : entries) {
            root.add(entry.getKey(), encodeBiomeDefinition(entry.getValue()));
        }

        writeFormattedJson(path, root);
    }

    /**
     * Encodes one protocol {@code BiomeDefinitionData} entry into the JSON object
     * schema expected by {@code BiomeDataRegistryLoader}.
     */
    private static JsonObject encodeBiomeDefinition(BiomeDefinitionData data) {
        var obj = new JsonObject();
        if (data.id() == null) {
            obj.add("id", JsonNull.INSTANCE);
        } else {
            obj.addProperty("id", data.id());
        }
        obj.addProperty("temperature", data.temperature());
        obj.addProperty("downfall", data.downfall());
        obj.addProperty("redSporeDensity", data.redSporeDensity());
        obj.addProperty("blueSporeDensity", data.blueSporeDensity());
        obj.addProperty("ashDensity", data.ashDensity());
        obj.addProperty("whiteAshDensity", data.whiteAshDensity());
        obj.addProperty("foliageSnow", data.foliageSnow());
        obj.addProperty("depth", data.depth());
        obj.addProperty("scale", data.scale());
        obj.add("mapWaterColor", encodeColor(data.mapWaterColor()));
        obj.addProperty("rain", data.rain());

        var tagsArray = new JsonArray();
        if (data.tags() != null && data.tags().get() != null) {
            for (var tag : data.tags().get()) {
                tagsArray.add(tag);
            }
        }
        obj.add("tags", tagsArray);
        // Strip server-side chunk generation data to match Allay's runtime
        // biome_definitions.json schema consumed by BiomeDataRegistryLoader.
        obj.add("chunkGenData", JsonNull.INSTANCE);
        return obj;
    }

    /**
     * Converts a {@code Color} into the {@code {a, r, g, b}} JSON object format
     * parsed by {@code BiomeDataRegistryLoader}.
     */
    private static JsonObject encodeColor(Color color) {
        var obj = new JsonObject();
        obj.addProperty("a", color.getAlpha());
        obj.addProperty("r", color.getRed());
        obj.addProperty("g", color.getGreen());
        obj.addProperty("b", color.getBlue());
        return obj;
    }

    /**
     * Converts a list of floating-point coordinates into a JSON array while
     * preserving element order.
     */
    private static JsonArray toFloatJsonArray(List<Float> values) {
        var array = new JsonArray();
        for (float value : values) {
            array.add(value);
        }
        return array;
    }

    /**
     * Ensures the parent directory exists and writes pretty-printed JSON with
     * repository-standard CRLF line endings.
     */
    private static void writeFormattedJson(Path path, JsonObject root) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Utils.writeFileWithCRLF(path, PRETTY_GSON.toJson(root) + "\n");
    }
}
