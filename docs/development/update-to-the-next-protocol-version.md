---
comments: true
---

# Updating to the Next Protocol Version

This guide outlines the general process for updating the **Allay** core to a new Minecraft Bedrock Edition protocol
version. In practice, special cases may occur, so do not rely solely on this guide.

## 1. Obtain the Target Version's Data

Use the matching version directory in [AllayMC/BedrockData](https://github.com/AllayMC/BedrockData) when its Endstone
exports are available. Pin the source commit and copy the files listed below into their runtime or unpacked locations.
For the 1.26.60 baseline, the source is
[`1.26.60.6` at `915f9fc`](https://github.com/AllayMC/BedrockData/tree/915f9fc8185af45955c1f8aa9d30abfe52d99384/1.26.60.6).

If a matching export is unavailable, extract the data from the target BDS using **Endstone DevTools**.
First, update [Endstone](https://github.com/EndstoneMC/endstone/releases) to the latest version.
Then, use it to export the following files:

- `block_palette.nbt`
- `block_states.json`
- `block_tags.json`
- `block_types.json`
- `creative_groups.json`
- `creative_items.nbt`
- `item_components.nbt`
- `item_tags.json`
- `items.json`
- `recipes.json`

### Capture login-time vanilla packets with `BdsLoginDataDumper`

Login-time datasets that Endstone does not export can be captured directly from a local offline BDS (`online-mode=false`
in `server.properties`) using the built-in headless dumper:

```bash
# RakNet (e.g. 1.26.50 or BDS with RakNet enabled)
./gradlew :data:dumpBdsLoginData --args="--host=127.0.0.1 --port=19132 --protocol=2193"

# NetherNet (1.26.60+ BDS)
./gradlew :data:dumpBdsLoginData --args="--host=127.0.0.1 --port=19132 --transport=nethernet --protocol=2225"
```

Files are written to `data/build/bds-dump/` by default; pass `--output=data/resources` to write directly into the
repository, or `--targets=block_properties,voxel_shapes` to capture a subset. The dumper outputs:

- `block_properties.nbt` (vanilla data-driven block definitions from `StartGamePacket`)
- `voxel_shapes.json` (structured vanilla voxel shapes from `VoxelShapesPacket`)
- `trim_data.json` (armor trim patterns and materials from `TrimDataPacket`)
- `biome_definitions.json` (stripped biome definitions from `BiomeDefinitionListPacket`)

## 2. Update Resource Files (`data/resources`)

### Files obtained directly

| File                                                    | Source                                                                                                                    |
|---------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------|
| `block_properties.nbt`, `voxel_shapes.json`             | Captured via `:data:dumpBdsLoginData` from a local offline BDS                                                            |
| `biome_definitions.json`                                | Captured via `:data:dumpBdsLoginData` or [CloudburstMC/Data](https://github.com/CloudburstMC/Data/blob/master/stripped_biome_definitions.json) |
| `trim_data.json`                                        | Captured via `:data:dumpBdsLoginData` (rarely changes)                                                                    |
| `colormap/*`                                            | [Mojang/bedrock-samples](https://github.com/Mojang/bedrock-samples/blob/main/resource_pack/textures/colormap)             |
| Others (`block_types.json`, `creative_items.nbt`, etc.) | Exported from Endstone                                                                                                    |

### Manually maintained files

| File                     | Notes                               |
|--------------------------|-------------------------------------|
| `block_tags_custom.json` | Update manually if IDs have changed |
| `item_tags_custom.json`  | Same as above                       |

## 3. Update Files in `data/resources/unpacked`

These are used in code generation and are not included in the final `.jar`:

| File                        | Source / Notes                                                                                                            |
|-----------------------------|---------------------------------------------------------------------------------------------------------------------------|
| `block_tags.json`           | From Endstone                                                                                                             |
| `block_states_raw.json`     | Rename `block_states.json` from Endstone                                                                                  |
| `items_raw.json`            | Rename `items.json` from Endstone                                                                                         |
| `block_palette.nbt`         | From Endstone                                                                                                             |
| `item_tags.json`            | From Endstone                                                                                                             |
| `block_property_types.json` | Generated by running `BlockPropertyTypeDataFileGen`                                                                       |
| `biome_id_and_type.json`    | Compare IDs with BedrockData's `biomes.json`; also update `BiomeTypes` and `BiomeTypeRegistryPopulator` for new biomes         |
| `entity_id_map.json`        | [pmmp/BedrockData](https://github.com/pmmp/BedrockData)                                                                   |
| `music_definitions.json`    | [Mojang/bedrock-samples](https://github.com/Mojang/bedrock-samples/blob/main/resource_pack/sounds/music_definitions.json) |
| `sound_definitions.json`    | [Mojang/bedrock-samples](https://github.com/Mojang/bedrock-samples/blob/main/resource_pack/sounds/sound_definitions.json) |

## 4. Generate Derived Files

### `block_states.json`

Generate using `BlockStateDataProcessor`, based on `block_states_raw.json`.

### `items.json`

Generate using `ItemDataProcessor`, based on `items_raw.json`.

### Language Files

1. Copy original `.lang` files from `endstone/bedrock_server/resource_packs/vanilla/texts` to
   `unpacked/lang_raw/vanilla`.
2. Run `LangBuilder` in `data`.
3. Then run `TrKeyGen` in `codegen`.

The matching [Mojang/bedrock-samples](https://github.com/Mojang/bedrock-samples) release can also supply vanilla texts,
sound definitions, music definitions, and colormaps. The 1.26.60 baseline uses tag `v1.26.60.5`; biome definitions come
from [CloudburstMC/Data's 26.50 update](https://github.com/CloudburstMC/Data/commit/a8a4341d7763d6eb8547cff3ca46b4153d60163d).

## 5. Code Generation (`codegen`)

| Generator                                  | When to Run                                                                                                                                                                                   |
|--------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `SoundNameGen`                             | If `music_definitions.json` or `sound_definitions.json` changed                                                                                                                               |
| `CreativeItemGroupNameGen`                 | If `creative_groups.json` changed                                                                                                                                                             |
| `BiomeIdEnumGen`                           | If `biome_id_and_type.json` changed                                                                                                                                                           |
| `EntityIdEnumGen` -> `EntityClassGen`      | If `entity_id_map.json` changed                                                                                                                                                               |
| `TagGen`                                   | If `item_tags.json`, `block_tags.json`, or `biome_definitions.json` changed                                                                                                                   |
| `BlockIdEnumGen` -> `BlockPropertyTypeGen` | Always after block updates                                                                                                                                                                    |
| `BlockClassGen`                            | Requires manual edits:<br>– Delete old blocks<br>– Update properties and logic<br>– Check `BlockTypeInitializer.java` for errors<br>– Add merged blocks in `registerMergedBlocks()` if needed |
| `ItemIdEnumGen` -> `ItemClassGen`          | Similar to blocks:<br>– Remove old items<br>– Migrate logic if only names changed<br>– Add merged items in `registerMergedItems()` if needed                                                  |

## 6. Update Protocol Dependencies

Update to the latest versions of:

- [AllayMC/Protocol](https://github.com/AllayMC/Protocol)
- [AllayMC/StateUpdater](https://github.com/AllayMC/StateUpdater)

Keep `ProtocolInfo.FEATURE_VERSION` and the block/item state updater constants aligned with the data files. Supported
client versions are owned by `ProtocolRegistry`, not `ProtocolInfo`.

Advance `ProtocolInfo.BLOCK_STATE_VERSION` when the registered block-state schema changes. This constant labels states
serialized by Allay and triggers the existing migration path for older saves; repeated version metadata in exported
palettes must not prevent that advance. Test migration using fixed historical version numbers, and update handwritten
block registrations to match the generated state domains. Remove custom tags that have become vanilla tags before
running `TagGen`.

## 7. Add the Protocol Implementation

For a new international protocol version:

1. Add `Protocol_v<version>` extending the previous international protocol class.
2. Add `PacketEncoder_v<version>` extending the previous international encoder class.
3. Override only processor factories, encoded data, packet encoders, or features that changed at that version boundary.
4. Register the protocol in `ProtocolRegistry.createDefault()`.
5. Update the bootstrap codec in `ProtocolInfo.getLatestCodec()` and the supported version in `README.md`.

For a NetEase variant, extend the international protocol and encoder with the same protocol number directly. Do not
inherit another NetEase version, and do not place NetEase behavior in the later international inheritance chain.

Protocol classes must not inspect a player's negotiated version. Version-specific behavior belongs in the applicable
protocol/data/encoder override. Connection state belongs in processors created by the protocol's processor factory
table.

## 8. Review Protocol Data and Encoders

- Keep protocol-independent frozen registry sources in `NetworkData`.
- Keep expensive client payloads and stable ID mappings in `ProtocolData`.
- Build recipe payloads and `recipesByNetworkId` together in the protocol's `RecipeTable`.
- Construct a new packet for every encoder call. Never cache a `BedrockPacket`.
- Send normal gameplay output through the negotiated protocol's `PacketEncoder` and `ProtocolSession`.
- Add an encoder override where packet fields change. For example, v2168 requires an action on each player-list entry
  and an empty container list for rejected item-stack requests; v2193 requires a default biome in dimension definitions.
- When advancing the vanilla feature baseline, add any newly introduced blocks or items to
  `data/resources/unpacked/downgrade_fallbacks.json`, add the previous baseline epoch to
  `CrossVersionMappingGenerator`, run `./gradlew :data:generateProtocolMappings`, and update
  `getBlockMappingEpoch()` / `getItemMappingEpoch()` on the previous and new latest `Protocol_v*` classes (keeping the
  latest baseline on `null` identity mappings).

## 9. Test and Finalize

1. Add registry and inheritance tests for the new implementation.
2. Verify representative encoder output with the target codec.
3. Add boundary regression tests for every overridden processor, data set, encoder, or feature.
4. Run `./gradlew build`.
5. Test login and gameplay with each newly supported client variant.

Remember to record all changes in `CHANGELOG.md`.
