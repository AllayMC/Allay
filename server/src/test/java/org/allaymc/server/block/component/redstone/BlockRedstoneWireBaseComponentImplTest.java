package org.allaymc.server.block.component.redstone;

import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.dto.PlayerInteractInfo;
import org.allaymc.api.block.property.enums.MinecraftCardinalDirection;
import org.allaymc.api.block.property.enums.RedstoneSide;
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
 * {@code BlockRedstoneWireBaseComponentImplTest} verifies directional
 * side-connection calculation, single-axis line extension, slope transitions,
 * and neighbor convergence for redstone wire against an in-memory fixture.
 */
@ExtendWith(AllayTestExtension.class)
class BlockRedstoneWireBaseComponentImplTest {
    /**
     * {@code ORIGIN} locates the central wire block above a solid floor away
     * from vertical boundaries.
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

    /**
     * Prepares a flat stone floor beneath the test area and connects dimension
     * reads and writes to the in-memory map and real neighbor update manager.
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
            if (invocation.<Boolean>getArgument(6)) {
                dimension.updateAround(pos, previous);
            }
            return true;
        }).when(dimension).setBlockState(anyInt(), anyInt(), anyInt(), any(BlockState.class), anyInt(),
                anyBoolean(), anyBoolean(), anyBoolean(), nullable(PlayerInteractInfo.class));

        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                blocks.put(new Vector3i(x, ORIGIN.y() - 1, z), BlockTypes.STONE.getDefaultState());
            }
        }
    }

    /**
     * Places an isolated redstone wire on stone with no adjacent wires or
     * redstone components. All four directional side properties must remain
     * {@code RedstoneSide.NONE}.
     */
    @Test
    void leavesIsolatedWireDisconnectedOnAllSides() {
        assertTrue(placeWire(ORIGIN));
        drainUpdates();

        var wire = stateAt(ORIGIN);
        assertEquals(RedstoneSide.NONE, wire.getPropertyValue(REDSTONE_NORTH));
        assertEquals(RedstoneSide.NONE, wire.getPropertyValue(REDSTONE_SOUTH));
        assertEquals(RedstoneSide.NONE, wire.getPropertyValue(REDSTONE_EAST));
        assertEquals(RedstoneSide.NONE, wire.getPropertyValue(REDSTONE_WEST));
    }

    /**
     * Places two adjacent wires along the north-south axis, then adds an east
     * branch to form a corner. A single connection must extend its opposite side
     * to form a straight line, while two perpendicular connections must not.
     */
    @Test
    void extendsSingleAxisLineAndStopsAtCornerJunction() {
        var northPos = BlockFace.NORTH.offsetPos(ORIGIN);
        assertTrue(placeWire(ORIGIN));
        assertTrue(placeWire(northPos));
        drainUpdates();

        var southEnd = stateAt(ORIGIN);
        assertEquals(RedstoneSide.SIDE, southEnd.getPropertyValue(REDSTONE_NORTH));
        assertEquals(RedstoneSide.SIDE, southEnd.getPropertyValue(REDSTONE_SOUTH));
        assertEquals(RedstoneSide.NONE, southEnd.getPropertyValue(REDSTONE_EAST));
        assertEquals(RedstoneSide.NONE, southEnd.getPropertyValue(REDSTONE_WEST));

        assertTrue(placeWire(BlockFace.EAST.offsetPos(ORIGIN)));
        drainUpdates();

        var corner = stateAt(ORIGIN);
        assertEquals(RedstoneSide.SIDE, corner.getPropertyValue(REDSTONE_NORTH));
        assertEquals(RedstoneSide.NONE, corner.getPropertyValue(REDSTONE_SOUTH));
        assertEquals(RedstoneSide.SIDE, corner.getPropertyValue(REDSTONE_EAST));
        assertEquals(RedstoneSide.NONE, corner.getPropertyValue(REDSTONE_WEST));
    }

    /**
     * Places an aligned repeater on the north side and a perpendicular repeater
     * on the east side of a wire. Only the axis-aligned repeater must connect,
     * extending the wire along the north-south line.
     */
    @Test
    void connectsOnlyToRepeaterInputOutputAxis() {
        var northRepeater = BlockTypes.UNPOWERED_REPEATER.getDefaultState()
                .setPropertyValue(MINECRAFT_CARDINAL_DIRECTION, MinecraftCardinalDirection.NORTH);
        var eastSidewaysRepeater = BlockTypes.UNPOWERED_REPEATER.getDefaultState()
                .setPropertyValue(MINECRAFT_CARDINAL_DIRECTION, MinecraftCardinalDirection.NORTH);
        blocks.put(BlockFace.NORTH.offsetPos(ORIGIN), northRepeater);
        blocks.put(BlockFace.EAST.offsetPos(ORIGIN), eastSidewaysRepeater);

        assertTrue(placeWire(ORIGIN));
        drainUpdates();

        var wire = stateAt(ORIGIN);
        assertEquals(RedstoneSide.SIDE, wire.getPropertyValue(REDSTONE_NORTH));
        assertEquals(RedstoneSide.SIDE, wire.getPropertyValue(REDSTONE_SOUTH));
        assertEquals(RedstoneSide.NONE, wire.getPropertyValue(REDSTONE_EAST));
        assertEquals(RedstoneSide.NONE, wire.getPropertyValue(REDSTONE_WEST));
    }

    /**
     * Connects a lower wire up a stone step to an upper wire, then places an
     * opaque block above the lower wire and finally removes the upper wire. The
     * lower wire must switch from {@code UP} to {@code NONE}, and the upper wire
     * must also disconnect on slope removal.
     */
    @Test
    void tracksUpwardAndDownwardSlopeConnectionsAcrossUpdates() {
        var northStep = BlockFace.NORTH.offsetPos(ORIGIN);
        var upperWirePos = new Vector3i(northStep.x(), northStep.y() + 1, northStep.z());
        blocks.put(northStep, BlockTypes.STONE.getDefaultState());

        assertTrue(placeWire(ORIGIN));
        assertTrue(placeWire(upperWirePos));
        drainUpdates();

        var lower = stateAt(ORIGIN);
        var upper = stateAt(upperWirePos);
        assertEquals(RedstoneSide.UP, lower.getPropertyValue(REDSTONE_NORTH));
        assertEquals(RedstoneSide.SIDE, lower.getPropertyValue(REDSTONE_SOUTH));
        assertEquals(RedstoneSide.SIDE, upper.getPropertyValue(REDSTONE_SOUTH));
        assertEquals(RedstoneSide.SIDE, upper.getPropertyValue(REDSTONE_NORTH));

        var aboveLower = BlockFace.UP.offsetPos(ORIGIN);
        dimension.setBlockState(aboveLower, BlockTypes.STONE.getDefaultState());
        drainUpdates();

        assertEquals(RedstoneSide.NONE, stateAt(ORIGIN).getPropertyValue(REDSTONE_NORTH));
        assertEquals(RedstoneSide.NONE, stateAt(ORIGIN).getPropertyValue(REDSTONE_SOUTH));

        dimension.setBlockState(aboveLower, BlockTypes.AIR.getDefaultState());
        drainUpdates();
        assertEquals(RedstoneSide.UP, stateAt(ORIGIN).getPropertyValue(REDSTONE_NORTH));

        var oldUpper = new Block(stateAt(upperWirePos), new Position3i(upperWirePos, dimension));
        dimension.setBlockState(upperWirePos, BlockTypes.AIR.getDefaultState());
        oldUpper.getBehavior().afterReplaced(oldUpper, BlockTypes.AIR.getDefaultState(), null);
        drainUpdates();

        assertEquals(RedstoneSide.NONE, stateAt(ORIGIN).getPropertyValue(REDSTONE_NORTH));
        assertEquals(RedstoneSide.NONE, stateAt(ORIGIN).getPropertyValue(REDSTONE_SOUTH));
    }

    /**
     * Places a redstone wire using its block behavior at the target coordinate.
     */
    private boolean placeWire(Vector3ic pos) {
        var wire = BlockTypes.REDSTONE_WIRE.getDefaultState();
        return wire.getBehavior().place(dimension, wire, pos, null);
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
        assertFalse(updates.hasPendingUpdates(), "Redstone wire neighbor updates did not settle");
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
