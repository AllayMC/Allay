package org.allaymc.server.block.component;

import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.dto.PlayerInteractInfo;
import org.allaymc.api.block.property.enums.MinecraftCardinalDirection;
import org.allaymc.api.block.property.enums.WallConnectionType;
import org.allaymc.api.block.type.BlockState;
import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.math.position.Position3i;
import org.allaymc.api.world.Dimension;
import org.allaymc.server.block.BlockPlaceHelper;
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
 * {@code BlockHorizontalConnectionComponentImplTest} verifies horizontal
 * {@code minecraft:connection_*} derivation, vanilla support rules, glass pane
 * drop suppression, wall-to-copper-bars symmetry, tripwire connections, and
 * neighbor update convergence against an in-memory dimension fixture.
 */
@ExtendWith(AllayTestExtension.class)
class BlockHorizontalConnectionComponentImplTest {

    /**
     * {@code ORIGIN} places tested blocks at mid-world coordinates so horizontal
     * and vertical neighbor offsets stay inside dimension bounds.
     */
    private static final Vector3ic ORIGIN = new Vector3i(0, 64, 0);

    /**
     * {@code blocks} stores main-layer fixture block states keyed by copied block
     * coordinates. Missing coordinates evaluate to air.
     */
    private final Map<Vector3ic, BlockState> blocks = new HashMap<>();
    /** Mocked dimension backed by {@code blocks}. */
    private Dimension dimension;
    /** Real block update manager used to verify neighbor convergence. */
    private TestUpdateManager updates;
    /** Count of accepted block writes into the fixture map. */
    private int writes;

    /**
     * Connects mocked dimension reads and writes to the in-memory fixture map and
     * real neighbor update queue before each test.
     */
    @BeforeEach
    void setUp() {
        blocks.clear();
        writes = 0;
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
    }

    /**
     * Places an oak fence beside another wooden fence, a perpendicular fence gate,
     * a nether brick fence, and a border block. Wooden fences must connect only to
     * wooden fences and perpendicular gates while refusing nether brick fences and
     * border blocks.
     */
    @Test
    void derivesWoodenFenceConnectionsAndRejectsIncompatibleNeighbors() {
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.SPRUCE_FENCE.getDefaultState());
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), BlockTypes.FENCE_GATE.getDefaultState()
                .setPropertyValue(MINECRAFT_CARDINAL_DIRECTION, MinecraftCardinalDirection.NORTH));
        blocks.put(BlockFace.SOUTH.offsetPos(ORIGIN), BlockTypes.NETHER_BRICK_FENCE.getDefaultState());
        blocks.put(BlockFace.WEST.offsetPos(ORIGIN), BlockTypes.BORDER_BLOCK.getDefaultState());

        var initial = BlockTypes.OAK_FENCE.getDefaultState();
        assertTrue(initial.getBehavior().place(dimension, initial, ORIGIN, null));

        var placed = stateAt(ORIGIN);
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_WEST));
    }

    /**
     * Places a nether brick fence beside another nether brick fence, an oak fence,
     * a parallel fence gate, and stone. Nether brick fences must connect to nether
     * brick fences and solid blocks while refusing wooden fences and parallel gates.
     */
    @Test
    void isolatesNetherBrickFenceAndChecksFenceGateAxis() {
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.NETHER_BRICK_FENCE.getDefaultState());
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), BlockTypes.OAK_FENCE.getDefaultState());
        blocks.put(BlockFace.SOUTH.offsetPos(ORIGIN), BlockTypes.FENCE_GATE.getDefaultState()
                .setPropertyValue(MINECRAFT_CARDINAL_DIRECTION, MinecraftCardinalDirection.NORTH));
        blocks.put(BlockFace.WEST.offsetPos(ORIGIN), BlockTypes.STONE.getDefaultState());

        var initial = BlockTypes.NETHER_BRICK_FENCE.getDefaultState();
        assertTrue(initial.getBehavior().place(dimension, initial, ORIGIN, null));

        var placed = stateAt(ORIGIN);
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_WEST));
    }

    /**
     * Evaluates stair back faces, open versus closed trapdoors, single versus double
     * slabs, and full-grid overrides against fence and glass pane placement. Only
     * vanilla-supported faces and overrides must produce connections.
     */
    @Test
    void appliesVanillaFullSupportRulesForStairsTrapdoorsSlabsAndOverrides() {
        // Place oak stairs to the WEST facing EAST so its full-height EAST back touches ORIGIN.
        blocks.put(BlockFace.WEST.offsetPos(ORIGIN), BlockTypes.OAK_STAIRS.getDefaultState()
                .setPropertyValue(WEIRDO_DIRECTION, BlockPlaceHelper.EWSN_DIRECTION_4_MAPPER.get(BlockFace.EAST)));
        // Place oak stairs to the EAST also facing EAST so its low WEST front faces ORIGIN.
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), BlockTypes.OAK_STAIRS.getDefaultState()
                .setPropertyValue(WEIRDO_DIRECTION, BlockPlaceHelper.EWSN_DIRECTION_4_MAPPER.get(BlockFace.EAST)));
        // Open trapdoor at NORTH with EWSN direction NORTH rests flush on its SOUTH face toward ORIGIN.
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.TRAPDOOR.getDefaultState()
                .setPropertyValue(DIRECTION_4, BlockPlaceHelper.EWSN_DIRECTION_4_MAPPER.get(BlockFace.NORTH))
                .setPropertyValue(OPEN_BIT, true));
        // Closed trapdoor at SOUTH provides no horizontal connection support.
        blocks.put(BlockFace.SOUTH.offsetPos(ORIGIN), BlockTypes.TRAPDOOR.getDefaultState()
                .setPropertyValue(DIRECTION_4, BlockPlaceHelper.EWSN_DIRECTION_4_MAPPER.get(BlockFace.SOUTH))
                .setPropertyValue(OPEN_BIT, false));

        var fence = BlockTypes.OAK_FENCE.getDefaultState();
        assertTrue(fence.getBehavior().place(dimension, fence, ORIGIN, null));

        var placedFence = stateAt(ORIGIN);
        assertTrue(placedFence.getPropertyValue(MINECRAFT_CONNECTION_WEST));
        assertFalse(placedFence.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertTrue(placedFence.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertFalse(placedFence.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));

        // Verify all four open trapdoor directions align with the vanilla full-face geometry.
        for (var facing : BlockFace.getHorizontalBlockFaces()) {
            var openTrapdoor = BlockTypes.TRAPDOOR.getDefaultState()
                    .setPropertyValue(DIRECTION_4, BlockPlaceHelper.EWSN_DIRECTION_4_MAPPER.get(facing))
                    .setPropertyValue(OPEN_BIT, true);
            assertTrue(openTrapdoor.getBlockStateData().collisionShape().isFull(facing.opposite()));
        }

        // Verify slabs and full-grid overrides on a glass pane (including border block acceptance).
        blocks.clear();
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.OAK_SLAB.getDefaultState());
        blocks.put(BlockFace.SOUTH.offsetPos(ORIGIN), BlockTypes.OAK_DOUBLE_SLAB.getDefaultState());
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), BlockTypes.SOUL_SAND.getDefaultState());
        blocks.put(BlockFace.WEST.offsetPos(ORIGIN), BlockTypes.BORDER_BLOCK.getDefaultState());

        var pane = BlockTypes.GLASS_PANE.getDefaultState();
        assertTrue(pane.getBehavior().place(dimension, pane, ORIGIN, null));

        var placedPane = stateAt(ORIGIN);
        assertFalse(placedPane.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertTrue(placedPane.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));
        assertTrue(placedPane.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertTrue(placedPane.getPropertyValue(MINECRAFT_CONNECTION_WEST));
    }

    /**
     * Checks that vanilla exception blocks such as leaves, barriers, pumpkins,
     * melons, doors, shulker boxes, cauldrons, and hoppers never provide generic
     * horizontal support to fences or glass panes.
     */
    @Test
    void rejectsVanillaConnectionSupportExceptionBlocks() {
        BlockState[] exceptions = {
                BlockTypes.OAK_LEAVES.getDefaultState(),
                BlockTypes.BARRIER.getDefaultState(),
                BlockTypes.PUMPKIN.getDefaultState(),
                BlockTypes.MELON_BLOCK.getDefaultState(),
                BlockTypes.WOODEN_DOOR.getDefaultState(),
                BlockTypes.UNDYED_SHULKER_BOX.getDefaultState(),
                BlockTypes.CAULDRON.getDefaultState(),
                BlockTypes.HOPPER.getDefaultState(),
                BlockTypes.DECORATED_POT.getDefaultState(),
                BlockTypes.CHORUS_PLANT.getDefaultState()
        };

        for (var exceptionState : exceptions) {
            blocks.clear();
            blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), exceptionState);

            var fence = BlockTypes.OAK_FENCE.getDefaultState();
            assertTrue(fence.getBehavior().place(dimension, fence, ORIGIN, null));
            assertFalse(
                    stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_NORTH),
                    () -> "Fence should not connect to exception block " + exceptionState.getBlockType().getIdentifier()
            );

            var pane = BlockTypes.GLASS_PANE.getDefaultState();
            assertTrue(pane.getBehavior().place(dimension, pane, ORIGIN, null));
            assertFalse(
                    stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_NORTH),
                    () -> "Glass pane should not connect to exception block " + exceptionState.getBlockType().getIdentifier()
            );
        }
    }

    /**
     * Connects glass panes, iron bars, copper bars, and cobblestone walls across
     * all four horizontal sides and checks ordinary glass pane drops. Thin blocks
     * and walls must link mutually, fences must stay disconnected, and ordinary
     * glass panes must drop nothing without silk touch.
     */
    @Test
    void connectsThinBlocksWithBarsWallsAndPreservesEmptyGlassPaneDrops() {
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.IRON_BARS.getDefaultState());
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), BlockTypes.COPPER_BARS.getDefaultState());
        blocks.put(BlockFace.SOUTH.offsetPos(ORIGIN), BlockTypes.COBBLESTONE_WALL.getDefaultState());
        blocks.put(BlockFace.WEST.offsetPos(ORIGIN), BlockTypes.OAK_FENCE.getDefaultState());

        var pane = BlockTypes.GLASS_PANE.getDefaultState();
        assertTrue(pane.getBehavior().place(dimension, pane, ORIGIN, null));

        var placedPane = stateAt(ORIGIN);
        assertTrue(placedPane.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertTrue(placedPane.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertTrue(placedPane.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));
        assertFalse(placedPane.getPropertyValue(MINECRAFT_CONNECTION_WEST));
        assertTrue(placedPane.getBehavior().getDrops(new Block(placedPane, new Position3i(ORIGIN, dimension)), null, null).isEmpty());

        // Verify symmetric wall-to-copper-bars connection.
        blocks.clear();
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.WAXED_EXPOSED_COPPER_BARS.getDefaultState());
        var wall = BlockTypes.COBBLESTONE_WALL.getDefaultState();
        assertTrue(wall.getBehavior().place(dimension, wall, ORIGIN, null));
        assertEquals(WallConnectionType.SHORT, stateAt(ORIGIN).getPropertyValue(WALL_CONNECTION_TYPE_NORTH));
    }

    /**
     * Drives direct post-placement refresh and real horizontal and vertical neighbor
     * updates on iron bars. Horizontal additions and removals must toggle and settle
     * cleanly, while vertical updates must perform no redundant writes.
     */
    @Test
    void refreshesDirectWritesAndSettlesNeighborUpdates() {
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.STONE.getDefaultState());
        var defaultBars = BlockTypes.IRON_BARS.getDefaultState();
        blocks.put(ORIGIN, defaultBars);
        var oldAir = new Block(BlockTypes.AIR.getDefaultState(), new Position3i(ORIGIN, dimension));

        defaultBars.getBehavior().afterPlaced(oldAir, defaultBars, null);
        drainUpdates();
        assertTrue(stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        int settledWrites = writes;

        // Vertical neighbor updates do not affect horizontal bar connections.
        var upPos = BlockFace.UP.offsetPos(ORIGIN);
        dimension.setBlockState(upPos, BlockTypes.STONE.getDefaultState());
        drainUpdates();
        assertEquals(settledWrites + 1, writes);

        // Removing the north stone clears the north connection via horizontal update.
        dimension.setBlockState(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.AIR.getDefaultState());
        drainUpdates();
        assertFalse(stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_NORTH));
    }

    /**
     * Places tripwire beside another tripwire segment, a hook facing toward the
     * wire, a hook facing away, and stone, then removes the adjacent wire. Only
     * neighboring tripwire and facing hooks must connect and clear when removed.
     */
    @Test
    void derivesAndUpdatesTripWireConnections() {
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.TRIP_WIRE.getDefaultState());
        // Hook to the EAST facing WEST points back toward ORIGIN.
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), BlockTypes.TRIPWIRE_HOOK.getDefaultState()
                .setPropertyValue(DIRECTION_4, BlockFace.WEST.getHorizontalIndex()));
        // Hook to the WEST also facing WEST points away from ORIGIN.
        blocks.put(BlockFace.WEST.offsetPos(ORIGIN), BlockTypes.TRIPWIRE_HOOK.getDefaultState()
                .setPropertyValue(DIRECTION_4, BlockFace.WEST.getHorizontalIndex()));
        blocks.put(BlockFace.SOUTH.offsetPos(ORIGIN), BlockTypes.STONE.getDefaultState());

        var wire = BlockTypes.TRIP_WIRE.getDefaultState();
        assertTrue(wire.getBehavior().place(dimension, wire, ORIGIN, null));
        drainUpdates();

        var placed = stateAt(ORIGIN);
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_NORTH));
        assertTrue(placed.getPropertyValue(MINECRAFT_CONNECTION_EAST));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_WEST));
        assertFalse(placed.getPropertyValue(MINECRAFT_CONNECTION_SOUTH));

        dimension.setBlockState(BlockFace.NORTH.offsetPos(ORIGIN), BlockTypes.AIR.getDefaultState());
        drainUpdates();
        assertFalse(stateAt(ORIGIN).getPropertyValue(MINECRAFT_CONNECTION_NORTH));
    }

    /**
     * Returns the fixture block state at {@code pos}, defaulting absent entries to
     * air so neighbor lookups behave like an empty world outside placed blocks.
     */
    private BlockState stateAt(Vector3ic pos) {
        return blocks.getOrDefault(pos, BlockTypes.AIR.getDefaultState());
    }

    /**
     * Drains queued neighbor updates across repeated ticks until the queue becomes
     * empty, failing if reciprocal updates do not converge within sixteen ticks.
     */
    private void drainUpdates() {
        for (int tick = 0; tick < 16 && updates.hasNeighborUpdates(); tick++) {
            updates.tick();
        }
        assertFalse(updates.hasNeighborUpdates(), "Neighbor updates should converge");
    }

    /**
     * {@code TestUpdateManager} exposes whether {@link AllayBlockUpdateManager}
     * still holds queued neighbor updates so convergence assertions can terminate
     * deterministically.
     */
    private static final class TestUpdateManager extends AllayBlockUpdateManager {

        /**
         * Creates an update manager bound to the mocked fixture dimension.
         */
        private TestUpdateManager(Dimension dimension) {
            super(dimension);
        }

        /**
         * Returns whether any neighbor update entries remain queued for processing.
         */
        private boolean hasNeighborUpdates() {
            return !neighborUpdates.isEmpty();
        }
    }
}
