package org.allaymc.server.concurrent;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code ChannelWorkerTest} verifies graceful draining, immediate shutdown
 * cancellation, and per-item exception isolation in {@link ChannelWorker}.
 *
 * @author daoge_cmd
 */
class ChannelWorkerTest {

    /**
     * Submits items including a throwing poison item before invoking graceful
     * shutdown. The worker must survive the handler failure, process remaining
     * queued items in order, and complete its termination future.
     */
    @Test
    void gracefulShutdownDrainsRemainingItemsAndSurvivesHandlerFailure() throws Exception {
        Channel<Integer> channel = Channel.unbounded();
        List<Integer> processed = new CopyOnWriteArrayList<>();
        ChannelWorker<Integer> worker = ChannelWorker.start("Test-Worker-Graceful", true, channel, value -> {
            if (value == 2) {
                throw new IllegalStateException("Simulated handler failure");
            }
            processed.add(value);
        });

        assertTrue(channel.trySend(1));
        assertTrue(channel.trySend(2));
        assertTrue(channel.trySend(3));
        assertTrue(channel.trySend(4));

        worker.shutdownGracefully();
        assertTrue(worker.join(5, TimeUnit.SECONDS));
        assertFalse(worker.isRunning());
        assertEquals(List.of(1, 3, 4), processed);
    }

    /**
     * Blocks a worker inside its first item while queuing later items, then
     * invokes {@link ChannelWorker#shutdownNow()}. Queued items after the active
     * callback must be discarded before the worker joins.
     */
    @Test
    void shutdownNowDiscardsQueuedWorkAndJoinsCleanly() throws Exception {
        Channel<Integer> channel = Channel.unbounded();
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch allowFirstExit = new CountDownLatch(1);
        AtomicInteger processedCount = new AtomicInteger(0);

        ChannelWorker<Integer> worker = ChannelWorker.start("Test-Worker-Now", true, channel, value -> {
            processedCount.incrementAndGet();
            if (value == 1) {
                firstStarted.countDown();
                try {
                    allowFirstExit.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    // Immediate shutdown interrupts the worker thread; exit the callback cleanly.
                }
            }
        }, 1);

        assertTrue(channel.trySend(1));
        assertTrue(firstStarted.await(2, TimeUnit.SECONDS));
        for (int i = 2; i <= 20; i++) {
            assertTrue(channel.trySend(i));
        }

        worker.shutdownNow();
        allowFirstExit.countDown();
        worker.join();
        assertFalse(worker.isRunning());
        assertEquals(1, processedCount.get());
        assertEquals(0, channel.size());
    }
}
