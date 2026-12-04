package org.allaymc.server.block.component;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.data.BlockTags;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.dto.PlayerInteractInfo;
import org.allaymc.api.block.interfaces.*;
import org.allaymc.api.block.type.BlockState;
import org.allaymc.api.block.type.BlockType;
import org.allaymc.api.block.type.BlockTypes;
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
 * sharing placement wiring, derived-state convergence, and vanilla full-face
 * connection support checks.
 *
 * <p>
 * Connection writes suppress placement callbacks and skip identical states so
 * reciprocal horizontal neighbor notifications settle without reentering placement
 * hooks or looping. Vanilla support evaluation applies explicit exception blocks,
 * stair full-height backs, open trapdoor flush faces, single-slab and connection
 * family exclusions, and full-grid overrides before falling back to opposing
 * collision-face fullness.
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
     * Returns whether {@code neighbor}'s {@code neighborFace} provides full vanilla
     * connection support to an adjacent fence, pane, or bar block.
     *
     * <p>
     * Explicit exception blocks are rejected before checking stair back faces and
     * open trapdoor flush faces. Single slabs and horizontal connection families
     * return {@code false} here so family-to-family rules stay isolated in each
     * subclass. Soul sand, mud, structure void, and border blocks return {@code true}
     * as vanilla full-grid overrides; remaining blocks fall back to whether their
     * collision shape fills {@code neighborFace}.
     */
    protected static boolean providesFullSupport(Block neighbor, BlockFace neighborFace) {
        var neighborState = neighbor.getBlockState();
        var type = neighborState.getBlockType();
        if (isConnectionSupportException(neighborState)) {
            return false;
        }

        var behavior = neighborState.getBehavior();
        if ((behavior instanceof BlockStairsBehavior || behavior instanceof BlockCopperStairsBehavior) &&
            type.getProperties().get(WEIRDO_DIRECTION.getName()) == WEIRDO_DIRECTION) {
            // Stairs expose full horizontal support only on their full-height back face;
            // corner state and upside-down orientation do not alter that side.
            return EWSN_DIRECTION_4_MAPPER.inverse().get(neighborState.getPropertyValue(WEIRDO_DIRECTION)) == neighborFace;
        }

        if ((behavior instanceof BlockTrapdoorBehavior || behavior instanceof BlockCopperTrapdoorBehavior) &&
            type.getProperties().get(OPEN_BIT.getName()) == OPEN_BIT &&
            type.getProperties().get(DIRECTION_4.getName()) == DIRECTION_4) {
            if (!neighborState.getPropertyValue(OPEN_BIT)) {
                return false;
            }
            var facing = EWSN_DIRECTION_4_MAPPER.inverse().get(neighborState.getPropertyValue(DIRECTION_4));
            // An open trapdoor rests flush against the face opposite its EWSN direction.
            return facing != null && facing.opposite() == neighborFace;
        }

        if (behavior instanceof BlockSlabBehavior) {
            // Double slabs implement BlockDoubleSlabBehavior rather than BlockSlabBehavior
            // and fall through to the full-face collision check below.
            return false;
        }

        if (isFence(type) ||
            behavior instanceof BlockFenceGateBehavior ||
            behavior instanceof BlockWallBehavior ||
            behavior instanceof BlockGlassPaneBehavior ||
            behavior instanceof BlockIronBarsBehavior ||
            behavior instanceof BlockCopperBarsBehavior) {
            // Connection families govern inter-family links explicitly in canConnect
            // rather than treating another family block as generic solid support.
            return false;
        }

        if (type == BlockTypes.SOUL_SAND ||
            type == BlockTypes.MUD ||
            type == BlockTypes.STRUCTURE_VOID ||
            type == BlockTypes.BORDER_BLOCK) {
            // Vanilla treats these blocks as full-grid connection supports despite
            // shortened, tall, or empty collision boxes; fences still exclude borders.
            return true;
        }

        return neighborState.getBlockStateData().collisionShape().isFull(neighborFace);
    }

    /**
     * Returns whether {@code state} belongs to the vanilla set of blocks that never
     * provide generic horizontal connection support even when their collision shape
     * covers the neighboring face.
     */
    private static boolean isConnectionSupportException(BlockState state) {
        var type = state.getBlockType();
        if (type.hasBlockTag(BlockTags.LEAVES)) {
            return true;
        }

        var behavior = state.getBehavior();
        if (behavior instanceof BlockShulkerBoxBehavior ||
            behavior instanceof BlockCauldronBehavior ||
            behavior instanceof BlockCopperGolemStatueBehavior) {
            return true;
        }

        if (type.getProperties().get(DOOR_HINGE_BIT.getName()) == DOOR_HINGE_BIT) {
            return true;
        }

        return type == BlockTypes.BARRIER ||
               type == BlockTypes.PUMPKIN ||
               type == BlockTypes.CARVED_PUMPKIN ||
               type == BlockTypes.LIT_PUMPKIN ||
               type == BlockTypes.MELON_BLOCK ||
               type == BlockTypes.HOPPER ||
               type == BlockTypes.PISTON_ARM_COLLISION ||
               type == BlockTypes.STICKY_PISTON_ARM_COLLISION ||
               type == BlockTypes.END_PORTAL ||
               type == BlockTypes.END_GATEWAY ||
               type == BlockTypes.DRAGON_EGG ||
               type == BlockTypes.STRUCTURE_BLOCK ||
               type == BlockTypes.CAMERA ||
               type == BlockTypes.CONDUIT ||
               type == BlockTypes.GRINDSTONE ||
               type == BlockTypes.POWDER_SNOW ||
               type == BlockTypes.SCULK_SENSOR ||
               type == BlockTypes.CALIBRATED_SCULK_SENSOR ||
               type == BlockTypes.SCULK_SHRIEKER ||
               type == BlockTypes.CAVE_VINES ||
               type == BlockTypes.CAVE_VINES_BODY_WITH_BERRIES ||
               type == BlockTypes.CAVE_VINES_HEAD_WITH_BERRIES ||
               type == BlockTypes.BIG_DRIPLEAF ||
               type == BlockTypes.DECORATED_POT ||
               type == BlockTypes.DRIED_GHAST ||
               type == BlockTypes.CHORUS_PLANT ||
               type == BlockTypes.CHORUS_FLOWER;
    }

    /**
     * Returns whether {@code type} is one of the fourteen vanilla wooden or nether
     * brick fence block types.
     */
    protected static boolean isFence(BlockType<?> type) {
        return type == BlockTypes.ACACIA_FENCE ||
               type == BlockTypes.BAMBOO_FENCE ||
               type == BlockTypes.BIRCH_FENCE ||
               type == BlockTypes.CHERRY_FENCE ||
               type == BlockTypes.CRIMSON_FENCE ||
               type == BlockTypes.DARK_OAK_FENCE ||
               type == BlockTypes.JUNGLE_FENCE ||
               type == BlockTypes.MANGROVE_FENCE ||
               type == BlockTypes.NETHER_BRICK_FENCE ||
               type == BlockTypes.OAK_FENCE ||
               type == BlockTypes.PALE_OAK_FENCE ||
               type == BlockTypes.POPLAR_FENCE ||
               type == BlockTypes.SPRUCE_FENCE ||
               type == BlockTypes.WARPED_FENCE;
    }

    /**
     * Returns whether {@code type} is {@code BlockTypes.NETHER_BRICK_FENCE}, which
     * connects only to other nether brick fences rather than wooden fences.
     */
    protected static boolean isNetherBrickFence(BlockType<?> type) {
        return type == BlockTypes.NETHER_BRICK_FENCE;
    }
}
