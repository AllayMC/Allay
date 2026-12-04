package org.allaymc.server.network.protocol;

import org.allaymc.api.block.property.enums.MinecraftCorner;
import org.allaymc.api.block.property.enums.RedstoneSide;
import org.allaymc.api.block.type.BlockTypes;
import org.allaymc.api.item.type.ItemTypes;
import org.allaymc.api.registry.Registries;
import org.allaymc.server.world.chunk.AllayChunkSection;
import org.allaymc.server.world.chunk.ChunkEncoder;
import org.allaymc.testutils.AllayTestExtension;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.joml.Vector3i;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Arrays;

import static org.allaymc.api.block.property.type.BlockPropertyTypes.*;
import static org.junit.jupiter.api.Assertions.*;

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
     * Checks that v2225 uses identity mappings, older protocols load non-empty
     * mappings, and protocols sharing the same vanilla palette or item epoch
     * reuse identical cached mapping instances.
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
     * connection stripping, and wool-stair fallback, plus legacy item renaming
     * ({@code minecraft:iron_chain -> minecraft:chain}) on v827 and v766_NetEase.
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
     * Resolves a required protocol from {@code registry} and fails immediately
     * if missing.
     */
    private static Protocol requireProtocol(ProtocolRegistry registry, ClientVariant variant, int version) {
        var protocol = registry.resolve(variant, version);
        assertNotNull(protocol, () -> "Missing protocol " + variant + " v" + version);
        return protocol;
    }
}
