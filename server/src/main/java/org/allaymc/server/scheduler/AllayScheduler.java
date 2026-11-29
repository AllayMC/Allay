package org.allaymc.server.scheduler;

import org.allaymc.api.scheduler.Scheduler;
import org.allaymc.api.scheduler.Task;
import org.allaymc.api.scheduler.TaskCreator;

import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@code AllayScheduler} dispatches tasks from a due-tick queue and tracks
 * their cancellation lifecycle. The owner advances the clock from one ticking
 * thread; synchronous callbacks execute there, while asynchronous callbacks run
 * on the supplied executor. A repeating registration leaves the queue during
 * execution and is reinserted after completion unless {@link #shutdown()} or
 * cancellation intervened.
 *
 * <p>
 * {@code tickCounter} is published as {@code volatile} so asynchronous
 * completions compute their next due deadline from the latest advanced tick.
 * {@link #cancelTask(RunningTaskInfo)} claims cancellation atomically through
 * {@link RunningTaskInfo#markCancelled()}, ensuring {@code onCancel()} and
 * {@code taskCount} bookkeeping run at most once across concurrent shutdown and
 * completion paths. Setting {@code stopped} during {@link #shutdown()} prevents
 * in-flight asynchronous repeating tasks from remaining queued after teardown.
 *
 * @author daoge_cmd
 */
public class AllayScheduler implements Scheduler {

    /**
     * {@code COMPARATOR} orders queue entries by due tick. Registrations sharing
     * a tick have no additional insertion-order guarantee within this ordering.
     */
    protected static final Comparator<RunningTaskInfo> COMPARATOR = Comparator.comparing(RunningTaskInfo::getNextRunTick);
    /**
     * {@code INITIAL_CAPACITY} sets the queue's initial allocation size without
     * imposing a limit on the number of scheduled tasks.
     */
    protected static final int INITIAL_CAPACITY = 11;

    /**
     * {@code asyncTaskExecutor} executes asynchronous callbacks. The scheduler
     * borrows this executor from its caller, who retains responsibility for
     * closing it.
     */
    protected final ExecutorService asyncTaskExecutor;
    /**
     * {@code queue} holds waiting entries. Executing asynchronous tasks are
     * absent until their completion path offers them again for a later due tick.
     */
    protected final PriorityBlockingQueue<RunningTaskInfo> queue = new PriorityBlockingQueue<>(INITIAL_CAPACITY, COMPARATOR);
    /**
     * {@code tickCounter} counts completed clock increments on the ticking
     * thread and is published as {@code volatile} for asynchronous rescheduling.
     */
    protected volatile long tickCounter;
    /**
     * {@code taskCount} counts registrations until cancellation bookkeeping
     * completes. It includes executing callbacks and does not represent the
     * physical size of {@code queue}.
     */
    protected AtomicInteger taskCount = new AtomicInteger(0);
    /**
     * {@code stopped} seals new registrations and prevents completing
     * asynchronous repeating tasks from remaining queued after {@link #shutdown()}.
     */
    protected final AtomicBoolean stopped = new AtomicBoolean(false);

    /**
     * Creates an empty scheduler with a zero tick counter and the supplied
     * asynchronous executor. The caller owns the executor and must provide one
     * that accepts submissions whenever asynchronous tasks become due.
     */
    public AllayScheduler(ExecutorService asyncTaskExecutor) {
        this.asyncTaskExecutor = asyncTaskExecutor;
    }

    /**
     * Advances the clock and drains entries already due at the resulting tick.
     * The owner must serialize calls because queue inspection, removal, and the
     * clock increment form no atomic operation. Creator validity is checked
     * before dispatch, so invalidation after asynchronous submission does not
     * retract that callback. Work queued by a synchronous callback can be
     * drained during this same call when its due tick is already reached.
     *
     * <p>
     * Executor rejection, validity-check failures, and cancellation-hook
     * failures in the pre-dispatch rejection path propagate to the ticking
     * caller; the removed entry is not restored. Once execution starts,
     * {@link #runTask(RunningTaskInfo)} applies its own exception handling.
     */
    @Override
    public void tick() {
        tickCounter++;
        while (!queue.isEmpty() && queue.peek().getNextRunTick() <= tickCounter) {
            var taskInfo = queue.poll();
            // A cancelled repeating entry can remain queued after completion.
            // Check it before dispatch so that reinsertion cannot invoke it again.
            if (taskInfo.isCancelled() || !taskInfo.getCreator().isValid()) {
                cancelTask(taskInfo);
                continue;
            }

            // Remove the entry before submitting its callback; only completion
            // reinserts repeating work, so one registration is not dispatched again here.
            if (taskInfo.isAsync()) {
                asyncTaskExecutor.submit(() -> runTask(taskInfo));
            } else {
                runTask(taskInfo);
            }
        }
    }

    /**
     * Registers one invocation with a due tick calculated from the current
     * counter and delay. Nonpositive delays remain eligible for the next queue
     * scan; the registration is cancelled after its callback finishes.
     */
    @Override
    public void scheduleDelayed(TaskCreator creator, Task task, int delay, boolean async) {
        addTask(new RunningTaskInfo(creator, task, delay, 0, async));
    }

    /**
     * Registers repetition whose first due tick includes the positive period.
     * A nonpositive period is classified as one-shot work with zero delay, so
     * it does not repeatedly execute within a single tick.
     */
    @Override
    public void scheduleRepeating(TaskCreator creator, Task task, int period, boolean async) {
        addTask(new RunningTaskInfo(creator, task, 0, period, async));
    }

    /**
     * Returns the counter most recently advanced by the ticking thread.
     */
    @Override
    public long getTicks() {
        return tickCounter;
    }

    /**
     * Returns the current registration count maintained by cancellation
     * bookkeeping. Executing tasks contribute to this value, and a cancelled
     * repeating entry can remain queued after it no longer contributes.
     */
    @Override
    public int getRunningTaskCount() {
        return taskCount.get();
    }

    /**
     * Marks this scheduler stopped and cancels every waiting entry drained from
     * {@code queue}. In-flight asynchronous repeating tasks that finish
     * concurrently observe {@code stopped} during finalization and cancel
     * themselves instead of remaining queued.
     */
    @Override
    public void shutdown() {
        stopped.set(true);
        RunningTaskInfo info;
        while ((info = queue.poll()) != null) {
            cancelTask(info);
        }
    }

    /**
     * Invokes a dispatched callback and resolves its next lifecycle step.
     * Returning {@code false} requests cancellation; caught exceptions are
     * reported through the task's error hook before cancellation is attempted.
     *
     * <p>
     * Finalization clears the running flag and cancels one-shot, already
     * cancelled, or post-shutdown entries. Active repeating entries reinsert
     * themselves and recheck {@code stopped} afterward so a concurrent
     * {@link #shutdown()} cannot leave a reinserted task stranded in {@code queue}.
     */
    protected void runTask(RunningTaskInfo info) {
        var task = info.getTask();
        try {
            info.setRunning(true);
            if (!task.onRun()) {
                cancelTask(info);
            }
        } catch (Exception exception) {
            // Give the task its failure before cancellation; an error hook that
            // throws prevents this path's later cancellation request from being reached.
            task.onError(exception);
            cancelTask(info);
        } finally {
            info.setRunning(false);
            if (!info.isRepeating() || info.isCancelled() || stopped.get()) {
                cancelTask(info);
            } else {
                addTask(info, false);
                // Re-verify stopped after queue insertion so a concurrent shutdown drain
                // that ran just before queue.offer cannot miss cancelling this task.
                if (stopped.get() && queue.remove(info)) {
                    cancelTask(info);
                }
            }
        }
    }

    /**
     * Atomically claims cancellation on {@code info}, invokes {@code onCancel()},
     * and decrements {@code taskCount} once. Subsequent or racing calls return
     * immediately without repeating either side effect.
     */
    protected void cancelTask(RunningTaskInfo info) {
        if (!info.markCancelled()) {
            return;
        }
        try {
            info.getTask().onCancel();
        } finally {
            // Decrement taskCount even if onCancel throws so registration accounting
            // never leaks permanently after a faulty user cancellation hook.
            taskCount.decrementAndGet();
        }
    }

    /**
     * Enqueues a newly created registration and adds it to the live count, or
     * cancels it immediately if {@link #shutdown()} has already been called.
     */
    protected void addTask(RunningTaskInfo taskInfo) {
        if (stopped.get()) {
            taskInfo.markCancelled();
            taskInfo.getTask().onCancel();
            return;
        }
        addTask(taskInfo, true);
        if (stopped.get() && queue.remove(taskInfo)) {
            cancelTask(taskInfo);
        }
    }

    /**
     * Calculates an entry's next due tick and offers it to the waiting queue.
     * Repeating entries use their period; other entries use their delay. The
     * calculation uses the current scheduler counter, so asynchronous completion
     * schedules from completion time rather than from its previous deadline.
     *
     * <p>
     * Queue publication precedes the optional first-registration count increase;
     * these separate operations do not provide an atomic admission snapshot to
     * a concurrent ticking thread or count observer.
     */
    protected void addTask(RunningTaskInfo taskInfo, boolean firstTime) {
        // Complete the queue key before publication because the priority queue
        // does not reorder entries when their due-tick field changes after insertion.
        taskInfo.setNextRunTick(tickCounter + (taskInfo.isRepeating() ? taskInfo.getPeriod() : taskInfo.getDelay()));
        queue.offer(taskInfo);
        if (firstTime) {
            taskCount.incrementAndGet();
        }
    }
}
