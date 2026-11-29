package org.allaymc.server.concurrent;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * {@code Channel} transfers non-{@code null} elements from multiple concurrent
 * producers to a single consumer with explicit closing and cancellation
 * lifecycles.
 * Producers submit elements either non-blockingly through {@link #trySend(Object)}
 * or with bounded capacity backpressure through {@link #send(Object)}, while a
 * single consumer reads through blocking {@link #receive()} calls or non-blocking
 * {@link #tryReceive()} and batch {@link #drain(Consumer, int)} passes.
 *
 * <p>
 * Closing separates producer admission from consumer completion in the style of
 * Go channels. Calling {@link #close()} stops new submissions while preserving
 * already buffered elements until the consumer drains them, after which
 * {@link #receive()} returns {@code null} to end the consumer loop cleanly.
 * Calling {@link #cancel()} instead aborts pending work so the consumer discards
 * buffered elements immediately upon observing cancellation. An optional signal
 * callback coalesces arrival notifications for event-loop consumers such as tick
 * loops that sleep elsewhere rather than parking inside {@link #receive()}.
 *
 * @param <E> element type transferred through the channel
 * @author daoge_cmd
 */
public interface Channel<E> {

    /**
     * Creates an open unbounded multi-producer single-consumer channel without an
     * external arrival signal. Every submission while open succeeds without
     * capacity blocking, and blocking receives wake directly when elements arrive
     * or the channel closes.
     *
     * @param <E> element type transferred through the channel
     * @return a new open unbounded channel
     */
    static <E> Channel<E> unbounded() {
        return new MpscChannel<>(0, null);
    }

    /**
     * Creates an open unbounded multi-producer single-consumer channel that invokes
     * {@code onSignal} when elements arrive. Arrival signals coalesce so bursts of
     * submissions trigger at most one callback until the consumer polls or drains
     * the channel again.
     *
     * @param onSignal optional arrival callback invoked on producer threads, or
     *                 {@code null} when no external wake-up is needed
     * @param <E>      element type transferred through the channel
     * @return a new open unbounded channel
     */
    static <E> Channel<E> unbounded(Runnable onSignal) {
        return new MpscChannel<>(0, onSignal);
    }

    /**
     * Creates an open bounded multi-producer single-consumer channel with the
     * requested positive capacity. Full capacity causes {@link #trySend(Object)} to
     * return {@code false} immediately and {@link #send(Object)} to park the caller
     * until space becomes available or the channel closes.
     *
     * @param capacity maximum buffered elements; JCTools rounds up to the next
     *                 power of two when greater than two
     * @param <E>      element type transferred through the channel
     * @return a new open bounded channel
     * @throws IllegalArgumentException if {@code capacity} is not positive
     */
    static <E> Channel<E> bounded(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Channel capacity must be positive: " + capacity);
        }
        return new MpscChannel<>(capacity, null);
    }

    /**
     * Creates an open bounded multi-producer single-consumer channel with the
     * requested positive capacity and coalesced arrival callback. Producers invoke
     * {@code onSignal} at most once per burst until a consumer read rearms
     * notification delivery.
     *
     * @param capacity maximum buffered elements; JCTools rounds up to the next
     *                 power of two when greater than two
     * @param onSignal optional arrival callback invoked on producer threads, or
     *                 {@code null} when no external wake-up is needed
     * @param <E>      element type transferred through the channel
     * @return a new open bounded channel
     * @throws IllegalArgumentException if {@code capacity} is not positive
     */
    static <E> Channel<E> bounded(int capacity, Runnable onSignal) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Channel capacity must be positive: " + capacity);
        }
        return new MpscChannel<>(capacity, onSignal);
    }

    /**
     * Attempts to enqueue {@code element} immediately without waiting for buffer
     * space. Returns {@code true} when accepted into the channel, or {@code false}
     * when the channel is closed, cancelled, or at capacity.
     *
     * @param element non-{@code null} element to publish
     * @return {@code true} if the element entered the channel; {@code false} otherwise
     * @throws NullPointerException if {@code element} is {@code null}
     */
    boolean trySend(E element);

    /**
     * Enqueues {@code element}, parking the calling thread when a bounded channel
     * is temporarily full. Returns {@code true} once accepted, or {@code false} if
     * the channel is already closed or closes while waiting for capacity.
     *
     * <p>
     * Unbounded channels never wait for capacity and complete immediately unless
     * closed. Waiting threads unmount cleanly when running on JVM virtual threads,
     * and interruption aborts the wait with {@link InterruptedException} without
     * publishing the element.
     *
     * @param element non-{@code null} element to publish
     * @return {@code true} if accepted; {@code false} if closed or cancelled
     * @throws InterruptedException if interrupted while waiting for bounded space
     * @throws NullPointerException if {@code element} is {@code null}
     */
    boolean send(E element) throws InterruptedException;

    /**
     * Removes and returns the next buffered element, parking the single consumer
     * thread while the channel remains open and empty. Returns {@code null} once
     * the channel is closed and all accepted elements have been consumed, or
     * immediately after {@link #cancel()} discards remaining buffered elements.
     *
     * <p>
     * Only one consumer thread may invoke receive or drain operations concurrently
     * on the same instance. Interruption while parked throws
     * {@link InterruptedException} without removing a buffered element.
     *
     * @return the next element, or {@code null} when closed and drained
     * @throws InterruptedException if interrupted while waiting for an element
     */
    E receive() throws InterruptedException;

    /**
     * Removes and returns the next buffered element, waiting up to {@code timeout}
     * in {@code unit} before returning {@code null}. Returns {@code null} earlier
     * without waiting for the remaining timeout when the channel is cancelled or
     * reaches end-of-stream after {@link #close()}.
     *
     * @param timeout maximum duration to wait; nonpositive values poll once without parking
     * @param unit    time unit for {@code timeout}
     * @return the next element, or {@code null} on timeout or closed completion
     * @throws InterruptedException if interrupted while waiting
     * @throws NullPointerException if {@code unit} is {@code null}
     */
    E receive(long timeout, TimeUnit unit) throws InterruptedException;

    /**
     * Removes and returns one immediately available element on the single consumer
     * thread, or {@code null} when empty or cancelled. Observing cancellation also
     * clears any remaining buffered elements on the consumer side.
     *
     * @return an available element, or {@code null} when none can be consumed now
     */
    E tryReceive();

    /**
     * Consumes up to {@code maxElements} immediately available elements in FIFO
     * order on the single consumer thread. If {@code consumer} throws an exception,
     * the failing element has already been removed while later buffered elements
     * remain queued for subsequent drains.
     *
     * @param consumer    callback invoked for each removed element
     * @param maxElements maximum elements to process; nonpositive values return {@code 0}
     * @return number of elements passed to {@code consumer} before returning normally
     * @throws NullPointerException if {@code consumer} is {@code null}
     */
    int drain(Consumer<? super E> consumer, int maxElements);

    /**
     * Consumes all currently buffered elements in FIFO order on the single consumer
     * thread. Elements offered concurrently during execution may be included in the
     * same pass or left for a subsequent drain; cancellation clears buffered work
     * and returns {@code 0}.
     *
     * @param consumer callback invoked for each removed element
     * @return number of elements passed to {@code consumer} before returning normally
     * @throws NullPointerException if {@code consumer} is {@code null}
     */
    int drainAll(Consumer<? super E> consumer);

    /**
     * Discards all currently buffered elements from the single consumer thread
     * while keeping an open channel open for subsequent submissions. Only the
     * owning consumer thread may invoke this operation concurrently with
     * producers.
     */
    default void clear() {
        drainAll($ -> {
        });
    }

    /**
     * Closes the channel to future producer submissions while retaining buffered
     * elements for the consumer to drain. Returns {@code true} on the transition
     * from open to closed, or {@code false} if already closed or cancelled; parked
     * consumers and blocked producers are awakened before this method returns.
     *
     * @return {@code true} if this call closed the channel; {@code false} otherwise
     */
    boolean close();

    /**
     * Closes the channel and marks all remaining buffered elements for immediate
     * discard by the consumer side. Blocked producers and parked consumers are
     * awakened immediately, and subsequent consumer reads clear the backing queue
     * and report end-of-stream without invoking item handlers.
     */
    void cancel();

    /**
     * Returns whether {@link #close()} or {@link #cancel()} has already stopped
     * new producer submissions. Buffered elements may still remain readable after
     * {@link #close()} until the consumer finishes draining them.
     *
     * @return {@code true} if closed or cancelled
     */
    boolean isClosed();

    /**
     * Returns whether {@link #cancel()} has aborted remaining buffered elements.
     *
     * @return {@code true} if cancelled
     */
    boolean isCancelled();

    /**
     * Returns the approximate count of buffered elements currently held, or
     * {@code 0} once cancelled. Concurrent submissions and removals make this count
     * an informational snapshot rather than an admission reservation.
     *
     * @return approximate buffered element count
     */
    int size();

    /**
     * Returns whether no readable elements are currently buffered or the channel
     * has been cancelled.
     *
     * @return {@code true} if currently empty or cancelled
     */
    boolean isEmpty();
}
