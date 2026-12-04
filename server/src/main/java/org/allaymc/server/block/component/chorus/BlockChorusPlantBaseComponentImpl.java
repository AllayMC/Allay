package org.allaymc.server.block.component.chorus;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.dto.PlayerInteractInfo;
import org.allaymc.api.block.type.BlockState;
import org.allaymc.api.block.type.BlockType;
import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.entity.Entity;
import org.allaymc.api.item.ItemStack;
import org.allaymc.api.item.type.ItemTypes;
import org.allaymc.api.world.Dimension;
import org.allaymc.server.block.component.BlockBaseComponentImpl;
import org.joml.Vector3ic;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import static org.allaymc.api.block.property.type.BlockPropertyTypes.*;

/**
 * {@code BlockChorusPlantBaseComponentImpl} implements chorus-plant support,
 * six-face connection state derivation, and ordinary fruit drops. Lower chorus
 * plants or end stone provide direct support, while a supported horizontal
 * plant can support a branch only when the current plant is not blocked both
 * above and below.
 *
 * <p>
 * Placement and direct post-placement writes derive all six directional
 * connection properties from neighboring chorus plants, chorus flowers, and
 * supporting end stone beneath the segment. Neighbor updates re-evaluate the
 * combined support rule and break unsupported segments before refreshing
 * connections on surviving blocks; connection writes disable placement
 * callbacks so reciprocal neighbor notifications settle without oscillation.
 * Ordinary drops independently choose a fruit with equal probability; silk
 * touch supplies an air item instead of preserving the plant.
 *
 * @author IWareQ
 */
public class BlockChorusPlantBaseComponentImpl extends BlockBaseComponentImpl {
    /**
     * Creates the chorus plant behavior component for the supplied block type.
     */
    public BlockChorusPlantBaseComponentImpl(BlockType<? extends BlockBehavior> blockType) {
        super(blockType);
    }

    /**
     * Places a chorus plant after deriving its six directional connection
     * properties from surrounding neighbors. The result reports whether the
     * dimension accepted the calculated state write.
     */
    @Override
    public boolean place(Dimension dimension, BlockState blockState, Vector3ic placeBlockPos, PlayerInteractInfo placementInfo) {
        blockState = withConnections(dimension, placeBlockPos, blockState);
        return dimension.setBlockState(placeBlockPos.x(), placeBlockPos.y(), placeBlockPos.z(), blockState, placementInfo);
    }

    /**
     * Forwards the placement callback and refreshes connection properties for
     * direct dimension writes such as chorus flower growth. Placement paths
     * that already wrote the derived connections perform no extra write.
     */
    @Override
    public void afterPlaced(Block oldBlock, BlockState newBlockState, PlayerInteractInfo placementInfo) {
        super.afterPlaced(oldBlock, newBlockState, placementInfo);
        updateConnections(new Block(newBlockState, oldBlock.getPosition(), oldBlock.getLayer()));
    }

    /**
     * Dispatches the base neighbor hook, breaks unsupported segments, and
     * refreshes six-face connections when the segment remains supported. Any
     * neighbor face can trigger breaking or connection changes.
     */
    @Override
    public void onNeighborUpdate(Block block, Block neighbor, BlockFace face, BlockState oldNeighborState) {
        super.onNeighborUpdate(block, neighbor, face, oldNeighborState);
        if (!canBeSupportedAt(block)) {
            block.breakBlock();
            return;
        }
        updateConnections(block);
    }

    /**
     * Writes derived connection properties only when they differ from the
     * supplied block snapshot. Placement and replacement callbacks remain
     * disabled so this derived state update does not reenter placement hooks.
     */
    private void updateConnections(Block block) {
        var state = block.getBlockState();
        var updated = withConnections(block.getDimension(), block.getPosition(), state);
        if (!updated.equals(state)) {
            // A connection refresh is derived state, not a new placement;
            // disable behavior callbacks so neighbor updates converge cleanly.
            block.getDimension().setBlockState(block.getPosition(), updated, block.getLayer(), true, true, false);
        }
    }

    /**
     * Returns a chorus-plant state whose six connection flags reflect adjacent
     * chorus plants, chorus flowers, and end stone directly underneath. Other
     * properties on {@code state} are preserved unchanged.
     */
    private BlockState withConnections(Dimension dimension, Vector3ic pos, BlockState state) {
        return state
                .setPropertyValue(MINECRAFT_CONNECTION_DOWN, canConnectTo(dimension, pos, BlockFace.DOWN))
                .setPropertyValue(MINECRAFT_CONNECTION_UP, canConnectTo(dimension, pos, BlockFace.UP))
                .setPropertyValue(MINECRAFT_CONNECTION_NORTH, canConnectTo(dimension, pos, BlockFace.NORTH))
                .setPropertyValue(MINECRAFT_CONNECTION_SOUTH, canConnectTo(dimension, pos, BlockFace.SOUTH))
                .setPropertyValue(MINECRAFT_CONNECTION_EAST, canConnectTo(dimension, pos, BlockFace.EAST))
                .setPropertyValue(MINECRAFT_CONNECTION_WEST, canConnectTo(dimension, pos, BlockFace.WEST));
    }

    /**
     * Returns whether a chorus plant connects visually and physically toward
     * {@code face}. Chorus plants and flowers connect on every face, while end
     * stone connects only on {@code BlockFace.DOWN}.
     */
    private boolean canConnectTo(Dimension dimension, Vector3ic pos, BlockFace face) {
        var neighborType = dimension.getBlockState(face.offsetPos(pos)).getBlockType();
        if (neighborType == BlockTypes.CHORUS_PLANT || neighborType == BlockTypes.CHORUS_FLOWER) {
            return true;
        }
        return face == BlockFace.DOWN && neighborType == BlockTypes.END_STONE;
    }

    /**
     * Returns whether the current plant has valid direct or lateral support. A horizontal
     * chorus-plant neighbor counts only when it itself has chorus plant or end stone below.
     * Once such a neighbor exists, the current segment must not be blocked both above and
     * below.
     *
     * <p>
     * If no eligible side neighbor exists, the current segment relies entirely on its own
     * lower support. The two paths deliberately use different observations: lateral support
     * includes vertical clearance, while direct support checks only the lower block type.
     */
    private boolean canBeSupportedAt(Block current) {
        boolean sideSupport = false;
        for (var face : BlockFace.getHorizontalBlockFaces()) {
            var neighbor = current.offsetPos(face);
            if (neighbor.getBlockType() == BlockTypes.CHORUS_PLANT && hasDownSupport(neighbor)) {
                sideSupport = true;
                break;
            }
        }

        if (sideSupport) {
            var upperBlocked = !current.offsetPos(BlockFace.UP).isAir();
            var downBlocked = !current.offsetPos(BlockFace.DOWN).isAir();
            return !(upperBlocked && downBlocked);
        } else {
            return hasDownSupport(current);
        }
    }

    /**
     * Returns whether chorus plant or end stone lies directly below.
     */
    private boolean hasDownSupport(Block current) {
        var downType = current.offsetPos(BlockFace.DOWN).getBlockType();
        return downType == BlockTypes.CHORUS_PLANT || downType == BlockTypes.END_STONE;
    }

    /**
     * Returns one chorus fruit with equal probability or an empty drop set. The random choice
     * does not depend on the supplied tool or breaking entity in this implementation.
     */
    @Override
    public Set<ItemStack> getDrops(Block block, ItemStack usedItem, Entity entity) {
        if (ThreadLocalRandom.current().nextBoolean()) {
            return Set.of(ItemTypes.CHORUS_FRUIT.createItemStack());
        }

        return Set.of();
    }

    /**
     * Returns an air item instead of preserving the chorus plant.
     */
    @Override
    public ItemStack getSilkTouchDrop(Block block) {
        return ItemTypes.AIR.createItemStack();
    }
}
