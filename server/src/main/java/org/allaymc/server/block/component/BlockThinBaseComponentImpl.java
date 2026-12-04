package org.allaymc.server.block.component;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.data.BlockTags;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.type.BlockType;

/**
 * {@code BlockThinBaseComponentImpl} computes horizontal connection states for
 * thin vertical blocks such as iron bars, copper bars, and glass panes. Thin
 * blocks connect to neighbors matching {@link BlockTags#GLASS_PANE},
 * {@link BlockTags#BARS}, or {@link BlockTags#WALL} (with vanilla behavior
 * interface fallbacks) as well as any neighbor providing full horizontal
 * connection support.
 *
 * @author daoge_cmd
 */
public class BlockThinBaseComponentImpl extends BlockHorizontalConnectionComponentImpl {

    /**
     * Creates thin-block connection behavior for the supplied block type.
     */
    public BlockThinBaseComponentImpl(BlockType<? extends BlockBehavior> blockType) {
        super(blockType);
    }

    /**
     * Returns whether this thin block connects toward {@code neighbor} on horizontal
     * face {@code face}. Tagged glass panes, bars, and walls connect
     * unconditionally, while remaining blocks must pass
     * {@link #providesFullSupport(Block, BlockFace)} on {@code face.opposite()}.
     */
    @Override
    protected boolean canConnect(Block current, Block neighbor, BlockFace face) {
        var neighborState = neighbor.getBlockState();
        return isThinBlock(neighborState) ||
               isWall(neighborState) ||
               providesFullSupport(neighbor, face.opposite());
    }
}
