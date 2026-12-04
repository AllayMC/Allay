package org.allaymc.server.world.light;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code LightUpdateQueueTest} verifies circular-buffer ordering, growth across
 * wrapped boundaries, incoming-face packing, and post-burst trimming on
 * {@link LightUpdateQueue}.
 *
 * @author daoge_cmd
 */
class LightUpdateQueueTest {

    /**
     * Enqueues entries across wrap-around boundaries and forces multiple buffer
     * expansions. Dequeued entries must preserve exact FIFO order, signed
     * coordinates, four-bit light values, and packed incoming face indices.
     */
    @Test
    void testWrapAroundAndGrowthPreservesFifoOrder() {
        var queue = new LightUpdateQueue();
        var entry = new LightUpdateQueue.LightUpdateEntry();

        // Advance head and tail past the midpoint before triggering growth so
        // resizing exercises the wrapped two-segment array copy.
        for (int i = 0; i < 200; i++) {
            queue.add(-i, i - 64, i * 2, i & 15, i % 6);
        }
        for (int i = 0; i < 150; i++) {
            assertFalse(queue.isEmpty());
            queue.poll(entry);
            assertEquals(-i, entry.x);
            assertEquals(i - 64, entry.y);
            assertEquals(i * 2, entry.z);
            assertEquals(i & 15, entry.lightValue);
            assertEquals(i % 6, entry.fromFace);
        }

        for (int i = 200; i < 1200; i++) {
            queue.add(-i, i - 64, i * 2, i & 15, i % 6);
        }
        for (int i = 150; i < 1200; i++) {
            assertFalse(queue.isEmpty());
            queue.poll(entry);
            assertEquals(-i, entry.x);
            assertEquals(i - 64, entry.y);
            assertEquals(i * 2, entry.z);
            assertEquals(i & 15, entry.lightValue);
            assertEquals(i % 6, entry.fromFace);
        }
        assertTrue(queue.isEmpty());
    }

    /**
     * Pushes a burst beyond the retained capacity threshold, drains it, trims
     * oversized storage, and reuses the queue. Clearing and trimming must keep
     * subsequent enqueue-dequeue cycles intact with default face sentinels.
     */
    @Test
    void testClearAndTrimIfOversized() {
        var queue = new LightUpdateQueue();
        var entry = new LightUpdateQueue.LightUpdateEntry();

        for (int i = 0; i < 20000; i++) {
            queue.add(i, 64, -i, 15);
        }
        queue.clear();
        assertTrue(queue.isEmpty());
        queue.trimIfOversized();

        queue.add(42, -10, 99, 12);
        assertFalse(queue.isEmpty());
        queue.poll(entry);
        assertEquals(42, entry.x);
        assertEquals(-10, entry.y);
        assertEquals(99, entry.z);
        assertEquals(12, entry.lightValue);
        assertEquals(LightUpdateQueue.NO_FROM_FACE, entry.fromFace);
        assertTrue(queue.isEmpty());
    }
}
