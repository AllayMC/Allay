package org.allaymc.server.block.component;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.data.BlockTags;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.dto.PlayerInteractInfo;
import org.allaymc.api.block.interfaces.*;
import org.allaymc.api.block.property.type.BlockPropertyType;
import org.allaymc.api.block.type.BlockState;
import org.allaymc.api.block.type.BlockType;
import org.allaymc.api.math.position.Position3i;
import org.allaymc.api.world.Dimension;
import org.joml.Vector3ic;

import static org.allaymc.api.block.property.type.BlockPropertyTypes.*;
import static org.allaymc.server.block.BlockPlaceHelper.EWSN_DIRECTION_4_MAPPER;

/**
 * {@code BlockHorizontalConnectionComponentImpl} derives the four horizontal
 * {@code minecraft:connection_*} properties from neighboring blocks on placement,
 * direct world writes, and horizontal neighbor updates. Subclasses supply only
 * their family-specific {@link #canConnect(Block, Block, BlockFace)} rule while
 * sharing placement wiring, derived-state convergence, and tag-driven horizontal
 * connection support checks.
 *
 * <p>
 * Connection writes suppress placement callbacks and skip identical states so
 * reciprocal horizontal neighbor notifications settle without reentering placement
 * hooks or looping. Support evaluation resolves leaves, pumpkins, explicit
 * non-supporting blocks, cornerable stairs, open trapdoors, connection families,
 * and full-grid overrides through {@link BlockTags} (with behavior-interface
 * fallbacks and property-presence guards for compatibility) before checking
 * opposing collision-face fullness, so custom plugin blocks participate by
 * declaring the matching tags.
 *
 * @author daoge_cmd
 */
public abstract class BlockHorizontalConnectionComponentImpl extends BlockBaseComponentImpl {

    /**
     * Creates a horizontal connection base component for the supplied block type.
     */
    protected BlockHorizontalConnectionComponentImpl(BlockType<? extends BlockBehavior> blockType) {
        super(blockType);
    }

    /**
     * Places the block after computing its four horizontal connection properties
     * from surrounding neighbors. A {@code null} {@code placementInfo} retains the
     * incoming non-connection properties, and the result reports dimension write
     * acceptance.
     */
    @Override
    public boolean place(Dimension dimension, BlockState blockState, Vector3ic placeBlockPos, PlayerInteractInfo placementInfo) {
        var block = new Block(blockState, new Position3i(placeBlockPos, dimension));
        blockState = withConnections(block);
        return dimension.setBlockState(placeBlockPos.x(), placeBlockPos.y(), placeBlockPos.z(), blockState, placementInfo);
    }

    /**
     * Forwards the placement callback and refreshes horizontal connection properties
     * for direct dimension writes. Placements that already calculated the matching
     * connections perform no extra dimension write or neighbor update.
     */
    @Override
    public void afterPlaced(Block oldBlock, BlockState newBlockState, PlayerInteractInfo placementInfo) {
        super.afterPlaced(oldBlock, newBlockState, placementInfo);
        updateConnections(new Block(newBlockState, oldBlock.getPosition(), oldBlock.getLayer()));
    }

    /**
     * Forwards neighbor notifications and recalculates horizontal connections when a
     * horizontal neighbor changes. Vertical neighbor updates are ignored because
     * these connection properties depend only on the four horizontal sides.
     */
    @Override
    public void onNeighborUpdate(Block block, Block neighbor, BlockFace face, BlockState oldNeighborState) {
        super.onNeighborUpdate(block, neighbor, face, oldNeighborState);
        if (face.getAxis() != BlockFace.Axis.Y) {
            updateConnections(block);
        }
    }

    /**
     * Writes derived horizontal connection properties only when they differ from the
     * supplied block snapshot. Client and neighbor updates remain enabled while
     * placement callbacks are disabled so reciprocal updates converge cleanly.
     */
    protected void updateConnections(Block block) {
        var state = block.getBlockState();
        var updated = withConnections(block);
        if (!updated.equals(state)) {
            // Connection refreshes update derived state rather than performing a new
            // placement; disable placement callbacks so neighboring blocks converge.
            block.getDimension().setBlockState(
                    block.getPosition(),
                    updated,
                    block.getLayer(),
                    true,
                    true,
                    false
            );
        }
    }

    /**
     * Returns a block state with all four horizontal connection properties derived
     * from {@code current}'s horizontal neighbors while preserving every other
     * property on {@code current}.
     */
    protected BlockState withConnections(Block current) {
        return current.getBlockState()
                .setPropertyValue(MINECRAFT_CONNECTION_NORTH, canConnect(current, current.offsetPos(BlockFace.NORTH), BlockFace.NORTH))
                .setPropertyValue(MINECRAFT_CONNECTION_SOUTH, canConnect(current, current.offsetPos(BlockFace.SOUTH), BlockFace.SOUTH))
                .setPropertyValue(MINECRAFT_CONNECTION_EAST, canConnect(current, current.offsetPos(BlockFace.EAST), BlockFace.EAST))
                .setPropertyValue(MINECRAFT_CONNECTION_WEST, canConnect(current, current.offsetPos(BlockFace.WEST), BlockFace.WEST));
    }

    /**
     * Returns whether {@code current} should connect toward {@code neighbor} along
     * the horizontal {@code face} direction. Subclasses receive the adjacent block
     * snapshot already resolved at {@code current.offsetPos(face)}.
     */
    protected abstract boolean canConnect(Block current, Block neighbor, BlockFace face);

    /**
     * Returns whether {@code neighbor}'s {@code neighborFace} provides full
     * horizontal connection support to an adjacent fence, pane, or bar block.
     *
     * <p>
     * Blocks tagged with {@link BlockTags#LEAVES}, {@link BlockTags#PUMPKIN}, or
     * {@link BlockTags#NO_HORIZONTAL_CONNECTION_SUPPORT} never provide generic
     * support. Tagged stairs expose full support only on their full-height back
     * face, and tagged trapdoors expose full support only when open along their
     * flush face. Horizontal connection families return {@code false} so
     * family-to-family rules remain owned by each subclass. Blocks tagged with
     * {@link BlockTags#FULL_HORIZONTAL_CONNECTION_SUPPORT} always return
     * {@code true}, and remaining blocks fall back to opposing collision-face
     * fullness.
     */
    protected static boolean providesFullSupport(Block neighbor, BlockFace neighborFace) {
        var neighborState = neighbor.getBlockState();
        var type = neighborState.getBlockType();
        if (type.hasBlockTag(BlockTags.LEAVES) ||
            type.hasBlockTag(BlockTags.PUMPKIN) ||
            type.hasBlockTag(BlockTags.NO_HORIZONTAL_CONNECTION_SUPPORT)) {
            return false;
        }

        if (type.hasBlockTag(BlockTags.CORNERABLE_STAIRS) && hasProperty(type, WEIRDO_DIRECTION)) {
            // Stairs expose full horizontal support only on their full-height back face;
            // corner state and upside-down orientation do not alter that side.
            return EWSN_DIRECTION_4_MAPPER.inverse().get(neighborState.getPropertyValue(WEIRDO_DIRECTION)) == neighborFace;
        }

        if (type.hasBlockTag(BlockTags.TRAPDOORS) &&
            hasProperty(type, OPEN_BIT) &&
            hasProperty(type, DIRECTION_4)) {
            if (!neighborState.getPropertyValue(OPEN_BIT)) {
                return false;
            }
            var facing = EWSN_DIRECTION_4_MAPPER.inverse().get(neighborState.getPropertyValue(DIRECTION_4));
            // An open trapdoor rests flush against the face opposite its EWSN direction.
            return facing != null && facing.opposite() == neighborFace;
        }

        if (isFence(type) ||
            isFenceGate(neighborState) ||
            isWall(neighborState) ||
            isThinBlock(neighborState)) {
            // Connection families govern inter-family links explicitly in canConnect
            // rather than treating another family block as generic solid support.
            return false;
        }

        if (type.hasBlockTag(BlockTags.FULL_HORIZONTAL_CONNECTION_SUPPORT)) {
            // Vanilla and custom blocks with this tag accept connections as full
            // cubes despite shortened, tall, or empty collision boxes.
            return true;
        }

        return neighborState.getBlockStateData().collisionShape().isFull(neighborFace);
    }

    /**
     * Returns whether {@code type} defines the exact {@code property} instance,
     * guarding property reads when custom blocks carry a behavior tag without
     * registering the accompanying vanilla state property.
     */
    protected static boolean hasProperty(BlockType<?> type, BlockPropertyType<?> property) {
        return type.getProperties().get(property.getName()) == property;
    }

    /**
     * Returns whether {@code type} participates in the fence family via
     * {@link BlockTags#FENCE} or {@link BlockTags#WOODEN_FENCE}.
     */
    protected static boolean isFence(BlockType<?> type) {
        return type.hasBlockTag(BlockTags.FENCE) || type.hasBlockTag(BlockTags.WOODEN_FENCE);
    }

    /**
     * Returns whether {@code state} represents a fence gate via
     * {@link BlockTags#FENCE_GATE} or {@link BlockFenceGateBehavior}.
     */
    protected static boolean isFenceGate(BlockState state) {
        return state.getBlockType().hasBlockTag(BlockTags.FENCE_GATE) ||
               state.getBehavior() instanceof BlockFenceGateBehavior;
    }

    /**
     * Returns whether {@code state} represents a wall via {@link BlockTags#WALL}
     * or {@link BlockWallBehavior}.
     */
    protected static boolean isWall(BlockState state) {
        return state.getBlockType().hasBlockTag(BlockTags.WALL) ||
               state.getBehavior() instanceof BlockWallBehavior;
    }

    /**
     * Returns whether {@code state} represents a thin connectable block (glass
     * pane or bars) via {@link BlockTags#GLASS_PANE}, {@link BlockTags#BARS}, or
     * the corresponding vanilla behavior interfaces.
     */
    protected static boolean isThinBlock(BlockState state) {
        var type = state.getBlockType();
        if (type.hasBlockTag(BlockTags.GLASS_PANE) || type.hasBlockTag(BlockTags.BARS)) {
            return true;
        }
        var behavior = state.getBehavior();
        return behavior instanceof BlockGlassPaneBehavior ||
               behavior instanceof BlockIronBarsBehavior ||
               behavior instanceof BlockCopperBarsBehavior;
    }
}
