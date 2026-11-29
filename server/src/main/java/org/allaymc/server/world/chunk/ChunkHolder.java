package org.allaymc.server.world.chunk;

import com.google.common.base.Preconditions;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.allaymc.api.annotation.NotThreadSafe;
import org.allaymc.api.eventbus.event.world.ChunkLoadEvent;
import org.allaymc.api.eventbus.event.world.ChunkUnloadEvent;
import org.allaymc.api.server.Server;
import org.allaymc.api.world.Dimension;
import org.allaymc.api.world.chunk.Chunk;
import org.allaymc.api.world.chunk.ChunkState;
import org.allaymc.api.world.generator.WorldGenerator;
import org.allaymc.api.world.storage.WorldStorage;
import org.allaymc.server.AllayServer;
import org.allaymc.server.concurrent.ThreadGuard;
import org.allaymc.server.world.generator.ChunkPyramid;
import org.allaymc.server.world.generator.ChunkStep;
import org.allaymc.server.world.manager.AllayChunkManager;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * {@code ChunkHolder} coordinates a chunk's storage read, generation stages,
 * residency countdown, and eventual unload within its dimension.
 * External callers may raise {@code targetState} or zero {@code removeCountDown}
 * atomically from any thread, while holder ticks and all asynchronous read,
 * generation, and write completion callbacks execute serialized on the chunk
 * manager's {@code completionMailbox} under {@link ThreadGuard}.
 *
 * <p>
 * A generation step reserves neighboring dependencies and marks its write
 * region busy on the dimension context before dispatching work to the compute
 * executor; completion returns through {@code completionMailbox} to advance
 * {@link ChunkState}, fire {@link ChunkLoadEvent} on the dimension context, and
 * release regional reservations in a {@code finally} block. Unloading similarly
 * completes {@code unloadFuture} and removes the holder on the dimension
 * context even when the backing storage write fails exceptionally.
 *
 * @author daoge_cmd
 */
@Slf4j
@NotThreadSafe
public final class ChunkHolder {

    /**
     * The chunk manager that owns this chunk holder.
     */
    private final AllayChunkManager chunkManager;
    /**
     * The dimension that this chunk belongs to.
     */
    private final Dimension dimension;
    /**
     * {@code worldGenerator} supplies the generator for this holder's chunk
     * generation steps.
     */
    private final WorldGenerator worldGenerator;
    /**
     * {@code worldStorage} supplies persistence operations for reading and
     * writing this holder's chunk.
     */
    private final WorldStorage worldStorage;
    /**
     * The x coordinate of the chunk in the world.
     */
    @Getter
    private final int x;
    /**
     * The z coordinate of the chunk in the world.
     */
    @Getter
    private final int z;
    /**
     * {@code loadFuture} completes after {@code FULL} load hooks and event
     * delivery. Unloading a proto chunk cancels this shared future.
     */
    @Getter
    private final CompletableFuture<Chunk> loadFuture;
    /**
     * {@code unloadFuture} completes on the dimension mailbox after the unload
     * storage write finishes, including logged exceptional write completions.
     */
    @Getter
    private final CompletableFuture<Void> unloadFuture;
    /**
     * {@code chunk} holds the shared chunk reference, initially {@code null},
     * published as {@code volatile} when the read completion runs on the
     * dimension mailbox.
     */
    @Getter
    private volatile Chunk chunk;
    /**
     * {@code locked} gates overlapping holder work on the dimension context
     * and publishes busy state to concurrent availability readers.
     */
    private volatile boolean locked;
    /**
     * {@code targetState} holds the highest requested generation stage,
     * monotonically raised across concurrent load callers.
     */
    private final AtomicReference<ChunkState> targetState = new AtomicReference<>();
    /**
     * {@code removeCountDown} counts remaining idle ticks before removal;
     * setting zero requests unloading on the next unlocked holder tick.
     */
    private final AtomicInteger removeCountDown;

    /**
     * Creates a holder marked busy until {@code chunkReadFuture} completes on
     * the chunk manager's {@code completionMailbox}. Failed reads fall back to
     * an empty {@code FULL} void chunk, {@code FULL} results invoke load hooks
     * and {@link ChunkLoadEvent} on the dimension context, and {@code locked}
     * always releases in {@code finally}.
     */
    public ChunkHolder(AllayChunkManager chunkManager, int x, int z, CompletableFuture<Chunk> chunkReadFuture) {
        this.chunkManager = chunkManager;
        this.dimension = chunkManager.getDimension();
        this.worldGenerator = chunkManager.getWorldGenerator();
        this.worldStorage = chunkManager.getWorldStorage();
        this.x = x;
        this.z = z;
        this.loadFuture = new CompletableFuture<>();
        this.unloadFuture = new CompletableFuture<>();
        this.removeCountDown = new AtomicInteger(AllayServer.getSettings().worldSettings().removeUnusedProtoChunkCycle());
        // Reserve the busy flag before publishing the holder or attaching its
        // mailbox continuation so ticks never inspect an unassigned chunk.
        this.locked = true;
        chunkReadFuture.whenCompleteAsync((c, t) -> {
            try {
                if (t != null) {
                    log.error("Error while loading chunk ({},{}) !", x, z, t);
                    // A failed read becomes an empty FULL chunk rather than an
                    // exceptional load future; later saves can therefore persist
                    // this replacement content.
                    this.chunk = AllayUnsafeChunk.builder().voidChunk(x, z, this.dimension.getDimensionType()).toSafeChunk();
                } else {
                    this.chunk = c;
                }
                if (this.chunk.getState() == ChunkState.FULL) {
                    onChunkLoad();
                }
            } finally {
                this.unlock();
            }
        }, chunkManager.getCompletionMailbox());
    }

    /**
     * Returns whether the held chunk is {@code FULL} and no removal request is
     * pending. Generation completion and current availability are separate: a
     * zero {@code removeCountDown} hides even a fully generated chunk before
     * persistence and holder removal finish. A completed {@code loadFuture}
     * therefore does not override a later removal request. A storage read that
     * has not supplied {@code chunk} reports {@code NEW} through
     * {@code getCurrentState()} and cannot satisfy this availability check.
     */
    public boolean isValidFullChunk() {
        return isFullChunk() && !isUnloading();
    }

    /**
     * Returns whether work holds the busy flag or at least one loader
     * references the chunk. The busy check short-circuits access while storage
     * has not yet supplied the chunk.
     */
    public boolean isUsed() {
        return isLocked() || this.chunk.getChunkLoaderCount() != 0;
    }

    /**
     * Returns whether the current effective generation stage is {@code FULL}.
     */
    private boolean isFullChunk() {
        return getCurrentState() == ChunkState.FULL;
    }

    /**
     * Returns the held chunk's generation stage, using {@code NEW} while storage has
     * not supplied a chunk. This fallback describes progress only and does not
     * publish a usable empty chunk.
     */
    private ChunkState getCurrentState() {
        if (this.chunk == null) {
            // Before read completion there is no chunk to inspect; NEW keeps stage
            // comparisons conservative while the busy flag prevents generation from starting.
            return ChunkState.NEW;
        }

        return this.chunk.getState();
    }

    /**
     * Returns whether an assigned target lies after the current generation
     * stage. A missing target suppresses generation, and requests at or behind
     * the current stage require no further step.
     */
    private boolean shouldUpdate() {
        var target = this.targetState.get();
        return target != null && getCurrentState().isBefore(target);
    }

    /**
     * Returns whether the removal countdown has reached the forced-removal
     * value.
     */
    private boolean isUnloading() {
        return this.removeCountDown.get() == 0;
    }

    /**
     * Updates the remaining idle-tick countdown before unloading; passing zero
     * requests unloading on the next unlocked holder tick from any thread.
     *
     * @param countDown remaining idle ticks, or {@code 0} for immediate unload
     */
    public void setRemoveCountDown(int countDown) {
        this.removeCountDown.set(countDown);
    }

    /**
     * Atomically raises the requested generation stage without lowering an
     * existing target. Setting the target is safe from any thread and schedules
     * executor work on the next unlocked holder tick.
     */
    public void setTargetState(ChunkState state) {
        this.targetState.accumulateAndGet(
                Preconditions.checkNotNull(state, "state"),
                (current, requested) -> current != null && current.isAfter(requested) ? current : requested
        );
    }

    /**
     * Advances removal or generation when no outstanding work holds the busy
     * flag inside the dimension confinement context. Both unload writes and
     * compute generation steps marshal their completion handlers back through
     * {@code completionMailbox} so holder state, regional busy flags, and load
     * events remain strictly single-writer serialized.
     */
    public void tick() {
        ThreadGuard.ensureDimensionContext(dimension, "ChunkHolder.tick");
        if (isLocked()) {
            // The logical busy flag covers reads, generation, and unload writes;
            // starting another phase here would overlap their use of the held chunk.
            return;
        }

        if (updateRemoveCountDown()) {
            // Removal reserves this holder before hooks run. Its finally block
            // submits persistence even when hooks fail, and mailbox completion
            // always releases the holder and completes unloadFuture.
            lock();
            try {
                if (isFullChunk()) {
                    new ChunkUnloadEvent(this.dimension, this.chunk).call();
                    ((AllayUnsafeChunk) this.chunk.toUnsafeChunk()).onChunkUnload(this.dimension);
                } else {
                    // A proto chunk will never reach FULL after this removal request,
                    // so cancel its pending load outcome before writing the partial data.
                    this.loadFuture.cancel(true);
                }
                return;
            } catch (Throwable t) {
                log.error("Error while trying to unload chunk ({}, {}) !", this.x, this.z, t);
            } finally {
                // Marshal storage completion back onto completionMailbox and handle
                // write errors so unloadFuture and holder cleanup never hang forever.
                worldStorage.writeChunk(this.chunk).whenCompleteAsync(($, t) -> {
                    if (t != null) {
                        log.error("Error while saving unloaded chunk ({}, {}) !", this.x, this.z, t);
                    }
                    this.unloadFuture.complete(null);
                    this.chunkManager.removeChunkHolder(this.x, this.z);
                    unlock();
                }, this.chunkManager.getCompletionMailbox());
            }
        }

        if (!shouldUpdate()) {
            return;
        }

        var nextState = chunk.getState().getNext();
        var step = ChunkPyramid.PYRAMID.getStepTo(nextState);
        if (checkDependencies(step) && lock(this.x, this.z, step.getWriteRange())) {
            // Dispatch generation on the compute pool while marshaling state
            // publication, load events, and regional unlocking onto completionMailbox.
            CompletableFuture.runAsync(() -> step.getTask().doWork(
                    this.worldGenerator,
                    this.chunk.toUnsafeChunk(),
                    // Region reservation assumes all required holders already exist;
                    // missing data is an invariant failure, not a reason to create a new
                    // dependency during the running generation task.
                    (x, z) -> Preconditions.checkNotNull(this.chunkManager.getChunkHolder(x, z).getChunk())
            ), Server.getInstance().getComputeThreadPool()).whenCompleteAsync(($, t) -> {
                try {
                    if (t != null) {
                        log.error("Error while process chunk task in chunk ({},{}) from state {} to state {}!", this.x, this.z, chunk.getState(), nextState, t);
                    }
                    ((AllayUnsafeChunk) chunk.toUnsafeChunk()).setState(nextState);
                    if (nextState == ChunkState.FULL) {
                        onChunkLoad();
                    }
                } finally {
                    unlock(this.x, this.z, step.getWriteRange());
                }
            }, this.chunkManager.getCompletionMailbox());
        }
    }

    /**
     * Runs runtime load hooks, publishes the load event, and completes the load
     * future. Runtime-hook failures are logged and suppressed so event delivery
     * and future completion can continue. Exceptions from the event itself are
     * not caught here and therefore prevent the future from completing in this
     * invocation. The holder's surrounding callback releases its busy flag only
     * after this method returns normally.
     */
    private void onChunkLoad() {
        try {
            ((AllayUnsafeChunk) chunk.toUnsafeChunk()).onChunkLoad(dimension);
        } catch (Throwable t) {
            // Suppressing a runtime-hook failure allows event delivery and
            // successful load completion despite partial service registration;
            // event failures remain outside this recovery boundary.
            log.error("Error while calling onChunkLoad() at chunk ({},{}) !", x, z, t);
        }
        new ChunkLoadEvent(dimension, chunk).call();
        this.loadFuture.complete(this.chunk);
    }

    /**
     * Returns whether this holder should start unloading on the current tick.
     * An existing zero countdown wins before loader usage is checked,
     * preserving explicit unload requests even for referenced chunks. Otherwise
     * busy or referenced chunks reset their timer using the {@code FULL} or proto
     * retention setting, and idle chunks decrement it. The equality check
     * requires configured countdowns to reach exactly zero; this method does
     * not clamp negative values.
     */
    private boolean updateRemoveCountDown() {
        if (this.removeCountDown.get() == 0) {
            // Zero takes precedence over current usage so an explicit unload request
            // is not silently extended by a loader still attached to the chunk.
            return true;
        }

        if (isUsed()) {
            // Generation state selects the retention period, allowing proto dependencies
            // and fully usable chunks to keep different idle lifetimes after use ends.
            this.removeCountDown.set(isFullChunk() ?
                    AllayServer.getSettings().worldSettings().removeUnusedFullChunkCycle() :
                    AllayServer.getSettings().worldSettings().removeUnusedProtoChunkCycle());
            return false;
        } else {
            return this.removeCountDown.decrementAndGet() == 0;
        }
    }

    /**
     * Requests the generation stages required by a step and reports whether
     * every neighboring dependency is ready. Missing holders are created, and
     * each neighbor's target is raised even after another dependency makes the
     * step temporarily ineligible. The current chunk is excluded from neighbor
     * checks. A busy or insufficiently generated dependency delays this step;
     * the {@code AtomicBoolean} carries the loop result through callbacks and does not
     * make holder coordination thread-safe.
     */
    private boolean checkDependencies(ChunkStep step) {
        var canUpdate = new AtomicBoolean(true);
        for (var entry : step.getDependencies().entrySet()) {
            var state = entry.getKey();
            var range = entry.getValue();
            forEachChunkRanged(this.x, this.z, range, depChunk -> {
                if (depChunk.getX() == this.x && depChunk.getZ() == this.z) {
                    return;
                }

                // Request every dependency even after one is unready, so neighboring
                // generation can progress together rather than waiting for serial discovery.
                depChunk.setTargetState(state);
                if (canUpdate.get() && (depChunk.isLocked() || depChunk.getCurrentState().isBefore(state))) {
                    // Busy neighbors can still be changing data even at the requested
                    // stage; both readiness conditions must hold before this step runs.
                    canUpdate.set(false);
                }
            }, true);
        }

        return canUpdate.get();
    }

    /**
     * Returns whether this holder currently carries its logical busy flag.
     */
    private boolean isLocked() {
        return this.locked;
    }

    /**
     * Returns the logical busy flag of an existing holder at chunk coordinates.
     * The holder must already exist; a missing dependency fails the non-{@code null}
     * invariant instead of triggering a load.
     */
    private boolean isLocked(int chunkX, int chunkZ) {
        return Preconditions.checkNotNull(chunkManager.getChunkHolder(chunkX, chunkZ)).isLocked();
    }

    /**
     * Marks this holder busy and returns {@code true}, warning if it was already busy.
     * This is an unsynchronized logical flag rather than an atomic acquisition,
     * so callers must coordinate holder transitions externally.
     */
    private boolean lock() {
        if (this.isLocked()) {
            log.warn("Trying to lock an already locked chunk ({}, {}) !", this.x, this.z);
            return true;
        }

        this.locked = true;
        return true;
    }

    /**
     * Marks an existing square region busy only when the initial scan finds
     * every holder available. The availability scan completes before any busy
     * flags are set, avoiding a deliberately partial reservation when a known
     * holder is occupied. The two passes are not atomic against concurrent
     * callers, so they require the holder manager's coordinated execution
     * context. A missing holder violates the pre-established dependency
     * invariant and throws.
     */
    private boolean lock(int chunkX, int chunkZ, int range) {
        // Scanning before setting flags avoids partially reserving a region
        // when a known neighbor is busy; this two-pass sequence still requires
        // external serialization against competing scans.
        if (!checkChunkRanged(chunkX, chunkZ, range, chunkHolder -> !chunkHolder.isLocked())) {
            return false;
        }

        forEachChunkRanged(chunkX, chunkZ, range, ChunkHolder::lock);
        return true;
    }

    /**
     * Clears this holder's logical busy flag, warning when it is already clear.
     * No owning thread or acquisition count is tracked, so the caller must
     * match the surrounding lifecycle reservation.
     */
    public void unlock() {
        if (!this.isLocked()) {
            log.warn("Trying to unlock an already unlocked chunk ({}, {}) !", this.x, this.z);
            return;
        }

        this.locked = false;
    }

    /**
     * Clears busy flags throughout an existing square region centered at chunk
     * coordinates. The caller must match the region reserved for its generation
     * step; this method does not track ownership.
     */
    public void unlock(int chunkX, int chunkZ, int range) {
        forEachChunkRanged(chunkX, chunkZ, range, ChunkHolder::unlock);
    }

    /**
     * Visits every existing holder in the inclusive square centered at the
     * supplied chunk coordinates. A zero range visits only the center; missing
     * holders fail rather than being created.
     */
    private void forEachChunkRanged(int chunkX, int chunkZ, int range, Consumer<ChunkHolder> consumer) {
        forEachChunkRanged(chunkX, chunkZ, range, consumer, false);
    }

    /**
     * Visits holders in the inclusive square, optionally creating missing
     * holders and starting their storage reads. Range must be nonnegative; with
     * loading disabled, every selected holder must already exist.
     */
    private void forEachChunkRanged(int chunkX, int chunkZ, int range, Consumer<ChunkHolder> consumer, boolean load) {
        if (range == 0) {
            var chunkHolder = load ? chunkManager.getOrCreateChunkHolder(chunkX, chunkZ) : chunkManager.getChunkHolder(chunkX, chunkZ);
            consumer.accept(Preconditions.checkNotNull(chunkHolder));
            return;
        }

        for (int i = -range; i <= range; i++) {
            for (int j = -range; j <= range; j++) {
                var chunkHolder = load ?
                        chunkManager.getOrCreateChunkHolder(chunkX + i, chunkZ + j) :
                        chunkManager.getChunkHolder(chunkX + i, chunkZ + j);
                consumer.accept(Preconditions.checkNotNull(chunkHolder));
            }
        }
    }

    /**
     * Returns whether every existing holder in an inclusive square satisfies
     * the predicate. Range must be nonnegative, missing holders fail the
     * invariant, and evaluation stops after the first {@code false} result.
     */
    private boolean checkChunkRanged(int chunkX, int chunkZ, int range, Predicate<ChunkHolder> predicator) {
        if (range == 0) {
            return predicator.test(Preconditions.checkNotNull(chunkManager.getChunkHolder(chunkX, chunkZ)));
        }

        for (int i = -range; i <= range; i++) {
            for (int j = -range; j <= range; j++) {
                if (!predicator.test(Preconditions.checkNotNull(chunkManager.getChunkHolder(chunkX + i, chunkZ + j)))) {
                    return false;
                }
            }
        }

        return true;
    }
}
