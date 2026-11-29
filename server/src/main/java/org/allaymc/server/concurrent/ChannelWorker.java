package org.allaymc.server.concurrent;

import lombok.extern.slf4j.Slf4j;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * {@code ChannelWorker} runs a dedicated single-consumer loop over a
 * {@link Channel} and exposes structured lifecycle controls for graceful
 * draining, immediate cancellation, and termination joining.
 * Each worker starts one named platform or virtual thread that blocks in
 * {@link Channel#receive()} when idle, then processes batches of immediately
 * buffered items before parking again.
 *
 * <p>
 * Uncaught item-handler exceptions are logged per item rather than terminating
 * the worker thread, keeping background subsystems such as lighting or chunk
 * delivery alive across isolated failures. Calling {@link #shutdownGracefully()}
 * closes the channel so queued items finish running before exit, whereas
 * {@link #shutdownNow()} cancels queued items and interrupts the worker thread.
 * Both paths complete {@link #completionFuture()} in a {@code finally} block
 * after consumer-side cleanup finishes, allowing owners to await quiescence
 * before closing backing resources such as world storage.
 *
 * @param <E> element type consumed from the bound channel
 * @author daoge_cmd
 */
@Slf4j
public final class ChannelWorker<E> {

    /**
     * Default batch size drained after each blocking wakeup before re-checking
     * channel lifecycle state.
     */
    private static final int DEFAULT_BATCH_SIZE = 64;

    private final String name; // worker thread name used in logs and diagnostics
    private final Channel<E> channel; // bound single-consumer input channel
    private final Thread thread; // underlying platform or virtual consumer thread

    /**
     * {@code completion} completes on the worker thread inside its terminal
     * {@code finally} block after all handler callbacks and cancellation clears finish.
     */
    private final CompletableFuture<Void> completion = new CompletableFuture<>();

    /**
     * Creates and starts a worker consuming {@code channel} on a new platform or
     * virtual thread with the specified per-wakeup batch limit.
     */
    private ChannelWorker(String name, boolean virtual, Channel<E> channel, Consumer<? super E> handler, int batchSize) {
        this.name = Objects.requireNonNull(name, "name");
        this.channel = Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(handler, "handler");
        int effectiveBatch = Math.max(1, batchSize);
        var builder = virtual ? Thread.ofVirtual() : Thread.ofPlatform();
        this.thread = builder.name(name).start(() -> runLoop(handler, effectiveBatch));
    }

    /**
     * Starts a new worker over {@code channel} using the default batch size of
     * {@code 64} items per wakeup. Only this worker may consume from {@code channel}
     * once started.
     *
     * @param name    diagnostic thread name
     * @param virtual {@code true} for a virtual thread, {@code false} for a platform thread
     * @param channel single-consumer channel owned by this worker
     * @param handler callback invoked sequentially for each consumed element
     * @param <E>     element type consumed from {@code channel}
     * @return started worker handle
     */
    public static <E> ChannelWorker<E> start(String name, boolean virtual, Channel<E> channel, Consumer<? super E> handler) {
        return new ChannelWorker<>(name, virtual, channel, handler, DEFAULT_BATCH_SIZE);
    }

    /**
     * Starts a new worker over {@code channel} with an explicit batch limit per
     * wakeup cycle. Values below one are clamped to one item per cycle.
     *
     * @param name      diagnostic thread name
     * @param virtual   {@code true} for a virtual thread, {@code false} for a platform thread
     * @param channel   single-consumer channel owned by this worker
     * @param handler   callback invoked sequentially for each consumed element
     * @param batchSize maximum extra items drained immediately after a blocking receive
     * @param <E>       element type consumed from {@code channel}
     * @return started worker handle
     */
    public static <E> ChannelWorker<E> start(String name, boolean virtual, Channel<E> channel, Consumer<? super E> handler, int batchSize) {
        return new ChannelWorker<>(name, virtual, channel, handler, batchSize);
    }

    /**
     * Returns the channel consumed by this worker so producers can submit items.
     * Callers must not invoke consumer operations directly on the returned channel
     * while the worker remains alive.
     *
     * @return bound input channel
     */
    public Channel<E> channel() {
        return channel;
    }

    /**
     * Closes the channel to new submissions and lets the worker drain all already
     * buffered elements before exiting. Returns {@link #completionFuture()} so
     * callers can await worker termination asynchronously or join it.
     *
     * @return future completing once the worker exits
     */
    public CompletableFuture<Void> shutdownGracefully() {
        channel.close();
        return completion;
    }

    /**
     * Cancels the channel to discard buffered elements and interrupts the worker
     * thread to abort any blocking wait. In-flight handler work already executing
     * still runs until its callback returns before {@link #completionFuture()}
     * completes.
     *
     * @return future completing once the worker exits
     */
    public CompletableFuture<Void> shutdownNow() {
        // Cancel before interrupting so an awakened consumer immediately observes
        // cancellation rather than attempting another blocking receive.
        channel.cancel();
        thread.interrupt();
        return completion;
    }

    /**
     * Waits uninterruptibly-safe for the worker thread to finish exiting. If the
     * calling thread is interrupted while waiting, its interrupt status is restored
     * before rethrowing {@link CompletionException} or returning on completion.
     */
    public void join() {
        if (Thread.currentThread() == thread) {
            return;
        }
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    completion.get();
                    return;
                } catch (InterruptedException e) {
                    // Defer caller interruption while awaiting mandatory shutdown quiescence,
                    // then restore the interrupt flag before returning to the caller.
                    interrupted = true;
                } catch ( java.util.concurrent.ExecutionException e) {
                    throw new CompletionException(e.getCause());
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Waits up to {@code timeout} in {@code unit} for worker exit, returning
     * {@code true} if terminated within the deadline or {@code false} on timeout.
     *
     * @param timeout maximum wait duration
     * @param unit    time unit for {@code timeout}
     * @return {@code true} if the worker exited; {@code false} if the wait timed out
     * @throws InterruptedException if interrupted while waiting
     */
    public boolean join(long timeout, TimeUnit unit) throws InterruptedException {
        Objects.requireNonNull(unit, "unit");
        if (Thread.currentThread() == thread) {
            return true;
        }
        try {
            completion.get(timeout, unit);
            return true;
        } catch (TimeoutException e) {
            return false;
        } catch (java.util.concurrent.ExecutionException e) {
            throw new CompletionException(e.getCause());
        }
    }

    /**
     * Returns the future completed when the worker loop finishes all callbacks and
     * consumer-side queue cleanup.
     *
     * @return worker termination future
     */
    public CompletableFuture<Void> completionFuture() {
        return completion;
    }

    /**
     * Returns whether the worker loop has not yet completed termination.
     *
     * @return {@code true} while running
     */
    public boolean isRunning() {
        return !completion.isDone();
    }

    /**
     * Consumes items until {@code channel.receive()} reports end-of-stream or an
     * interrupt arrives after cancellation/close, isolating per-item handler
     * failures and clearing cancelled entries before completing {@code completion}.
     */
    private void runLoop(Consumer<? super E> handler, int batchSize) {
        try {
            while (!channel.isCancelled()) {
                final E first;
                try {
                    first = channel.receive();
                } catch (InterruptedException e) {
                    // Exit when interrupted for shutdown; otherwise clear transient interrupt
                    // state only if the channel remains open so an unintended interrupt does not
                    // silently kill a live service worker.
                    if (channel.isClosed()) {
                        break;
                    }
                    log.warn("Channel worker '{}' was interrupted while channel remained open", name);
                    continue;
                }
                if (first == null) {
                    break;
                }
                invokeSafely(handler, first);
                if (batchSize > 1 && !channel.isCancelled()) {
                    channel.drain(item -> invokeSafely(handler, item), batchSize - 1);
                }
            }
        } finally {
            // Ensure consumer-side cancellation cleanup runs before signaling completion
            // so queued references are released even when shutdownNow interrupted receive.
            if (channel.isCancelled()) {
                channel.tryReceive();
            }
            completion.complete(null);
        }
    }

    /**
     * Executes {@code handler} for one item and logs any thrown {@link Throwable}
     * other than fatal virtual-machine errors so subsequent channel items still run.
     */
    private void invokeSafely(Consumer<? super E> handler, E item) {
        try {
            handler.accept(item);
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable t) {
            // Isolate per-item callback failures so one malformed update or packet cannot
            // permanently terminate a long-lived worker thread.
            log.error("Unhandled exception in channel worker '{}'", name, t);
        }
    }
}
