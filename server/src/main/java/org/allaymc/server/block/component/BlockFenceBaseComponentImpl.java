package org.allaymc.server.block.component;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.interfaces.BlockFenceGateBehavior;
import org.allaymc.api.block.property.type.BlockPropertyTypes;
import org.allaymc.api.block.type.BlockType;
import org.allaymc.api.block.type.BlockTypes;

/**
 * {@code BlockFenceBaseComponentImpl} computes horizontal connection states for
 * wooden and nether brick fences. Wooden fences connect to any wooden fence while
 * nether brick fences connect only to other nether brick fences; both connect to
 * perpendicularly oriented fence gates and full-support neighbors while refusing
 * border blocks.
 *
 * @author daoge_cmd
 */
public class BlockFenceBaseComponentImpl extends BlockHorizontalConnectionComponentImpl {

    /**
     * Creates fence base behavior for the supplied fence block type.
     */
    public BlockFenceBaseComponentImpl(BlockType<? extends BlockBehavior> blockType) {
        super(blockType);
    }

    /**
     * Returns whether this fence connects toward {@code neighbor} on horizontal face
     * {@code face}. Border blocks are always refused, adjacent fences require the
     * same wooden or nether brick family, fence gates require a perpendicular facing
     * axis, and other blocks defer to {@link #providesFullSupport(Block, BlockFace)}.
     */
    @Override
    protected boolean canConnect(Block current, Block neighbor, BlockFace face) {
        var neighborType = neighbor.getBlockType();
        if (neighborType == BlockTypes.BORDER_BLOCK) {
            return false;
        }
        if (isFence(neighborType)) {
            return isNetherBrickFence(getBlockType()) == isNetherBrickFence(neighborType);
        }
        if (neighbor.getBehavior() instanceof BlockFenceGateBehavior) {
            var direction = neighbor.getPropertyValue(BlockPropertyTypes.MINECRAFT_CARDINAL_DIRECTION);
            return BlockFace.from(direction).getAxis() != face.getAxis();
        }
        return providesFullSupport(neighbor, face.opposite());
    }
}
