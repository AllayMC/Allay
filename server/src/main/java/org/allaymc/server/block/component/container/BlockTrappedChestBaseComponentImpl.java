package org.allaymc.server.block.component.container;

import org.allaymc.api.block.BlockBehavior;
import org.allaymc.api.block.component.BlockBlockEntityHolderComponent;
import org.allaymc.api.block.data.BlockFace;
import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.dto.PlayerInteractInfo;
import org.allaymc.api.block.property.type.BlockPropertyTypes;
import org.allaymc.api.block.type.BlockState;
import org.allaymc.api.block.type.BlockType;
import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.blockentity.interfaces.BlockEntityChest;
import org.allaymc.api.container.Container;
import org.allaymc.api.eventbus.event.block.BlockRedstoneEvent;
import org.allaymc.server.block.component.BlockBaseComponentImpl;
import org.allaymc.server.component.annotation.Dependency;

/**
 * {@code BlockTrappedChestBaseComponentImpl} pairs trapped chests and produces
 * redstone power from viewers of their active inventory view. Pairing considers
 * only trapped neighbors with matching facing, and sneaking player placement skips
 * that pairing search. Single and combined views both receive open and close
 * listeners for surrounding-block updates.
 *
 * <p>
 * Viewer power reads the combined container only while the chest reports a pair,
 * then caps the viewer count at the maximum redstone strength. The component
 * registers listeners before its pairing attempt, allowing later combined-view
 * configuration to retain those notifications. Pairing itself is an ordered
 * two-sided operation, with no rollback when the reciprocal step fails.
 *
 * @author daoge_cmd
 */
public class BlockTrappedChestBaseComponentImpl extends BlockBaseComponentImpl {

    /**
     * {@code blockEntityHolderComponent} resolves trapped-chest pairing and active
     * views. Component initialization injects this dependency before the composed
     * block behavior handles its world callbacks.
     */
    @Dependency
    private BlockBlockEntityHolderComponent<BlockEntityChest> blockEntityHolderComponent;

    /**
     * Creates this container block component for the supplied registered block
     * type.
     */
    public BlockTrappedChestBaseComponentImpl(BlockType<? extends BlockBehavior> blockType) {
        super(blockType);
    }

    /**
     * Runs shared placement handling, registers viewer notifications, and attempts
     * a compatible trapped-chest pair. A missing entity ends processing, while
     * sneaking placement retains the registered listeners and skips pairing. The
     * first compatible unpaired trapped neighbor records this chest before the
     * reciprocal pairing is attempted. Its second result is ignored and the search
     * stops, so a failed reciprocal step leaves the first relationship in place.
     */
    @Override
    public void afterPlaced(Block oldBlock, BlockState newBlockState, PlayerInteractInfo placementInfo) {
        super.afterPlaced(oldBlock, newBlockState, placementInfo);

        var thisChest = blockEntityHolderComponent.getBlockEntity(oldBlock.getPosition());
        if (thisChest == null) {
            return;
        }

        // Attach notifications before pairing so later use of the combined view
        // still updates surrounding redstone when its viewers open or close the
        // chest.
        setupContainerListeners(thisChest, oldBlock);

        if (placementInfo != null && placementInfo.player().isSneaking()) {
            return;
        }

        var direction = newBlockState.getPropertyValue(BlockPropertyTypes.MINECRAFT_CARDINAL_DIRECTION);
        var blockFace = BlockFace.from(direction);
        for (var face : new BlockFace[]{blockFace.rotateY(), blockFace.rotateYCCW()}) {
            var neighborBlock = oldBlock.offsetPos(face);
            if (neighborBlock.getBlockType() != BlockTypes.TRAPPED_CHEST) {
                continue;
            }
            var other = neighborBlock.getBlockEntity();
            if (other instanceof BlockEntityChest otherChest && !otherChest.isPaired()) {
                if (direction == otherChest.getBlockState().getPropertyValue(BlockPropertyTypes.MINECRAFT_CARDINAL_DIRECTION)) {
                    // Let the neighboring chest establish its lead state before
                    // this chest records the reciprocal relationship; the
                    // following result is not checked for rollback.
                    if (otherChest.tryPairWith(thisChest)) {
                        thisChest.tryPairWith(otherChest);
                        break;
                    }
                }
            }
        }
    }

    /**
     * Registers redstone and neighbor notifications for both the chest's own
     * container and its combined view.
     */
    protected void setupContainerListeners(BlockEntityChest chest, Block block) {
        Container container = chest.getContainer();
        registerContainerListeners(chest, block, container, false);

        Container doubleContainer = chest.getDoubleChestContainer();
        if (doubleContainer != container) {
            registerContainerListeners(chest, block, doubleContainer, true);
        }
    }

    /**
     * Registers callbacks for viewer membership changes in the supplied container.
     *
     * @param combined whether this is the combined double-chest container
     */
    protected void registerContainerListeners(BlockEntityChest chest, Block block, Container container, boolean combined) {
        container.addOpenListener(viewer -> onViewerChanged(chest, block, container, combined, true));
        container.addCloseListener(viewer -> onViewerChanged(chest, block, container, combined, false));
    }

    /**
     * Dispatches a redstone event when the active container's viewer count
     * changes its redstone output.
     *
     * <p>
     * Container listeners execute after viewer membership has changed.
     * Therefore, opening subtracts one to obtain the previous count, while
     * closing adds one to reconstruct it.
     */
    protected void onViewerChanged(BlockEntityChest chest, Block block, Container container, boolean combined, boolean opened) {
        boolean activeContainer = chest.isPaired() == combined;

        if (activeContainer) {
            int viewerCount = container.getViewers().size();
            int oldViewerCount = opened ? viewerCount - 1 : viewerCount + 1;
            int oldCurrent = Math.min(oldViewerCount, MAX_REDSTONE_POWER);
            int newCurrent = Math.min(viewerCount, MAX_REDSTONE_POWER);

            if (oldCurrent != newCurrent) {
                var currentBlock = new Block(block.getDimension(), block.getPosition());
                new BlockRedstoneEvent(currentBlock, oldCurrent, newCurrent).call();
            }
        }

        block.getDimension().updateAround(block.getPosition());
    }

    /**
     * Returns the viewer-based strength of the chest's active inventory view. An
     * absent block entity produces zero, while a present entity must be a chest
     * compatible with this block behavior.
     */
    @Override
    public int getWeakPower(Block block, BlockFace face) {
        var chest = (BlockEntityChest) block.getBlockEntity();
        if (chest == null) {
            return 0;
        }

        return calculateSignalStrength(chest);
    }

    /**
     * Returns viewer-based strength only toward the block below the chest. Every
     * other face returns zero; the downward case delegates to the same weak-power
     * calculation. A missing chest therefore also produces zero.
     */
    @Override
    public int getStrongPower(Block block, BlockFace face) {
        if (face != BlockFace.DOWN) {
            return 0;
        }
        return getWeakPower(block, face);
    }

    /**
     * Returns the active container's viewer count capped at maximum redstone
     * strength. A paired chest selects its combined view, while an unpaired chest
     * uses its own inventory.
     */
    protected int calculateSignalStrength(BlockEntityChest chest) {
        Container container;
        if (chest.isPaired()) {
            container = chest.getDoubleChestContainer();
        } else {
            container = chest.getContainer();
        }

        int viewerCount = container.getViewers().size();
        // Viewer count can exceed the fifteen-level redstone signal range.
        return Math.min(viewerCount, MAX_REDSTONE_POWER);
    }
}
