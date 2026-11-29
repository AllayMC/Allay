package org.allaymc.server.world.chunk;

import org.allaymc.api.eventbus.EventHandler;
import org.allaymc.api.eventbus.event.world.ChunkLoadEvent;
import org.allaymc.api.server.Server;
import org.allaymc.api.world.Dimension;
import org.allaymc.api.world.World;
import org.allaymc.api.world.chunk.Chunk;
import org.allaymc.api.world.dimension.DimensionTypes;
import org.allaymc.api.world.generator.WorldGenerator;
import org.allaymc.api.world.storage.WorldStorage;
import org.allaymc.server.world.manager.AllayChunkManager;
import org.allaymc.testutils.AllayTestExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code ChunkHolderConcurrencyTest} verifies that asynchronous chunk read and
 * unload completions serialize onto {@link AllayChunkManager}'s completion
 * mailbox and recover cleanly from storage write failures.
 *
 * @author daoge_cmd
 */
@ExtendWith(AllayTestExtension.class)
class ChunkHolderConcurrencyTest {

    /**
     * Completes a storage read future on a background virtual thread and checks
     * when {@link ChunkLoadEvent} fires. Load publication must remain pending
     * until the owner thread drains the chunk manager's completion mailbox.
     */
    @Test
    void asyncReadCompletionPublishesChunkAndFiresLoadEventOnOwnerThread() throws Exception {
        World world = mock(World.class);
        when(world.getName()).thenReturn("chunk_concurrency_world");

        Dimension dimension = mock(Dimension.class);
        when(dimension.getWorld()).thenReturn(world);
        when(dimension.getDimensionType()).thenReturn(DimensionTypes.OVERWORLD);

        WorldGenerator generator = mock(WorldGenerator.class);
        WorldStorage storage = mock(WorldStorage.class);
        CompletableFuture<Chunk> readFuture = new CompletableFuture<>();
        when(storage.readChunk(anyInt(), anyInt(), any())).thenReturn(readFuture);

        AllayChunkManager manager = new AllayChunkManager(dimension, generator, storage);
        AtomicReference<Thread> loadEventThread = new AtomicReference<>();
        LoadEventRecorder listener = new LoadEventRecorder(dimension, loadEventThread);

        Server.getInstance().getEventBus().registerListener(listener);
        try {
            CompletableFuture<Chunk> loadFuture = manager.getOrLoadChunk(0, 0);
            Chunk fullChunk = AllayUnsafeChunk.builder().voidChunk(0, 0, DimensionTypes.OVERWORLD).toSafeChunk();

            Thread ioWorker = Thread.ofVirtual().name("Simulated-IO-Reader").start(() -> readFuture.complete(fullChunk));
            ioWorker.join(2_000);

            // Completion on the IO virtual thread only enqueues onto completionMailbox;
            // neither loadFuture nor ChunkLoadEvent should run until the owner ticks.
            assertFalse(loadFuture.isDone());
            assertNull(loadEventThread.get());

            manager.tick(1L);
            assertTrue(loadFuture.isDone());
            assertSame(fullChunk, loadFuture.get(1, TimeUnit.SECONDS));
            assertSame(Thread.currentThread(), loadEventThread.get());
        } finally {
            Server.getInstance().getEventBus().unregisterListener(listener);
        }
    }

    /**
     * Unloads a loaded chunk when the storage backend fails its write future
     * asynchronously. Shutdown must still complete {@code unloadFuture} and
     * remove the holder instead of hanging indefinitely.
     */
    @Test
    void failedStorageWriteDuringUnloadStillCompletesShutdown() throws Exception {
        World world = mock(World.class);
        when(world.getName()).thenReturn("chunk_unload_failure_world");

        Dimension dimension = mock(Dimension.class);
        when(dimension.getWorld()).thenReturn(world);
        when(dimension.getDimensionType()).thenReturn(DimensionTypes.OVERWORLD);

        WorldGenerator generator = mock(WorldGenerator.class);
        WorldStorage storage = mock(WorldStorage.class);
        Chunk fullChunk = AllayUnsafeChunk.builder().voidChunk(2, 3, DimensionTypes.OVERWORLD).toSafeChunk();
        when(storage.readChunk(2, 3, DimensionTypes.OVERWORLD)).thenReturn(CompletableFuture.completedFuture(fullChunk));

        CompletableFuture<Void> failingWrite = new CompletableFuture<>();
        when(storage.writeChunk(any())).thenReturn(failingWrite);

        AllayChunkManager manager = new AllayChunkManager(dimension, generator, storage);
        CompletableFuture<Chunk> loadFuture = manager.getOrLoadChunk(2, 3);
        manager.tick(1L);
        assertSame(fullChunk, loadFuture.get(1, TimeUnit.SECONDS));

        Thread failingWriter = Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            failingWrite.completeExceptionally(new RuntimeException("Simulated LevelDB write failure"));
        });

        manager.shutdown();
        failingWriter.join(2_000);
        assertNull(manager.getChunkHolder(2, 3));
    }

    /**
     * Constructs a standalone chunk manager on a dimension with no initialized
     * dimension type and invokes {@link AllayChunkManager#getOrLoadChunk(int, int)}
     * after shutdown. Fallback mailbox naming must tolerate {@code null}
     * metadata, and post-shutdown load requests for absent coordinates must
     * fail immediately without issuing new storage reads.
     */
    @Test
    void shutdownRejectsNewChunkLoadsAndFallbackMailboxToleratesNullDimensionType() {
        Dimension uninitializedDimension = mock(Dimension.class);
        WorldGenerator generator = mock(WorldGenerator.class);
        WorldStorage storage = mock(WorldStorage.class);

        AllayChunkManager manager = new AllayChunkManager(uninitializedDimension, generator, storage);
        manager.shutdown();

        CompletableFuture<Chunk> lateLoad = manager.getOrLoadChunk(9, 9);
        assertTrue(lateLoad.isCompletedExceptionally());
        assertNull(manager.getChunkHolder(9, 9));
    }

    /**
     * {@code LoadEventRecorder} is a public event listener recording the thread
     * that delivers {@link ChunkLoadEvent} for a target test dimension.
     */
    public static final class LoadEventRecorder {
        private final Dimension targetDimension; // dimension filtered by this listener
        private final AtomicReference<Thread> recordedThread; // sink storing event delivery thread

        /**
         * Creates a recorder watching load events for {@code targetDimension}.
         */
        public LoadEventRecorder(Dimension targetDimension, AtomicReference<Thread> recordedThread) {
            this.targetDimension = targetDimension;
            this.recordedThread = recordedThread;
        }

        /**
         * Records {@link Thread#currentThread()} when {@code event} belongs to
         * {@code targetDimension}.
         */
        @EventHandler
        public void onChunkLoad(ChunkLoadEvent event) {
            if (event.getDimension() == targetDimension) {
                recordedThread.set(Thread.currentThread());
            }
        }
    }
}
