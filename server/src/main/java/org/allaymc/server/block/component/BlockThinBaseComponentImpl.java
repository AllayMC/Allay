package org.allaymc.server.block.component;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.interfaces.BlockCopperBarsBehavior;
import org.allaymc.api.block.interfaces.BlockGlassPaneBehavior;
import org.allaymc.api.block.interfaces.BlockIronBarsBehavior;
import org.allaymc.api.block.interfaces.BlockWallBehavior;
import org.allaymc.api.block.type.BlockType;

/**
 * {@code BlockThinBaseComponentImpl} computes horizontal connection states for
 * thin vertical blocks such as iron bars, copper bars, and glass panes. Thin
 * blocks connect to other glass panes, iron bars, copper bars, walls, and any
 * neighbor whose opposing face provides full vanilla connection support.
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
     * face {@code face}. Glass panes, iron bars, copper bars, and walls connect
     * unconditionally, while other blocks must pass
     * {@link #providesFullSupport(Block, BlockFace)} on {@code face.opposite()}.
     */
    @Override
    protected boolean canConnect(Block current, Block neighbor, BlockFace face) {
        var behavior = neighbor.getBehavior();
        return behavior instanceof BlockGlassPaneBehavior ||
               behavior instanceof BlockIronBarsBehavior ||
               behavior instanceof BlockCopperBarsBehavior ||
               behavior instanceof BlockWallBehavior ||
               providesFullSupport(neighbor, face.opposite());
    }
}
