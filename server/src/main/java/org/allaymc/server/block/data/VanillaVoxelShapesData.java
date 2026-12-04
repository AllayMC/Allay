package org.allaymc.server.block.data;

import org.cloudburstmc.protocol.bedrock.data.SerializableVoxelShape;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * {@code VanillaVoxelShapesData} represents the immutable vanilla voxel-shape
 * catalog loaded from bundled resources for protocol {@code VoxelShapesPacket}
 * advertisement. Each shape retains its cell grid dimensions, packed cell
 * storage, and axis coordinate tables, while {@code nameMap} maps vanilla shape
 * identifiers to positions in {@code shapes}.
 *
 * <p>
 * The compact constructor normalizes every nested list into unmodifiable storage
 * and rejects out-of-range dimensions, cell values, or name-map indices at load
 * time. Validating wire bounds once during construction prevents silent byte or
 * unsigned-short truncation when protocol encoders serialize the shared catalog
 * for v2193 and newer clients.
 *
 * @param shapes unmodifiable ordered list of vanilla voxel shapes
 * @param nameMap unmodifiable mapping from vanilla shape identifier to index in {@code shapes}
 */
public record VanillaVoxelShapesData(
        List<SerializableVoxelShape> shapes,
        Map<String, Integer> nameMap
) {
    /** Maximum unsigned-byte value permitted for cell grid dimensions and cell storage bytes. */
    private static final int MAX_UNSIGNED_BYTE = 0xFF;
    /** Maximum unsigned-short value permitted for voxel-shape index entries on the wire. */
    private static final int MAX_UNSIGNED_SHORT = 0xFFFF;

    /**
     * Copies {@code shapes}, every nested coordinate and cell-storage list, and
     * {@code nameMap} into unmodifiable containers while validating wire bounds.
     * Every shape dimension and storage entry must lie within {@code 0..255},
     * and every {@code nameMap} index must reference a valid position in
     * {@code shapes} within {@code 0..65535}.
     *
     * @throws NullPointerException if {@code shapes}, {@code nameMap}, or any nested element is {@code null}
     * @throws IllegalArgumentException if any dimension, cell value, coordinate, or index violates wire bounds
     */
    public VanillaVoxelShapesData {
        Objects.requireNonNull(shapes, "shapes");
        Objects.requireNonNull(nameMap, "nameMap");

        var copiedShapes = new ArrayList<SerializableVoxelShape>(shapes.size());
        for (int i = 0; i < shapes.size(); i++) {
            copiedShapes.add(copyAndValidateShape(shapes.get(i), i));
        }
        shapes = List.copyOf(copiedShapes);

        var copiedNameMap = new LinkedHashMap<String, Integer>(nameMap.size());
        for (var entry : nameMap.entrySet()) {
            String name = Objects.requireNonNull(entry.getKey(), "nameMap key");
            Integer index = Objects.requireNonNull(entry.getValue(), "nameMap value for " + name);
            if (index < 0 || index >= shapes.size() || index > MAX_UNSIGNED_SHORT) {
                throw new IllegalArgumentException(
                        "Voxel shape index for '" + name + "' out of bounds: " + index + " (shape count: " + shapes.size() + ")"
                );
            }
            copiedNameMap.put(name, index);
        }
        nameMap = Collections.unmodifiableMap(copiedNameMap);
    }

    /**
     * Copies one {@code SerializableVoxelShape} into unmodifiable lists and
     * checks that its dimensions, cell values, and coordinates fit the Bedrock
     * wire format without truncation.
     *
     * @throws NullPointerException if {@code shape} or any nested field is {@code null}
     * @throws IllegalArgumentException if any dimension or cell value falls outside {@code 0..255} or any coordinate is non-finite
     */
    private static SerializableVoxelShape copyAndValidateShape(SerializableVoxelShape shape, int shapeIndex) {
        Objects.requireNonNull(shape, "shapes[" + shapeIndex + "]");
        var cells = Objects.requireNonNull(shape.cells(), "shapes[" + shapeIndex + "].cells");
        validateUnsignedByte(cells.xSize(), "shapes[" + shapeIndex + "].cells.xSize");
        validateUnsignedByte(cells.ySize(), "shapes[" + shapeIndex + "].cells.ySize");
        validateUnsignedByte(cells.zSize(), "shapes[" + shapeIndex + "].cells.zSize");

        var storage = List.copyOf(Objects.requireNonNull(cells.storage(), "shapes[" + shapeIndex + "].cells.storage"));
        for (int i = 0; i < storage.size(); i++) {
            validateUnsignedByte(storage.get(i), "shapes[" + shapeIndex + "].cells.storage[" + i + "]");
        }

        var xCoordinates = copyFiniteCoordinates(shape.xCoordinates(), "shapes[" + shapeIndex + "].xCoordinates");
        var yCoordinates = copyFiniteCoordinates(shape.yCoordinates(), "shapes[" + shapeIndex + "].yCoordinates");
        var zCoordinates = copyFiniteCoordinates(shape.zCoordinates(), "shapes[" + shapeIndex + "].zCoordinates");
        return new SerializableVoxelShape(
                new SerializableVoxelShape.SerializableCells(cells.xSize(), cells.ySize(), cells.zSize(), storage),
                xCoordinates,
                yCoordinates,
                zCoordinates
        );
    }

    /**
     * Verifies that {@code value} fits inside an unsigned wire byte
     * ({@code 0..255}) so serializer narrowing cannot silently corrupt geometry.
     * Throws {@code IllegalArgumentException} naming {@code fieldName} when the
     * supplied integer falls outside that inclusive range.
     */
    private static void validateUnsignedByte(int value, String fieldName) {
        // Bedrock serializes voxel grid dimensions and storage entries as single unsigned bytes;
        // reject out-of-range values at load time instead of truncating on packet encode.
        if (value < 0 || value > MAX_UNSIGNED_BYTE) {
            throw new IllegalArgumentException(fieldName + " must be in range 0..255, got " + value);
        }
    }

    /**
     * Copies a coordinate list into an unmodifiable list while rejecting
     * {@code null} elements and non-finite floating-point values. Throws
     * {@code IllegalArgumentException} naming {@code fieldName} and element
     * index if any entry is {@code NaN} or infinite.
     */
    private static List<Float> copyFiniteCoordinates(List<Float> coordinates, String fieldName) {
        var copy = List.copyOf(Objects.requireNonNull(coordinates, fieldName));
        for (int i = 0; i < copy.size(); i++) {
            if (!Float.isFinite(copy.get(i))) {
                throw new IllegalArgumentException(fieldName + "[" + i + "] must be finite, got " + copy.get(i));
            }
        }
        return copy;
    }
}
