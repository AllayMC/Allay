package org.allaymc.server.block.component.fire;

import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.dto.PlayerInteractInfo;
import org.allaymc.api.block.type.BlockState;
import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.math.position.Position3i;
import org.allaymc.api.world.Dimension;
import org.allaymc.api.world.World;
import org.allaymc.api.world.WorldData;
import org.allaymc.api.world.dimension.DimensionTypes;
import org.allaymc.api.world.gamerule.GameRule;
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
 * {@code BlockFireBaseComponentImplTest} verifies directional fire attachment
 * states on placement, direct post-placement writes, and neighbor updates
 * against an in-memory dimension fixture.
 */
@ExtendWith(AllayTestExtension.class)
class BlockFireBaseComponentImplTest {
    /**
     * {@code ORIGIN} locates the tested fire block away from vertical dimension
     * boundaries so adjacent coordinates stay valid.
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
     * Connects mocked dimension state access and world gamerule queries to the
     * in-memory map and real neighbor update manager before each test.
     */
    @BeforeEach
    void setUp() {
        dimension = mock(Dimension.class, CALLS_REAL_METHODS);
        updates = new TestUpdateManager(dimension);
        var world = mock(World.class);
        var worldData = mock(WorldData.class);
        when(world.getWorldData()).thenReturn(worldData);
        when(worldData.getGameRuleValue(GameRule.DO_FIRE_TICK)).thenReturn(false);
        doReturn(world).when(dimension).getWorld();
        doReturn(DimensionTypes.OVERWORLD).when(dimension).getDimensionType();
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
    }

    /**
     * Places fire on top of stone while flammable oak planks surround its side
     * and upper faces. Floor-supported fire must keep all five directional
     * connection flags {@code false}.
     */
    @Test
    void keepsFloorSupportedFireConnectionsFalse() {
        blocks.put(BlockFace.DOWN.offsetPos(ORIGIN), BlockTypes.STONE.getDefaultState());
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.OAK_PLANKS.getDefaultState());
        blocks.put(BlockFace.UP.offsetPos(ORIGIN), BlockTypes.OAK_PLANKS.getDefaultState());

        var initial = BlockTypes.FIRE.getDefaultState().setPropertyValue(AGE_16, 3);
        assertTrue(initial.getBehavior().place(dimension, initial, ORIGIN, null));

        var placed = stateAt(ORIGIN);
        assertEquals(3, placed.getPropertyValue(AGE_16));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_UP));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_WEST));
    }

    /**
     * Places fire with air below and flammable planks on its north and upper
     * faces beside nonflammable stone on the east. Only the flammable faces must
     * become connected while preserving the fire's age.
     */
    @Test
    void connectsUnsupportedFireToFlammableFacesOnly() {
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.OAK_PLANKS.getDefaultState());
        blocks.put(BlockFace.UP.offsetPos(ORIGIN), BlockTypes.OAK_PLANKS.getDefaultState());
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), BlockTypes.STONE.getDefaultState());

        var initial = BlockTypes.FIRE.getDefaultState().setPropertyValue(AGE_16, 6);
        assertTrue(initial.getBehavior().place(dimension, initial, ORIGIN, null));

        var placed = stateAt(ORIGIN);
        assertEquals(6, placed.getPropertyValue(AGE_16));
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_UP));
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_WEST));
    }

    /**
     * Runs {@code afterPlaced} for direct default-state fire placement next to a
     * flammable wall and repeats the callback after refresh. The attachment flag
     * must update once without performing a redundant second write.
     */
    @Test
    void refreshesDirectFirePlacementOnceInAfterPlaced() {
        blocks.put(BlockFace.WEST.offsetPos(ORIGIN), BlockTypes.OAK_PLANKS.getDefaultState());
        var defaultFire = BlockTypes.FIRE.getDefaultState().setPropertyValue(AGE_16, 2);
        blocks.put(ORIGIN, defaultFire);
        var oldAir = new Block(BlockTypes.AIR.getDefaultState(), new Position3i(ORIGIN, dimension));

        defaultFire.getBehavior().afterPlaced(oldAir, defaultFire, null);

        var updated = stateAt(ORIGIN);
        assertEquals(2, updated.getPropertyValue(AGE_16));
        assertTrue(updated.getPropertyValue(MINECRAFT_CONNECTION_WEST));
        assertEquals(1, writes);

        updated.getBehavior().afterPlaced(oldAir, updated, null);
        assertEquals(1, writes);
    }

    /**
     * Removes floor support beneath fire beside a flammable wall, then removes
     * that flammable wall as well. Losing floor support must enable the wall
     * connection, and losing the last flammable neighbor must fade the fire to air.
     */
    @Test
    void updatesAttachmentFlagsAndFadesWhenSupportChanges() {
        var downPos = BlockFace.DOWN.offsetPos(ORIGIN);
        var northPos = BlockFace.NORTH.offsetPos(ORIGIN);
        blocks.put(downPos, BlockTypes.STONE.getDefaultState());
        blocks.put(northPos, BlockTypes.OAK_PLANKS.getDefaultState());

        var initial = BlockTypes.FIRE.getDefaultState();
        assertTrue(initial.getBehavior().place(dimension, initial, ORIGIN, null));
        drainUpdates();
        assertFalse(stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_NORTH));

        dimension.setBlockState(downPos, BlockTypes.AIR.getDefaultState());
        drainUpdates();
        assertTrue(stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_NORTH));

        dimension.setBlockState(northPos, BlockTypes.AIR.getDefaultState());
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
        assertFalse(updates.hasPendingUpdates(), "Fire neighbor updates did not settle");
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
