package org.allaymc.server.block.component.chorus;

import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.dto.PlayerInteractInfo;
import org.allaymc.api.block.type.BlockState;
import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.math.position.Position3i;
import org.allaymc.api.world.Dimension;
import org.allaymc.server.world.manager.AllayBlockUpdateManager;
import org.allaymc.testutils.AllayTestExtension;
import org.joml.Vector3i;
import org.joml.Vector3ic;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.HashMap;
import java.util.Map;

import static org.allaymc.api.block.property.type.BlockPropertyTypes.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * {@code BlockChorusPlantBaseComponentImplTest} verifies six-face connection
 * derivation, direct post-placement refresh, neighbor convergence, and support
 * breaking for chorus plants against an in-memory dimension fixture.
 */
@ExtendWith(AllayTestExtension.class)
class BlockChorusPlantBaseComponentImplTest {
    /**
     * {@code ORIGIN} locates the tested chorus plant away from vertical
     * dimension boundaries so neighbor offsets remain valid.
     */
    private static final Vector3ic ORIGIN = new Vector3i(0, 64, 0);

    /**
     * {@code blocks} stores main-layer fixture states by copied coordinates.
     * Absent entries evaluate to air.
     */
    private final Map<Vector3ic, BlockState> blocks = new HashMap<>();
    /** Mocked fixture dimension backed by {@code blocks}. */
    private Dimension dimension;
    /** Real neighbor update queue for convergence testing. */
    private TestUpdateManager updates;
    /** Number of accepted fixture block writes. */
    private int writes;

    /**
     * Connects mocked dimension reads, writes, and break calls to the in-memory
     * block map and real neighbor update manager before each test.
     */
    @BeforeEach
    void setUp() {
        dimension = mock(Dimension.class, CALLS_REAL_METHODS);
        updates = new TestUpdateManager(dimension);
        doReturn(updates).when(dimension).getBlockUpdateManager();
        doReturn(true).when(dimension).isYInRange(anyDouble());
        doAnswer(invocation -> {
            int layer = invocation.getArgument(3);
            var pos = new Vector3i(invocation.<Integer>getArgument(0), invocation.<Integer>getArgument(1), invocation.<Integer>getArgument(2));
            return layer == 0 ? stateAt(pos) : BlockTypes.AIR.getDefaultState();
        }).when(dimension).getBlockState(anyInt(), anyInt(), anyInt(), anyInt());
        doAnswer(invocation -> {
            var pos = new Vector3i(invocation.<Integer>getArgument(0), invocation.<Integer>getArgument(1), invocation.<Integer>getArgument(2));
            var previous = stateAt(pos);
            blocks.put(pos, invocation.getArgument(3));
            writes++;
            if (invocation.<Boolean>getArgument(6)) {
                dimension.updateAround(pos, previous);
            }
            return true;
        }).when(dimension).setBlockState(anyInt(), anyInt(), anyInt(), any(BlockState.class), anyInt(),
                anyBoolean(), anyBoolean(), anyBoolean(), nullable(PlayerInteractInfo.class));
        doAnswer(invocation -> {
            var pos = new Vector3i(invocation.<Integer>getArgument(0), invocation.<Integer>getArgument(1), invocation.<Integer>getArgument(2));
            var previous = stateAt(pos);
            blocks.put(pos, BlockTypes.AIR.getDefaultState());
            dimension.updateAround(pos, previous);
            return true;
        }).when(dimension).breakBlock(anyInt(), anyInt(), anyInt(), any(), any(), anyBoolean());
    }

    /**
     * Places a chorus plant above end stone beside a chorus flower, another
     * chorus plant, and lateral end stone. Only end stone underneath plus
     * chorus plant or flower neighbors on any face must connect.
     */
    @Test
    void derivesSixFaceConnectionsOnPlacement() {
        blocks.put(BlockFace.DOWN.offsetPos(ORIGIN), BlockTypes.END_STONE.getDefaultState());
        blocks.put(BlockFace.UP.offsetPos(ORIGIN), BlockTypes.CHORUS_FLOWER.getDefaultState());
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.CHORUS_PLANT.getDefaultState());
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), BlockTypes.END_STONE.getDefaultState());
        blocks.put(BlockFace.WEST.offsetPos(ORIGIN), BlockTypes.STONE.getDefaultState());

        var initial = BlockTypes.CHORUS_PLANT.getDefaultState();
        assertTrue(initial.getBehavior().place(dimension, initial, ORIGIN, null));

        var placed = stateAt(ORIGIN);
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_DOWN));
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_UP));
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_WEST));
    }

    /**
     * Invokes {@code afterPlaced} for a direct default-state chorus plant write
     * above end stone and repeats the callback once connections match. The first
     * call must update the lower connection, and the second call must perform no write.
     */
    @Test
    void refreshesDirectPlacementWithoutRedundantWrites() {
        blocks.put(BlockFace.DOWN.offsetPos(ORIGIN), BlockTypes.END_STONE.getDefaultState());
        var defaultState = BlockTypes.CHORUS_PLANT.getDefaultState();
        blocks.put(ORIGIN, defaultState);
        var oldAir = new Block(BlockTypes.AIR.getDefaultState(), new Position3i(ORIGIN, dimension));

        defaultState.getBehavior().afterPlaced(oldAir, defaultState, null);

        var updated = stateAt(ORIGIN);
        assertTrue(updated.getPropertyValue(MINECRAFT_CONNECTION_DOWN));
        assertEquals(1, writes);

        updated.getBehavior().afterPlaced(oldAir, updated, null);
        assertEquals(1, writes);
    }

    /**
     * Adds and then removes a lateral chorus flower next to a supported chorus
     * plant while draining real neighbor updates. The east connection must toggle
     * on and off cleanly without leaving pending neighbor work.
     */
    @Test
    void updatesConnectionsOnNeighborChangesAndSettles() {
        blocks.put(BlockFace.DOWN.offsetPos(ORIGIN), BlockTypes.END_STONE.getDefaultState());
        var initial = BlockTypes.CHORUS_PLANT.getDefaultState();
        assertTrue(initial.getBehavior().place(dimension, initial, ORIGIN, null));
        drainUpdates();
        assertFalse(stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_EAST));

        var eastPos = BlockFace.EAST.offsetPos(ORIGIN);
        dimension.setBlockState(eastPos, BlockTypes.CHORUS_FLOWER.getDefaultState());
        drainUpdates();
        assertTrue(stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_EAST));

        dimension.setBlockState(eastPos, BlockTypes.AIR.getDefaultState());
        drainUpdates();
        assertFalse(stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_EAST));
    }

    /**
     * Removes the supporting end stone beneath a standalone chorus plant during
     * neighbor propagation. The unsupported segment must break to air instead of
     * remaining alive with updated connections.
     */
    @Test
    void breaksUnsupportedPlantBeforeConnectionRefresh() {
        var downPos = BlockFace.DOWN.offsetPos(ORIGIN);
        blocks.put(downPos, BlockTypes.END_STONE.getDefaultState());
        var initial = BlockTypes.CHORUS_PLANT.getDefaultState();
        assertTrue(initial.getBehavior().place(dimension, initial, ORIGIN, null));
        drainUpdates();

        dimension.setBlockState(downPos, BlockTypes.AIR.getDefaultState());
        drainUpdates();

        assertEquals(BlockTypes.AIR.getDefaultState(), stateAt(ORIGIN));
    }

    /**
     * Returns the stored fixture block state or air when absent.
     */
    private BlockState stateAt(Vector3ic pos) {
        return blocks.getOrDefault(pos, BlockTypes.AIR.getDefaultState());
    }

    /**
     * Drains up to ten neighbor-update ticks and asserts that notifications settle.
     */
    private void drainUpdates() {
        for (int i = 0; i < 10 && updates.hasPendingUpdates(); i++) {
            updates.tick();
        }
        assertFalse(updates.hasPendingUpdates(), "Chorus plant neighbor updates did not settle");
    }

    /**
     * {@code TestUpdateManager} exposes queue emptiness checks on top of the real
     * neighbor update queue.
     */
    private static class TestUpdateManager extends AllayBlockUpdateManager {
        /**
         * Creates the real update manager for the fixture dimension.
         */
        TestUpdateManager(Dimension dimension) {
            super(dimension);
        }

        /**
         * Returns whether any neighbor updates remain queued.
         */
        boolean hasPendingUpdates() {
            return !neighborUpdates.isEmpty();
        }
    }
}
