package org.allaymc.server.concurrent;

import org.jctools.queues.MpscArrayQueue;
import org.jctools.queues.MpscUnboundedArrayQueue;

import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * {@code MpscChannel} implements {@link Channel} over a JCTools multi-producer
 * single-consumer array queue with lock-free close coordination and single-waiter
 * consumer parking.
 * Producers reserve an in-flight admission slot in {@code state} before touching
 * the backing queue, allowing {@link #close()} and {@link #cancel()} to seal new
 * submissions and wait out active offers before waking the consumer.
 *
 * <p>
 * JCTools MPSC queues restrict polling and clearing to one consumer thread, so
 * producer and lifecycle threads never remove queue entries directly. Instead,
 * {@link #cancel()} publishes {@code CANCELLED_BIT} and wakes the consumer, which
 * clears remaining elements on its own thread before returning {@code null}.
 * When an external {@code onSignal} callback is configured, {@code signalPending}
 * coalesces bursts of offers into at most one callback until the consumer reads
 * again.
 *
 * @param <E> element type transferred through the channel
 * @author daoge_cmd
 */
final class MpscChannel<E> implements Channel<E> {

    /**
     * Bit masks and spin thresholds governing {@code state} lifecycle flags,
     * active producer offer counts, and close-time drain synchronization.
     */
    private static final long CLOSED_BIT = 1L << 62;
    private static final long CANCELLED_BIT = 1L << 61;
    private static final long STOP_MASK = CLOSED_BIT | CANCELLED_BIT;
    private static final long IN_FLIGHT_MASK = (1L << 61) - 1L;
    private static final int CLOSE_SPIN_LIMIT = 64;
    private static final int INITIAL_UNBOUNDED_CHUNK_SIZE = 1024;

    /**
     * {@code queue} stores buffered elements; producers call {@code offer}, while
     * only the single consumer thread calls {@code poll} or {@code clear}.
     */
    private final Queue<E> queue;
    private final boolean bounded; // whether queue enforces a fixed capacity limit
    private final Runnable onSignal; // optional coalesced arrival callback

    /**
     * {@code state} packs {@code CLOSED_BIT}, {@code CANCELLED_BIT}, and the low-bit
     * count of producers currently executing {@code queue.offer}. Closing waits for
     * the in-flight count to reach zero so no element becomes visible after EOF.
     */
    private final AtomicLong state = new AtomicLong(0L);

    /**
     * {@code parkedConsumer} holds the single consumer thread while blocked inside
     * {@code receive}, or {@code null} while active so producers skip {@code unpark}.
     */
    private final AtomicReference<Thread> parkedConsumer = new AtomicReference<>();

    /**
     * {@code signalPending} deduplicates {@code onSignal} invocations across producer
     * bursts; consumer reads clear it before polling so later arrivals signal again.
     */
    private final AtomicBoolean signalPending = new AtomicBoolean(false);

    /**
     * {@code waitingSenders} tracks threads blocked in {@code send} on a full bounded
     * queue, or stays {@code null} for unbounded instances that never block producers.
     */
    private final ConcurrentLinkedQueue<Thread> waitingSenders;

    /**
     * Creates an open channel backed by an unbounded queue when {@code capacity}
     * is zero or a bounded array queue when {@code capacity} is positive.
     *
     * @param capacity zero for an unbounded channel, or positive bounded capacity
     * @param onSignal optional arrival callback invoked after successful offers
     */
    MpscChannel(int capacity, Runnable onSignal) {
        if (capacity <= 0) {
            this.queue = new MpscUnboundedArrayQueue<>(INITIAL_UNBOUNDED_CHUNK_SIZE);
            this.bounded = false;
            this.waitingSenders = null;
        } else {
            this.queue = new MpscArrayQueue<>(Math.max(2, capacity));
            this.bounded = true;
            this.waitingSenders = new ConcurrentLinkedQueue<>();
        }
        this.onSignal = onSignal;
    }

    /**
     * Reserves an active producer slot in {@code state} when open, offers
     * {@code element} to {@code queue}, and notifies a parked consumer or
     * coalesced arrival listener on success. Returns {@code false} immediately
     * without modifying {@code queue} when closed, cancelled, or at bounded
     * capacity.
     *
     * <p>
     * Decrementing the in-flight offer counter in {@code finally} precedes
     * arrival signaling so a consumer awakened after {@link #close()} can rely
     * on zero in-flight offers proving that every accepted element is already
     * visible in {@code queue}.
     */
    @Override
    public boolean trySend(E element) {
        Objects.requireNonNull(element, "element");
        if (!acquireOfferSlot()) {
            return false;
        }
        boolean accepted;
        try {
            accepted = queue.offer(element);
        } finally {
            // Release the in-flight slot before signaling so a woken consumer observing
            // a closed state can verify that no concurrent offer remains unpublished.
            state.getAndAdd(-1L);
        }
        if (accepted) {
            notifyArrival();
        }
        return accepted;
    }

    /**
     * Enqueues {@code element}, parking the calling thread on full bounded
     * queues until consumer reads free capacity or the channel closes.
     * Unbounded channels succeed immediately through {@link #trySend(Object)}
     * while open without allocating entries in {@code waitingSenders}.
     *
     * <p>
     * Each blocked producer registers in {@code waitingSenders} before retrying
     * {@link #trySend(Object)} and checking {@link #isClosed()}, preventing lost
     * wakeups when a consumer poll or close races with parking. If an awakened
     * waiter aborts via {@link InterruptedException} or another failure without
     * publishing {@code element}, it relays {@code wakeOneSender()} so another
     * parked producer can claim the freed slot instead of stalling indefinitely.
     */
    @Override
    public boolean send(E element) throws InterruptedException {
        Objects.requireNonNull(element, "element");
        if (trySend(element)) {
            return true;
        }
        if (!bounded || isClosed()) {
            return false;
        }

        Thread current = Thread.currentThread();
        while (true) {
            if (Thread.interrupted()) {
                if (!isClosed()) {
                    // Relay any unpark permit transferred from pollInternal so another
                    // waiting producer can claim the freed bounded capacity slot.
                    wakeOneSender();
                }
                throw new InterruptedException();
            }
            // Register before re-attempting trySend so a concurrent consumer poll or
            // close either frees space for the retry or unparks this thread afterward.
            waitingSenders.offer(current);
            boolean published = false;
            boolean relayOnAbort = false;
            try {
                if (trySend(element)) {
                    published = true;
                    return true;
                }
                if (isClosed()) {
                    return false;
                }
                if (Thread.interrupted()) {
                    relayOnAbort = true;
                    throw new InterruptedException();
                }
                LockSupport.park(this);
            } catch (Throwable t) {
                relayOnAbort = !published;
                throw t;
            } finally {
                waitingSenders.remove(current);
                if (published || (relayOnAbort && !isClosed())) {
                    // Relay the wakeup baton after removing current so the next parked
                    // producer claims any capacity freed while current was registered.
                    wakeOneSender();
                }
            }
        }
    }

    /**
     * Polls an available element or parks the single consumer thread until an
     * offer arrives, cancellation discards pending entries, or a closed channel
     * finishes draining. Only one consumer thread may invoke receive or drain
     * operations concurrently on the same instance.
     *
     * <p>
     * Before parking, the consumer publishes itself in {@code parkedConsumer},
     * rearms {@code signalPending}, re-polls {@code queue}, and checks
     * {@code isClosedAndSettled()}. That store-load ordering ensures neither a
     * concurrent producer offer nor {@link #close()} can complete without either
     * becoming visible to the re-poll or unparking {@code parkedConsumer}.
     */
    @Override
    public E receive() throws InterruptedException {
        rearmSignal();
        if (clearIfCancelled()) {
            return null;
        }
        E item = pollInternal();
        if (item != null) {
            return item;
        }

        Thread current = Thread.currentThread();
        while (true) {
            if (Thread.interrupted()) {
                throw new InterruptedException();
            }
            // Publish parkedConsumer before re-polling and checking state so neither an
            // arriving offer nor a concurrent close can miss waking this consumer.
            parkedConsumer.set(current);
            try {
                rearmSignal();
                if (clearIfCancelled()) {
                    return null;
                }
                item = pollInternal();
                if (item != null) {
                    return item;
                }
                if (isClosedAndSettled()) {
                    item = pollInternal();
                    return item;
                }
                if (Thread.interrupted()) {
                    throw new InterruptedException();
                }
                LockSupport.park(this);
            } finally {
                parkedConsumer.compareAndSet(current, null);
            }
        }
    }

    /**
     * Polls an available element or parks the single consumer up to
     * {@code timeout} in {@code unit} while the channel remains open and empty.
     * Nonpositive timeouts perform one non-blocking poll and return {@code null}
     * immediately when empty.
     *
     * <p>
     * Each wait iteration publishes {@code parkedConsumer} before rechecking
     * cancellation, polling {@code queue}, and testing {@code isClosedAndSettled()}.
     * Closing or cancelling wakes the consumer early so it returns {@code null}
     * once drained without waiting for the remaining timeout budget.
     */
    @Override
    public E receive(long timeout, TimeUnit unit) throws InterruptedException {
        Objects.requireNonNull(unit, "unit");
        rearmSignal();
        if (clearIfCancelled()) {
            return null;
        }
        E item = pollInternal();
        if (item != null) {
            return item;
        }
        long remainingNanos = unit.toNanos(timeout);
        if (remainingNanos <= 0L) {
            return null;
        }

        long deadline = System.nanoTime() + remainingNanos;
        Thread current = Thread.currentThread();
        while (true) {
            if (Thread.interrupted()) {
                throw new InterruptedException();
            }
            // Publish parkedConsumer before re-checking queue contents and lifecycle state
            // to prevent a lost wakeup during the timed wait window.
            parkedConsumer.set(current);
            try {
                rearmSignal();
                if (clearIfCancelled()) {
                    return null;
                }
                item = pollInternal();
                if (item != null) {
                    return item;
                }
                if (isClosedAndSettled()) {
                    return pollInternal();
                }
                remainingNanos = deadline - System.nanoTime();
                if (remainingNanos <= 0L) {
                    return null;
                }
                if (Thread.interrupted()) {
                    throw new InterruptedException();
                }
                LockSupport.parkNanos(this, remainingNanos);
            } finally {
                parkedConsumer.compareAndSet(current, null);
            }
        }
    }

    /**
     * Rearms external arrival signaling and polls one immediately available element
     * on the single consumer thread, or clears and returns {@code null} when cancelled.
     */
    @Override
    public E tryReceive() {
        rearmSignal();
        if (clearIfCancelled()) {
            return null;
        }
        return pollInternal();
    }

    /**
     * Drains up to {@code maxElements} available entries on the single consumer
     * thread, waking blocked bounded producers when slots open. Execution stops
     * early when the queue empties or cancellation discards remaining items.
     */
    @Override
    public int drain(Consumer<? super E> consumer, int maxElements) {
        Objects.requireNonNull(consumer, "consumer");
        if (maxElements <= 0) {
            return 0;
        }
        rearmSignal();
        if (clearIfCancelled()) {
            return 0;
        }
        int count = 0;
        E item;
        while (count < maxElements && !isCancelled() && (item = pollInternal()) != null) {
            consumer.accept(item);
            count++;
        }
        clearIfCancelled();
        return count;
    }

    /**
     * Drains all currently available entries in FIFO order on the single consumer
     * thread until {@code queue.poll()} observes empty or cancellation occurs.
     */
    @Override
    public int drainAll(Consumer<? super E> consumer) {
        Objects.requireNonNull(consumer, "consumer");
        rearmSignal();
        if (clearIfCancelled()) {
            return 0;
        }
        int count = 0;
        E item;
        while (!isCancelled() && (item = pollInternal()) != null) {
            consumer.accept(item);
            count++;
        }
        clearIfCancelled();
        return count;
    }

    /**
     * Clears currently buffered entries on the single consumer thread while
     * preserving the channel's open or closed lifecycle state and waking any
     * blocked bounded producers.
     */
    @Override
    public void clear() {
        rearmSignal();
        queue.clear();
        if (bounded) {
            wakeAllSenders();
        }
    }

    /**
     * Transitions the channel from open to closed by setting {@code CLOSED_BIT}
     * in {@code state}, returning {@code false} if already closed or cancelled.
     * Buffered elements remain readable until the consumer drains {@code queue}.
     *
     * <p>
     * Before waking the consumer and blocked producers, this method waits for
     * {@code IN_FLIGHT_MASK} in {@code state} to reach zero so every producer
     * admitted prior to {@code CLOSED_BIT} has finished publishing into
     * {@code queue}.
     */
    @Override
    public boolean close() {
        long prev;
        do {
            prev = state.get();
            if ((prev & STOP_MASK) != 0L) {
                return false;
            }
        } while (!state.compareAndSet(prev, prev | CLOSED_BIT));

        awaitInFlightOffers();
        wakeConsumer();
        wakeAllSenders();
        return true;
    }

    /**
     * Transitions the channel to cancelled by setting both {@code CANCELLED_BIT}
     * and {@code CLOSED_BIT} in {@code state}, sealing new offers even if
     * {@link #close()} was called earlier. Repeated calls return immediately.
     *
     * <p>
     * After waiting out any admitted in-flight offers, this method wakes the
     * single consumer and all blocked bounded producers without calling
     * {@code queue.clear()} directly from the caller thread, preserving JCTools
     * single-consumer queue ownership until the consumer side clears entries.
     */
    @Override
    public void cancel() {
        long prev;
        do {
            prev = state.get();
            if ((prev & CANCELLED_BIT) != 0L) {
                return;
            }
        } while (!state.compareAndSet(prev, prev | CLOSED_BIT | CANCELLED_BIT));

        awaitInFlightOffers();
        wakeConsumer();
        wakeAllSenders();
    }

    /**
     * Returns whether {@code state} carries either {@code CLOSED_BIT} or
     * {@code CANCELLED_BIT}, indicating that new producer offers are rejected.
     */
    @Override
    public boolean isClosed() {
        return (state.get() & STOP_MASK) != 0L;
    }

    /**
     * Returns whether {@code state} carries {@code CANCELLED_BIT} so buffered
     * elements will be discarded rather than delivered.
     */
    @Override
    public boolean isCancelled() {
        return (state.get() & CANCELLED_BIT) != 0L;
    }

    /**
     * Returns {@code 0} once cancelled, or the approximate buffered entry count
     * currently reported by {@code queue}. Concurrent producer offers and
     * consumer polls can change the queue while indices are read, so callers
     * must treat the count as a diagnostic snapshot only.
     */
    @Override
    public int size() {
        if (isCancelled()) {
            return 0;
        }
        return queue.size();
    }

    /**
     * Returns {@code true} when cancelled or when {@code queue} currently holds
     * no published elements. Concurrent offers can arrive immediately after an
     * open channel reports empty.
     */
    @Override
    public boolean isEmpty() {
        return isCancelled() || queue.isEmpty();
    }

    /**
     * Increments the low-bit in-flight producer counter when neither close nor
     * cancellation has been requested, returning {@code false} otherwise.
     */
    private boolean acquireOfferSlot() {
        while (true) {
            long current = state.get();
            if ((current & STOP_MASK) != 0L) {
                return false;
            }
            if (state.compareAndSet(current, current + 1L)) {
                return true;
            }
        }
    }

    /**
     * Waits until producers that acquired an offer slot before {@code close} or
     * {@code cancel} complete their {@code queue.offer} call. Bounded spinning
     * falls back to {@code Thread.yield()} so single-core runners do not starve
     * a preempted producer thread.
     */
    private void awaitInFlightOffers() {
        int spins = 0;
        while ((state.get() & IN_FLIGHT_MASK) != 0L) {
            if (spins < CLOSE_SPIN_LIMIT) {
                Thread.onSpinWait();
                spins++;
            } else {
                // Yield after brief spinning so a descheduled producer on a single-core
                // host can finish its offer and decrement the in-flight counter.
                Thread.yield();
            }
        }
    }

    /**
     * Returns whether the channel is closed and no concurrent producer offer is
     * still in flight.
     */
    private boolean isClosedAndSettled() {
        long s = state.get();
        return (s & STOP_MASK) != 0L && (s & IN_FLIGHT_MASK) == 0L;
    }

    /**
     * Clears the backing queue on the consumer thread when {@code CANCELLED_BIT}
     * is set and reports whether cancellation was observed.
     */
    private boolean clearIfCancelled() {
        if (!isCancelled()) {
            return false;
        }
        // Clear exclusively from the consumer side to preserve JCTools single-consumer
        // invariants while releasing queued object references promptly on cancellation.
        queue.clear();
        if (bounded) {
            wakeAllSenders();
        }
        return true;
    }

    /**
     * Polls one element from {@code queue} and wakes one waiting producer when
     * freeing space in a bounded channel.
     */
    private E pollInternal() {
        E item = queue.poll();
        if (item != null && bounded) {
            wakeOneSender();
        }
        return item;
    }

    /**
     * Clears {@code signalPending} before a consumer poll so any subsequent offer
     * arriving after an empty read invokes {@code onSignal} again.
     */
    private void rearmSignal() {
        if (onSignal != null) {
            signalPending.set(false);
        }
    }

    /**
     * Unparks a parked blocking consumer when present and triggers the coalesced
     * external arrival callback at most once per burst.
     */
    private void notifyArrival() {
        if (parkedConsumer.get() != null) {
            wakeConsumer();
        }
        // Claim signalPending before invoking onSignal so concurrent producers in the
        // same burst skip duplicate wake-up calls until the consumer polls again.
        if (onSignal != null && signalPending.compareAndSet(false, true)) {
            onSignal.run();
        }
    }

    /**
     * Atomically clears and unparks the consumer thread registered in
     * {@code parkedConsumer}, if any.
     */
    private void wakeConsumer() {
        Thread consumer = parkedConsumer.getAndSet(null);
        if (consumer != null) {
            LockSupport.unpark(consumer);
        }
    }

    /**
     * Unparks one waiting bounded producer when available so freed queue capacity
     * allows blocked submissions to make progress.
     */
    private void wakeOneSender() {
        if (waitingSenders == null) {
            return;
        }
        Thread waiter = waitingSenders.poll();
        if (waiter != null) {
            LockSupport.unpark(waiter);
        }
    }

    /**
     * Drains and unparks every waiting bounded producer after close or cancel so
     * no caller remains parked on capacity that will never be consumed.
     */
    private void wakeAllSenders() {
        if (waitingSenders == null) {
            return;
        }
        Thread waiter;
        while ((waiter = waitingSenders.poll()) != null) {
            LockSupport.unpark(waiter);
        }
    }
}
