package org.allaymc.server.world.manager;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.allaymc.api.utils.hash.HashUtils;
import org.allaymc.api.world.Dimension;
import org.allaymc.api.world.chunk.Chunk;
import org.allaymc.api.world.chunk.ChunkLoader;
import org.allaymc.api.world.chunk.ChunkState;
import org.allaymc.api.world.chunk.OperationType;
import org.allaymc.api.world.generator.WorldGenerator;
import org.allaymc.api.world.manager.ChunkManager;
import org.allaymc.api.world.storage.WorldStorage;
import org.allaymc.server.AllayServer;
import org.allaymc.server.concurrent.Mailbox;
import org.allaymc.server.concurrent.ThreadGuard;
import org.allaymc.server.world.AllayDimension;
import org.allaymc.server.world.chunk.AllayUnsafeChunk;
import org.allaymc.server.world.chunk.ChunkHolder;
import org.jctools.maps.NonBlockingHashMapLong;
import org.jetbrains.annotations.UnmodifiableView;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * {@code AllayChunkManager} coordinates chunk holders, loader demand, and
 * active chunk ticks for one dimension. Holders dispatch storage reads,
 * generation steps, and unload writes asynchronously while routing all
 * completion transitions back through {@code completionMailbox} onto the
 * dimension's single-writer context.
 *
 * <p>
 * Each tick drains {@code completionMailbox}, updates loader demand, advances
 * holder transitions, and ticks active {@code FULL} chunks under block and
 * biome write locks. Loader registration marshals off-thread callers onto
 * {@code completionMailbox}, while {@code chunkHolders} and {@code chunkLoaders}
 * use concurrent maps so read views remain safe. Shutdown closes admission to
 * new external chunk loads and drives an iterative mailbox-drain and
 * holder-tick loop until all unload futures finish.
 *
 * @author daoge_cmd
 */
@Slf4j
public final class AllayChunkManager implements ChunkManager {

    /**
     * Dimension owning this chunk manager.
     */
    @Getter
    private final Dimension dimension;
    /**
     * Generator used for holder generation steps.
     */
    @Getter
    private final WorldGenerator worldGenerator;
    /**
     * {@code worldStorage} reads and saves chunks. Its future completion
     * behavior controls when holders finish their load and unload transitions.
     */
    @Getter
    private final WorldStorage worldStorage;
    /**
     * {@code chunkHolders} maps packed chunk coordinates to holders. This map
     * supports concurrent access, but each holder still requires coordinated
     * state transitions.
     */
    private final Map<Long, ChunkHolder> chunkHolders;
    /**
     * {@code chunkLoaders} holds active loader registrations; mutations are
     * serialized on the dimension context while concurrent readers see a safe
     * map view.
     */
    private final Map<ChunkLoader, ChunkLoaderHolder> chunkLoaders;
    /**
     * {@code completionMailbox} serializes asynchronous holder read, generation,
     * and unload completions onto the owning dimension context.
     */
    @Getter
    private final Mailbox completionMailbox;
    /**
     * {@code closed} marks shutdown start so {@link #loadChunk(int, int)} and
     * {@link #getOrLoadChunk(int, int)} reject brand-new chunk holders instead
     * of starting fresh storage reads after teardown begins.
     */
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * Creates a manager retaining the dimension, generator, storage, and the
     * dimension's shared {@link Mailbox} (or an isolated mailbox for standalone
     * test dimensions).
     */
    public AllayChunkManager(Dimension dimension, WorldGenerator worldGenerator, WorldStorage worldStorage) {
        this.dimension = dimension;
        this.worldGenerator = worldGenerator;
        this.worldStorage = worldStorage;
        this.chunkHolders = new NonBlockingHashMapLong<>();
        this.chunkLoaders = new ConcurrentHashMap<>();
        this.completionMailbox = dimension instanceof AllayDimension allayDimension
                ? allayDimension.getMailbox()
                : new Mailbox("ChunkManager #" + formatDimensionName(dimension));
    }

    /**
     * Formats a fallback mailbox identifier for standalone or uninitialized dimensions.
     */
    private static String formatDimensionName(Dimension dimension) {
        if (dimension == null) {
            return "unknown";
        }
        var dimensionType = dimension.getDimensionType();
        if (dimensionType != null && dimensionType.getIdentifier() != null) {
            return dimensionType.getIdentifier().toString();
        }
        return dimension.getClass().getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(dimension));
    }

    /**
     * Marks this manager closed to new external load requests, initiates
     * unloading of current holders, and iteratively drains completions and
     * advances holder ticks until all unload futures finish.
     */
    public void shutdown() {
        ThreadGuard.ensureDimensionContext(dimension, "AllayChunkManager.shutdown");
        this.closed.set(true);
        // Repeat unload passes until chunkHolders empties in case an off-thread
        // caller inserted a holder concurrently right before observing closed.
        do {
            awaitUnloadCompletion(unloadAllChunks());
        } while (!this.chunkHolders.isEmpty() && !Thread.currentThread().isInterrupted());
    }

    /**
     * Iteratively drains {@code completionMailbox} and ticks holders until
     * {@code future} completes. Parking briefly between passes yields until
     * storage or compute completions unpark the loop thread without growing
     * recursive stack frames.
     */
    private void awaitUnloadCompletion(CompletableFuture<Void> future) {
        long parkNanos = TimeUnit.MILLISECONDS.toNanos(10);
        while (!future.isDone()) {
            this.completionMailbox.drainAll();
            tickChunkHolders();
            this.completionMailbox.drainAll();
            if (future.isDone()) {
                break;
            }
            if (Thread.currentThread().isInterrupted()) {
                log.error("Interrupted while waiting for chunk unload completion!");
                return;
            }
            // Park briefly while asynchronous storage writes or in-flight generation
            // steps complete; completionMailbox wake-up unparks worldThread early.
            LockSupport.parkNanos(this, parkNanos);
        }
        this.completionMailbox.drainAll();
        try {
            future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while inspecting completed chunk unload future!", e);
        } catch (ExecutionException e) {
            log.error("Error while waiting for chunk unload future!", e);
        }
    }

    /**
     * Drains pending holder completions, updates loader demand, advances holder
     * transitions, and ticks active loaded chunks in that order inside the
     * dimension confinement context.
     */
    public void tick(long currentTick) {
        ThreadGuard.ensureDimensionContext(dimension, "AllayChunkManager.tick");
        this.completionMailbox.drainAll();
        tickChunkLoaders();
        tickChunkHolders();
        tickChunks(currentTick);
    }

    /**
     * Ticks registered loader holders sequentially in the manager's execution
     * context. Each loader failure is logged and suppressed so later
     * registrations still receive their tick during this pass.
     */
    private void tickChunkLoaders() {
        // Loader holders mutate their queues and residency sets without internal
        // synchronization, so this traversal keeps their updates in the manager context.
        for (var chunkLoaderHolder : chunkLoaders.values()) {
            try {
                chunkLoaderHolder.tick();
            } catch (Throwable t) {
                // One loader failure must not skip unrelated registrations in
                // this pass; the failing holder retains whatever partial state
                // its tick already changed.
                log.error("Error while ticking chunk loader {}!", chunkLoaderHolder.getChunkLoader(), t);
            }
        }
    }

    /**
     * Ticks the current holder collection to advance generation and unload
     * requests. Holder exceptions propagate from this traversal, so an uncaught
     * synchronous failure can stop the remaining manager tick phases.
     */
    private void tickChunkHolders() {
        this.chunkHolders.values().forEach(ChunkHolder::tick);
    }

    /**
     * Ticks only available {@code FULL} chunks that have an attached loader within the
     * configured activity radius. Each participating chunk holds both block and
     * biome write locks while its block entities and block updates run.
     * Autosave is checked afterward outside that operation and only when
     * ticking returned normally. Per-chunk failures are logged and suppressed,
     * allowing later chunks to continue while preserving any changes already
     * made by the failed tick.
     */
    private void tickChunks(long currentTick) {
        forEachLoadedChunks(chunk -> {
            if (!isChunkActive(chunk.getX(), chunk.getZ())) {
                return;
            }

            try {
                // Both palette categories are write-locked during ticking
                // because block behaviors can change blocks and biomes;
                // autosave submission follows only after that protected
                // callback returns.
                chunk.applyOperation(unsafeChunk -> ((AllayUnsafeChunk) unsafeChunk).tick(currentTick, dimension), OperationType.WRITE, OperationType.WRITE);
                ((AllayUnsafeChunk) chunk.toUnsafeChunk()).checkAutoSave(worldStorage);
            } catch (Throwable t) {
                // A failing chunk keeps any mutations already performed, but
                // suppressing the exception allows other active chunks to
                // receive their ticks in this pass.
                log.error("Error while ticking chunk({}, {})!", chunk.getX(), chunk.getZ(), t);
            }
        });
    }

    /**
     * Returns whether an available {@code FULL} chunk has an attached loader inside the
     * configured tick radius. Each loader location is floored to block
     * coordinates before conversion to chunk coordinates, preserving
     * negative-position boundaries. Squared horizontal distance is compared
     * with the squared radius, so boundary chunks qualify. A loaded chunk with
     * no qualifying attached loader remains resident but is not selected for
     * this manager's active chunk tick.
     */
    @Override
    public boolean isChunkActive(int x, int z) {
        var chunk = getChunk(x, z);
        if (chunk == null) return false;

        for (var chunkLoader : chunk.getChunkLoaders()) {
            // Flooring before shifting keeps positions just below zero in the
            // negative chunk.
            var lcx = ((int) Math.floor(chunkLoader.getLocation().x())) >> 4;
            var lcz = ((int) Math.floor(chunkLoader.getLocation().z())) >> 4;
            if (Math.pow(lcx - x, 2) + Math.pow(lcz - z, 2) <= Math.pow(AllayServer.getSettings().worldSettings().tickRadius(), 2)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sets unused holders' removal countdowns to zero for a later unlocked
     * tick. Busy holders count as used, so this implementation leaves
     * in-progress proto chunks untouched despite the broader interface wording.
     */
    @Override
    public void removeUnusedChunksImmediately() {
        this.chunkHolders.values().forEach(chunkHolder -> {
            if (!chunkHolder.isUsed()) {
                chunkHolder.setRemoveCountDown(0);
            }
        });
    }

    /**
     * Returns the holder at chunk coordinates, creating it with an asynchronous
     * storage read when absent. Creation alone does not request {@code FULL}
     * generation; callers raise the holder target separately.
     */
    public ChunkHolder getOrCreateChunkHolder(int x, int z) {
        return this.chunkHolders.computeIfAbsent(HashUtils.hashXZ(x, z), $ -> new ChunkHolder(this, x, z, worldStorage.readChunk(x, z, dimension.getDimensionType())));
    }

    /**
     * Returns the existing holder at chunk coordinates, or {@code null} when absent.
     * The returned holder is shared and non-thread-safe even though its
     * containing lookup map supports concurrent access.
     */
    public ChunkHolder getChunkHolder(int x, int z) {
        return this.chunkHolders.get(HashUtils.hashXZ(x, z));
    }

    /**
     * Removes the holder mapping at chunk coordinates and warns when no mapping
     * existed. This method performs no unload hooks or writes; lifecycle
     * callers must complete those steps before removal.
     */
    public void removeChunkHolder(int x, int z) {
        var chunkHolder = this.chunkHolders.remove(HashUtils.hashXZ(x, z));
        if (chunkHolder == null) {
            log.warn("Trying to remove a chunk holder ({}, {}) that is not loaded!", x, z);
        }
    }

    /**
     * Requests {@code FULL} generation on an existing or newly created holder and
     * returns its shared load future. Once {@link #shutdown()} begins, requests
     * for absent chunks fail immediately with {@link IllegalStateException}
     * instead of starting fresh storage reads.
     */
    @Override
    public CompletableFuture<Chunk> loadChunk(int x, int z) {
        return requestFullChunk(x, z);
    }

    /**
     * Forces an existing holder's removal countdown to zero and returns its
     * unload future. An absent holder is warned about and returns an already
     * completed future; actual removal waits for holder ticking and storage
     * completion.
     */
    @Override
    public CompletableFuture<Void> unloadChunk(int x, int z) {
        var chunkHolder = getChunkHolder(x, z);
        if (chunkHolder == null) {
            log.warn("Trying to unload a chunk ({}, {}) that is not loaded!", x, z);
            // No holder means there is no lifecycle work to wait for, so this
            // fallback completes successfully without issuing another storage
            // operation.
            return CompletableFuture.completedFuture(null);
        }

        chunkHolder.setRemoveCountDown(0);
        return chunkHolder.getUnloadFuture();
    }

    /**
     * Returns an existing holder's shared load future, or {@code null} when no holder
     * exists. A completed load future can outlive the period when normal lookup
     * considers that holder available.
     */
    @Override
    public CompletableFuture<Chunk> getChunkFuture(int x, int z) {
        var chunkHolder = getChunkHolder(x, z);
        return chunkHolder != null ? chunkHolder.getLoadFuture() : null;
    }

    /**
     * Returns the held chunk only when its state is {@code FULL} and removal is not
     * pending. Otherwise returns {@code null} without starting a load, including during
     * an in-progress unload.
     */
    @Override
    public Chunk getChunk(int x, int z) {
        var chunkHolder = getChunkHolder(x, z);
        if (chunkHolder == null || !chunkHolder.isValidFullChunk()) {
            return null;
        }

        return chunkHolder.getChunk();
    }

    /**
     * Raises the selected holder's target to {@code FULL} and returns its existing load
     * future. Absent holders are created while open and fail immediately with
     * {@link IllegalStateException} once {@link #shutdown()} begins; pending
     * unload state and completed future outcomes on existing holders are retained.
     */
    @Override
    public CompletableFuture<Chunk> getOrLoadChunk(int x, int z) {
        return requestFullChunk(x, z);
    }

    /**
     * Admits or reuses the holder at {@code (x, z)} and raises its generation
     * target to {@code FULL}. Absent coordinates fail immediately with
     * {@link IllegalStateException} once {@code closed} is set so teardown
     * cannot start new storage reads.
     */
    private CompletableFuture<Chunk> requestFullChunk(int x, int z) {
        var existing = getChunkHolder(x, z);
        if (existing == null && this.closed.get()) {
            // Reject brand-new holder creation after shutdown starts so late callers
            // cannot start fresh storage reads while worldStorage is closing.
            return CompletableFuture.failedFuture(new IllegalStateException("Chunk manager is closed"));
        }
        var chunkHolder = existing != null ? existing : getOrCreateChunkHolder(x, z);
        chunkHolder.setTargetState(ChunkState.FULL);
        return chunkHolder.getLoadFuture();
    }

    /**
     * Returns whether a holder currently contains a {@code FULL} chunk without a
     * pending removal countdown. A previously completed load future does not
     * override this current availability check.
     */
    @Override
    public boolean isChunkLoaded(int x, int z) {
        var chunkHolder = getChunkHolder(x, z);
        if (chunkHolder == null) {
            return false;
        }

        return chunkHolder.isValidFullChunk();
    }

    /**
     * Returns whether a holder exists but is not currently a valid {@code FULL} chunk.
     * This implementation also reports {@code true} for {@code FULL} holders marked for
     * unloading, so the result includes more than generation progress.
     */
    @Override
    public boolean isChunkLoading(int x, int z) {
        var chunkHolder = getChunkHolder(x, z);
        if (chunkHolder == null) {
            return false;
        }

        return !chunkHolder.isValidFullChunk();
    }

    /**
     * Returns whether no holder currently exists at the supplied chunk
     * coordinates. This implementation returns {@code false} while a holder is loading,
     * which differs from the interface contract classifying loading chunks as
     * unloaded.
     */
    @Override
    public boolean isChunkUnloaded(int x, int z) {
        return getChunkHolder(x, z) == null;
    }

    /**
     * Returns an unmodifiable live view of the loader registration keys.
     * Concurrent traversal is safe, while registration and removal updates take
     * effect asynchronously on the dimension context.
     */
    @Override
    @UnmodifiableView
    public Set<ChunkLoader> getChunkLoaders() {
        return Collections.unmodifiableSet(chunkLoaders.keySet());
    }

    /**
     * Installs a fresh holder for {@code chunkLoader} on the dimension context,
     * marshaling off-thread calls through {@code completionMailbox} and cleaning
     * up any replaced registration afterward.
     */
    @Override
    public void addChunkLoader(ChunkLoader chunkLoader) {
        if (dimension instanceof AllayDimension allayDimension && !ThreadGuard.isInDimensionContext(allayDimension)) {
            // Marshal off-thread loader registration onto completionMailbox so
            // ChunkLoaderHolder setup and replacement do not race tickChunkLoaders.
            this.completionMailbox.execute(() -> addChunkLoader(chunkLoader));
            return;
        }
        ThreadGuard.ensureDimensionContext(dimension, "AllayChunkManager.addChunkLoader");
        var old = this.chunkLoaders.put(chunkLoader, new ChunkLoaderHolder(this, chunkLoader));
        if (old != null) old.onRemoved();
    }

    /**
     * Removes {@code chunkLoader} on the dimension context, marshaling
     * off-thread calls through {@code completionMailbox} before detaching
     * sent-chunk residency and stopping any async chunk sender.
     */
    @Override
    public void removeChunkLoader(ChunkLoader chunkLoader) {
        if (dimension instanceof AllayDimension allayDimension && !ThreadGuard.isInDimensionContext(allayDimension)) {
            // Marshal off-thread loader removal onto completionMailbox so cleanup
            // stays serialized with active loader ticks.
            this.completionMailbox.execute(() -> removeChunkLoader(chunkLoader));
            return;
        }
        ThreadGuard.ensureDimensionContext(dimension, "AllayChunkManager.removeChunkLoader");
        var removed = this.chunkLoaders.remove(chunkLoader);
        if (removed != null) removed.onRemoved();
    }

    /**
     * Invokes the consumer for holders currently exposing valid {@code FULL} chunks
     * during traversal. Chunk instances remain shared, and changes in
     * asynchronous holder state can affect later observations of the same
     * mapping.
     */
    @Override
    public void forEachLoadedChunks(Consumer<Chunk> consumer) {
        for (var chunkHolder : chunkHolders.values()) {
            if (chunkHolder.isValidFullChunk()) {
                consumer.accept(chunkHolder.getChunk());
            }
        }
    }

    /**
     * Returns an unmodifiable snapshot list of chunks from currently valid {@code FULL}
     * holders. Chunk instances remain shared and can later unload; the
     * collection does not retain residency or copy their data.
     */
    @Override
    @UnmodifiableView
    public Collection<Chunk> getLoadedChunks() {
        return chunkHolders.values().stream().filter(ChunkHolder::isValidFullChunk).map(ChunkHolder::getChunk).toList();
    }

    /**
     * Requests unloading for holders encountered in the current map traversal
     * and combines their futures. The call does not tick holders or include
     * holders added after traversal; completion depends on each requested
     * unload outcome.
     */
    @Override
    public CompletableFuture<Void> unloadAllChunks() {
        return CompletableFuture.allOf(chunkHolders.keySet().stream().map(this::unloadChunk).toArray(CompletableFuture[]::new));
    }
}
