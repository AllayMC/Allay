package org.allaymc.server.world.dimension;

import org.allaymc.api.registry.DoubleKeyMappedRegistry;
import org.allaymc.api.registry.Registries;
import org.allaymc.server.registry.loader.RegistryLoaders;
import org.allaymc.api.utils.identifier.Identifier;
import org.allaymc.api.world.dimension.DimensionType;
import org.allaymc.api.world.dimension.DimensionTypes;
import org.allaymc.testutils.AllayTestExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code AllayDimensionTypeTest} verifies built-in and custom dimension cloud
 * defaults, explicit cloud overrides, and {@link DimensionType} interface
 * fallback methods.
 */
@ExtendWith(AllayTestExtension.class)
class AllayDimensionTypeTest {

    /**
     * Checks the cloud settings registered for the three built-in dimension
     * types. Overworld must enable clouds at {@link DimensionType#DEFAULT_CLOUD_HEIGHT},
     * while Nether and The End must disable clouds at height {@code 0}.
     */
    @Test
    void builtinDimensionsExposeVanillaCloudSettings() {
        assertEquals(DimensionType.DEFAULT_CLOUD_HEIGHT, DimensionTypes.OVERWORLD.getCloudHeight());
        assertTrue(DimensionTypes.OVERWORLD.renderClouds());

        assertEquals(0, DimensionTypes.NETHER.getCloudHeight());
        assertFalse(DimensionTypes.NETHER.renderClouds());

        assertEquals(0, DimensionTypes.THE_END.getCloudHeight());
        assertFalse(DimensionTypes.THE_END.renderClouds());
    }

    /**
     * Verifies default cloud methods on a minimal {@link DimensionType}
     * implementation that omits cloud overrides, and on one that only disables
     * cloud rendering. Enabled clouds must default to height {@code 192}, while
     * disabled clouds must default to height {@code 0}.
     */
    @Test
    void interfaceDefaultsMatchCloudVisibility() {
        var defaultClouds = new MinimalDimensionType(1000, new Identifier("allay_test:default_clouds"), null);
        assertTrue(defaultClouds.renderClouds());
        assertEquals(DimensionType.DEFAULT_CLOUD_HEIGHT, defaultClouds.getCloudHeight());

        var disabledClouds = new MinimalDimensionType(1001, new Identifier("allay_test:disabled_clouds"), false);
        assertFalse(disabledClouds.renderClouds());
        assertEquals(0, disabledClouds.getCloudHeight());
    }

    /**
     * Constructs custom {@link AllayDimensionType} instances against a
     * temporary registry using both the legacy default-cloud constructor and
     * the explicit cloud-settings constructor. Explicit cloud heights,
     * including heights outside build bounds, and disabled cloud flags must be
     * preserved verbatim.
     */
    @Test
    void allayDimensionTypeConstructorsApplyDefaultAndExplicitCloudSettings() {
        var originalRegistry = Registries.DIMENSIONS;
        try {
            // Isolate test registrations in a temporary registry so global
            // dimension state remains unchanged for subsequent tests.
            DoubleKeyMappedRegistry.create(
                    RegistryLoaders.empty(() -> new DoubleKeyMappedRegistry.MapPair<>(new HashMap<Integer, DimensionType>(), new HashMap<Identifier, DimensionType>())),
                    r -> Registries.DIMENSIONS = r,
                    () -> {}
            );

            var defaulted = new AllayDimensionType(
                    1000,
                    new Identifier("allay_test:defaulted"),
                    0,
                    255,
                    true,
                    true,
                    false,
                    false
            );
            assertEquals(DimensionType.DEFAULT_CLOUD_HEIGHT, defaulted.getCloudHeight());
            assertTrue(defaulted.renderClouds());

            var highClouds = new AllayDimensionType(
                    1001,
                    new Identifier("allay_test:high_clouds"),
                    0,
                    255,
                    true,
                    true,
                    false,
                    false,
                    320,
                    true
            );
            assertEquals(320, highClouds.getCloudHeight());
            assertTrue(highClouds.renderClouds());

            var hiddenClouds = new AllayDimensionType(
                    1002,
                    new Identifier("allay_test:hidden_clouds"),
                    -64,
                    127,
                    false,
                    false,
                    true,
                    true,
                    0,
                    false
            );
            assertEquals(0, hiddenClouds.getCloudHeight());
            assertFalse(hiddenClouds.renderClouds());
        } finally {
            Registries.DIMENSIONS = originalRegistry;
        }
    }

    /**
     * {@code MinimalDimensionType} exercises {@link DimensionType}'s default
     * cloud methods without overriding {@link #getCloudHeight()}.
     *
     * @param id                   numeric dimension identifier
     * @param identifier           namespaced dimension identifier
     * @param renderCloudsOverride optional override for {@link #renderClouds()};
     *                             {@code null} delegates to the interface default
     */
    private record MinimalDimensionType(
            int id,
            Identifier identifier,
            Boolean renderCloudsOverride
    ) implements DimensionType {
        /**
         * Returns the fixture's numeric dimension identifier.
         */
        @Override
        public int getId() {
            return id;
        }

        /**
         * Returns the fixture's namespaced dimension identifier.
         */
        @Override
        public Identifier getIdentifier() {
            return identifier;
        }

        /**
         * Returns the fixed minimum build height for this fixture.
         */
        @Override
        public int getMinHeight() {
            return -64;
        }

        /**
         * Returns the fixed maximum build height for this fixture.
         */
        @Override
        public int getMaxHeight() {
            return 319;
        }

        /**
         * Returns whether skylight is enabled for this fixture.
         */
        @Override
        public boolean hasSkyLight() {
            return true;
        }

        /**
         * Returns whether beds work in this fixture.
         */
        @Override
        public boolean bedWorks() {
            return true;
        }

        /**
         * Returns whether respawn anchors work in this fixture.
         */
        @Override
        public boolean respawnAnchorWorks() {
            return false;
        }

        /**
         * Returns whether water evaporates in this fixture.
         */
        @Override
        public boolean waterEvaporates() {
            return false;
        }

        /**
         * Returns the explicit override when provided, or delegates to
         * {@link DimensionType#renderClouds()} when {@code renderCloudsOverride}
         * is {@code null}.
         */
        @Override
        public boolean renderClouds() {
            return renderCloudsOverride != null ? renderCloudsOverride : DimensionType.super.renderClouds();
        }
    }
}
