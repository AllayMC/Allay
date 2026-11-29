package org.allaymc.server.world.manager;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import lombok.extern.slf4j.Slf4j;
import org.allaymc.api.entity.Entity;
import org.allaymc.api.entity.EntityState;
import org.allaymc.api.entity.component.EntityParallelTickComponent;
import org.allaymc.api.entity.component.EntitySleepableComponent;
import org.allaymc.api.entity.interfaces.EntityPlayer;
import org.allaymc.api.eventbus.event.entity.EntityDespawnEvent;
import org.allaymc.api.eventbus.event.entity.EntitySpawnEvent;
import org.allaymc.api.server.Server;
import org.allaymc.api.utils.Utils;
import org.allaymc.api.utils.hash.HashUtils;
import org.allaymc.api.world.Dimension;
import org.allaymc.api.world.WorldState;
import org.allaymc.api.world.manager.EntityManager;
import org.allaymc.api.world.physics.EntityPhysicsEngine;
import org.allaymc.api.world.storage.WorldStorage;
import org.allaymc.server.AllayServer;
import org.allaymc.server.concurrent.Mailbox;
import org.allaymc.server.concurrent.ThreadGuard;
import org.allaymc.server.entity.component.EntityBaseComponentImpl;
import org.allaymc.server.entity.impl.EntityImpl;
import org.allaymc.server.world.AllayDimension;
import org.allaymc.server.world.physics.AllayEntityPhysicsEngine;
import org.jctools.maps.NonBlockingHashMapLong;
import org.jetbrains.annotations.UnmodifiableView;

import java.util.Collections;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * {@code AllayEntityManager} coordinates entity membership, ticking, physics
 * registration, and persistence for one dimension. Cross-thread lifecycle
 * requests share the owning dimension's single-writer {@link Mailbox} so
 * player admissions, chunk-unload callbacks, additions, and removals execute
 * in strict FIFO order with isolated per-task error logging.
 *
 * <p>
 * Each tick checks autosave first, drains {@code mailbox}, runs parallel
 * entity callbacks inside a read-only confinement scope, and then executes
 * sequential ticks and physics. {@code entities} uses a lock-free map so
 * read-only queries do not corrupt traversal, while writes stay serialized on
 * the dimension context verified by {@link ThreadGuard}. Shutdown drains
 * pending additions before synchronous persistence and final removal cleanup,
 * then seals {@code mailbox}.
 *
 * @author Cool_Loong | daoge_cmd
 */
@Slf4j
public class AllayEntityManager implements EntityManager {

    /**
     * Dimension owning managed entity membership.
     */
    protected final Dimension dimension;
    /**
     * {@code worldStorage} receives persistent entity groups. This manager does
     * not await or inspect asynchronous write results before proceeding.
     */
    protected final WorldStorage worldStorage;
    /**
     * {@code physicsService} owns dimension physics. The ticking thread updates
     * it after lifecycle queue processing and ordinary entity ticks complete.
     */
    protected final AllayEntityPhysicsEngine physicsService;
    /**
     * {@code mailbox} serializes entity lifecycle tasks in FIFO order on the
     * dimension's shared single-writer inbox.
     */
    protected final Mailbox mailbox;
    /**
     * {@code entities} maps runtime identifiers to live entities; mutations are
     * confined to the dimension context while concurrent readers observe a
     * lock-free map view.
     */
    protected final Map<Long, Entity> entities;
    /**
     * {@code autoSaveTimer} counts elapsed autosave checks. Submission resets
     * the counter, while {@code checkAutoSaveImmediately()} raises it to
     * request checking during the next tick.
     */
    protected long autoSaveTimer = 0;

    /**
     * Creates an empty entity manager and physics service bound to the owning
     * dimension's {@link Mailbox} (or an isolated mailbox for mock test
     * dimensions).
     */
    public AllayEntityManager(Dimension dimension, WorldStorage worldStorage) {
        this.dimension = dimension;
        this.worldStorage = worldStorage;
        this.physicsService = new AllayEntityPhysicsEngine(dimension);
        if (dimension instanceof AllayDimension allayDimension) {
            this.mailbox = allayDimension.getMailbox();
        } else {
            var dimType = dimension.getDimensionType();
            String dimId = dimType != null && dimType.getIdentifier() != null
                    ? dimType.getIdentifier().toString()
                    : "<mock>";
            this.mailbox = new Mailbox("EntityManager #" + dimId);
        }
        this.entities = new NonBlockingHashMapLong<>();
    }

    /**
     * Checks persistence, processes queued membership changes, ticks entities,
     * and advances physics in that order inside the dimension confinement
     * context.
     */
    public void tick(long currentTick) {
        ThreadGuard.ensureDimensionContext(dimension, "AllayEntityManager.tick");
        // Autosave can queue removal of entities outside loaded chunks; draining
        // those requests before entity ticks prevents them from surviving an extra
        // tick solely because the save check ran later.
        checkAutoSave();
        processQueue();
        tickEntities(currentTick);
        this.physicsService.tick();
    }

    /**
     * Processes queued lifecycle work while the dimension is otherwise idle
     * under the dimension confinement context.
     */
    public void idle() {
        ThreadGuard.ensureDimensionContext(dimension, "AllayEntityManager.idle");
        processQueue();
    }

    /**
     * Drains pending additions, requests removal and synchronous saving of
     * persistent entities, drains resulting removal tasks, and closes
     * {@code mailbox} against late submissions.
     */
    public void shutdown() {
        ThreadGuard.ensureDimensionContext(dimension, "AllayEntityManager.shutdown");
        // The ticking thread is already stopped. Apply pending additions before
        // selecting persistent entities so the shutdown save includes accepted
        // entities that had not yet entered the live map.
        processQueue();
        removeAndSaveEntitiesIf($ -> true, false);
        // Saving queues removal requests rather than applying them immediately;
        // this final drain performs their lifecycle cleanup before sealing mailbox.
        processQueue();
        mailbox.close();
    }

    /**
     * Requests stored entities asynchronously and queues each returned entity
     * for normal addition. Read failures are not handled by this continuation,
     * and the method does not wait for read completion or membership changes.
     */
    public void onChunkLoad(int chunkX, int chunkZ) {
        // Storage completion may occur off-thread, so each returned entity
        // enters the normal addition queue instead of directly mutating the
        // ticking-context membership map.
        this.worldStorage.readEntities(chunkX, chunkZ, dimension.getDimensionType()).thenAccept(entities -> {
            for (var entity : entities.values()) {
                addEntity(entity);
            }
        });
    }

    /**
     * Queues a check that clears saved entities when no persistent live entity
     * maps to the departing chunk. The check runs in the ticking context so
     * membership can be inspected without concurrent iteration. If any
     * persistent entity remains, its later grouped save is expected to replace
     * stored content instead. During world stopping the empty replacement uses
     * the synchronous storage API; otherwise its asynchronous result is
     * ignored.
     */
    public void onChunkUnload(int chunkX, int chunkZ) {
        // Deferring the membership scan keeps entity lifecycle inspection serialized
        // on the dimension context while chunk completion callbacks proceed.
        this.mailbox.tryExecute(() -> {
            // Preserve stored content when a persistent live entity still maps here;
            // its grouped save can replace the snapshot after the unload transition.
            for (var entity : entities.values()) {
                if (!entity.isPersistent()) {
                    continue;
                }

                var loc = entity.getLocation();
                // Truncation before shifting maps negative fractional positions
                // differently from floor-based containing-chunk calculations.
                if (chunkX == (int) loc.x() >> 4 && chunkZ == (int) loc.z() >> 4) {
                    return;
                }
            }

            // An empty replacement removes stale saved actors when no persistent
            // live entity remains to overwrite them through a later grouped save.
            if (dimension.getWorld().getState() == WorldState.STOPPING) {
                // Shutdown selects the synchronous storage API because another world
                // tick cannot be assumed; backend batching can still defer the actual write.
                this.worldStorage.writeEntitiesSync(chunkX, chunkZ, dimension.getDimensionType(), Map.of());
            } else {
                this.worldStorage.writeEntities(chunkX, chunkZ, dimension.getDimensionType(), Map.of());
            }
        });
    }

    /**
     * Drains buffered tasks on {@code mailbox} in FIFO order with per-task
     * exception isolation so a failing callback cannot abort subsequent
     * lifecycle operations.
     */
    protected void processQueue() {
        mailbox.drainAll();
    }

    /**
     * Runs parallel-tick components on the compute pool under a read-only
     * confinement guard and joins their completion before ordinary entity
     * ticks. After all parallel work completes normally, every currently
     * managed entity receives its sequential tick.
     */
    protected void tickEntities(long currentTick) {
        // Snapshot membership for parallel callbacks, then join before ordinary
        // ticking so one entity's two phases do not overlap through this manager.
        var parallelTickEntities = entities.values().stream()
                .filter(e -> e instanceof EntityParallelTickComponent)
                .toList();
        if (!parallelTickEntities.isEmpty()) {
            Utils.forEachInParallel(
                    parallelTickEntities,
                    Server.getInstance().getComputeThreadPool(),
                    entity -> ThreadGuard.runInParallelReadOnly(() -> ((EntityParallelTickComponent) entity).parallelTick())
            ).join();
        }

        for (var entity : entities.values()) {
            ((EntityBaseComponentImpl) ((EntityImpl) entity).getBaseComponent()).tick(currentTick);
        }
    }

    /**
     * Advances the autosave counter and, at the configured cycle, selects
     * persistent entities outside loaded chunks for removal and saving.
     * Remaining loaded-chunk entities are grouped for asynchronous saving
     * afterward. Chunk classification casts locations to integers before
     * shifting, so negative fractional coordinates follow truncation rather
     * than mathematical floor. The timer resets before requests are issued, and
     * write results are not awaited; persistence failure does not automatically
     * repeat this cycle.
     */
    protected void checkAutoSave() {
        autoSaveTimer++;
        if (autoSaveTimer >= AllayServer.getSettings().storageSettings().entityAutoSaveCycle()) {
            // Reset before requesting writes so this cycle is counted as submitted;
            // ignored asynchronous failures do not restore the previous elapsed count.
            autoSaveTimer = 0;
            removeAndSaveEntitiesIf(entity -> {
                var loc = entity.getLocation();
                // Casting truncates negative fractions before chunk conversion, unlike
                // floor-based chunk selection used by loader activity checks.
                var hashXZ = HashUtils.hashXZ(((int) loc.x()) >> 4, ((int) loc.z()) >> 4);
                return !dimension.getChunkManager().isChunkLoaded(hashXZ);
            }, true);
            saveLoadedEntities();
        }
    }

    /**
     * Groups persistent entities currently mapped to loaded chunks and submits
     * one replacement snapshot per nonempty group. Membership uses runtime
     * identifiers, but each saved group uses the least significant bits of
     * entity unique identifiers, matching the storage API. Chunk coordinates
     * come from integer-cast positions, including truncation for negative
     * fractions. No empty groups are written and no futures are observed, so
     * this pass neither clears untouched chunks nor reports persistence
     * completion.
     */
    protected void saveLoadedEntities() {
        // Only nonempty persistent groups are written; empty-chunk cleanup
        // belongs to the unload check rather than this pass, preventing an
        // implicit all-chunks storage scan.
        var entitiesByChunk = new Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<Entity>>();
        for (var entity : entities.values()) {
            if (!entity.isPersistent()) {
                continue;
            }

            var loc = entity.getLocation();
            // Casting truncates negative fractions before chunk conversion, unlike
            // floor-based chunk selection used by loader activity checks.
            var hashXZ = HashUtils.hashXZ(((int) loc.x()) >> 4, ((int) loc.z()) >> 4);
            if (!dimension.getChunkManager().isChunkLoaded(hashXZ)) {
                continue;
            }

            entitiesByChunk
                    .computeIfAbsent(hashXZ, $ -> new Long2ObjectOpenHashMap<>())
                    .put(entity.getUniqueId().getLeastSignificantBits(), entity);
        }

        for (var entry : entitiesByChunk.long2ObjectEntrySet()) {
            var hashXZ = entry.getLongKey();
            worldStorage.writeEntities(
                    HashUtils.getXFromHashXZ(hashXZ), HashUtils.getZFromHashXZ(hashXZ),
                    dimension.getDimensionType(), entry.getValue()
            );
        }
    }

    /**
     * Selects persistent entities matching the predicate, groups their shared
     * references by chunk, and queues their removal. Group keys use persistent
     * unique-ID low bits, while removal still addresses runtime membership.
     * Writes are then submitted through the requested synchronous or
     * asynchronous API before queued removals necessarily execute.
     * Nonpersistent entities are skipped entirely, and failures do not roll
     * back accepted removal requests or earlier group writes; callers must
     * account for that partial-work boundary.
     */
    protected void removeAndSaveEntitiesIf(Predicate<Entity> predicate, boolean asyncWrite) {
        // Keep selected entity references for serialization after queuing removal;
        // the live map remains unchanged until lifecycle tasks are drained later.
        var removedEntities = new Long2ObjectOpenHashMap<Long2ObjectOpenHashMap<Entity>>();

        for (var entity : entities.values()) {
            if (!entity.isPersistent()) {
                continue;
            }

            var loc = entity.getLocation();
            // Casting truncates negative fractions before chunk conversion, unlike
            // floor-based chunk selection used by loader activity checks.
            var hashXZ = HashUtils.hashXZ(((int) loc.x()) >> 4, ((int) loc.z()) >> 4);
            if (predicate.test(entity)) {
                removedEntities
                        .computeIfAbsent(hashXZ, $ -> new Long2ObjectOpenHashMap<>())
                        .put(entity.getUniqueId().getLeastSignificantBits(), entity);
                removeEntity(entity);
            }
        }

        // Removal requests already exist before persistence begins. A write failure
        // does not cancel those requests or restore earlier stored chunk groups.
        for (var entry : removedEntities.long2ObjectEntrySet()) {
            var hashXZ = entry.getLongKey();
            if (asyncWrite) {
                worldStorage.writeEntities(
                        HashUtils.getXFromHashXZ(hashXZ), HashUtils.getZFromHashXZ(hashXZ),
                        dimension.getDimensionType(), entry.getValue()
                );
            } else {
                worldStorage.writeEntitiesSync(
                        HashUtils.getXFromHashXZ(hashXZ), HashUtils.getZFromHashXZ(hashXZ),
                        dimension.getDimensionType(), entry.getValue()
                );
            }
        }
    }

    /**
     * Queues addition only when spawning is permitted and the base component
     * accepts {@code SPAWNED_LATER}. An accepted transition queues immediate addition
     * followed by the callback, then wakes the world. Rejected requests do not
     * invoke the callback, and a thrown addition prevents it from running. The
     * immediate helper can also return after detecting a duplicate runtime ID,
     * so callback execution alone does not guarantee that this request inserted
     * the entity.
     */
    @Override
    public void addEntity(Entity entity, Runnable callback) {
        if (!entity.canBeSpawned()) {
            log.warn("Trying to add an entity which can't be added! Entity: {}", entity);
            return;
        }

        var baseComponent = (EntityBaseComponentImpl) ((EntityImpl) entity).getBaseComponent();
        // Synchronize state transition and mailbox publication on baseComponent so a
        // subsequent removeEntity always enters mailbox strictly behind this spawn task.
        synchronized (baseComponent) {
            if (baseComponent.setState(EntityState.SPAWNED_LATER)) {
                if (!mailbox.tryExecute(() -> {
                    addEntityImmediately(entity);
                    callback.run();
                })) {
                    baseComponent.setState(EntityState.DESPAWNED);
                }
            }
        }
    }

    /**
     * Publishes the spawn event, inserts runtime membership when absent, then
     * registers physics and current chunk viewers before marking the entity
     * {@code ALIVE}. Callers must own the dimension confinement context.
     * Duplicate runtime identifiers log a warning, revert the entity to
     * {@code DESPAWNED}, and return without replacing the existing entity.
     */
    protected void addEntityImmediately(Entity entity) {
        ThreadGuard.ensureDimensionContext(dimension, "AllayEntityManager.addEntityImmediately");
        new EntitySpawnEvent(entity).call();
        // Membership is inserted after event delivery but before physics and
        // viewer setup; a later failure leaves earlier steps applied without
        // compensating removal in this helper.
        var current = entities.putIfAbsent(entity.getRuntimeId(), entity);
        if (current != null) {
            // Reset state to DESPAWNED when duplicate registration is rejected so the
            // entity does not remain stranded in SPAWNED_LATER forever.
            log.warn("Trying to add an entity which already exists! Entity: {}", entity);
            ((EntityBaseComponentImpl) ((EntityImpl) entity).getBaseComponent()).setState(EntityState.DESPAWNED);
            return;
        }

        physicsService.addEntity(entity);
        var chunk = entity.getCurrentChunk();
        if (chunk != null) {
            chunk.getChunkLoaders().forEach(loader -> {
                if (loader instanceof EntityPlayer player && player.isActualPlayer()) {
                    entity.spawnTo(player.getController());
                }
            });
        }
        ((EntityBaseComponentImpl) ((EntityImpl) entity).getBaseComponent()).setState(EntityState.ALIVE);
    }

    /**
     * Enqueues removal onto {@code mailbox} when {@code entity} is spawned or
     * currently awaiting its queued {@code SPAWNED_LATER} insertion.
     *
     * <p>
     * Synchronizing on {@code baseComponent} orders {@code SPAWNED_LATER}
     * removal requests strictly behind the already queued addition task in the
     * single FIFO {@code mailbox}, preventing rapid add-then-remove sequences
     * or reentrant {@code EntitySpawnEvent} removals from stranding ghost
     * entities.
     */
    @Override
    public void removeEntity(Entity entity, Runnable callback) {
        var baseComponent = (EntityBaseComponentImpl) ((EntityImpl) entity).getBaseComponent();
        synchronized (baseComponent) {
            if (entity.getState() == EntityState.SPAWNED_LATER) {
                // The matching addEntity task is already ahead of us in this FIFO mailbox;
                // claim DESPAWNED_LATER immediately after that task publishes ALIVE.
                mailbox.tryExecute(() -> {
                    if (baseComponent.setState(EntityState.DESPAWNED_LATER)) {
                        removeEntityImmediately(entity);
                        callback.run();
                    }
                });
                return;
            }
            if (baseComponent.setState(EntityState.DESPAWNED_LATER)) {
                if (!mailbox.tryExecute(() -> {
                    removeEntityImmediately(entity);
                    callback.run();
                })) {
                    baseComponent.setState(EntityState.DESPAWNED);
                }
            }
        }
    }

    /**
     * Publishes the despawn event, wakes a sleeping entity, removes membership
     * and physics registration, and despawns viewers before marking {@code DESPAWNED}.
     * Waking first lets sleepable behavior clear occupied-bed state while the
     * entity is still available. The caller must own the dimension context.
     */
    protected void removeEntityImmediately(Entity entity) {
        ThreadGuard.ensureDimensionContext(dimension, "AllayEntityManager.removeEntityImmediately");
        new EntityDespawnEvent(entity).call();

        // Wake before detaching membership and physics so sleeping behavior can
        // clear the occupied bed as part of the entity's normal wake transition.
        if (entity instanceof EntitySleepableComponent sleepableComponent && sleepableComponent.isSleeping()) {
            sleepableComponent.wake();
        }
        entities.remove(entity.getRuntimeId());
        physicsService.removeEntity(entity);
        entity.despawnFromAll();

        ((EntityBaseComponentImpl) ((EntityImpl) entity).getBaseComponent()).setState(EntityState.DESPAWNED);
    }

    /**
     * Returns the shared entity mapped by runtime identifier, or {@code null} when
     * absent. Concurrent reads are safe, while lifecycle mutations on the
     * returned entity remain confined to the owning dimension context.
     */
    @Override
    public Entity getEntity(long runtimeId) {
        return entities.get(runtimeId);
    }

    /**
     * Returns an unmodifiable live view of runtime-ID membership without
     * copying entities. Concurrent traversal of the lock-free backing map is
     * safe, though entity mutations still require the dimension context.
     */
    @Override
    public @UnmodifiableView Map<Long, Entity> getEntities() {
        return Collections.unmodifiableMap(entities);
    }

    /**
     * Enqueues chunk-filtered iteration onto {@code mailbox} and wakes an idle
     * owning world so {@code consumer} runs on the dimension context.
     */
    @Override
    public void forEachEntitiesInChunk(int chunkX, int chunkZ, Consumer<Entity> consumer) {
        mailbox.tryExecute(() -> forEachEntitiesInChunkImmediately(chunkX, chunkZ, consumer));
    }

    /**
     * Invokes the consumer immediately for live entities whose integer-cast
     * positions map to the requested chunk. Callers must own the dimension
     * context; negative fractional coordinates are truncated before shifting
     * rather than floored.
     */
    @Override
    public void forEachEntitiesInChunkImmediately(int chunkX, int chunkZ, Consumer<Entity> consumer) {
        ThreadGuard.ensureDimensionContext(dimension, "AllayEntityManager.forEachEntitiesInChunkImmediately");
        for (var entity : entities.values()) {
            var loc = entity.getLocation();
            // Truncation before shifting maps negative fractional positions
            // differently from floor-based containing-chunk calculations.
            if (chunkX == (int) loc.x() >> 4 && chunkZ == (int) loc.z() >> 4) {
                consumer.accept(entity);
            }
        }
    }

    /**
     * Returns the dimension physics service retained by this entity manager.
     */
    @Override
    public EntityPhysicsEngine getPhysicsService() {
        return physicsService;
    }

    /**
     * Raises the counter to the configured cycle so the next autosave check
     * reaches its threshold. It performs no write or removal immediately and
     * does not itself wake an idle world.
     */
    @Override
    public void checkAutoSaveImmediately() {
        this.autoSaveTimer = AllayServer.getSettings().storageSettings().entityAutoSaveCycle();
    }
}
