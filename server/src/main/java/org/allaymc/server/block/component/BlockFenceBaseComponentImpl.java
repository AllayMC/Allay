package org.allaymc.server.block.component;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.data.BlockTag;
import org.allaymc.api.block.data.BlockTags;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.property.type.BlockPropertyTypes;
import org.allaymc.api.block.type.BlockType;
import org.allaymc.api.block.type.BlockTypes;

/**
 * {@code BlockFenceBaseComponentImpl} computes horizontal connection states for
 * fences using tag-based fence groups. By default, wooden fences carrying
 * {@link BlockTags#WOODEN_FENCE} connect to each other, while non-wooden fences
 * (such as nether brick fences and ungrouped custom fences) connect only to
 * their own block type. Custom fences can also supply an explicit group
 * {@link BlockTag} to share fence-to-fence connections across multiple variants
 * while staying isolated from vanilla fence groups.
 *
 * <p>
 * All fences also connect to perpendicularly oriented fence gates carrying
 * {@link BlockPropertyTypes#MINECRAFT_CARDINAL_DIRECTION} and to full-support
 * neighbors via {@link #providesFullSupport(Block, BlockFace)}, while always
 * refusing {@link BlockTypes#BORDER_BLOCK}.
 *
 * @author daoge_cmd
 */
public class BlockFenceBaseComponentImpl extends BlockHorizontalConnectionComponentImpl {

    /**
     * {@code fenceGroupTag} optionally overrides default wooden versus non-wooden
     * fence matching. When non-{@code null}, fence-to-fence connections require
     * neighbors to carry this exact tag.
     */
    private final BlockTag fenceGroupTag;

    /**
     * Creates fence base behavior using the default wooden versus non-wooden
     * fence tag grouping derived from {@link BlockTags#WOODEN_FENCE} and
     * {@link BlockTags#FENCE}.
     */
    public BlockFenceBaseComponentImpl(BlockType<? extends BlockBehavior> blockType) {
        this(blockType, null);
    }

    /**
     * Creates fence base behavior whose fence-to-fence links match
     * {@code fenceGroupTag}. Passing {@code null} falls back to the default
     * wooden versus non-wooden fence grouping.
     */
    public BlockFenceBaseComponentImpl(BlockType<? extends BlockBehavior> blockType, BlockTag fenceGroupTag) {
        super(blockType);
        this.fenceGroupTag = fenceGroupTag;
    }

    /**
     * Returns whether this fence connects toward {@code neighbor} on horizontal face
     * {@code face}. Border blocks are always refused, adjacent fences must match
     * this fence's tag group, fence gates require a perpendicular facing axis, and
     * remaining blocks defer to {@link #providesFullSupport(Block, BlockFace)}.
     */
    @Override
    protected boolean canConnect(Block current, Block neighbor, BlockFace face) {
        var neighborState = neighbor.getBlockState();
        var neighborType = neighborState.getBlockType();
        if (neighborType == BlockTypes.BORDER_BLOCK) {
            return false;
        }
        if (isFence(neighborType)) {
            if (fenceGroupTag != null) {
                return neighborType.hasBlockTag(fenceGroupTag);
            }
            var selfType = getBlockType();
            if (selfType.hasBlockTag(BlockTags.WOODEN_FENCE)) {
                return neighborType.hasBlockTag(BlockTags.WOODEN_FENCE);
            }
            return neighborType == selfType;
        }
        if (isFenceGate(neighborState) && hasProperty(neighborType, BlockPropertyTypes.MINECRAFT_CARDINAL_DIRECTION)) {
            var direction = neighborState.getPropertyValue(BlockPropertyTypes.MINECRAFT_CARDINAL_DIRECTION);
            return BlockFace.from(direction).getAxis() != face.getAxis();
        }
        return providesFullSupport(neighbor, face.opposite());
    }
}
