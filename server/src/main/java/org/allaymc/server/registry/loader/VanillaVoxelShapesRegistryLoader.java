package org.allaymc.server.registry.loader;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.allaymc.api.registry.RegistryLoader;
import org.allaymc.api.utils.Utils;
import org.allaymc.server.block.data.VanillaVoxelShapesData;
import org.allaymc.server.utils.JSONUtils;
import org.cloudburstmc.protocol.bedrock.data.SerializableVoxelShape;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/**
 * {@code VanillaVoxelShapesRegistryLoader} parses the bundled
 * {@code voxel_shapes.json} resource into an immutable
 * {@code VanillaVoxelShapesData} catalog for protocol v2193+ login packets.
 * Storing shapes in structured JSON decouples the repository asset from wire
 * serializer changes while this loader validates every required JSON member and
 * delegates wire-bound checks to {@code VanillaVoxelShapesData}.
 *
 * <p>
 * Shape list order is preserved verbatim because {@code nameMap} values index
 * directly into {@code shapes}. Missing resources, malformed JSON structures,
 * non-integer indices, or out-of-range cell dimensions abort bootstrap via
 * {@code AssertionError} so broken collision geometry cannot reach clients.
 */
public class VanillaVoxelShapesRegistryLoader implements RegistryLoader<Void, VanillaVoxelShapesData> {
    /** Bundled structured JSON resource name containing vanilla voxel shapes and name mappings. */
    private static final String RESOURCE_NAME = "voxel_shapes.json";

    /**
     * Loads the bundled {@code voxel_shapes.json} resource into an immutable
     * {@code VanillaVoxelShapesData} instance. Missing resources, JSON syntax
     * errors, or schema violations abort loading with {@code AssertionError}.
     *
     * @throws AssertionError if {@code voxel_shapes.json} cannot be read or fails validation
     */
    @Override
    public VanillaVoxelShapesData load(Void unused) {
        try (var stream = Utils.getResource(RESOURCE_NAME)) {
            return loadFromStream(stream);
        } catch (Exception e) {
            throw new AssertionError("Failed to load " + RESOURCE_NAME, e);
        }
    }

    /**
     * Parses structured voxel-shape JSON from {@code stream} into an immutable
     * {@code VanillaVoxelShapesData} catalog. Rejects a {@code null} stream,
     * missing {@code shapes} or {@code nameMap} sections, non-integral cell or
     * index fields, and any bounds violation enforced by
     * {@code VanillaVoxelShapesData}.
     *
     * @param stream UTF-8 JSON stream following the {@code voxel_shapes.json} schema
     * @return validated immutable vanilla voxel-shape catalog
     * @throws IllegalArgumentException if required fields are absent or malformed
     */
    public static VanillaVoxelShapesData loadFromStream(InputStream stream) {
        Objects.requireNonNull(stream, "stream");
        JsonObject root = JSONUtils.from(stream, JsonObject.class);
        if (root == null) {
            throw new IllegalArgumentException("Empty JSON root in " + RESOURCE_NAME);
        }

        JsonArray shapesArray = requireArray(root, "shapes", RESOURCE_NAME);
        var shapes = new ArrayList<SerializableVoxelShape>(shapesArray.size());
        for (int i = 0; i < shapesArray.size(); i++) {
            String shapeContext = "shapes[" + i + "]";
            JsonObject shapeObj = requireObject(shapesArray.get(i), shapeContext);
            shapes.add(parseShape(shapeObj, shapeContext));
        }

        JsonObject nameMapObj = requireObject(root.get("nameMap"), "nameMap");
        var nameMap = new LinkedHashMap<String, Integer>(nameMapObj.size());
        for (var entry : nameMapObj.entrySet()) {
            nameMap.put(entry.getKey(), parseExactInt(entry.getValue(), "nameMap." + entry.getKey()));
        }

        return new VanillaVoxelShapesData(shapes, nameMap);
    }

    /**
     * Parses one shape JSON object into a {@code SerializableVoxelShape} with
     * validated cell dimensions, storage entries, and axis coordinate lists.
     * Throws {@code IllegalArgumentException} identifying {@code context} when
     * required cell or coordinate fields are missing or out of range.
     */
    private static SerializableVoxelShape parseShape(JsonObject shapeObj, String context) {
        JsonObject cellsObj = requireObject(shapeObj.get("cells"), context + ".cells");
        short xSize = parseShortField(cellsObj, "xSize", context + ".cells");
        short ySize = parseShortField(cellsObj, "ySize", context + ".cells");
        short zSize = parseShortField(cellsObj, "zSize", context + ".cells");

        JsonArray storageArray = requireArray(cellsObj, "storage", context + ".cells");
        var storage = new ArrayList<Short>(storageArray.size());
        for (int i = 0; i < storageArray.size(); i++) {
            int cellValue = parseExactInt(storageArray.get(i), context + ".cells.storage[" + i + "]");
            if (cellValue < Short.MIN_VALUE || cellValue > Short.MAX_VALUE) {
                throw new IllegalArgumentException(context + ".cells.storage[" + i + "] out of short range: " + cellValue);
            }
            storage.add((short) cellValue);
        }

        var cells = new SerializableVoxelShape.SerializableCells(xSize, ySize, zSize, storage);
        List<Float> xCoordinates = parseFloatArray(requireArray(shapeObj, "xCoordinates", context), context + ".xCoordinates");
        List<Float> yCoordinates = parseFloatArray(requireArray(shapeObj, "yCoordinates", context), context + ".yCoordinates");
        List<Float> zCoordinates = parseFloatArray(requireArray(shapeObj, "zCoordinates", context), context + ".zCoordinates");
        return new SerializableVoxelShape(cells, xCoordinates, yCoordinates, zCoordinates);
    }

    /**
     * Reads one required integral field from {@code obj} as a {@code short}.
     * Rejects missing, non-integer, fractional, or out-of-range values with
     * {@code IllegalArgumentException} naming the field path beneath
     * {@code context}.
     */
    private static short parseShortField(JsonObject obj, String field, String context) {
        int value = parseExactInt(obj.get(field), context + "." + field);
        if (value < Short.MIN_VALUE || value > Short.MAX_VALUE) {
            throw new IllegalArgumentException(context + "." + field + " out of short range: " + value);
        }
        return (short) value;
    }

    /**
     * Converts a JSON array of numbers into a mutable list of {@code Float}
     * coordinates preserving element order. Rejects {@code null} or non-numeric
     * elements with {@code IllegalArgumentException} naming the offending
     * element under {@code context}.
     */
    private static List<Float> parseFloatArray(JsonArray array, String context) {
        var result = new ArrayList<Float>(array.size());
        for (int i = 0; i < array.size(); i++) {
            JsonElement element = array.get(i);
            if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException("Expected numeric value at " + context + "[" + i + "]");
            }
            result.add(element.getAsFloat());
        }
        return result;
    }

    /**
     * Extracts a required JSON array member named {@code member} from
     * {@code parent}. Throws {@code IllegalArgumentException} naming
     * {@code context} and {@code member} when the property is absent or holds a
     * non-array JSON element.
     */
    private static JsonArray requireArray(JsonObject parent, String member, String context) {
        JsonElement element = parent.get(member);
        if (element == null || !element.isJsonArray()) {
            throw new IllegalArgumentException("Expected JSON array at " + context + "." + member);
        }
        return element.getAsJsonArray();
    }

    /**
     * Verifies that {@code element} is a non-{@code null} JSON object and
     * returns it directly. Throws {@code IllegalArgumentException} naming
     * {@code context} whenever the element is absent or has any other JSON
     * type.
     */
    private static JsonObject requireObject(JsonElement element, String context) {
        if (element == null || !element.isJsonObject()) {
            throw new IllegalArgumentException("Expected JSON object at " + context);
        }
        return element.getAsJsonObject();
    }

    /**
     * Parses a JSON number as an exact 32-bit integer using arbitrary-precision
     * conversion so fractional values are never silently truncated. Throws
     * {@code IllegalArgumentException} naming {@code context} when the element
     * is missing, non-numeric, fractional, or outside {@code int} bounds.
     */
    private static int parseExactInt(JsonElement element, String context) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected integer value at " + context);
        }
        try {
            return element.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException("Expected exact integer at " + context + ", got " + element, e);
        }
    }
}
