package org.allaymc.server.concurrent;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code ChannelTest} verifies multi-producer delivery, bounded capacity
 * backpressure, coalesced arrival signals, and close versus cancel lifecycles
 * on {@link Channel}.
 *
 * @author daoge_cmd
 */
class ChannelTest {

    /**
     * Publishes items concurrently from platform and virtual producer threads
     * before closing the channel. Every accepted item must reach the single
     * consumer before {@link Channel#receive()} reports end-of-stream.
     */
    @Test
    void multiProducerUnboundedCloseDrainsEveryAcceptedItem() throws Exception {
        Channel<Integer> channel = Channel.unbounded();
        int producerCount = 8;
        int itemsPerProducer = 500;
        int totalExpected = producerCount * itemsPerProducer;
        Set<Integer> received = ConcurrentHashMap.newKeySet();
        CountDownLatch startGate = new CountDownLatch(1);
        List<Thread> producers = new ArrayList<>(producerCount);

        for (int p = 0; p < producerCount; p++) {
            final int base = p * itemsPerProducer;
            boolean virtual = (p & 1) == 0;
            var builder = virtual ? Thread.ofVirtual() : Thread.ofPlatform();
            producers.add(builder.start(() -> {
                try {
                    startGate.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < itemsPerProducer; i++) {
                    assertTrue(channel.trySend(base + i));
                }
            }));
        }

        Thread consumer = Thread.ofVirtual().start(() -> {
            try {
                Integer item;
                while ((item = channel.receive()) != null) {
                    received.add(item);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        startGate.countDown();
        for (Thread producer : producers) {
            producer.join(5_000);
        }
        assertTrue(channel.close());
        assertFalse(channel.close());
        assertFalse(channel.trySend(-1));

        consumer.join(5_000);
        assertFalse(consumer.isAlive());
        assertEquals(totalExpected, received.size());
        assertNull(channel.tryReceive());
    }

    /**
     * Fills a bounded channel to capacity so additional producers block inside
     * {@link Channel#send(Object)}. Consuming buffered items must wake blocked
     * producers and deliver all remaining elements in full.
     */
    @Test
    void boundedChannelAppliesBackpressureAndUnblocksProducers() throws Exception {
        Channel<Integer> channel = Channel.bounded(4);
        assertTrue(channel.trySend(1));
        assertTrue(channel.trySend(2));
        assertTrue(channel.trySend(3));
        assertTrue(channel.trySend(4));
        assertFalse(channel.trySend(5));

        CountDownLatch enteredSend = new CountDownLatch(1);
        AtomicInteger completedSends = new AtomicInteger(0);
        Thread blockedProducer = Thread.ofVirtual().start(() -> {
            try {
                enteredSend.countDown();
                if (channel.send(5) && channel.send(6)) {
                    completedSends.set(2);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        assertTrue(enteredSend.await(2, TimeUnit.SECONDS));
        List<Integer> collected = new ArrayList<>();
        assertEquals(2, channel.drain(collected::add, 2));
        blockedProducer.join(5_000);
        assertFalse(blockedProducer.isAlive());
        assertEquals(2, completedSends.get());

        channel.close();
        channel.drainAll(collected::add);
        assertEquals(List.of(1, 2, 3, 4, 5, 6), collected);
    }

    /**
     * Cancels a channel holding buffered items while a producer is blocked on
     * bounded capacity. Both the blocked producer and consumer must wake
     * immediately without delivering discarded items.
     */
    @Test
    void cancelDiscardsBufferedItemsAndUnblocksWaiters() throws Exception {
        Channel<Integer> channel = Channel.bounded(2);
        assertTrue(channel.trySend(10));
        assertTrue(channel.trySend(20));

        CountDownLatch producerReady = new CountDownLatch(1);
        AtomicInteger sendOutcome = new AtomicInteger(-1);
        Thread producer = Thread.ofVirtual().start(() -> {
            try {
                producerReady.countDown();
                sendOutcome.set(channel.send(30) ? 1 : 0);
            } catch (InterruptedException e) {
                sendOutcome.set(2);
            }
        });

        assertTrue(producerReady.await(2, TimeUnit.SECONDS));
        channel.cancel();
        assertTrue(channel.isClosed());
        assertTrue(channel.isCancelled());
        assertEquals(0, channel.size());

        producer.join(5_000);
        assertEquals(0, sendOutcome.get());
        assertNull(channel.receive(1, TimeUnit.SECONDS));
        assertEquals(0, channel.drainAll($ -> fail("Cancelled items must not be delivered")));
    }

    /**
     * Sends bursts of elements into a channel configured with an arrival signal
     * before draining each burst. Coalescing must emit exactly one signal per
     * burst and rearm cleanly after each consumer read.
     */
    @Test
    void arrivalSignalCoalescesBurstsAndRearmsAfterDrain() {
        AtomicInteger signals = new AtomicInteger(0);
        Channel<String> channel = Channel.unbounded(signals::incrementAndGet);

        for (int i = 0; i < 50; i++) {
            assertTrue(channel.trySend("burst-1-" + i));
        }
        assertEquals(1, signals.get());

        AtomicInteger drained = new AtomicInteger(0);
        assertEquals(50, channel.drainAll($ -> drained.incrementAndGet()));
        assertEquals(50, drained.get());

        for (int i = 0; i < 25; i++) {
            assertTrue(channel.trySend("burst-2-" + i));
        }
        assertEquals(2, signals.get());
        channel.clear();
        assertTrue(channel.isEmpty());
    }

    /**
     * Parks two producers behind a full two-slot bounded channel, then
     * interrupts the head waiter right as the consumer frees one slot. The
     * aborted head producer must relay the wakeup baton so the second producer
     * unblocks and publishes its element instead of stalling indefinitely.
     */
    @Test
    void interruptedBoundedProducerRelaysWakeupToSubsequentWaiter() throws Exception {
        Channel<Integer> channel = Channel.bounded(2);
        assertTrue(channel.trySend(10));
        assertTrue(channel.trySend(20));
        assertFalse(channel.trySend(99));

        AtomicInteger p1Outcome = new AtomicInteger(0);
        Thread p1 = Thread.ofPlatform().name("bounded-producer-1").start(() -> {
            try {
                p1Outcome.set(channel.send(30) ? 1 : -1);
            } catch (InterruptedException e) {
                p1Outcome.set(2);
                Thread.currentThread().interrupt();
            }
        });
        awaitParkedInSend(p1);

        AtomicInteger p2Outcome = new AtomicInteger(0);
        Thread p2 = Thread.ofPlatform().name("bounded-producer-2").start(() -> {
            try {
                p2Outcome.set(channel.send(40) ? 1 : -1);
            } catch (InterruptedException e) {
                p2Outcome.set(2);
                Thread.currentThread().interrupt();
            }
        });
        awaitParkedInSend(p2);

        // Interrupt the head waiter and drain one slot so p1 aborts without
        // publishing and must pass the freed-capacity wakeup baton to p2.
        p1.interrupt();
        assertEquals(10, channel.tryReceive());

        p1.join(5_000);
        p2.join(5_000);
        assertFalse(p1.isAlive());
        assertFalse(p2.isAlive());
        assertEquals(2, p1Outcome.get());
        assertEquals(1, p2Outcome.get());
        assertEquals(20, channel.tryReceive());
        assertEquals(40, channel.tryReceive());
    }

    /**
     * Waits until {@code thread} enters {@link Thread.State#WAITING} inside
     * {@link Channel#send(Object)} so waiter queue order is deterministic.
     */
    private static void awaitParkedInSend(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.WAITING && System.nanoTime() < deadline) {
            Thread.sleep(2);
        }
        assertEquals(Thread.State.WAITING, thread.getState());
    }
}
