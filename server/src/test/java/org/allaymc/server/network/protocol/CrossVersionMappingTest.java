package org.allaymc.server.network.protocol;

import org.allaymc.api.block.property.enums.MinecraftCorner;
import org.allaymc.api.block.property.enums.RedstoneSide;
import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.container.ContainerTypes;
import org.allaymc.api.container.interfaces.InventoryContainer;
import org.allaymc.api.entity.action.SimpleEntityAction;
import org.allaymc.api.entity.interfaces.EntityPlayer;
import org.allaymc.api.item.type.ItemTypes;
import org.allaymc.api.registry.Registries;
import org.allaymc.api.world.particle.ItemBreakParticle;
import org.allaymc.server.world.chunk.AllayChunkSection;
import org.allaymc.server.world.chunk.ChunkEncoder;
import org.allaymc.testutils.AllayTestExtension;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.inventory.CreativeItemGroup;
import org.cloudburstmc.protocol.bedrock.packet.EntityEventPacket;
import org.cloudburstmc.protocol.bedrock.packet.LevelEventPacket;
import org.joml.Vector3d;
import org.joml.Vector3i;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import static org.allaymc.api.block.property.type.BlockPropertyTypes.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@code CrossVersionMappingTest} verifies cross-version block-state hash and
 * item downgrade mappings across all registered protocols in
 * {@link ProtocolRegistry#getDefault()}, covering chunk encoding, block update
 * packets, item definitions, item stack downgrading, creative filtering, and
 * epoch cache sharing.
 */
@ExtendWith(AllayTestExtension.class)
class CrossVersionMappingTest {

    /**
     * Checks that v2225 uses identity mappings while older registered protocols
     * load non-empty downgrade tables. Protocols sharing the same vanilla
     * palette or item epoch must reuse identical cached mapping instances.
     */
    @Test
    void loadsAndSharesMappingsByEpochAcrossRegisteredProtocols() {
        var registry = ProtocolRegistry.getDefault();

        var v2225 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2225);
        assertTrue(v2225.getData().blockMapping().isIdentity());
        assertTrue(v2225.getData().itemMapping().isIdentity());

        var v2193 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2193);
        var v2168 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2168);
        var v2169 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2169);
        var v844 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 844);
        var v898 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 898);
        var v924 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 924);
        var v766NetEase = requireProtocol(registry, ClientVariant.NETEASE, 766);

        assertFalse(v2193.getData().blockMapping().isIdentity());
        assertFalse(v2168.getData().blockMapping().isIdentity());
        assertFalse(v766NetEase.getData().blockMapping().isIdentity());

        assertSame(v2168.getData().blockMapping(), v2169.getData().blockMapping());
        assertSame(v2168.getData().itemMapping(), v2169.getData().itemMapping());
        assertSame(v844.getData().blockMapping(), v898.getData().blockMapping());
        assertSame(v844.getData().blockMapping(), v924.getData().blockMapping());
        assertSame(v898.getData().itemMapping(), v924.getData().itemMapping());
    }

    /**
     * Encodes 1.26.60 blocks and items on v2193 (1.26.50). Connected
     * {@code redstone_wire} and {@code chorus_plant} states must collapse onto
     * their 1.26.50 client hashes across block updates and chunk sections,
     * while 1.26.60-only items must be omitted from the item registry and
     * creative inventory yet downgrade cleanly when encoded as live stacks.
     */
    @Test
    void downgradesV2225BlocksAndItemsForV2193Clients() {
        var registry = ProtocolRegistry.getDefault();
        var v2225 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2225);
        var v2193 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2193);

        var defaultWire = BlockTypes.REDSTONE_WIRE.getDefaultState();
        var connectedWire = defaultWire.setPropertyValue(REDSTONE_NORTH, RedstoneSide.SIDE);
        assertNotEquals(defaultWire.blockStateHash(), connectedWire.blockStateHash());
        assertEquals(
                v2193.getEncoder().toNetworkBlockStateHash(defaultWire),
                v2193.getEncoder().toNetworkBlockStateHash(connectedWire)
        );

        var updatePacket = v2193.getEncoder().encodeBlockUpdate(new Vector3i(1, 64, 2), 0, connectedWire);
        assertEquals(
                v2193.getEncoder().toNetworkBlockStateHash(defaultWire),
                updatePacket.getDefinition().runtimeId()
        );

        // Encoding the same section for v2225 and v2193 must produce distinct bytes.
        var section = new AllayChunkSection((byte) 4);
        section.setBlockState(0, 0, 0, connectedWire, 0);
        byte[] blobV2225 = ChunkEncoder.encodeSectionBlob(section, v2225.getEncoder()::toNetworkBlockStateHash);
        byte[] blobV2193 = ChunkEncoder.encodeSectionBlob(section, v2193.getEncoder()::toNetworkBlockStateHash);
        assertFalse(Arrays.equals(blobV2225, blobV2193));

        // 1.26.60-only items are omitted from v2193's ItemRegistryPacket and CreativeContentPacket.
        var v2193ItemNames = v2193.getData().itemDefinitions().stream()
                .map(ItemDefinition::identifier)
                .toList();
        assertFalse(v2193ItemNames.contains("minecraft:ice_crystal"));
        assertFalse(v2193ItemNames.contains("minecraft:frostbite_spawn_egg"));

        assertTrue(v2193.getData().creativeItems().stream()
                .noneMatch(entry -> entry.item().getDefinition().identifier().equals("minecraft:ice_crystal")));
        // Surviving creative entries preserve Registries.CREATIVE_ITEMS index alignment.
        for (var creativeEntry : v2193.getData().creativeItems()) {
            var serverEntry = Registries.CREATIVE_ITEMS.getEntryByIndex(creativeEntry.netId() - 1);
            assertNotNull(serverEntry);
            assertTrue(v2193.getData().itemMapping().isSupported(serverEntry.itemStack().getItemType()));
        }

        // Live 1.26.60 stacks downgrade to their configured 1.26.50 fallbacks.
        var downgradedIceCrystal = v2193.encodeItemStack(ItemTypes.ICE_CRYSTAL.createItemStack(3));
        assertEquals("minecraft:packed_ice", downgradedIceCrystal.getDefinition().identifier());
        assertEquals(3, downgradedIceCrystal.getCount());
        assertNotNull(downgradedIceCrystal.getBlockDefinition());

        var downgradedSpawnEgg = v2193.encodeItemStack(ItemTypes.FROSTBITE_SPAWN_EGG.createItemStack(1));
        assertEquals("minecraft:stray_spawn_egg", downgradedSpawnEgg.getDefinition().identifier());
    }

    /**
     * Verifies pre-1.26.50 (v2168) stair corner stripping, fence/pane/bar
     * connection stripping, and wool-stair fallbacks. It also asserts legacy
     * item renaming ({@code minecraft:iron_chain -> minecraft:chain}) and
     * cascading {@code copper_chain} downgrade on v827 and v766_NetEase.
     */
    @Test
    void downgradesV2168ConnectionsAndLegacyV827V766ItemRenames() {
        var registry = ProtocolRegistry.getDefault();
        var v2168 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2168);
        var v827 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 827);
        var v766NetEase = requireProtocol(registry, ClientVariant.NETEASE, 766);

        var straightStair = BlockTypes.OAK_STAIRS.getDefaultState();
        var cornerStair = straightStair.setPropertyValue(MINECRAFT_CORNER, MinecraftCorner.OUTER_LEFT);
        assertEquals(
                v2168.getEncoder().toNetworkBlockStateHash(straightStair),
                v2168.getEncoder().toNetworkBlockStateHash(cornerStair)
        );

        var plainFence = BlockTypes.OAK_FENCE.getDefaultState();
        var connectedFence = plainFence.setPropertyValue(MINECRAFT_CONNECTION_NORTH, true);
        assertEquals(
                v2168.getEncoder().toNetworkBlockStateHash(plainFence),
                v2168.getEncoder().toNetworkBlockStateHash(connectedFence)
        );

        var woolStairFallbackHash = v2168.getEncoder().toNetworkBlockStateHash(BlockTypes.WHITE_WOOL_STAIRS.getDefaultState());
        assertEquals(
                v2168.getEncoder().toNetworkBlockStateHash(BlockTypes.WHITE_WOOL.getDefaultState()),
                woolStairFallbackHash
        );

        // v827 (1.21.100) and v766_NetEase (1.21.50) advertise iron_chain as legacy minecraft:chain.
        for (var legacy : new Protocol[]{v827, v766NetEase}) {
            var ironChainData = legacy.encodeItemStack(ItemTypes.IRON_CHAIN.createItemStack(2));
            assertEquals("minecraft:chain", ironChainData.getDefinition().identifier());
            assertEquals(ItemTypes.IRON_CHAIN.getRuntimeId(), ironChainData.getDefinition().runtimeId());

            // copper_chain cascades to iron_chain, which renders as legacy minecraft:chain.
            var copperChainData = legacy.encodeItemStack(ItemTypes.COPPER_CHAIN.createItemStack(1));
            assertEquals("minecraft:chain", copperChainData.getDefinition().identifier());
        }

        // Unmapped custom/arbitrary hashes pass through ProtocolBlockMapping unchanged.
        int syntheticCustomHash = 0x13579BDF;
        assertEquals(syntheticCustomHash, v766NetEase.getData().blockMapping().toNetworkHash(syntheticCustomHash));
    }

    /**
     * Verifies that empty creative groups are compacted out of legacy protocols
     * while preserving valid dense group indexes and server net-ID alignment.
     * It also confirms that recipes referencing unsupported items are filtered
     * out of legacy protocol recipe tables.
     */
    @Test
    void compactsEmptyCreativeGroupsAndFiltersUnsupportedRecipesOnLegacyProtocols() {
        var registry = ProtocolRegistry.getDefault();
        var v2225 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2225);
        var v2193 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2193);
        var v766NetEase = requireProtocol(registry, ClientVariant.NETEASE, 766);

        var v2225GroupNames = v2225.getData().creativeGroups().stream()
                .map(CreativeItemGroup::name)
                .toList();
        var v766GroupNames = v766NetEase.getData().creativeGroups().stream()
                .map(CreativeItemGroup::name)
                .toList();
        assertTrue(v2225GroupNames.contains("itemGroup.name.spear"));
        assertTrue(v2225GroupNames.contains("itemGroup.name.shelf"));
        assertFalse(v766GroupNames.contains("itemGroup.name.spear"));
        assertFalse(v766GroupNames.contains("itemGroup.name.shelf"));

        int v766GroupCount = v766NetEase.getData().creativeGroups().size();
        boolean[] groupHasItem = new boolean[v766GroupCount];
        for (var entry : v766NetEase.getData().creativeItems()) {
            assertTrue(entry.groupId() >= 0 && entry.groupId() < v766GroupCount);
            groupHasItem[entry.groupId()] = true;
            assertNotNull(Registries.CREATIVE_ITEMS.getEntryByIndex(entry.netId() - 1));
        }
        for (boolean hasItem : groupHasItem) {
            assertTrue(hasItem, "Every creative group sent to v766 must contain at least one supported item");
        }

        // Legacy protocols omit recipes whose inputs or outputs are unsupported in that version.
        int v2225RecipeCount = v2225.getData().recipeTable().encodedRecipes().size();
        int v2193RecipeCount = v2193.getData().recipeTable().encodedRecipes().size();
        int v766RecipeCount = v766NetEase.getData().recipeTable().encodedRecipes().size();
        assertTrue(v766RecipeCount < v2225RecipeCount);
        assertTrue(v2193RecipeCount <= v2225RecipeCount);
        assertTrue(v766NetEase.getData().recipeTable().recipesByNetworkId().values().stream()
                .noneMatch(recipe -> recipe.getIdentifier().toString().contains("copper_spear")));
    }

    /**
     * Encodes an {@code ItemBreakParticle} and a {@code SimpleEntityAction.EAT}
     * event holding a 1.26.60-only item on v2193. Both packets must pack the
     * fallback item's runtime ID with metadata reset to zero.
     */
    @Test
    void downgradesPackedItemRuntimeIdsInParticlesAndEatingEvents() {
        var registry = ProtocolRegistry.getDefault();
        var v2193 = requireProtocol(registry, ClientVariant.INTERNATIONAL, 2193);

        var unsupportedStack = ItemTypes.ICE_CRYSTAL.createItemStack(1, 5);
        int expectedPacked = ItemTypes.PACKED_ICE.getRuntimeId() << 16;

        var particlePackets = v2193.getEncoder().encodeParticle(
                new ItemBreakParticle(unsupportedStack),
                new Vector3d(0, 64, 0),
                0
        );
        assertEquals(1, particlePackets.size());
        var levelEvent = assertInstanceOf(LevelEventPacket.class, particlePackets.iterator().next());
        assertEquals(expectedPacked, levelEvent.getData());

        var player = mock(EntityPlayer.class);
        var inventory = mock(InventoryContainer.class);
        when(player.getRuntimeId()).thenReturn(7L);
        when(player.hasContainer(ContainerTypes.INVENTORY)).thenReturn(true);
        when(player.getContainer(ContainerTypes.INVENTORY)).thenReturn(inventory);
        when(inventory.getItemInHand()).thenReturn(unsupportedStack);

        var eatPackets = v2193.getEncoder().encodeEntityAction(player, SimpleEntityAction.EAT, false);
        assertEquals(1, eatPackets.size());
        var entityEvent = assertInstanceOf(EntityEventPacket.class, eatPackets.iterator().next());
        assertEquals(expectedPacked, entityEvent.getData());
    }

    /**
     * Exercises {@link ProtocolMappingLoader#loadBlockMapping(java.io.InputStream)}
     * and {@link ProtocolItemMapping#fromIdentifierMaps(Map, Map)} on valid and
     * malformed payloads. Corrupted headers, truncated streams, missing
     * fallback targets, and chained unsupported fallbacks must fail fast.
     */
    @Test
    void validatesBinaryBlockDeltasAndItemMappingFallbacks() throws IOException {
        byte[] valid = buildBlockDeltaBytes(
                ProtocolMappingLoader.BLOCK_MAPPING_MAGIC,
                ProtocolMappingLoader.BLOCK_MAPPING_VERSION,
                2,
                new int[]{101, 202, -303, 404}
        );
        var loaded = ProtocolMappingLoader.loadBlockMapping(new ByteArrayInputStream(valid));
        assertEquals(2, loaded.size());
        assertEquals(202, loaded.toNetworkHash(101));
        assertEquals(404, loaded.toNetworkHash(-303));
        assertEquals(999, loaded.toNetworkHash(999));

        byte[] badMagic = buildBlockDeltaBytes(0x12345678, ProtocolMappingLoader.BLOCK_MAPPING_VERSION, 0, new int[0]);
        assertThrows(IOException.class, () -> ProtocolMappingLoader.loadBlockMapping(new ByteArrayInputStream(badMagic)));

        byte[] badVersion = buildBlockDeltaBytes(ProtocolMappingLoader.BLOCK_MAPPING_MAGIC, (short) 99, 0, new int[0]);
        assertThrows(IOException.class, () -> ProtocolMappingLoader.loadBlockMapping(new ByteArrayInputStream(badVersion)));

        byte[] negativeCount = buildBlockDeltaBytes(ProtocolMappingLoader.BLOCK_MAPPING_MAGIC, ProtocolMappingLoader.BLOCK_MAPPING_VERSION, -1, new int[0]);
        assertThrows(IOException.class, () -> ProtocolMappingLoader.loadBlockMapping(new ByteArrayInputStream(negativeCount)));

        byte[] truncated = buildBlockDeltaBytes(ProtocolMappingLoader.BLOCK_MAPPING_MAGIC, ProtocolMappingLoader.BLOCK_MAPPING_VERSION, 2, new int[]{101, 202});
        assertThrows(IOException.class, () -> ProtocolMappingLoader.loadBlockMapping(new ByteArrayInputStream(truncated)));

        assertThrows(
                IllegalStateException.class,
                () -> ProtocolItemMapping.fromIdentifierMaps(Map.of(), Map.of("minecraft:ice_crystal", "minecraft:does_not_exist"))
        );
        assertThrows(
                IllegalStateException.class,
                () -> ProtocolItemMapping.fromIdentifierMaps(
                        Map.of(),
                        Map.of(
                                "minecraft:ice_crystal", "minecraft:icicle",
                                "minecraft:icicle", "minecraft:packed_ice"
                        )
                )
        );
    }

    /**
     * Encodes synthetic GZIP-compressed {@code ALBM} block delta bytes for
     * loader validation tests using the supplied header fields and raw integer
     * pairs.
     */
    private static byte[] buildBlockDeltaBytes(int magic, short version, int count, int[] ints) throws IOException {
        var baos = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(new GZIPOutputStream(baos))) {
            out.writeInt(magic);
            out.writeShort(version);
            out.writeInt(count);
            for (int value : ints) {
                out.writeInt(value);
            }
        }
        return baos.toByteArray();
    }

    /**
     * Resolves a required protocol from {@code registry} by variant and wire
     * version. The test fails immediately through JUnit assertions if the
     * expected protocol is not registered.
     */
    private static Protocol requireProtocol(ProtocolRegistry registry, ClientVariant variant, int version) {
        var protocol = registry.resolve(variant, version);
        assertNotNull(protocol, () -> "Missing protocol " + variant + " v" + version);
        return protocol;
    }
}
