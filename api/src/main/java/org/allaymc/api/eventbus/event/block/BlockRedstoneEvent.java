package org.allaymc.api.eventbus.event.block;

import lombok.Getter;
import org.allaymc.api.annotation.CallerThread;
import org.allaymc.api.annotation.ThreadType;
import org.allaymc.api.block.dto.Block;

/**
 * {@code BlockRedstoneEvent} represents a change in a block's redstone current.
 *
 * @author Kanelucky
 */
@Getter
@CallerThread(ThreadType.DIMENSION)
public class BlockRedstoneEvent extends BlockEvent {

    /**
     * Previous redstone current.
     */
    protected final int oldCurrent;

    /**
     * Proposed redstone current.
     */
    protected final int newCurrent;

    public BlockRedstoneEvent(Block block, int oldCurrent, int newCurrent) {
        super(block);
        this.oldCurrent = oldCurrent;
        this.newCurrent = newCurrent;
    }
}