package org.allaymc.server.concurrent;

import lombok.extern.slf4j.Slf4j;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

/**
 * {@code Mailbox} provides a single-writer task inbox implementing {@link Executor}
 * over an unbounded {@link Channel} for tick-driven owners such as worlds and
 * dimensions.
 * External threads, network handlers, and asynchronous {@link CompletableFuture}
 * stages submit work through {@link #execute(Runnable)}, {@link #tryExecute(Runnable)},
 * or {@link #submit(Callable)}, while the owning loop drains queued tasks during
 * its tick, idle, and shutdown phases.
 *
 * <p>
 * When configured with a loop wake-up callback, arrival signaling coalesces bursts
 * of submissions into one wake-up per drain cycle. While a drain is actively
 * running on {@code activeDrainingThread}, {@link #isOwnerThread()} identifies
 * reentrant calls from inside drained tasks so request-reply helpers such as
 * {@link #submitOrInline(Supplier)} can avoid self-deadlock. Closing seals new
 * submissions without discarding tasks already queued before shutdown, allowing
 * a final {@link #drainAll()} pass to complete pending lifecycle transitions.
 *
 * @author daoge_cmd
 */
@Slf4j
public final class Mailbox implements Executor {

    private final String name; // owner identifier included in failure diagnostics
    private final Channel<Runnable> channel; // underlying MPSC task queue with coalesced signal
    private final boolean rejectAfterClose; // whether execute(Runnable) throws after close

    /**
     * {@code activeDrainingThread} identifies the thread currently executing a
     * {@code drain} or {@code drainAll} pass, or {@code null} between passes.
     */
    private volatile Thread activeDrainingThread;

    /**
     * Creates an open mailbox without an arrival signal that silently drops
     * post-close {@link #execute(Runnable)} submissions after logging a debug note.
     *
     * @param name diagnostic name of the owning subsystem
     */
    public Mailbox(String name) {
        this(name, null, false);
    }

    /**
     * Creates an open mailbox that invokes {@code onWakeUp} with burst coalescing
     * when tasks arrive and drops post-close {@link #execute(Runnable)} calls
     * without throwing {@link RejectedExecutionException}.
     *
     * @param name     diagnostic name of the owning subsystem
     * @param onWakeUp optional callback waking the owning loop when idle
     */
    public Mailbox(String name, Runnable onWakeUp) {
        this(name, onWakeUp, false);
    }

    /**
     * Creates an open mailbox with explicit wake-up and post-close rejection policy.
     * Setting {@code rejectAfterClose} to {@code false} keeps late {@link CompletableFuture}
     * continuations during world shutdown from raising unhandled rejection errors
     * on background pools, while callers needing explicit admission status use
     * {@link #tryExecute(Runnable)}.
     *
     * @param name             diagnostic name of the owning subsystem
     * @param onWakeUp         optional callback waking the owning loop when idle
     * @param rejectAfterClose whether {@link #execute(Runnable)} throws when closed
     */
    public Mailbox(String name, Runnable onWakeUp, boolean rejectAfterClose) {
        this.name = Objects.requireNonNull(name, "name");
        this.channel = Channel.unbounded(onWakeUp);
        this.rejectAfterClose = rejectAfterClose;
    }

    /**
     * Enqueues {@code command} for execution on the owning consumer context.
     * When already closed, throws {@link RejectedExecutionException} if configured
     * with {@code rejectAfterClose}, or logs at debug level and discards {@code command}.
     */
    @Override
    public void execute(Runnable command) {
        Objects.requireNonNull(command, "command");
        if (!channel.trySend(command)) {
            if (rejectAfterClose) {
                throw new RejectedExecutionException("Mailbox '" + name + "' is closed");
            }
            // Late async continuations can race world shutdown; log and drop instead of
            // failing background ForkJoinPool or virtual-thread completion stages.
            log.debug("Dropped task submitted to closed mailbox '{}'", name);
        }
    }

    /**
     * Attempts to enqueue {@code command} for execution on the owning context,
     * returning {@code false} when the mailbox has already been closed or cancelled.
     *
     * @param command non-{@code null} task to run on the owner context
     * @return {@code true} if accepted into the mailbox; {@code false} if closed
     */
    public boolean tryExecute(Runnable command) {
        Objects.requireNonNull(command, "command");
        return channel.trySend(command);
    }

    /**
     * Submits {@code task} to run on the owner context and returns a future
     * completed with its result or thrown failure. If the mailbox is closed, the
     * returned future completes exceptionally with {@link RejectedExecutionException}.
     *
     * @param task computation to run on the owner context
     * @param <R>  result type produced by {@code task}
     * @return future completed after the owner drains and runs {@code task}
     */
    public <R> CompletableFuture<R> submit(Callable<R> task) {
        Objects.requireNonNull(task, "task");
        var future = new CompletableFuture<R>();
        boolean accepted = channel.trySend(() -> {
            try {
                future.complete(task.call());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        if (!accepted) {
            future.completeExceptionally(new RejectedExecutionException("Mailbox '" + name + "' is closed"));
        }
        return future;
    }

    /**
     * Runs {@code supplier} immediately when the caller is already draining this
     * mailbox, or enqueues it via {@link #submit(Callable)} otherwise. Callers on
     * unknown threads can therefore await owner-confined state without risking
     * self-deadlock when invoked reentrantly from an active mailbox callback.
     *
     * @param supplier computation reading or mutating owner-confined state
     * @param <R>      result type produced by {@code supplier}
     * @return completed future when inline, or queued future otherwise
     */
    public <R> CompletableFuture<R> submitOrInline(Supplier<R> supplier) {
        Objects.requireNonNull(supplier, "supplier");
        if (isOwnerThread()) {
            try {
                return CompletableFuture.completedFuture(supplier.get());
            } catch (Throwable t) {
                return CompletableFuture.failedFuture(t);
            }
        }
        return submit(supplier::get);
    }

    /**
     * Executes up to {@code maxTasks} queued tasks on the calling owner thread,
     * isolating uncaught task exceptions so one failing callback does not abort
     * subsequent mailbox entries.
     *
     * @param maxTasks maximum tasks to execute; nonpositive values return {@code 0}
     * @return number of tasks executed
     */
    public int drain(int maxTasks) {
        if (maxTasks <= 0) {
            return 0;
        }
        Thread previous = activeDrainingThread;
        activeDrainingThread = Thread.currentThread();
        try {
            return channel.drain(this::runSafely, maxTasks);
        } finally {
            activeDrainingThread = previous;
        }
    }

    /**
     * Executes all currently queued tasks on the calling owner thread, including
     * tasks enqueued reentrantly by callbacks during the drain pass, until the
     * underlying channel becomes empty or cancelled.
     *
     * @return total number of tasks executed across the pass
     */
    public int drainAll() {
        Thread previous = activeDrainingThread;
        activeDrainingThread = Thread.currentThread();
        try {
            int total = 0;
            int drained;
            // Repeat until empty so lifecycle callbacks that enqueue follow-up cleanup
            // during shutdown complete within the same deterministic drain barrier.
            while ((drained = channel.drainAll(this::runSafely)) > 0) {
                total += drained;
            }
            return total;
        } finally {
            activeDrainingThread = previous;
        }
    }

    /**
     * Seals the mailbox against new submissions while retaining already queued
     * tasks for a final {@link #drainAll()} pass. Repeated calls return
     * {@code false} without affecting buffered work.
     *
     * @return {@code true} if this call transitioned the mailbox to closed
     */
    public boolean close() {
        return channel.close();
    }

    /**
     * Seals the mailbox and marks remaining queued tasks for immediate discard on
     * the next consumer interaction. Subsequent task submissions are rejected.
     */
    public void cancel() {
        channel.cancel();
    }

    /**
     * Returns whether {@link #close()} or {@link #cancel()} has already been called.
     *
     * @return {@code true} if closed or cancelled
     */
    public boolean isClosed() {
        return channel.isClosed();
    }

    /**
     * Returns whether the calling thread is currently executing inside {@link #drain(int)}
     * or {@link #drainAll()} for this mailbox.
     *
     * @return {@code true} if the current thread is actively draining this mailbox
     */
    public boolean isOwnerThread() {
        return activeDrainingThread == Thread.currentThread();
    }

    /**
     * Returns the approximate count of pending tasks currently buffered.
     *
     * @return approximate pending task count
     */
    public int pendingCount() {
        return channel.size();
    }

    /**
     * Returns whether at least one task is currently buffered for execution.
     *
     * @return {@code true} if non-empty and not cancelled
     */
    public boolean hasPendingWork() {
        return !channel.isEmpty();
    }

    /**
     * Runs one queued task and logs any uncaught non-fatal {@link Throwable} so
     * later mailbox entries continue executing.
     */
    private void runSafely(Runnable task) {
        try {
            task.run();
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable t) {
            // Log and continue draining so an isolated callback failure cannot stall
            // subsequent world or dimension lifecycle operations queued behind it.
            log.error("Unhandled exception while executing task in mailbox '{}'", name, t);
        }
    }
}
