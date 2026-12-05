package org.allaymc.server.block.component.container;

import org.allaymc.api.block.dto.Block;
import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.blockentity.interfaces.BlockEntityChest;
import org.allaymc.api.container.Container;
import org.allaymc.api.container.ContainerViewer;
import org.allaymc.api.eventbus.EventBus;
import org.allaymc.api.eventbus.event.block.BlockRedstoneEvent;
import org.allaymc.api.math.position.Position3i;
import org.allaymc.api.server.Server;
import org.allaymc.api.world.Dimension;
import org.allaymc.testutils.AllayTestExtension;
import org.joml.Vector3ic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(AllayTestExtension.class)
class BlockTrappedChestBaseComponentImplTest {

    private EventBus eventBus;
    private Consumer<BlockRedstoneEvent> eventListener;
    private List<BlockRedstoneEvent> receivedEvents;

    @BeforeEach
    void setUp() {
        eventBus = Server.getInstance().getEventBus();
        receivedEvents = new ArrayList<>();
        eventListener = receivedEvents::add;

        eventBus.registerListenerFor(BlockRedstoneEvent.class, eventListener);
    }

    @AfterEach
    void tearDown() {
        eventBus.unregisterListenerFor(BlockRedstoneEvent.class, eventListener);
    }

    /**
     * Opening and closing an unpaired trapped chest must dispatch
     * BlockRedstoneEvent with the corresponding old and new signal.
     */
    @Test
    void dispatchesEventWhenSingleChestViewerOpensAndCloses() {
        var fixture = createFixture(false);

        // Container listeners run after the viewer has been added.
        fixture.singleViewers().put((byte) 1, mock(ContainerViewer.class));
        fixture.singleListeners().fireOpen();

        assertEquals(1, receivedEvents.size());
        assertEvent(receivedEvents.get(0), fixture.block(), 0, 1);

        // Container listeners run after the viewer has been removed.
        fixture.singleViewers().clear();
        fixture.singleListeners().fireClose();

        assertEquals(2, receivedEvents.size());
        assertEvent(receivedEvents.get(1), fixture.block(), 1, 0);
    }

    /**
     * A paired chest must use its combined container for redstone output.
     * Changes to its individual container must not dispatch the event.
     */
    @Test
    void dispatchesEventOnlyForCombinedContainerWhenPaired() {
        var fixture = createFixture(true);

        fixture.singleViewers().put((byte) 1, mock(ContainerViewer.class));
        fixture.singleListeners().fireOpen();

        assertTrue(receivedEvents.isEmpty());

        fixture.combinedViewers().put((byte) 1, mock(ContainerViewer.class));
        fixture.combinedListeners().fireOpen();

        assertEquals(1, receivedEvents.size());
        assertEvent(receivedEvents.getFirst(), fixture.block(), 0, 1);
    }

    /**
     * Increasing the viewer count beyond the maximum redstone strength
     * must not dispatch an event when the effective signal remains unchanged.
     */
    @Test
    void doesNotDispatchEventWhenSignalStrengthDoesNotChange() {
        var fixture = createFixture(false);

        // Simulate 16 viewers after the open operation.
        for (byte i = 0; i < 16; i++) {
            fixture.singleViewers().put(i, mock(ContainerViewer.class));
        }

        // The effective signal is 15 both before and after this opening.
        fixture.singleListeners().fireOpen();

        assertTrue(receivedEvents.isEmpty());
    }

    private void assertEvent(BlockRedstoneEvent event, Block expectedBlock, int expectedOldCurrent, int expectedNewCurrent) {
        assertEquals(expectedOldCurrent, event.getOldCurrent());
        assertEquals(expectedNewCurrent, event.getNewCurrent());
        assertEquals(expectedBlock.getPosition(), event.getBlock().getPosition());
        assertEquals(BlockTypes.TRAPPED_CHEST, event.getBlock().getBlockType());
    }

    private Fixture createFixture(boolean paired) {
        var dimension = mock(Dimension.class);

        doReturn(BlockTypes.TRAPPED_CHEST.getDefaultState()).when(dimension).getBlockState(any(Vector3ic.class));

        var position = new Position3i(0, 64, 0, dimension);
        var block = new Block(BlockTypes.TRAPPED_CHEST.getDefaultState(), position);

        var chest = mock(BlockEntityChest.class);
        var singleContainer = mock(Container.class);
        var combinedContainer = mock(Container.class);

        when(chest.isPaired()).thenReturn(paired);
        when(chest.getContainer()).thenReturn(singleContainer);
        when(chest.getDoubleChestContainer()).thenReturn(combinedContainer);

        var singleViewers = new HashMap<Byte, ContainerViewer>();
        var combinedViewers = new HashMap<Byte, ContainerViewer>();

        when(singleContainer.getViewers()).thenReturn(singleViewers);
        when(combinedContainer.getViewers()).thenReturn(combinedViewers);

        var singleListeners = new ListenerCapture();
        var combinedListeners = new ListenerCapture();

        singleListeners.capture(singleContainer);
        combinedListeners.capture(combinedContainer);

        new TestComponent().registerListeners(chest, block);

        return new Fixture(block, singleViewers, combinedViewers, singleListeners, combinedListeners);
    }

    private record Fixture(Block block, Map<Byte, ContainerViewer> singleViewers,
                           Map<Byte, ContainerViewer> combinedViewers, ListenerCapture singleListeners,
                           ListenerCapture combinedListeners) {}

    private static class ListenerCapture {

        private final AtomicReference<Consumer<ContainerViewer>> openListener = new AtomicReference<>();

        private final AtomicReference<Consumer<ContainerViewer>> closeListener = new AtomicReference<>();

        void capture(Container container) {
            doAnswer(invocation -> {
                openListener.set(invocation.getArgument(0));
                return null;
            }).when(container).addOpenListener(any());

            doAnswer(invocation -> {
                closeListener.set(invocation.getArgument(0));
                return null;
            }).when(container).addCloseListener(any());
        }

        void fireOpen() {
            var listener = openListener.get();
            assertNotNull(listener, "Open listener was not registered");
            listener.accept(null);
        }

        void fireClose() {
            var listener = closeListener.get();
            assertNotNull(listener, "Close listener was not registered");
            listener.accept(null);
        }
    }

    private static class TestComponent extends BlockTrappedChestBaseComponentImpl {

        TestComponent() {
            super(BlockTypes.TRAPPED_CHEST);
        }

        void registerListeners(BlockEntityChest chest, Block block) {
            setupContainerListeners(chest, block);
        }
    }
}