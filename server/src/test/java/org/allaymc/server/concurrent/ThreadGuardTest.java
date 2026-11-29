package org.allaymc.server.concurrent;

import org.allaymc.api.utils.identifier.Identifier;
import org.allaymc.api.world.Dimension;
import org.allaymc.api.world.World;
import org.allaymc.api.world.dimension.DimensionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code ThreadGuardTest} verifies server-thread, dimension-scope, and
 * parallel read-only confinement assertions in {@link ThreadGuard}.
 *
 * @author daoge_cmd
 */
class ThreadGuardTest {

    private boolean previousEnabled; // saved ThreadGuard state restored after each test

    /**
     * Captures the initial guard flag and enables checks before each test case.
     */
    @BeforeEach
    void setUp() {
        previousEnabled = ThreadGuard.isEnabled();
        ThreadGuard.setEnabled(true);
    }

    /**
     * Clears any bound server thread and restores the initial guard flag after
     * each test case.
     */
    @AfterEach
    void tearDown() {
        ThreadGuard.bindServerThread(null);
        ThreadGuard.setEnabled(previousEnabled);
    }

    /**
     * Binds the current thread as the server thread and checks access from both
     * the bound thread and a separate virtual thread. Off-thread calls must
     * fail with {@link IllegalStateException}.
     */
    @Test
    void ensureServerThreadAllowsBoundThreadAndRejectsOtherThreads() throws Exception {
        ThreadGuard.bindServerThread(Thread.currentThread());
        assertDoesNotThrow(() -> ThreadGuard.ensureServerThread("server-tick"));

        var failure = new Throwable[1];
        Thread other = Thread.ofVirtual().start(() -> {
            try {
                ThreadGuard.ensureServerThread("off-thread-mutation");
            } catch (Throwable t) {
                failure[0] = t;
            }
        });
        other.join(2_000);
        assertInstanceOf(IllegalStateException.class, failure[0]);
    }

    /**
     * Enters a dimension scope and then nests a parallel read-only scope inside
     * it. Mutating checks for another dimension or inside the read-only scope
     * must fail immediately.
     */
    @Test
    void dimensionScopeRejectsCrossDimensionAndParallelReadOnlyMutations() {
        World world = mock(World.class);
        when(world.getName()).thenReturn("test_world");

        DimensionType overworldType = mock(DimensionType.class);
        when(overworldType.getIdentifier()).thenReturn(new Identifier("minecraft:overworld"));
        DimensionType netherType = mock(DimensionType.class);
        when(netherType.getIdentifier()).thenReturn(new Identifier("minecraft:the_nether"));

        Dimension overworld = mock(Dimension.class);
        when(overworld.getWorld()).thenReturn(world);
        when(overworld.getDimensionType()).thenReturn(overworldType);

        Dimension nether = mock(Dimension.class);
        when(nether.getWorld()).thenReturn(world);
        when(nether.getDimensionType()).thenReturn(netherType);

        ThreadGuard.runWithDimension(overworld, () -> {
            assertDoesNotThrow(() -> ThreadGuard.ensureDimensionContext(overworld, "same-dimension"));
            assertThrows(IllegalStateException.class, () -> ThreadGuard.ensureDimensionContext(nether, "cross-dimension"));

            ThreadGuard.runInParallelReadOnly(() -> {
                assertThrows(IllegalStateException.class, () -> ThreadGuard.ensureDimensionContext(overworld, "parallel-ai-write"));
                assertThrows(IllegalStateException.class, () -> ThreadGuard.ensureWorldThread(world, "parallel-world-write"));
            });

            // Restoring the outer dimension scope after exiting read-only must re-enable writes.
            assertDoesNotThrow(() -> ThreadGuard.ensureDimensionContext(overworld, "restored-dimension"));
        });
    }
}
