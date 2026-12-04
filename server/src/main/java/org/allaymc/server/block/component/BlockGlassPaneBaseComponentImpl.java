package org.allaymc.server.block.component;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.type.BlockType;
import org.allaymc.api.entity.Entity;
import org.allaymc.api.item.ItemStack;

import java.util.Collections;
import java.util.Set;

/**
 * {@code BlockGlassPaneBaseComponentImpl} combines thin-block horizontal
 * connection derivation with ordinary glass drop suppression. Standard breaks
 * return no items while silk touch remains handled by the inherited break path,
 * matching {@link BlockGlassBaseComponentImpl} while keeping pane connections
 * synchronized with neighboring blocks.
 *
 * @author daoge_cmd
 */
public class BlockGlassPaneBaseComponentImpl extends BlockThinBaseComponentImpl {

    /**
     * Creates glass pane base behavior for the supplied pane block type.
     */
    public BlockGlassPaneBaseComponentImpl(BlockType<? extends BlockBehavior> blockType) {
        super(blockType);
    }

    /**
     * Returns an empty set for ordinary glass pane breaks. Inherited silk touch
     * handling bypasses this method and resolves the silk touch item separately.
     */
    @Override
    public Set<ItemStack> getDrops(Block block, ItemStack usedItem, Entity entity) {
        return Collections.emptySet();
    }
}
