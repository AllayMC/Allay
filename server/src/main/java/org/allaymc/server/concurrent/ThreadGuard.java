package org.allaymc.server.concurrent;

import org.allaymc.api.world.Dimension;
import org.allaymc.api.world.World;
import org.allaymc.api.world.WorldState;
import org.allaymc.server.world.AllayDimension;
import org.allaymc.server.world.AllayWorld;

import java.util.Objects;

/**
 * {@code ThreadGuard} enforces runtime thread-confinement invariants for
 * single-writer server, world, and dimension subsystems when diagnostics are
 * enabled.
 * Passive annotations such as {@code @CallerThread} and {@code @NotThreadSafe}
 * document intended execution contexts at compile time, whereas this guard turns
 * those boundaries into fail-fast {@link IllegalStateException} checks during
 * testing and debug runs.
 *
 * <p>
 * Checks activate automatically when JVM assertions ({@code -ea}) are enabled,
 * when the {@code allay.thread-checks} system property is {@code true}, or when
 * server debug mode enables them through {@link #setEnabled(boolean)}. When
 * disabled, scope wrappers invoke actions directly without touching
 * {@link ThreadLocal} storage so virtual threads incur no thread-local map
 * allocation. Unstarted worlds and mock test fixtures without a live ticking
 * thread pass context checks automatically, while parallel read-only phases such
 * as parallel entity AI reject mutating calls unconditionally when enabled.
 *
 * @author daoge_cmd
 */
public final class ThreadGuard {

    /**
     * System property name overriding the initial assertion-derived check flag.
     */
    public static final String PROPERTY_NAME = "allay.thread-checks";

    /**
     * {@code SCOPE} holds the current thread's nested world, dimension, and
     * read-only parallel phase markers while {@code enabled} is {@code true}.
     */
    private static final ThreadLocal<Scope> SCOPE = new ThreadLocal<>();

    /**
     * {@code enabled} controls whether scope bindings and context assertions run;
     * defaults to JVM assertion status or {@code -Dallay.thread-checks=true}.
     */
    private static volatile boolean enabled = resolveInitialEnabled();

    /**
     * {@code serverThread} tracks the active main server loop thread between
     * server startup and shutdown completion, or {@code null} when inactive.
     */
    private static volatile Thread serverThread;

    /**
     * Prevents instantiation of this static diagnostic guard class.
     */
    private ThreadGuard() {
    }

    /**
     * Computes the initial enabled state from the explicit system property when
     * present, falling back to JVM assertion enablement on {@code ThreadGuard}.
     */
    private static boolean resolveInitialEnabled() {
        String configured = System.getProperty(PROPERTY_NAME);
        if (configured != null) {
            return Boolean.parseBoolean(configured);
        }
        return ThreadGuard.class.desiredAssertionStatus();
    }

    /**
     * Returns whether runtime thread-confinement assertions are currently active.
     *
     * @return {@code true} when checks and scope tracking are enabled
     */
    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * Updates whether runtime thread-confinement assertions and scope bindings are
     * active. Server startup invokes this when debug mode is configured, and tests
     * restore the previous value after exercising guard failures.
     *
     * @param flag {@code true} to enable runtime checks; {@code false} to disable
     */
    public static void setEnabled(boolean flag) {
        enabled = flag;
    }

    /**
     * Records or clears the active server main-loop thread used by
     * {@link #ensureServerThread(String)}. Passing {@code null} clears the binding
     * after server shutdown finishes.
     *
     * @param thread active server loop thread, or {@code null} when stopped
     */
    public static void bindServerThread(Thread thread) {
        serverThread = thread;
    }

    /**
     * Executes {@code action} with {@code world} bound as the current thread's
     * active world scope when checks are enabled, restoring any outer scope in
     * {@code finally} and removing empty thread-local state.
     *
     * @param world  world whose serial tick, idle, or shutdown phase is running
     * @param action callback executed within the world scope
     */
    public static void runWithWorld(World world, Runnable action) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(action, "action");
        if (!enabled) {
            action.run();
            return;
        }
        Scope previous = SCOPE.get();
        boolean readOnly = previous != null && previous.parallelReadOnly();
        SCOPE.set(new Scope(world, null, readOnly));
        try {
            action.run();
        } finally {
            restoreScope(previous);
        }
    }

    /**
     * Executes {@code action} with {@code dimension} bound as the current thread's
     * exclusive dimension scope when checks are enabled. Binding a dimension works
     * identically whether dimensions tick sequentially on the world thread or
     * concurrently on compute or virtual worker threads.
     *
     * @param dimension dimension whose exclusive tick, mailbox drain, or shutdown runs
     * @param action    callback executed within the dimension scope
     */
    public static void runWithDimension(Dimension dimension, Runnable action) {
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(action, "action");
        if (!enabled) {
            action.run();
            return;
        }
        Scope previous = SCOPE.get();
        boolean readOnly = previous != null && previous.parallelReadOnly();
        SCOPE.set(new Scope(dimension.getWorld(), dimension, readOnly));
        try {
            action.run();
        } finally {
            restoreScope(previous);
        }
    }

    /**
     * Executes {@code action} marked as a parallel read-only phase such as
     * {@code EntityParallelTickComponent.parallelTick()}. Any attempt to invoke a
     * guarded world, dimension, or server mutator within {@code action} throws
     * {@link IllegalStateException} when checks are enabled.
     *
     * @param action parallel computation prohibited from mutating shared world state
     */
    public static void runInParallelReadOnly(Runnable action) {
        Objects.requireNonNull(action, "action");
        if (!enabled) {
            action.run();
            return;
        }
        Scope previous = SCOPE.get();
        World world = previous != null ? previous.world() : null;
        Dimension dimension = previous != null ? previous.dimension() : null;
        SCOPE.set(new Scope(world, dimension, true));
        try {
            action.run();
        } finally {
            restoreScope(previous);
        }
    }

    /**
     * Verifies that the caller runs on the bound server main thread and outside any
     * parallel read-only phase when checks are enabled. Calls before a server loop
     * binds {@code serverThread} pass so standalone unit tests remain unaffected.
     *
     * @param operation description of the guarded server-thread operation
     * @throws IllegalStateException if called off the server thread or in a read-only phase
     */
    public static void ensureServerThread(String operation) {
        if (!enabled) {
            return;
        }
        Scope scope = SCOPE.get();
        if (scope != null && scope.parallelReadOnly()) {
            throw illegalAccess(operation, "server thread", "parallel read-only phase");
        }
        Thread expected = serverThread;
        if (expected != null && Thread.currentThread() != expected) {
            throw illegalAccess(operation, "server thread [" + expected.getName() + "]", describeCurrentContext(scope));
        }
    }

    /**
     * Verifies that the caller owns {@code world}'s execution context and is not in
     * a parallel read-only phase when checks are enabled. Unstarted, stopped, and
     * mocked worlds pass without throwing.
     *
     * @param world     target world being accessed or mutated
     * @param operation description of the guarded world operation
     * @throws IllegalStateException if called from an unrelated thread or read-only phase
     */
    public static void ensureWorldThread(World world, String operation) {
        if (!enabled || world == null) {
            return;
        }
        Scope scope = SCOPE.get();
        if (scope != null && scope.parallelReadOnly()) {
            throw illegalAccess(operation, "world '" + world.getName() + "'", "parallel read-only phase");
        }
        if (!(world instanceof AllayWorld allayWorld) || !isWorldActivelyGuarded(allayWorld)) {
            return;
        }
        if (Thread.currentThread() == allayWorld.getWorldThread() || (scope != null && scope.world() == world)) {
            return;
        }
        throw illegalAccess(operation, "world '" + world.getName() + "'", describeCurrentContext(scope));
    }

    /**
     * Verifies that the caller currently owns exclusive mutation access to
     * {@code dimension} and is outside any parallel read-only phase. Access is
     * permitted when {@code dimension} is bound in {@code SCOPE}, when no dimension
     * scope is bound and the caller is the owning world's thread during serial
     * world phases, or when the owning world has not started ticking.
     *
     * @param dimension target dimension whose non-thread-safe state is accessed
     * @param operation description of the guarded dimension operation
     * @throws IllegalStateException if called from another thread, another parallel
     *                               dimension scope, or a parallel read-only phase
     */
    public static void ensureDimensionContext(Dimension dimension, String operation) {
        if (!enabled || dimension == null) {
            return;
        }
        Scope scope = SCOPE.get();
        if (scope != null && scope.parallelReadOnly()) {
            throw illegalAccess(operation, formatDimension(dimension), "parallel read-only phase");
        }
        if (scope != null && scope.dimension() != null) {
            if (scope.dimension() == dimension) {
                return;
            }
            throw illegalAccess(operation, formatDimension(dimension), describeCurrentContext(scope));
        }
        if (!(dimension instanceof AllayDimension allayDimension)) {
            return;
        }
        AllayWorld world = allayDimension.getWorld();
        if (world == null || !isWorldActivelyGuarded(world)) {
            return;
        }
        if (allayDimension.getMailbox().isOwnerThread()) {
            return;
        }
        Thread activeDimThread = allayDimension.getActiveThread();
        if (activeDimThread != null) {
            if (Thread.currentThread() == activeDimThread) {
                return;
            }
            throw illegalAccess(operation, formatDimension(dimension), describeCurrentContext(scope));
        }
        if (!world.isInParallelDimensionPhase() && Thread.currentThread() == world.getWorldThread()) {
            return;
        }
        throw illegalAccess(operation, formatDimension(dimension), describeCurrentContext(scope));
    }

    /**
     * Returns whether the calling thread currently holds valid exclusive mutation
     * context for {@code dimension}, regardless of whether diagnostic assertions
     * are enabled. Callers such as {@link AllayDimension} use this check to decide
     * whether a request can execute inline or must be enqueued into {@link Mailbox}.
     *
     * @param dimension target dimension to test
     * @return {@code true} if the current thread exclusively owns {@code dimension} now
     */
    public static boolean isInDimensionContext(AllayDimension dimension) {
        Objects.requireNonNull(dimension, "dimension");
        if (dimension.getMailbox().isOwnerThread()) {
            return true;
        }
        Scope scope = enabled ? SCOPE.get() : null;
        if (scope != null && scope.parallelReadOnly()) {
            return false;
        }
        if (scope != null && scope.dimension() != null) {
            return scope.dimension() == dimension;
        }
        AllayWorld world = dimension.getWorld();
        if (world == null) {
            return true;
        }
        Thread worldThread = world.getWorldThread();
        if (worldThread == null || worldThread.getState() == Thread.State.NEW || world.getState() == WorldState.STOPPED) {
            return true;
        }
        // During parallel dimension ticking, worldThread blocks inside join() while
        // worker threads hold dimension-specific activeThread ownership.
        Thread activeDimThread = dimension.getActiveThread();
        if (activeDimThread != null) {
            return Thread.currentThread() == activeDimThread;
        }
        return !world.isInParallelDimensionPhase() && Thread.currentThread() == worldThread;
    }

    /**
     * Restores {@code previous} in {@code SCOPE}, removing the thread-local entry
     * altogether when exiting the outermost scope so virtual threads retain no map.
     */
    private static void restoreScope(Scope previous) {
        if (previous == null) {
            SCOPE.remove();
        } else {
            SCOPE.set(previous);
        }
    }

    /**
     * Returns whether {@code world} has started its ticking thread and has not yet
     * reached terminal {@code WorldState.STOPPED}.
     */
    private static boolean isWorldActivelyGuarded(AllayWorld world) {
        Thread worldThread = world.getWorldThread();
        return worldThread != null
                && worldThread.getState() != Thread.State.NEW
                && world.getState() != WorldState.STOPPED;
    }

    /**
     * Formats a diagnostic label naming {@code dimension} and its owning world,
     * tolerating partially mocked test dimensions without initialized types.
     */
    private static String formatDimension(Dimension dimension) {
        World world = dimension.getWorld();
        String worldName = world != null ? world.getName() : "<unattached>";
        var dimType = dimension.getDimensionType();
        String dimId = dimType != null && dimType.getIdentifier() != null
                ? dimType.getIdentifier().toString()
                : "<unknown>";
        return "dimension '" + worldName + ":" + dimId + "'";
    }

    /**
     * Formats the calling thread name and any active {@code Scope} for failure messages.
     */
    private static String describeCurrentContext(Scope scope) {
        String base = "thread '" + Thread.currentThread().getName() + "'";
        if (scope == null) {
            return base;
        }
        if (scope.dimension() != null) {
            return base + " in " + formatDimension(scope.dimension());
        }
        if (scope.world() != null) {
            return base + " in world '" + scope.world().getName() + "'";
        }
        return base;
    }

    /**
     * Builds an {@link IllegalStateException} describing an illegal cross-thread or
     * read-only-phase access attempt.
     */
    private static IllegalStateException illegalAccess(String operation, String expected, String actual) {
        return new IllegalStateException(
                "Illegal thread access during '" + operation + "': expected " + expected + ", but called from " + actual
        );
    }

    /**
     * {@code Scope} captures immutable nested execution markers bound on {@code SCOPE}.
     *
     * @param world            currently active world, or {@code null}
     * @param dimension        currently active dimension, or {@code null}
     * @param parallelReadOnly {@code true} when mutating operations are forbidden
     */
    private record Scope(World world, Dimension dimension, boolean parallelReadOnly) {
    }
}
