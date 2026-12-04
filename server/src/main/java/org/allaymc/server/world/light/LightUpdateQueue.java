package org.allaymc.server.world.light;

/**
 * {@code LightUpdateQueue} buffers pending light propagation nodes in a
 * power-of-two circular {@code int[]} ring with four consecutive integers per
 * entry. Each entry stores dimension {@code x}, {@code y}, and {@code z}
 * coordinates followed by a packed fourth integer combining the four-bit
 * illumination level and the three-bit incoming face index used to skip
 * redundant back-propagation.
 *
 * <p>
 * Unlike auto-shrinking queues that reallocate on every drain, this ring
 * retains its backing array across steady-state propagation waves so repeated
 * block and skylight updates allocate zero heap memory. Callers serialize all
 * queue mutations and may invoke {@link #trimIfOversized()} after a drain so
 * an extreme burst spike does not hold oversized storage indefinitely.
 *
 * @author daoge_cmd
 */
public class LightUpdateQueue {

    /**
     * Face sentinel and ring capacity bounds governing entry packing, initial
     * buffer sizing, and post-burst memory retention.
     */
    public static final int NO_FROM_FACE = 6;
    private static final int INITIAL_CAPACITY = 256;
    private static final int MAX_RETAINED_CAPACITY = 16384;
    private static final int INTS_PER_ENTRY = 4;

    // data, capacity, mask, head, tail, and size form one unsynchronized
    // power-of-two circular buffer owned by a single propagation worker.
    /** Flat ring storage holding four integers per queued light entry. */
    private int[] data;
    /** Current entry capacity; always a positive power of two. */
    private int capacity;
    /** Bit mask equal to {@code capacity - 1} for wrap-around indexing. */
    private int mask;
    /** Ring index of the next entry returned by {@code poll}. */
    private int head;
    /** Ring index where the next {@code add} writes an entry. */
    private int tail;
    /** Number of complete entries currently buffered in {@code data}. */
    private int size;

    /**
     * Creates an empty ring queue preallocated for {@code INITIAL_CAPACITY}
     * light propagation entries so ordinary waves avoid immediate resizing.
     */
    public LightUpdateQueue() {
        this.capacity = INITIAL_CAPACITY;
        this.mask = INITIAL_CAPACITY - 1;
        this.data = new int[INITIAL_CAPACITY * INTS_PER_ENTRY];
    }

    /**
     * Appends one position and illumination level with no excluded incoming
     * face. Propagation callers supply {@code lightValue} from {@code 0}
     * through {@code 15} and serialize all queue operations.
     */
    public void add(int x, int y, int z, int lightValue) {
        add(x, y, z, lightValue, NO_FROM_FACE);
    }

    /**
     * Appends one position, illumination level, and incoming face index into
     * the ring buffer, doubling capacity when full. Callers supply
     * {@code lightValue} from {@code 0} through {@code 15} and {@code fromFace}
     * from {@code 0} through {@code NO_FROM_FACE}.
     */
    public void add(int x, int y, int z, int lightValue, int fromFace) {
        if (size == capacity) {
            grow();
        }
        int base = tail << 2;
        data[base] = x;
        data[base + 1] = y;
        data[base + 2] = z;
        // Pack four-bit light in the low nibble and incoming face index above it.
        data[base + 3] = (lightValue & 0xF) | (fromFace << 4);
        tail = (tail + 1) & mask;
        size++;
    }

    /**
     * Removes the oldest queued entry and unpacks its coordinates, light
     * level, and incoming face into {@code dest}. Callers must check
     * {@link #isEmpty()} first and serialize all queue accesses.
     */
    public void poll(LightUpdateEntry dest) {
        int base = head << 2;
        dest.x = data[base];
        dest.y = data[base + 1];
        dest.z = data[base + 2];
        int packed = data[base + 3];
        dest.lightValue = packed & 0xF;
        dest.fromFace = packed >>> 4;
        head = (head + 1) & mask;
        size--;
    }

    /**
     * Returns whether this queue currently contains no pending light entries.
     */
    public boolean isEmpty() {
        return size == 0;
    }

    /**
     * Discards all buffered entries in constant time while retaining the
     * current backing array for subsequent propagation waves.
     */
    public void clear() {
        head = 0;
        tail = 0;
        size = 0;
    }

    /**
     * Shrinks an empty queue back to {@code INITIAL_CAPACITY} when a prior
     * burst grew capacity beyond {@code MAX_RETAINED_CAPACITY}. Non-empty or
     * moderately sized queues keep their existing backing array untouched.
     */
    public void trimIfOversized() {
        if (size == 0 && capacity > MAX_RETAINED_CAPACITY) {
            // Release burst-sized buffers only once empty so steady-state updates
            // keep reusing their warmed array without triggering GC churn.
            capacity = INITIAL_CAPACITY;
            mask = INITIAL_CAPACITY - 1;
            data = new int[INITIAL_CAPACITY * INTS_PER_ENTRY];
            head = 0;
            tail = 0;
        }
    }

    /**
     * Doubles ring capacity and linearizes wrapped entries starting at index
     * zero while preserving FIFO order.
     */
    private void grow() {
        int newCapacity = capacity << 1;
        int[] newData = new int[newCapacity * INTS_PER_ENTRY];
        int firstPartEntries = capacity - head;
        int firstPartInts = firstPartEntries << 2;
        System.arraycopy(data, head << 2, newData, 0, firstPartInts);
        if (head > 0) {
            System.arraycopy(data, 0, newData, firstPartInts, head << 2);
        }
        data = newData;
        capacity = newCapacity;
        mask = newCapacity - 1;
        head = 0;
        tail = size;
    }

    /**
     * {@code LightUpdateEntry} holds a reusable mutable position, illumination
     * level, and incoming face tuple populated by {@code poll}.
     */
    public static final class LightUpdateEntry {
        /** Dimension block coordinates of the dequeued light update. */
        public int x, y, z;
        /** Illumination level carried by the dequeued update. */
        public int lightValue;
        /** Incoming face index to skip during increase propagation, or {@code NO_FROM_FACE}. */
        public int fromFace;
    }
}
