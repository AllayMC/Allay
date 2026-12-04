package org.allaymc.server.block.data;

import java.util.Locale;
import lombok.Getter;
import org.allaymc.api.block.type.BlockType;
import org.allaymc.api.registry.Registries;
import org.allaymc.api.utils.identifier.Identifier;

public enum BlockId {
    ACACIA_BUTTON("minecraft:acacia_button"),

    ACACIA_DOOR("minecraft:acacia_door"),

    ACACIA_DOUBLE_SLAB("minecraft:acacia_double_slab"),

    ACACIA_FENCE("minecraft:acacia_fence"),

    ACACIA_FENCE_GATE("minecraft:acacia_fence_gate"),

    ACACIA_HANGING_SIGN("minecraft:acacia_hanging_sign"),

    ACACIA_LEAVES("minecraft:acacia_leaves"),

    ACACIA_LOG("minecraft:acacia_log"),

    ACACIA_PLANKS("minecraft:acacia_planks"),

    ACACIA_PRESSURE_PLATE("minecraft:acacia_pressure_plate"),

    ACACIA_SAPLING("minecraft:acacia_sapling"),

    ACACIA_SHELF("minecraft:acacia_shelf"),

    ACACIA_SLAB("minecraft:acacia_slab"),

    ACACIA_STAIRS("minecraft:acacia_stairs"),

    ACACIA_STANDING_SIGN("minecraft:acacia_standing_sign"),

    ACACIA_TRAPDOOR("minecraft:acacia_trapdoor"),

    ACACIA_WALL_SIGN("minecraft:acacia_wall_sign"),

    ACACIA_WOOD("minecraft:acacia_wood"),

    ACTIVATOR_RAIL("minecraft:activator_rail"),

    AIR("minecraft:air"),

    ALLIUM("minecraft:allium"),

    ALLOW("minecraft:allow"),

    AMETHYST_BLOCK("minecraft:amethyst_block"),

    AMETHYST_CLUSTER("minecraft:amethyst_cluster"),

    ANCIENT_DEBRIS("minecraft:ancient_debris"),

    ANDESITE("minecraft:andesite"),

    ANDESITE_DOUBLE_SLAB("minecraft:andesite_double_slab"),

    ANDESITE_SLAB("minecraft:andesite_slab"),

    ANDESITE_STAIRS("minecraft:andesite_stairs"),

    ANDESITE_WALL("minecraft:andesite_wall"),

    ANVIL("minecraft:anvil"),

    AZALEA("minecraft:azalea"),

    AZALEA_LEAVES("minecraft:azalea_leaves"),

    AZALEA_LEAVES_FLOWERED("minecraft:azalea_leaves_flowered"),

    AZURE_BLUET("minecraft:azure_bluet"),

    BAMBOO("minecraft:bamboo"),

    BAMBOO_BLOCK("minecraft:bamboo_block"),

    BAMBOO_BUTTON("minecraft:bamboo_button"),

    BAMBOO_DOOR("minecraft:bamboo_door"),

    BAMBOO_DOUBLE_SLAB("minecraft:bamboo_double_slab"),

    BAMBOO_FENCE("minecraft:bamboo_fence"),

    BAMBOO_FENCE_GATE("minecraft:bamboo_fence_gate"),

    BAMBOO_HANGING_SIGN("minecraft:bamboo_hanging_sign"),

    BAMBOO_MOSAIC("minecraft:bamboo_mosaic"),

    BAMBOO_MOSAIC_DOUBLE_SLAB("minecraft:bamboo_mosaic_double_slab"),

    BAMBOO_MOSAIC_SLAB("minecraft:bamboo_mosaic_slab"),

    BAMBOO_MOSAIC_STAIRS("minecraft:bamboo_mosaic_stairs"),

    BAMBOO_PLANKS("minecraft:bamboo_planks"),

    BAMBOO_PRESSURE_PLATE("minecraft:bamboo_pressure_plate"),

    BAMBOO_SAPLING("minecraft:bamboo_sapling"),

    BAMBOO_SHELF("minecraft:bamboo_shelf"),

    BAMBOO_SLAB("minecraft:bamboo_slab"),

    BAMBOO_STAIRS("minecraft:bamboo_stairs"),

    BAMBOO_STANDING_SIGN("minecraft:bamboo_standing_sign"),

    BAMBOO_TRAPDOOR("minecraft:bamboo_trapdoor"),

    BAMBOO_WALL_SIGN("minecraft:bamboo_wall_sign"),

    BARREL("minecraft:barrel"),

    BARRIER("minecraft:barrier"),

    BASALT("minecraft:basalt"),

    BEACON("minecraft:beacon"),

    BED("minecraft:bed"),

    BEDROCK("minecraft:bedrock"),

    BEE_NEST("minecraft:bee_nest"),

    BEEHIVE("minecraft:beehive"),

    BEETROOT("minecraft:beetroot"),

    BELL("minecraft:bell"),

    BIG_DRIPLEAF("minecraft:big_dripleaf"),

    BIRCH_BUTTON("minecraft:birch_button"),

    BIRCH_DOOR("minecraft:birch_door"),

    BIRCH_DOUBLE_SLAB("minecraft:birch_double_slab"),

    BIRCH_FENCE("minecraft:birch_fence"),

    BIRCH_FENCE_GATE("minecraft:birch_fence_gate"),

    BIRCH_HANGING_SIGN("minecraft:birch_hanging_sign"),

    BIRCH_LEAVES("minecraft:birch_leaves"),

    BIRCH_LOG("minecraft:birch_log"),

    BIRCH_PLANKS("minecraft:birch_planks"),

    BIRCH_PRESSURE_PLATE("minecraft:birch_pressure_plate"),

    BIRCH_SAPLING("minecraft:birch_sapling"),

    BIRCH_SHELF("minecraft:birch_shelf"),

    BIRCH_SLAB("minecraft:birch_slab"),

    BIRCH_STAIRS("minecraft:birch_stairs"),

    BIRCH_STANDING_SIGN("minecraft:birch_standing_sign"),

    BIRCH_TRAPDOOR("minecraft:birch_trapdoor"),

    BIRCH_WALL_SIGN("minecraft:birch_wall_sign"),

    BIRCH_WOOD("minecraft:birch_wood"),

    BLACK_CANDLE("minecraft:black_candle"),

    BLACK_CANDLE_CAKE("minecraft:black_candle_cake"),

    BLACK_CARPET("minecraft:black_carpet"),

    BLACK_CONCRETE("minecraft:black_concrete"),

    BLACK_CONCRETE_DOUBLE_SLAB("minecraft:black_concrete_double_slab"),

    BLACK_CONCRETE_POWDER("minecraft:black_concrete_powder"),

    BLACK_CONCRETE_SLAB("minecraft:black_concrete_slab"),

    BLACK_CONCRETE_STAIRS("minecraft:black_concrete_stairs"),

    BLACK_GLAZED_TERRACOTTA("minecraft:black_glazed_terracotta"),

    BLACK_SHULKER_BOX("minecraft:black_shulker_box"),

    BLACK_STAINED_GLASS("minecraft:black_stained_glass"),

    BLACK_STAINED_GLASS_PANE("minecraft:black_stained_glass_pane"),

    BLACK_TERRACOTTA("minecraft:black_terracotta"),

    BLACK_WOOL("minecraft:black_wool"),

    BLACK_WOOL_DOUBLE_SLAB("minecraft:black_wool_double_slab"),

    BLACK_WOOL_SLAB("minecraft:black_wool_slab"),

    BLACK_WOOL_STAIRS("minecraft:black_wool_stairs"),

    BLACKSTONE("minecraft:blackstone"),

    BLACKSTONE_DOUBLE_SLAB("minecraft:blackstone_double_slab"),

    BLACKSTONE_SLAB("minecraft:blackstone_slab"),

    BLACKSTONE_STAIRS("minecraft:blackstone_stairs"),

    BLACKSTONE_WALL("minecraft:blackstone_wall"),

    BLAST_FURNACE("minecraft:blast_furnace"),

    BLUE_CANDLE("minecraft:blue_candle"),

    BLUE_CANDLE_CAKE("minecraft:blue_candle_cake"),

    BLUE_CARPET("minecraft:blue_carpet"),

    BLUE_CONCRETE("minecraft:blue_concrete"),

    BLUE_CONCRETE_DOUBLE_SLAB("minecraft:blue_concrete_double_slab"),

    BLUE_CONCRETE_POWDER("minecraft:blue_concrete_powder"),

    BLUE_CONCRETE_SLAB("minecraft:blue_concrete_slab"),

    BLUE_CONCRETE_STAIRS("minecraft:blue_concrete_stairs"),

    BLUE_GLAZED_TERRACOTTA("minecraft:blue_glazed_terracotta"),

    BLUE_ICE("minecraft:blue_ice"),

    BLUE_ORCHID("minecraft:blue_orchid"),

    BLUE_SHULKER_BOX("minecraft:blue_shulker_box"),

    BLUE_STAINED_GLASS("minecraft:blue_stained_glass"),

    BLUE_STAINED_GLASS_PANE("minecraft:blue_stained_glass_pane"),

    BLUE_TERRACOTTA("minecraft:blue_terracotta"),

    BLUE_WOOL("minecraft:blue_wool"),

    BLUE_WOOL_DOUBLE_SLAB("minecraft:blue_wool_double_slab"),

    BLUE_WOOL_SLAB("minecraft:blue_wool_slab"),

    BLUE_WOOL_STAIRS("minecraft:blue_wool_stairs"),

    BONE_BLOCK("minecraft:bone_block"),

    BOOKSHELF("minecraft:bookshelf"),

    BORDER_BLOCK("minecraft:border_block"),

    BRAIN_CORAL("minecraft:brain_coral"),

    BRAIN_CORAL_BLOCK("minecraft:brain_coral_block"),

    BRAIN_CORAL_FAN("minecraft:brain_coral_fan"),

    BRAIN_CORAL_WALL_FAN("minecraft:brain_coral_wall_fan"),

    BREWING_STAND("minecraft:brewing_stand"),

    BRICK_BLOCK("minecraft:brick_block"),

    BRICK_DOUBLE_SLAB("minecraft:brick_double_slab"),

    BRICK_SLAB("minecraft:brick_slab"),

    BRICK_STAIRS("minecraft:brick_stairs"),

    BRICK_WALL("minecraft:brick_wall"),

    BROWN_CANDLE("minecraft:brown_candle"),

    BROWN_CANDLE_CAKE("minecraft:brown_candle_cake"),

    BROWN_CARPET("minecraft:brown_carpet"),

    BROWN_CONCRETE("minecraft:brown_concrete"),

    BROWN_CONCRETE_DOUBLE_SLAB("minecraft:brown_concrete_double_slab"),

    BROWN_CONCRETE_POWDER("minecraft:brown_concrete_powder"),

    BROWN_CONCRETE_SLAB("minecraft:brown_concrete_slab"),

    BROWN_CONCRETE_STAIRS("minecraft:brown_concrete_stairs"),

    BROWN_GLAZED_TERRACOTTA("minecraft:brown_glazed_terracotta"),

    BROWN_MUSHROOM("minecraft:brown_mushroom"),

    BROWN_MUSHROOM_BLOCK("minecraft:brown_mushroom_block"),

    BROWN_SHULKER_BOX("minecraft:brown_shulker_box"),

    BROWN_STAINED_GLASS("minecraft:brown_stained_glass"),

    BROWN_STAINED_GLASS_PANE("minecraft:brown_stained_glass_pane"),

    BROWN_TERRACOTTA("minecraft:brown_terracotta"),

    BROWN_WOOL("minecraft:brown_wool"),

    BROWN_WOOL_DOUBLE_SLAB("minecraft:brown_wool_double_slab"),

    BROWN_WOOL_SLAB("minecraft:brown_wool_slab"),

    BROWN_WOOL_STAIRS("minecraft:brown_wool_stairs"),

    BUBBLE_COLUMN("minecraft:bubble_column"),

    BUBBLE_CORAL("minecraft:bubble_coral"),

    BUBBLE_CORAL_BLOCK("minecraft:bubble_coral_block"),

    BUBBLE_CORAL_FAN("minecraft:bubble_coral_fan"),

    BUBBLE_CORAL_WALL_FAN("minecraft:bubble_coral_wall_fan"),

    BUDDING_AMETHYST("minecraft:budding_amethyst"),

    BUSH("minecraft:bush"),

    CACTUS("minecraft:cactus"),

    CACTUS_FLOWER("minecraft:cactus_flower"),

    CAKE("minecraft:cake"),

    CALCITE("minecraft:calcite"),

    CALIBRATED_SCULK_SENSOR("minecraft:calibrated_sculk_sensor"),

    CAMERA("minecraft:camera"),

    CAMPFIRE("minecraft:campfire"),

    CANDLE("minecraft:candle"),

    CANDLE_CAKE("minecraft:candle_cake"),

    CARROTS("minecraft:carrots"),

    CARTOGRAPHY_TABLE("minecraft:cartography_table"),

    CARVED_PUMPKIN("minecraft:carved_pumpkin"),

    CAULDRON("minecraft:cauldron"),

    CAVE_VINES("minecraft:cave_vines"),

    CAVE_VINES_BODY_WITH_BERRIES("minecraft:cave_vines_body_with_berries"),

    CAVE_VINES_HEAD_WITH_BERRIES("minecraft:cave_vines_head_with_berries"),

    CHAIN_COMMAND_BLOCK("minecraft:chain_command_block"),

    CHALKBOARD("minecraft:chalkboard"),

    CHEMICAL_HEAT("minecraft:chemical_heat"),

    CHERRY_BUTTON("minecraft:cherry_button"),

    CHERRY_DOOR("minecraft:cherry_door"),

    CHERRY_DOUBLE_SLAB("minecraft:cherry_double_slab"),

    CHERRY_FENCE("minecraft:cherry_fence"),

    CHERRY_FENCE_GATE("minecraft:cherry_fence_gate"),

    CHERRY_HANGING_SIGN("minecraft:cherry_hanging_sign"),

    CHERRY_LEAVES("minecraft:cherry_leaves"),

    CHERRY_LOG("minecraft:cherry_log"),

    CHERRY_PLANKS("minecraft:cherry_planks"),

    CHERRY_PRESSURE_PLATE("minecraft:cherry_pressure_plate"),

    CHERRY_SAPLING("minecraft:cherry_sapling"),

    CHERRY_SHELF("minecraft:cherry_shelf"),

    CHERRY_SLAB("minecraft:cherry_slab"),

    CHERRY_STAIRS("minecraft:cherry_stairs"),

    CHERRY_STANDING_SIGN("minecraft:cherry_standing_sign"),

    CHERRY_TRAPDOOR("minecraft:cherry_trapdoor"),

    CHERRY_WALL_SIGN("minecraft:cherry_wall_sign"),

    CHERRY_WOOD("minecraft:cherry_wood"),

    CHEST("minecraft:chest"),

    CHIPPED_ANVIL("minecraft:chipped_anvil"),

    CHISELED_BOOKSHELF("minecraft:chiseled_bookshelf"),

    CHISELED_CINNABAR("minecraft:chiseled_cinnabar"),

    CHISELED_COPPER("minecraft:chiseled_copper"),

    CHISELED_DEEPSLATE("minecraft:chiseled_deepslate"),

    CHISELED_NETHER_BRICKS("minecraft:chiseled_nether_bricks"),

    CHISELED_POLISHED_BLACKSTONE("minecraft:chiseled_polished_blackstone"),

    CHISELED_QUARTZ_BLOCK("minecraft:chiseled_quartz_block"),

    CHISELED_RED_SANDSTONE("minecraft:chiseled_red_sandstone"),

    CHISELED_RESIN_BRICKS("minecraft:chiseled_resin_bricks"),

    CHISELED_SANDSTONE("minecraft:chiseled_sandstone"),

    CHISELED_STONE_BRICKS("minecraft:chiseled_stone_bricks"),

    CHISELED_SULFUR("minecraft:chiseled_sulfur"),

    CHISELED_TUFF("minecraft:chiseled_tuff"),

    CHISELED_TUFF_BRICKS("minecraft:chiseled_tuff_bricks"),

    CHORUS_FLOWER("minecraft:chorus_flower"),

    CHORUS_PLANT("minecraft:chorus_plant"),

    CINNABAR("minecraft:cinnabar"),

    CINNABAR_BRICK_DOUBLE_SLAB("minecraft:cinnabar_brick_double_slab"),

    CINNABAR_BRICK_SLAB("minecraft:cinnabar_brick_slab"),

    CINNABAR_BRICK_STAIRS("minecraft:cinnabar_brick_stairs"),

    CINNABAR_BRICK_WALL("minecraft:cinnabar_brick_wall"),

    CINNABAR_BRICKS("minecraft:cinnabar_bricks"),

    CINNABAR_DOUBLE_SLAB("minecraft:cinnabar_double_slab"),

    CINNABAR_SLAB("minecraft:cinnabar_slab"),

    CINNABAR_STAIRS("minecraft:cinnabar_stairs"),

    CINNABAR_WALL("minecraft:cinnabar_wall"),

    CLAY("minecraft:clay"),

    CLIENT_REQUEST_PLACEHOLDER_BLOCK("minecraft:client_request_placeholder_block"),

    CLOSED_EYEBLOSSOM("minecraft:closed_eyeblossom"),

    COAL_BLOCK("minecraft:coal_block"),

    COAL_ORE("minecraft:coal_ore"),

    COARSE_DIRT("minecraft:coarse_dirt"),

    COBBLED_DEEPSLATE("minecraft:cobbled_deepslate"),

    COBBLED_DEEPSLATE_DOUBLE_SLAB("minecraft:cobbled_deepslate_double_slab"),

    COBBLED_DEEPSLATE_SLAB("minecraft:cobbled_deepslate_slab"),

    COBBLED_DEEPSLATE_STAIRS("minecraft:cobbled_deepslate_stairs"),

    COBBLED_DEEPSLATE_WALL("minecraft:cobbled_deepslate_wall"),

    COBBLESTONE("minecraft:cobblestone"),

    COBBLESTONE_DOUBLE_SLAB("minecraft:cobblestone_double_slab"),

    COBBLESTONE_SLAB("minecraft:cobblestone_slab"),

    COBBLESTONE_WALL("minecraft:cobblestone_wall"),

    COCOA("minecraft:cocoa"),

    COLORED_TORCH_BLUE("minecraft:colored_torch_blue"),

    COLORED_TORCH_GREEN("minecraft:colored_torch_green"),

    COLORED_TORCH_PURPLE("minecraft:colored_torch_purple"),

    COLORED_TORCH_RED("minecraft:colored_torch_red"),

    COMMAND_BLOCK("minecraft:command_block"),

    COMPOSTER("minecraft:composter"),

    COMPOUND_CREATOR("minecraft:compound_creator"),

    CONDUIT("minecraft:conduit"),

    COPPER_BARS("minecraft:copper_bars"),

    COPPER_BLOCK("minecraft:copper_block"),

    COPPER_BULB("minecraft:copper_bulb"),

    COPPER_CHAIN("minecraft:copper_chain"),

    COPPER_CHEST("minecraft:copper_chest"),

    COPPER_DOOR("minecraft:copper_door"),

    COPPER_GOLEM_STATUE("minecraft:copper_golem_statue"),

    COPPER_GRATE("minecraft:copper_grate"),

    COPPER_LANTERN("minecraft:copper_lantern"),

    COPPER_ORE("minecraft:copper_ore"),

    COPPER_TORCH("minecraft:copper_torch"),

    COPPER_TRAPDOOR("minecraft:copper_trapdoor"),

    CORNFLOWER("minecraft:cornflower"),

    CRACKED_DEEPSLATE_BRICKS("minecraft:cracked_deepslate_bricks"),

    CRACKED_DEEPSLATE_TILES("minecraft:cracked_deepslate_tiles"),

    CRACKED_NETHER_BRICKS("minecraft:cracked_nether_bricks"),

    CRACKED_POLISHED_BLACKSTONE_BRICKS("minecraft:cracked_polished_blackstone_bricks"),

    CRACKED_STONE_BRICKS("minecraft:cracked_stone_bricks"),

    CRAFTER("minecraft:crafter"),

    CRAFTING_TABLE("minecraft:crafting_table"),

    CREAKING_HEART("minecraft:creaking_heart"),

    CREEPER_HEAD("minecraft:creeper_head"),

    CRIMSON_BUTTON("minecraft:crimson_button"),

    CRIMSON_DOOR("minecraft:crimson_door"),

    CRIMSON_DOUBLE_SLAB("minecraft:crimson_double_slab"),

    CRIMSON_FENCE("minecraft:crimson_fence"),

    CRIMSON_FENCE_GATE("minecraft:crimson_fence_gate"),

    CRIMSON_FUNGUS("minecraft:crimson_fungus"),

    CRIMSON_HANGING_SIGN("minecraft:crimson_hanging_sign"),

    CRIMSON_HYPHAE("minecraft:crimson_hyphae"),

    CRIMSON_NYLIUM("minecraft:crimson_nylium"),

    CRIMSON_PLANKS("minecraft:crimson_planks"),

    CRIMSON_PRESSURE_PLATE("minecraft:crimson_pressure_plate"),

    CRIMSON_ROOTS("minecraft:crimson_roots"),

    CRIMSON_SHELF("minecraft:crimson_shelf"),

    CRIMSON_SLAB("minecraft:crimson_slab"),

    CRIMSON_STAIRS("minecraft:crimson_stairs"),

    CRIMSON_STANDING_SIGN("minecraft:crimson_standing_sign"),

    CRIMSON_STEM("minecraft:crimson_stem"),

    CRIMSON_TRAPDOOR("minecraft:crimson_trapdoor"),

    CRIMSON_WALL_SIGN("minecraft:crimson_wall_sign"),

    CRYING_OBSIDIAN("minecraft:crying_obsidian"),

    CUT_COPPER("minecraft:cut_copper"),

    CUT_COPPER_SLAB("minecraft:cut_copper_slab"),

    CUT_COPPER_STAIRS("minecraft:cut_copper_stairs"),

    CUT_RED_SANDSTONE("minecraft:cut_red_sandstone"),

    CUT_RED_SANDSTONE_DOUBLE_SLAB("minecraft:cut_red_sandstone_double_slab"),

    CUT_RED_SANDSTONE_SLAB("minecraft:cut_red_sandstone_slab"),

    CUT_SANDSTONE("minecraft:cut_sandstone"),

    CUT_SANDSTONE_DOUBLE_SLAB("minecraft:cut_sandstone_double_slab"),

    CUT_SANDSTONE_SLAB("minecraft:cut_sandstone_slab"),

    CYAN_CANDLE("minecraft:cyan_candle"),

    CYAN_CANDLE_CAKE("minecraft:cyan_candle_cake"),

    CYAN_CARPET("minecraft:cyan_carpet"),

    CYAN_CONCRETE("minecraft:cyan_concrete"),

    CYAN_CONCRETE_DOUBLE_SLAB("minecraft:cyan_concrete_double_slab"),

    CYAN_CONCRETE_POWDER("minecraft:cyan_concrete_powder"),

    CYAN_CONCRETE_SLAB("minecraft:cyan_concrete_slab"),

    CYAN_CONCRETE_STAIRS("minecraft:cyan_concrete_stairs"),

    CYAN_GLAZED_TERRACOTTA("minecraft:cyan_glazed_terracotta"),

    CYAN_SHULKER_BOX("minecraft:cyan_shulker_box"),

    CYAN_STAINED_GLASS("minecraft:cyan_stained_glass"),

    CYAN_STAINED_GLASS_PANE("minecraft:cyan_stained_glass_pane"),

    CYAN_TERRACOTTA("minecraft:cyan_terracotta"),

    CYAN_WOOL("minecraft:cyan_wool"),

    CYAN_WOOL_DOUBLE_SLAB("minecraft:cyan_wool_double_slab"),

    CYAN_WOOL_SLAB("minecraft:cyan_wool_slab"),

    CYAN_WOOL_STAIRS("minecraft:cyan_wool_stairs"),

    DAMAGED_ANVIL("minecraft:damaged_anvil"),

    DANDELION("minecraft:dandelion"),

    DARK_OAK_BUTTON("minecraft:dark_oak_button"),

    DARK_OAK_DOOR("minecraft:dark_oak_door"),

    DARK_OAK_DOUBLE_SLAB("minecraft:dark_oak_double_slab"),

    DARK_OAK_FENCE("minecraft:dark_oak_fence"),

    DARK_OAK_FENCE_GATE("minecraft:dark_oak_fence_gate"),

    DARK_OAK_HANGING_SIGN("minecraft:dark_oak_hanging_sign"),

    DARK_OAK_LEAVES("minecraft:dark_oak_leaves"),

    DARK_OAK_LOG("minecraft:dark_oak_log"),

    DARK_OAK_PLANKS("minecraft:dark_oak_planks"),

    DARK_OAK_PRESSURE_PLATE("minecraft:dark_oak_pressure_plate"),

    DARK_OAK_SAPLING("minecraft:dark_oak_sapling"),

    DARK_OAK_SHELF("minecraft:dark_oak_shelf"),

    DARK_OAK_SLAB("minecraft:dark_oak_slab"),

    DARK_OAK_STAIRS("minecraft:dark_oak_stairs"),

    DARK_OAK_TRAPDOOR("minecraft:dark_oak_trapdoor"),

    DARK_OAK_WOOD("minecraft:dark_oak_wood"),

    DARK_PRISMARINE("minecraft:dark_prismarine"),

    DARK_PRISMARINE_DOUBLE_SLAB("minecraft:dark_prismarine_double_slab"),

    DARK_PRISMARINE_SLAB("minecraft:dark_prismarine_slab"),

    DARK_PRISMARINE_STAIRS("minecraft:dark_prismarine_stairs"),

    DARKOAK_STANDING_SIGN("minecraft:darkoak_standing_sign"),

    DARKOAK_WALL_SIGN("minecraft:darkoak_wall_sign"),

    DAYLIGHT_DETECTOR("minecraft:daylight_detector"),

    DAYLIGHT_DETECTOR_INVERTED("minecraft:daylight_detector_inverted"),

    DEAD_BRAIN_CORAL("minecraft:dead_brain_coral"),

    DEAD_BRAIN_CORAL_BLOCK("minecraft:dead_brain_coral_block"),

    DEAD_BRAIN_CORAL_FAN("minecraft:dead_brain_coral_fan"),

    DEAD_BRAIN_CORAL_WALL_FAN("minecraft:dead_brain_coral_wall_fan"),

    DEAD_BUBBLE_CORAL("minecraft:dead_bubble_coral"),

    DEAD_BUBBLE_CORAL_BLOCK("minecraft:dead_bubble_coral_block"),

    DEAD_BUBBLE_CORAL_FAN("minecraft:dead_bubble_coral_fan"),

    DEAD_BUBBLE_CORAL_WALL_FAN("minecraft:dead_bubble_coral_wall_fan"),

    DEAD_FIRE_CORAL("minecraft:dead_fire_coral"),

    DEAD_FIRE_CORAL_BLOCK("minecraft:dead_fire_coral_block"),

    DEAD_FIRE_CORAL_FAN("minecraft:dead_fire_coral_fan"),

    DEAD_FIRE_CORAL_WALL_FAN("minecraft:dead_fire_coral_wall_fan"),

    DEAD_HORN_CORAL("minecraft:dead_horn_coral"),

    DEAD_HORN_CORAL_BLOCK("minecraft:dead_horn_coral_block"),

    DEAD_HORN_CORAL_FAN("minecraft:dead_horn_coral_fan"),

    DEAD_HORN_CORAL_WALL_FAN("minecraft:dead_horn_coral_wall_fan"),

    DEAD_TUBE_CORAL("minecraft:dead_tube_coral"),

    DEAD_TUBE_CORAL_BLOCK("minecraft:dead_tube_coral_block"),

    DEAD_TUBE_CORAL_FAN("minecraft:dead_tube_coral_fan"),

    DEAD_TUBE_CORAL_WALL_FAN("minecraft:dead_tube_coral_wall_fan"),

    DEADBUSH("minecraft:deadbush"),

    DECORATED_POT("minecraft:decorated_pot"),

    DEEPSLATE("minecraft:deepslate"),

    DEEPSLATE_BRICK_DOUBLE_SLAB("minecraft:deepslate_brick_double_slab"),

    DEEPSLATE_BRICK_SLAB("minecraft:deepslate_brick_slab"),

    DEEPSLATE_BRICK_STAIRS("minecraft:deepslate_brick_stairs"),

    DEEPSLATE_BRICK_WALL("minecraft:deepslate_brick_wall"),

    DEEPSLATE_BRICKS("minecraft:deepslate_bricks"),

    DEEPSLATE_COAL_ORE("minecraft:deepslate_coal_ore"),

    DEEPSLATE_COPPER_ORE("minecraft:deepslate_copper_ore"),

    DEEPSLATE_DIAMOND_ORE("minecraft:deepslate_diamond_ore"),

    DEEPSLATE_EMERALD_ORE("minecraft:deepslate_emerald_ore"),

    DEEPSLATE_GOLD_ORE("minecraft:deepslate_gold_ore"),

    DEEPSLATE_IRON_ORE("minecraft:deepslate_iron_ore"),

    DEEPSLATE_LAPIS_ORE("minecraft:deepslate_lapis_ore"),

    DEEPSLATE_REDSTONE_ORE("minecraft:deepslate_redstone_ore"),

    DEEPSLATE_TILE_DOUBLE_SLAB("minecraft:deepslate_tile_double_slab"),

    DEEPSLATE_TILE_SLAB("minecraft:deepslate_tile_slab"),

    DEEPSLATE_TILE_STAIRS("minecraft:deepslate_tile_stairs"),

    DEEPSLATE_TILE_WALL("minecraft:deepslate_tile_wall"),

    DEEPSLATE_TILES("minecraft:deepslate_tiles"),

    DENY("minecraft:deny"),

    DEPRECATED_ANVIL("minecraft:deprecated_anvil"),

    DEPRECATED_PURPUR_BLOCK_1("minecraft:deprecated_purpur_block_1"),

    DEPRECATED_PURPUR_BLOCK_2("minecraft:deprecated_purpur_block_2"),

    DETECTOR_RAIL("minecraft:detector_rail"),

    DIAMOND_BLOCK("minecraft:diamond_block"),

    DIAMOND_ORE("minecraft:diamond_ore"),

    DIORITE("minecraft:diorite"),

    DIORITE_DOUBLE_SLAB("minecraft:diorite_double_slab"),

    DIORITE_SLAB("minecraft:diorite_slab"),

    DIORITE_STAIRS("minecraft:diorite_stairs"),

    DIORITE_WALL("minecraft:diorite_wall"),

    DIRT("minecraft:dirt"),

    DIRT_WITH_ROOTS("minecraft:dirt_with_roots"),

    DISC_PRESS("minecraft:disc_press"),

    DISPENSER("minecraft:dispenser"),

    DOUBLE_CUT_COPPER_SLAB("minecraft:double_cut_copper_slab"),

    DRAGON_EGG("minecraft:dragon_egg"),

    DRAGON_HEAD("minecraft:dragon_head"),

    DRIED_GHAST("minecraft:dried_ghast"),

    DRIED_KELP_BLOCK("minecraft:dried_kelp_block"),

    DRIPSTONE_BLOCK("minecraft:dripstone_block"),

    DROPPER("minecraft:dropper"),

    ELEMENT_0("minecraft:element_0"),

    ELEMENT_1("minecraft:element_1"),

    ELEMENT_10("minecraft:element_10"),

    ELEMENT_100("minecraft:element_100"),

    ELEMENT_101("minecraft:element_101"),

    ELEMENT_102("minecraft:element_102"),

    ELEMENT_103("minecraft:element_103"),

    ELEMENT_104("minecraft:element_104"),

    ELEMENT_105("minecraft:element_105"),

    ELEMENT_106("minecraft:element_106"),

    ELEMENT_107("minecraft:element_107"),

    ELEMENT_108("minecraft:element_108"),

    ELEMENT_109("minecraft:element_109"),

    ELEMENT_11("minecraft:element_11"),

    ELEMENT_110("minecraft:element_110"),

    ELEMENT_111("minecraft:element_111"),

    ELEMENT_112("minecraft:element_112"),

    ELEMENT_113("minecraft:element_113"),

    ELEMENT_114("minecraft:element_114"),

    ELEMENT_115("minecraft:element_115"),

    ELEMENT_116("minecraft:element_116"),

    ELEMENT_117("minecraft:element_117"),

    ELEMENT_118("minecraft:element_118"),

    ELEMENT_12("minecraft:element_12"),

    ELEMENT_13("minecraft:element_13"),

    ELEMENT_14("minecraft:element_14"),

    ELEMENT_15("minecraft:element_15"),

    ELEMENT_16("minecraft:element_16"),

    ELEMENT_17("minecraft:element_17"),

    ELEMENT_18("minecraft:element_18"),

    ELEMENT_19("minecraft:element_19"),

    ELEMENT_2("minecraft:element_2"),

    ELEMENT_20("minecraft:element_20"),

    ELEMENT_21("minecraft:element_21"),

    ELEMENT_22("minecraft:element_22"),

    ELEMENT_23("minecraft:element_23"),

    ELEMENT_24("minecraft:element_24"),

    ELEMENT_25("minecraft:element_25"),

    ELEMENT_26("minecraft:element_26"),

    ELEMENT_27("minecraft:element_27"),

    ELEMENT_28("minecraft:element_28"),

    ELEMENT_29("minecraft:element_29"),

    ELEMENT_3("minecraft:element_3"),

    ELEMENT_30("minecraft:element_30"),

    ELEMENT_31("minecraft:element_31"),

    ELEMENT_32("minecraft:element_32"),

    ELEMENT_33("minecraft:element_33"),

    ELEMENT_34("minecraft:element_34"),

    ELEMENT_35("minecraft:element_35"),

    ELEMENT_36("minecraft:element_36"),

    ELEMENT_37("minecraft:element_37"),

    ELEMENT_38("minecraft:element_38"),

    ELEMENT_39("minecraft:element_39"),

    ELEMENT_4("minecraft:element_4"),

    ELEMENT_40("minecraft:element_40"),

    ELEMENT_41("minecraft:element_41"),

    ELEMENT_42("minecraft:element_42"),

    ELEMENT_43("minecraft:element_43"),

    ELEMENT_44("minecraft:element_44"),

    ELEMENT_45("minecraft:element_45"),

    ELEMENT_46("minecraft:element_46"),

    ELEMENT_47("minecraft:element_47"),

    ELEMENT_48("minecraft:element_48"),

    ELEMENT_49("minecraft:element_49"),

    ELEMENT_5("minecraft:element_5"),

    ELEMENT_50("minecraft:element_50"),

    ELEMENT_51("minecraft:element_51"),

    ELEMENT_52("minecraft:element_52"),

    ELEMENT_53("minecraft:element_53"),

    ELEMENT_54("minecraft:element_54"),

    ELEMENT_55("minecraft:element_55"),

    ELEMENT_56("minecraft:element_56"),

    ELEMENT_57("minecraft:element_57"),

    ELEMENT_58("minecraft:element_58"),

    ELEMENT_59("minecraft:element_59"),

    ELEMENT_6("minecraft:element_6"),

    ELEMENT_60("minecraft:element_60"),

    ELEMENT_61("minecraft:element_61"),

    ELEMENT_62("minecraft:element_62"),

    ELEMENT_63("minecraft:element_63"),

    ELEMENT_64("minecraft:element_64"),

    ELEMENT_65("minecraft:element_65"),

    ELEMENT_66("minecraft:element_66"),

    ELEMENT_67("minecraft:element_67"),

    ELEMENT_68("minecraft:element_68"),

    ELEMENT_69("minecraft:element_69"),

    ELEMENT_7("minecraft:element_7"),

    ELEMENT_70("minecraft:element_70"),

    ELEMENT_71("minecraft:element_71"),

    ELEMENT_72("minecraft:element_72"),

    ELEMENT_73("minecraft:element_73"),

    ELEMENT_74("minecraft:element_74"),

    ELEMENT_75("minecraft:element_75"),

    ELEMENT_76("minecraft:element_76"),

    ELEMENT_77("minecraft:element_77"),

    ELEMENT_78("minecraft:element_78"),

    ELEMENT_79("minecraft:element_79"),

    ELEMENT_8("minecraft:element_8"),

    ELEMENT_80("minecraft:element_80"),

    ELEMENT_81("minecraft:element_81"),

    ELEMENT_82("minecraft:element_82"),

    ELEMENT_83("minecraft:element_83"),

    ELEMENT_84("minecraft:element_84"),

    ELEMENT_85("minecraft:element_85"),

    ELEMENT_86("minecraft:element_86"),

    ELEMENT_87("minecraft:element_87"),

    ELEMENT_88("minecraft:element_88"),

    ELEMENT_89("minecraft:element_89"),

    ELEMENT_9("minecraft:element_9"),

    ELEMENT_90("minecraft:element_90"),

    ELEMENT_91("minecraft:element_91"),

    ELEMENT_92("minecraft:element_92"),

    ELEMENT_93("minecraft:element_93"),

    ELEMENT_94("minecraft:element_94"),

    ELEMENT_95("minecraft:element_95"),

    ELEMENT_96("minecraft:element_96"),

    ELEMENT_97("minecraft:element_97"),

    ELEMENT_98("minecraft:element_98"),

    ELEMENT_99("minecraft:element_99"),

    ELEMENT_CONSTRUCTOR("minecraft:element_constructor"),

    EMERALD_BLOCK("minecraft:emerald_block"),

    EMERALD_ORE("minecraft:emerald_ore"),

    ENCHANTING_TABLE("minecraft:enchanting_table"),

    END_BRICK_STAIRS("minecraft:end_brick_stairs"),

    END_BRICKS("minecraft:end_bricks"),

    END_GATEWAY("minecraft:end_gateway"),

    END_PORTAL("minecraft:end_portal"),

    END_PORTAL_FRAME("minecraft:end_portal_frame"),

    END_ROD("minecraft:end_rod"),

    END_STONE("minecraft:end_stone"),

    END_STONE_BRICK_DOUBLE_SLAB("minecraft:end_stone_brick_double_slab"),

    END_STONE_BRICK_SLAB("minecraft:end_stone_brick_slab"),

    END_STONE_BRICK_WALL("minecraft:end_stone_brick_wall"),

    ENDER_CHEST("minecraft:ender_chest"),

    EXPOSED_CHISELED_COPPER("minecraft:exposed_chiseled_copper"),

    EXPOSED_COPPER("minecraft:exposed_copper"),

    EXPOSED_COPPER_BARS("minecraft:exposed_copper_bars"),

    EXPOSED_COPPER_BULB("minecraft:exposed_copper_bulb"),

    EXPOSED_COPPER_CHAIN("minecraft:exposed_copper_chain"),

    EXPOSED_COPPER_CHEST("minecraft:exposed_copper_chest"),

    EXPOSED_COPPER_DOOR("minecraft:exposed_copper_door"),

    EXPOSED_COPPER_GOLEM_STATUE("minecraft:exposed_copper_golem_statue"),

    EXPOSED_COPPER_GRATE("minecraft:exposed_copper_grate"),

    EXPOSED_COPPER_LANTERN("minecraft:exposed_copper_lantern"),

    EXPOSED_COPPER_TRAPDOOR("minecraft:exposed_copper_trapdoor"),

    EXPOSED_CUT_COPPER("minecraft:exposed_cut_copper"),

    EXPOSED_CUT_COPPER_SLAB("minecraft:exposed_cut_copper_slab"),

    EXPOSED_CUT_COPPER_STAIRS("minecraft:exposed_cut_copper_stairs"),

    EXPOSED_DOUBLE_CUT_COPPER_SLAB("minecraft:exposed_double_cut_copper_slab"),

    EXPOSED_LIGHTNING_ROD("minecraft:exposed_lightning_rod"),

    FARMLAND("minecraft:farmland"),

    FENCE_GATE("minecraft:fence_gate"),

    FERN("minecraft:fern"),

    FIRE("minecraft:fire"),

    FIRE_CORAL("minecraft:fire_coral"),

    FIRE_CORAL_BLOCK("minecraft:fire_coral_block"),

    FIRE_CORAL_FAN("minecraft:fire_coral_fan"),

    FIRE_CORAL_WALL_FAN("minecraft:fire_coral_wall_fan"),

    FIREFLY_BUSH("minecraft:firefly_bush"),

    FLETCHING_TABLE("minecraft:fletching_table"),

    FLOWER_POT("minecraft:flower_pot"),

    FLOWERING_AZALEA("minecraft:flowering_azalea"),

    FLOWING_LAVA("minecraft:flowing_lava"),

    FLOWING_WATER("minecraft:flowing_water"),

    FRAME("minecraft:frame"),

    FROG_SPAWN("minecraft:frog_spawn"),

    FROSTED_ICE("minecraft:frosted_ice"),

    FURNACE("minecraft:furnace"),

    GILDED_BLACKSTONE("minecraft:gilded_blackstone"),

    GLASS("minecraft:glass"),

    GLASS_PANE("minecraft:glass_pane"),

    GLOW_FRAME("minecraft:glow_frame"),

    GLOW_LICHEN("minecraft:glow_lichen"),

    GLOWINGOBSIDIAN("minecraft:glowingobsidian"),

    GLOWSTONE("minecraft:glowstone"),

    GOLD_BLOCK("minecraft:gold_block"),

    GOLD_ORE("minecraft:gold_ore"),

    GOLDEN_DANDELION("minecraft:golden_dandelion"),

    GOLDEN_RAIL("minecraft:golden_rail"),

    GRANITE("minecraft:granite"),

    GRANITE_DOUBLE_SLAB("minecraft:granite_double_slab"),

    GRANITE_SLAB("minecraft:granite_slab"),

    GRANITE_STAIRS("minecraft:granite_stairs"),

    GRANITE_WALL("minecraft:granite_wall"),

    GRASS_BLOCK("minecraft:grass_block"),

    GRASS_PATH("minecraft:grass_path"),

    GRAVEL("minecraft:gravel"),

    GRAY_CANDLE("minecraft:gray_candle"),

    GRAY_CANDLE_CAKE("minecraft:gray_candle_cake"),

    GRAY_CARPET("minecraft:gray_carpet"),

    GRAY_CONCRETE("minecraft:gray_concrete"),

    GRAY_CONCRETE_DOUBLE_SLAB("minecraft:gray_concrete_double_slab"),

    GRAY_CONCRETE_POWDER("minecraft:gray_concrete_powder"),

    GRAY_CONCRETE_SLAB("minecraft:gray_concrete_slab"),

    GRAY_CONCRETE_STAIRS("minecraft:gray_concrete_stairs"),

    GRAY_GLAZED_TERRACOTTA("minecraft:gray_glazed_terracotta"),

    GRAY_SHULKER_BOX("minecraft:gray_shulker_box"),

    GRAY_STAINED_GLASS("minecraft:gray_stained_glass"),

    GRAY_STAINED_GLASS_PANE("minecraft:gray_stained_glass_pane"),

    GRAY_TERRACOTTA("minecraft:gray_terracotta"),

    GRAY_WOOL("minecraft:gray_wool"),

    GRAY_WOOL_DOUBLE_SLAB("minecraft:gray_wool_double_slab"),

    GRAY_WOOL_SLAB("minecraft:gray_wool_slab"),

    GRAY_WOOL_STAIRS("minecraft:gray_wool_stairs"),

    GREEN_CANDLE("minecraft:green_candle"),

    GREEN_CANDLE_CAKE("minecraft:green_candle_cake"),

    GREEN_CARPET("minecraft:green_carpet"),

    GREEN_CONCRETE("minecraft:green_concrete"),

    GREEN_CONCRETE_DOUBLE_SLAB("minecraft:green_concrete_double_slab"),

    GREEN_CONCRETE_POWDER("minecraft:green_concrete_powder"),

    GREEN_CONCRETE_SLAB("minecraft:green_concrete_slab"),

    GREEN_CONCRETE_STAIRS("minecraft:green_concrete_stairs"),

    GREEN_GLAZED_TERRACOTTA("minecraft:green_glazed_terracotta"),

    GREEN_SHULKER_BOX("minecraft:green_shulker_box"),

    GREEN_STAINED_GLASS("minecraft:green_stained_glass"),

    GREEN_STAINED_GLASS_PANE("minecraft:green_stained_glass_pane"),

    GREEN_TERRACOTTA("minecraft:green_terracotta"),

    GREEN_WOOL("minecraft:green_wool"),

    GREEN_WOOL_DOUBLE_SLAB("minecraft:green_wool_double_slab"),

    GREEN_WOOL_SLAB("minecraft:green_wool_slab"),

    GREEN_WOOL_STAIRS("minecraft:green_wool_stairs"),

    GRINDSTONE("minecraft:grindstone"),

    HANGING_ROOTS("minecraft:hanging_roots"),

    HARD_BLACK_STAINED_GLASS("minecraft:hard_black_stained_glass"),

    HARD_BLACK_STAINED_GLASS_PANE("minecraft:hard_black_stained_glass_pane"),

    HARD_BLUE_STAINED_GLASS("minecraft:hard_blue_stained_glass"),

    HARD_BLUE_STAINED_GLASS_PANE("minecraft:hard_blue_stained_glass_pane"),

    HARD_BROWN_STAINED_GLASS("minecraft:hard_brown_stained_glass"),

    HARD_BROWN_STAINED_GLASS_PANE("minecraft:hard_brown_stained_glass_pane"),

    HARD_CYAN_STAINED_GLASS("minecraft:hard_cyan_stained_glass"),

    HARD_CYAN_STAINED_GLASS_PANE("minecraft:hard_cyan_stained_glass_pane"),

    HARD_GLASS("minecraft:hard_glass"),

    HARD_GLASS_PANE("minecraft:hard_glass_pane"),

    HARD_GRAY_STAINED_GLASS("minecraft:hard_gray_stained_glass"),

    HARD_GRAY_STAINED_GLASS_PANE("minecraft:hard_gray_stained_glass_pane"),

    HARD_GREEN_STAINED_GLASS("minecraft:hard_green_stained_glass"),

    HARD_GREEN_STAINED_GLASS_PANE("minecraft:hard_green_stained_glass_pane"),

    HARD_LIGHT_BLUE_STAINED_GLASS("minecraft:hard_light_blue_stained_glass"),

    HARD_LIGHT_BLUE_STAINED_GLASS_PANE("minecraft:hard_light_blue_stained_glass_pane"),

    HARD_LIGHT_GRAY_STAINED_GLASS("minecraft:hard_light_gray_stained_glass"),

    HARD_LIGHT_GRAY_STAINED_GLASS_PANE("minecraft:hard_light_gray_stained_glass_pane"),

    HARD_LIME_STAINED_GLASS("minecraft:hard_lime_stained_glass"),

    HARD_LIME_STAINED_GLASS_PANE("minecraft:hard_lime_stained_glass_pane"),

    HARD_MAGENTA_STAINED_GLASS("minecraft:hard_magenta_stained_glass"),

    HARD_MAGENTA_STAINED_GLASS_PANE("minecraft:hard_magenta_stained_glass_pane"),

    HARD_ORANGE_STAINED_GLASS("minecraft:hard_orange_stained_glass"),

    HARD_ORANGE_STAINED_GLASS_PANE("minecraft:hard_orange_stained_glass_pane"),

    HARD_PINK_STAINED_GLASS("minecraft:hard_pink_stained_glass"),

    HARD_PINK_STAINED_GLASS_PANE("minecraft:hard_pink_stained_glass_pane"),

    HARD_PURPLE_STAINED_GLASS("minecraft:hard_purple_stained_glass"),

    HARD_PURPLE_STAINED_GLASS_PANE("minecraft:hard_purple_stained_glass_pane"),

    HARD_RED_STAINED_GLASS("minecraft:hard_red_stained_glass"),

    HARD_RED_STAINED_GLASS_PANE("minecraft:hard_red_stained_glass_pane"),

    HARD_WHITE_STAINED_GLASS("minecraft:hard_white_stained_glass"),

    HARD_WHITE_STAINED_GLASS_PANE("minecraft:hard_white_stained_glass_pane"),

    HARD_YELLOW_STAINED_GLASS("minecraft:hard_yellow_stained_glass"),

    HARD_YELLOW_STAINED_GLASS_PANE("minecraft:hard_yellow_stained_glass_pane"),

    HARDENED_CLAY("minecraft:hardened_clay"),

    HAY_BLOCK("minecraft:hay_block"),

    HEAVY_CORE("minecraft:heavy_core"),

    HEAVY_WEIGHTED_PRESSURE_PLATE("minecraft:heavy_weighted_pressure_plate"),

    HONEY_BLOCK("minecraft:honey_block"),

    HONEYCOMB_BLOCK("minecraft:honeycomb_block"),

    HOPPER("minecraft:hopper"),

    HORN_CORAL("minecraft:horn_coral"),

    HORN_CORAL_BLOCK("minecraft:horn_coral_block"),

    HORN_CORAL_FAN("minecraft:horn_coral_fan"),

    HORN_CORAL_WALL_FAN("minecraft:horn_coral_wall_fan"),

    ICE("minecraft:ice"),

    ICE_CRYSTAL("minecraft:ice_crystal"),

    ICICLE("minecraft:icicle"),

    INFESTED_CHISELED_STONE_BRICKS("minecraft:infested_chiseled_stone_bricks"),

    INFESTED_COBBLESTONE("minecraft:infested_cobblestone"),

    INFESTED_CRACKED_STONE_BRICKS("minecraft:infested_cracked_stone_bricks"),

    INFESTED_DEEPSLATE("minecraft:infested_deepslate"),

    INFESTED_MOSSY_STONE_BRICKS("minecraft:infested_mossy_stone_bricks"),

    INFESTED_STONE("minecraft:infested_stone"),

    INFESTED_STONE_BRICKS("minecraft:infested_stone_bricks"),

    INFO_UPDATE("minecraft:info_update"),

    INFO_UPDATE2("minecraft:info_update2"),

    INVISIBLE_BEDROCK("minecraft:invisible_bedrock"),

    IRON_BARS("minecraft:iron_bars"),

    IRON_BLOCK("minecraft:iron_block"),

    IRON_CHAIN("minecraft:iron_chain"),

    IRON_DOOR("minecraft:iron_door"),

    IRON_ORE("minecraft:iron_ore"),

    IRON_TRAPDOOR("minecraft:iron_trapdoor"),

    JIGSAW("minecraft:jigsaw"),

    JUKEBOX("minecraft:jukebox"),

    JUNGLE_BUTTON("minecraft:jungle_button"),

    JUNGLE_DOOR("minecraft:jungle_door"),

    JUNGLE_DOUBLE_SLAB("minecraft:jungle_double_slab"),

    JUNGLE_FENCE("minecraft:jungle_fence"),

    JUNGLE_FENCE_GATE("minecraft:jungle_fence_gate"),

    JUNGLE_HANGING_SIGN("minecraft:jungle_hanging_sign"),

    JUNGLE_LEAVES("minecraft:jungle_leaves"),

    JUNGLE_LOG("minecraft:jungle_log"),

    JUNGLE_PLANKS("minecraft:jungle_planks"),

    JUNGLE_PRESSURE_PLATE("minecraft:jungle_pressure_plate"),

    JUNGLE_SAPLING("minecraft:jungle_sapling"),

    JUNGLE_SHELF("minecraft:jungle_shelf"),

    JUNGLE_SLAB("minecraft:jungle_slab"),

    JUNGLE_STAIRS("minecraft:jungle_stairs"),

    JUNGLE_STANDING_SIGN("minecraft:jungle_standing_sign"),

    JUNGLE_TRAPDOOR("minecraft:jungle_trapdoor"),

    JUNGLE_WALL_SIGN("minecraft:jungle_wall_sign"),

    JUNGLE_WOOD("minecraft:jungle_wood"),

    KELP("minecraft:kelp"),

    LAB_TABLE("minecraft:lab_table"),

    LADDER("minecraft:ladder"),

    LANTERN("minecraft:lantern"),

    LAPIS_BLOCK("minecraft:lapis_block"),

    LAPIS_ORE("minecraft:lapis_ore"),

    LARGE_AMETHYST_BUD("minecraft:large_amethyst_bud"),

    LARGE_FERN("minecraft:large_fern"),

    LAVA("minecraft:lava"),

    LEAF_LITTER("minecraft:leaf_litter"),

    LECTERN("minecraft:lectern"),

    LEVER("minecraft:lever"),

    LIGHT_BLOCK_0("minecraft:light_block_0"),

    LIGHT_BLOCK_1("minecraft:light_block_1"),

    LIGHT_BLOCK_10("minecraft:light_block_10"),

    LIGHT_BLOCK_11("minecraft:light_block_11"),

    LIGHT_BLOCK_12("minecraft:light_block_12"),

    LIGHT_BLOCK_13("minecraft:light_block_13"),

    LIGHT_BLOCK_14("minecraft:light_block_14"),

    LIGHT_BLOCK_15("minecraft:light_block_15"),

    LIGHT_BLOCK_2("minecraft:light_block_2"),

    LIGHT_BLOCK_3("minecraft:light_block_3"),

    LIGHT_BLOCK_4("minecraft:light_block_4"),

    LIGHT_BLOCK_5("minecraft:light_block_5"),

    LIGHT_BLOCK_6("minecraft:light_block_6"),

    LIGHT_BLOCK_7("minecraft:light_block_7"),

    LIGHT_BLOCK_8("minecraft:light_block_8"),

    LIGHT_BLOCK_9("minecraft:light_block_9"),

    LIGHT_BLUE_CANDLE("minecraft:light_blue_candle"),

    LIGHT_BLUE_CANDLE_CAKE("minecraft:light_blue_candle_cake"),

    LIGHT_BLUE_CARPET("minecraft:light_blue_carpet"),

    LIGHT_BLUE_CONCRETE("minecraft:light_blue_concrete"),

    LIGHT_BLUE_CONCRETE_DOUBLE_SLAB("minecraft:light_blue_concrete_double_slab"),

    LIGHT_BLUE_CONCRETE_POWDER("minecraft:light_blue_concrete_powder"),

    LIGHT_BLUE_CONCRETE_SLAB("minecraft:light_blue_concrete_slab"),

    LIGHT_BLUE_CONCRETE_STAIRS("minecraft:light_blue_concrete_stairs"),

    LIGHT_BLUE_GLAZED_TERRACOTTA("minecraft:light_blue_glazed_terracotta"),

    LIGHT_BLUE_SHULKER_BOX("minecraft:light_blue_shulker_box"),

    LIGHT_BLUE_STAINED_GLASS("minecraft:light_blue_stained_glass"),

    LIGHT_BLUE_STAINED_GLASS_PANE("minecraft:light_blue_stained_glass_pane"),

    LIGHT_BLUE_TERRACOTTA("minecraft:light_blue_terracotta"),

    LIGHT_BLUE_WOOL("minecraft:light_blue_wool"),

    LIGHT_BLUE_WOOL_DOUBLE_SLAB("minecraft:light_blue_wool_double_slab"),

    LIGHT_BLUE_WOOL_SLAB("minecraft:light_blue_wool_slab"),

    LIGHT_BLUE_WOOL_STAIRS("minecraft:light_blue_wool_stairs"),

    LIGHT_GRAY_CANDLE("minecraft:light_gray_candle"),

    LIGHT_GRAY_CANDLE_CAKE("minecraft:light_gray_candle_cake"),

    LIGHT_GRAY_CARPET("minecraft:light_gray_carpet"),

    LIGHT_GRAY_CONCRETE("minecraft:light_gray_concrete"),

    LIGHT_GRAY_CONCRETE_DOUBLE_SLAB("minecraft:light_gray_concrete_double_slab"),

    LIGHT_GRAY_CONCRETE_POWDER("minecraft:light_gray_concrete_powder"),

    LIGHT_GRAY_CONCRETE_SLAB("minecraft:light_gray_concrete_slab"),

    LIGHT_GRAY_CONCRETE_STAIRS("minecraft:light_gray_concrete_stairs"),

    LIGHT_GRAY_SHULKER_BOX("minecraft:light_gray_shulker_box"),

    LIGHT_GRAY_STAINED_GLASS("minecraft:light_gray_stained_glass"),

    LIGHT_GRAY_STAINED_GLASS_PANE("minecraft:light_gray_stained_glass_pane"),

    LIGHT_GRAY_TERRACOTTA("minecraft:light_gray_terracotta"),

    LIGHT_GRAY_WOOL("minecraft:light_gray_wool"),

    LIGHT_GRAY_WOOL_DOUBLE_SLAB("minecraft:light_gray_wool_double_slab"),

    LIGHT_GRAY_WOOL_SLAB("minecraft:light_gray_wool_slab"),

    LIGHT_GRAY_WOOL_STAIRS("minecraft:light_gray_wool_stairs"),

    LIGHT_WEIGHTED_PRESSURE_PLATE("minecraft:light_weighted_pressure_plate"),

    LIGHTNING_ROD("minecraft:lightning_rod"),

    LILAC("minecraft:lilac"),

    LILY_OF_THE_VALLEY("minecraft:lily_of_the_valley"),

    LIME_CANDLE("minecraft:lime_candle"),

    LIME_CANDLE_CAKE("minecraft:lime_candle_cake"),

    LIME_CARPET("minecraft:lime_carpet"),

    LIME_CONCRETE("minecraft:lime_concrete"),

    LIME_CONCRETE_DOUBLE_SLAB("minecraft:lime_concrete_double_slab"),

    LIME_CONCRETE_POWDER("minecraft:lime_concrete_powder"),

    LIME_CONCRETE_SLAB("minecraft:lime_concrete_slab"),

    LIME_CONCRETE_STAIRS("minecraft:lime_concrete_stairs"),

    LIME_GLAZED_TERRACOTTA("minecraft:lime_glazed_terracotta"),

    LIME_SHULKER_BOX("minecraft:lime_shulker_box"),

    LIME_STAINED_GLASS("minecraft:lime_stained_glass"),

    LIME_STAINED_GLASS_PANE("minecraft:lime_stained_glass_pane"),

    LIME_TERRACOTTA("minecraft:lime_terracotta"),

    LIME_WOOL("minecraft:lime_wool"),

    LIME_WOOL_DOUBLE_SLAB("minecraft:lime_wool_double_slab"),

    LIME_WOOL_SLAB("minecraft:lime_wool_slab"),

    LIME_WOOL_STAIRS("minecraft:lime_wool_stairs"),

    LIT_BLAST_FURNACE("minecraft:lit_blast_furnace"),

    LIT_DEEPSLATE_REDSTONE_ORE("minecraft:lit_deepslate_redstone_ore"),

    LIT_FURNACE("minecraft:lit_furnace"),

    LIT_PUMPKIN("minecraft:lit_pumpkin"),

    LIT_REDSTONE_LAMP("minecraft:lit_redstone_lamp"),

    LIT_REDSTONE_ORE("minecraft:lit_redstone_ore"),

    LIT_SMOKER("minecraft:lit_smoker"),

    LODESTONE("minecraft:lodestone"),

    LOOM("minecraft:loom"),

    MAGENTA_CANDLE("minecraft:magenta_candle"),

    MAGENTA_CANDLE_CAKE("minecraft:magenta_candle_cake"),

    MAGENTA_CARPET("minecraft:magenta_carpet"),

    MAGENTA_CONCRETE("minecraft:magenta_concrete"),

    MAGENTA_CONCRETE_DOUBLE_SLAB("minecraft:magenta_concrete_double_slab"),

    MAGENTA_CONCRETE_POWDER("minecraft:magenta_concrete_powder"),

    MAGENTA_CONCRETE_SLAB("minecraft:magenta_concrete_slab"),

    MAGENTA_CONCRETE_STAIRS("minecraft:magenta_concrete_stairs"),

    MAGENTA_GLAZED_TERRACOTTA("minecraft:magenta_glazed_terracotta"),

    MAGENTA_SHULKER_BOX("minecraft:magenta_shulker_box"),

    MAGENTA_STAINED_GLASS("minecraft:magenta_stained_glass"),

    MAGENTA_STAINED_GLASS_PANE("minecraft:magenta_stained_glass_pane"),

    MAGENTA_TERRACOTTA("minecraft:magenta_terracotta"),

    MAGENTA_WOOL("minecraft:magenta_wool"),

    MAGENTA_WOOL_DOUBLE_SLAB("minecraft:magenta_wool_double_slab"),

    MAGENTA_WOOL_SLAB("minecraft:magenta_wool_slab"),

    MAGENTA_WOOL_STAIRS("minecraft:magenta_wool_stairs"),

    MAGMA("minecraft:magma"),

    MANGROVE_BUTTON("minecraft:mangrove_button"),

    MANGROVE_DOOR("minecraft:mangrove_door"),

    MANGROVE_DOUBLE_SLAB("minecraft:mangrove_double_slab"),

    MANGROVE_FENCE("minecraft:mangrove_fence"),

    MANGROVE_FENCE_GATE("minecraft:mangrove_fence_gate"),

    MANGROVE_HANGING_SIGN("minecraft:mangrove_hanging_sign"),

    MANGROVE_LEAVES("minecraft:mangrove_leaves"),

    MANGROVE_LOG("minecraft:mangrove_log"),

    MANGROVE_PLANKS("minecraft:mangrove_planks"),

    MANGROVE_PRESSURE_PLATE("minecraft:mangrove_pressure_plate"),

    MANGROVE_PROPAGULE("minecraft:mangrove_propagule"),

    MANGROVE_ROOTS("minecraft:mangrove_roots"),

    MANGROVE_SHELF("minecraft:mangrove_shelf"),

    MANGROVE_SLAB("minecraft:mangrove_slab"),

    MANGROVE_STAIRS("minecraft:mangrove_stairs"),

    MANGROVE_STANDING_SIGN("minecraft:mangrove_standing_sign"),

    MANGROVE_TRAPDOOR("minecraft:mangrove_trapdoor"),

    MANGROVE_WALL_SIGN("minecraft:mangrove_wall_sign"),

    MANGROVE_WOOD("minecraft:mangrove_wood"),

    MATERIAL_REDUCER("minecraft:material_reducer"),

    MEDIUM_AMETHYST_BUD("minecraft:medium_amethyst_bud"),

    MELON_BLOCK("minecraft:melon_block"),

    MELON_STEM("minecraft:melon_stem"),

    MOB_SPAWNER("minecraft:mob_spawner"),

    MOSS_BLOCK("minecraft:moss_block"),

    MOSS_CARPET("minecraft:moss_carpet"),

    MOSSY_COBBLESTONE("minecraft:mossy_cobblestone"),

    MOSSY_COBBLESTONE_DOUBLE_SLAB("minecraft:mossy_cobblestone_double_slab"),

    MOSSY_COBBLESTONE_SLAB("minecraft:mossy_cobblestone_slab"),

    MOSSY_COBBLESTONE_STAIRS("minecraft:mossy_cobblestone_stairs"),

    MOSSY_COBBLESTONE_WALL("minecraft:mossy_cobblestone_wall"),

    MOSSY_STONE_BRICK_DOUBLE_SLAB("minecraft:mossy_stone_brick_double_slab"),

    MOSSY_STONE_BRICK_SLAB("minecraft:mossy_stone_brick_slab"),

    MOSSY_STONE_BRICK_STAIRS("minecraft:mossy_stone_brick_stairs"),

    MOSSY_STONE_BRICK_WALL("minecraft:mossy_stone_brick_wall"),

    MOSSY_STONE_BRICKS("minecraft:mossy_stone_bricks"),

    MOVING_BLOCK("minecraft:moving_block"),

    MUD("minecraft:mud"),

    MUD_BRICK_DOUBLE_SLAB("minecraft:mud_brick_double_slab"),

    MUD_BRICK_SLAB("minecraft:mud_brick_slab"),

    MUD_BRICK_STAIRS("minecraft:mud_brick_stairs"),

    MUD_BRICK_WALL("minecraft:mud_brick_wall"),

    MUD_BRICKS("minecraft:mud_bricks"),

    MUDDY_MANGROVE_ROOTS("minecraft:muddy_mangrove_roots"),

    MUSHROOM_STEM("minecraft:mushroom_stem"),

    MYCELIUM("minecraft:mycelium"),

    NETHER_BRICK("minecraft:nether_brick"),

    NETHER_BRICK_DOUBLE_SLAB("minecraft:nether_brick_double_slab"),

    NETHER_BRICK_FENCE("minecraft:nether_brick_fence"),

    NETHER_BRICK_SLAB("minecraft:nether_brick_slab"),

    NETHER_BRICK_STAIRS("minecraft:nether_brick_stairs"),

    NETHER_BRICK_WALL("minecraft:nether_brick_wall"),

    NETHER_GOLD_ORE("minecraft:nether_gold_ore"),

    NETHER_SPROUTS("minecraft:nether_sprouts"),

    NETHER_WART("minecraft:nether_wart"),

    NETHER_WART_BLOCK("minecraft:nether_wart_block"),

    NETHERITE_BLOCK("minecraft:netherite_block"),

    NETHERRACK("minecraft:netherrack"),

    NETHERREACTOR("minecraft:netherreactor"),

    NORMAL_STONE_DOUBLE_SLAB("minecraft:normal_stone_double_slab"),

    NORMAL_STONE_SLAB("minecraft:normal_stone_slab"),

    NORMAL_STONE_STAIRS("minecraft:normal_stone_stairs"),

    NOTEBLOCK("minecraft:noteblock"),

    OAK_DOUBLE_SLAB("minecraft:oak_double_slab"),

    OAK_FENCE("minecraft:oak_fence"),

    OAK_HANGING_SIGN("minecraft:oak_hanging_sign"),

    OAK_LEAVES("minecraft:oak_leaves"),

    OAK_LOG("minecraft:oak_log"),

    OAK_PLANKS("minecraft:oak_planks"),

    OAK_SAPLING("minecraft:oak_sapling"),

    OAK_SHELF("minecraft:oak_shelf"),

    OAK_SLAB("minecraft:oak_slab"),

    OAK_STAIRS("minecraft:oak_stairs"),

    OAK_WOOD("minecraft:oak_wood"),

    OBSERVER("minecraft:observer"),

    OBSIDIAN("minecraft:obsidian"),

    OCHRE_FROGLIGHT("minecraft:ochre_froglight"),

    OPEN_EYEBLOSSOM("minecraft:open_eyeblossom"),

    ORANGE_CANDLE("minecraft:orange_candle"),

    ORANGE_CANDLE_CAKE("minecraft:orange_candle_cake"),

    ORANGE_CARPET("minecraft:orange_carpet"),

    ORANGE_CONCRETE("minecraft:orange_concrete"),

    ORANGE_CONCRETE_DOUBLE_SLAB("minecraft:orange_concrete_double_slab"),

    ORANGE_CONCRETE_POWDER("minecraft:orange_concrete_powder"),

    ORANGE_CONCRETE_SLAB("minecraft:orange_concrete_slab"),

    ORANGE_CONCRETE_STAIRS("minecraft:orange_concrete_stairs"),

    ORANGE_GLAZED_TERRACOTTA("minecraft:orange_glazed_terracotta"),

    ORANGE_POPLAR_LEAVES("minecraft:orange_poplar_leaves"),

    ORANGE_SHULKER_BOX("minecraft:orange_shulker_box"),

    ORANGE_STAINED_GLASS("minecraft:orange_stained_glass"),

    ORANGE_STAINED_GLASS_PANE("minecraft:orange_stained_glass_pane"),

    ORANGE_TERRACOTTA("minecraft:orange_terracotta"),

    ORANGE_TULIP("minecraft:orange_tulip"),

    ORANGE_WOOL("minecraft:orange_wool"),

    ORANGE_WOOL_DOUBLE_SLAB("minecraft:orange_wool_double_slab"),

    ORANGE_WOOL_SLAB("minecraft:orange_wool_slab"),

    ORANGE_WOOL_STAIRS("minecraft:orange_wool_stairs"),

    OXEYE_DAISY("minecraft:oxeye_daisy"),

    OXIDIZED_CHISELED_COPPER("minecraft:oxidized_chiseled_copper"),

    OXIDIZED_COPPER("minecraft:oxidized_copper"),

    OXIDIZED_COPPER_BARS("minecraft:oxidized_copper_bars"),

    OXIDIZED_COPPER_BULB("minecraft:oxidized_copper_bulb"),

    OXIDIZED_COPPER_CHAIN("minecraft:oxidized_copper_chain"),

    OXIDIZED_COPPER_CHEST("minecraft:oxidized_copper_chest"),

    OXIDIZED_COPPER_DOOR("minecraft:oxidized_copper_door"),

    OXIDIZED_COPPER_GOLEM_STATUE("minecraft:oxidized_copper_golem_statue"),

    OXIDIZED_COPPER_GRATE("minecraft:oxidized_copper_grate"),

    OXIDIZED_COPPER_LANTERN("minecraft:oxidized_copper_lantern"),

    OXIDIZED_COPPER_TRAPDOOR("minecraft:oxidized_copper_trapdoor"),

    OXIDIZED_CUT_COPPER("minecraft:oxidized_cut_copper"),

    OXIDIZED_CUT_COPPER_SLAB("minecraft:oxidized_cut_copper_slab"),

    OXIDIZED_CUT_COPPER_STAIRS("minecraft:oxidized_cut_copper_stairs"),

    OXIDIZED_DOUBLE_CUT_COPPER_SLAB("minecraft:oxidized_double_cut_copper_slab"),

    OXIDIZED_LIGHTNING_ROD("minecraft:oxidized_lightning_rod"),

    PACKED_ICE("minecraft:packed_ice"),

    PACKED_MUD("minecraft:packed_mud"),

    PALE_HANGING_MOSS("minecraft:pale_hanging_moss"),

    PALE_MOSS_BLOCK("minecraft:pale_moss_block"),

    PALE_MOSS_CARPET("minecraft:pale_moss_carpet"),

    PALE_OAK_BUTTON("minecraft:pale_oak_button"),

    PALE_OAK_DOOR("minecraft:pale_oak_door"),

    PALE_OAK_DOUBLE_SLAB("minecraft:pale_oak_double_slab"),

    PALE_OAK_FENCE("minecraft:pale_oak_fence"),

    PALE_OAK_FENCE_GATE("minecraft:pale_oak_fence_gate"),

    PALE_OAK_HANGING_SIGN("minecraft:pale_oak_hanging_sign"),

    PALE_OAK_LEAVES("minecraft:pale_oak_leaves"),

    PALE_OAK_LOG("minecraft:pale_oak_log"),

    PALE_OAK_PLANKS("minecraft:pale_oak_planks"),

    PALE_OAK_PRESSURE_PLATE("minecraft:pale_oak_pressure_plate"),

    PALE_OAK_SAPLING("minecraft:pale_oak_sapling"),

    PALE_OAK_SHELF("minecraft:pale_oak_shelf"),

    PALE_OAK_SLAB("minecraft:pale_oak_slab"),

    PALE_OAK_STAIRS("minecraft:pale_oak_stairs"),

    PALE_OAK_STANDING_SIGN("minecraft:pale_oak_standing_sign"),

    PALE_OAK_TRAPDOOR("minecraft:pale_oak_trapdoor"),

    PALE_OAK_WALL_SIGN("minecraft:pale_oak_wall_sign"),

    PALE_OAK_WOOD("minecraft:pale_oak_wood"),

    PEARLESCENT_FROGLIGHT("minecraft:pearlescent_froglight"),

    PEONY("minecraft:peony"),

    PETRIFIED_OAK_DOUBLE_SLAB("minecraft:petrified_oak_double_slab"),

    PETRIFIED_OAK_SLAB("minecraft:petrified_oak_slab"),

    PIGLIN_HEAD("minecraft:piglin_head"),

    PINK_CANDLE("minecraft:pink_candle"),

    PINK_CANDLE_CAKE("minecraft:pink_candle_cake"),

    PINK_CARPET("minecraft:pink_carpet"),

    PINK_CONCRETE("minecraft:pink_concrete"),

    PINK_CONCRETE_DOUBLE_SLAB("minecraft:pink_concrete_double_slab"),

    PINK_CONCRETE_POWDER("minecraft:pink_concrete_powder"),

    PINK_CONCRETE_SLAB("minecraft:pink_concrete_slab"),

    PINK_CONCRETE_STAIRS("minecraft:pink_concrete_stairs"),

    PINK_GLAZED_TERRACOTTA("minecraft:pink_glazed_terracotta"),

    PINK_PETALS("minecraft:pink_petals"),

    PINK_SHULKER_BOX("minecraft:pink_shulker_box"),

    PINK_STAINED_GLASS("minecraft:pink_stained_glass"),

    PINK_STAINED_GLASS_PANE("minecraft:pink_stained_glass_pane"),

    PINK_TERRACOTTA("minecraft:pink_terracotta"),

    PINK_TULIP("minecraft:pink_tulip"),

    PINK_WOOL("minecraft:pink_wool"),

    PINK_WOOL_DOUBLE_SLAB("minecraft:pink_wool_double_slab"),

    PINK_WOOL_SLAB("minecraft:pink_wool_slab"),

    PINK_WOOL_STAIRS("minecraft:pink_wool_stairs"),

    PISTON("minecraft:piston"),

    PISTON_ARM_COLLISION("minecraft:piston_arm_collision"),

    PITCHER_CROP("minecraft:pitcher_crop"),

    PITCHER_PLANT("minecraft:pitcher_plant"),

    PLAYER_HEAD("minecraft:player_head"),

    PODZOL("minecraft:podzol"),

    POINTED_DRIPSTONE("minecraft:pointed_dripstone"),

    POLISHED_ANDESITE("minecraft:polished_andesite"),

    POLISHED_ANDESITE_DOUBLE_SLAB("minecraft:polished_andesite_double_slab"),

    POLISHED_ANDESITE_SLAB("minecraft:polished_andesite_slab"),

    POLISHED_ANDESITE_STAIRS("minecraft:polished_andesite_stairs"),

    POLISHED_BASALT("minecraft:polished_basalt"),

    POLISHED_BLACKSTONE("minecraft:polished_blackstone"),

    POLISHED_BLACKSTONE_BRICK_DOUBLE_SLAB("minecraft:polished_blackstone_brick_double_slab"),

    POLISHED_BLACKSTONE_BRICK_SLAB("minecraft:polished_blackstone_brick_slab"),

    POLISHED_BLACKSTONE_BRICK_STAIRS("minecraft:polished_blackstone_brick_stairs"),

    POLISHED_BLACKSTONE_BRICK_WALL("minecraft:polished_blackstone_brick_wall"),

    POLISHED_BLACKSTONE_BRICKS("minecraft:polished_blackstone_bricks"),

    POLISHED_BLACKSTONE_BUTTON("minecraft:polished_blackstone_button"),

    POLISHED_BLACKSTONE_DOUBLE_SLAB("minecraft:polished_blackstone_double_slab"),

    POLISHED_BLACKSTONE_PRESSURE_PLATE("minecraft:polished_blackstone_pressure_plate"),

    POLISHED_BLACKSTONE_SLAB("minecraft:polished_blackstone_slab"),

    POLISHED_BLACKSTONE_STAIRS("minecraft:polished_blackstone_stairs"),

    POLISHED_BLACKSTONE_WALL("minecraft:polished_blackstone_wall"),

    POLISHED_CINNABAR("minecraft:polished_cinnabar"),

    POLISHED_CINNABAR_DOUBLE_SLAB("minecraft:polished_cinnabar_double_slab"),

    POLISHED_CINNABAR_SLAB("minecraft:polished_cinnabar_slab"),

    POLISHED_CINNABAR_STAIRS("minecraft:polished_cinnabar_stairs"),

    POLISHED_CINNABAR_WALL("minecraft:polished_cinnabar_wall"),

    POLISHED_DEEPSLATE("minecraft:polished_deepslate"),

    POLISHED_DEEPSLATE_DOUBLE_SLAB("minecraft:polished_deepslate_double_slab"),

    POLISHED_DEEPSLATE_SLAB("minecraft:polished_deepslate_slab"),

    POLISHED_DEEPSLATE_STAIRS("minecraft:polished_deepslate_stairs"),

    POLISHED_DEEPSLATE_WALL("minecraft:polished_deepslate_wall"),

    POLISHED_DIORITE("minecraft:polished_diorite"),

    POLISHED_DIORITE_DOUBLE_SLAB("minecraft:polished_diorite_double_slab"),

    POLISHED_DIORITE_SLAB("minecraft:polished_diorite_slab"),

    POLISHED_DIORITE_STAIRS("minecraft:polished_diorite_stairs"),

    POLISHED_GRANITE("minecraft:polished_granite"),

    POLISHED_GRANITE_DOUBLE_SLAB("minecraft:polished_granite_double_slab"),

    POLISHED_GRANITE_SLAB("minecraft:polished_granite_slab"),

    POLISHED_GRANITE_STAIRS("minecraft:polished_granite_stairs"),

    POLISHED_SULFUR("minecraft:polished_sulfur"),

    POLISHED_SULFUR_DOUBLE_SLAB("minecraft:polished_sulfur_double_slab"),

    POLISHED_SULFUR_SLAB("minecraft:polished_sulfur_slab"),

    POLISHED_SULFUR_STAIRS("minecraft:polished_sulfur_stairs"),

    POLISHED_SULFUR_WALL("minecraft:polished_sulfur_wall"),

    POLISHED_TUFF("minecraft:polished_tuff"),

    POLISHED_TUFF_DOUBLE_SLAB("minecraft:polished_tuff_double_slab"),

    POLISHED_TUFF_SLAB("minecraft:polished_tuff_slab"),

    POLISHED_TUFF_STAIRS("minecraft:polished_tuff_stairs"),

    POLISHED_TUFF_WALL("minecraft:polished_tuff_wall"),

    POPLAR_BUTTON("minecraft:poplar_button"),

    POPLAR_DOOR("minecraft:poplar_door"),

    POPLAR_DOUBLE_SLAB("minecraft:poplar_double_slab"),

    POPLAR_FENCE("minecraft:poplar_fence"),

    POPLAR_FENCE_GATE("minecraft:poplar_fence_gate"),

    POPLAR_HANGING_SIGN("minecraft:poplar_hanging_sign"),

    POPLAR_LOG("minecraft:poplar_log"),

    POPLAR_PLANKS("minecraft:poplar_planks"),

    POPLAR_PRESSURE_PLATE("minecraft:poplar_pressure_plate"),

    POPLAR_SAPLING("minecraft:poplar_sapling"),

    POPLAR_SHELF("minecraft:poplar_shelf"),

    POPLAR_SLAB("minecraft:poplar_slab"),

    POPLAR_STAIRS("minecraft:poplar_stairs"),

    POPLAR_STANDING_SIGN("minecraft:poplar_standing_sign"),

    POPLAR_TRAPDOOR("minecraft:poplar_trapdoor"),

    POPLAR_WALL_SIGN("minecraft:poplar_wall_sign"),

    POPLAR_WOOD("minecraft:poplar_wood"),

    POPPY("minecraft:poppy"),

    PORTAL("minecraft:portal"),

    POTATOES("minecraft:potatoes"),

    POTENT_SULFUR("minecraft:potent_sulfur"),

    POWDER_SNOW("minecraft:powder_snow"),

    POWERED_COMPARATOR("minecraft:powered_comparator"),

    POWERED_REPEATER("minecraft:powered_repeater"),

    PRISMARINE("minecraft:prismarine"),

    PRISMARINE_BRICK_DOUBLE_SLAB("minecraft:prismarine_brick_double_slab"),

    PRISMARINE_BRICK_SLAB("minecraft:prismarine_brick_slab"),

    PRISMARINE_BRICKS("minecraft:prismarine_bricks"),

    PRISMARINE_BRICKS_STAIRS("minecraft:prismarine_bricks_stairs"),

    PRISMARINE_DOUBLE_SLAB("minecraft:prismarine_double_slab"),

    PRISMARINE_SLAB("minecraft:prismarine_slab"),

    PRISMARINE_STAIRS("minecraft:prismarine_stairs"),

    PRISMARINE_WALL("minecraft:prismarine_wall"),

    PUMPKIN("minecraft:pumpkin"),

    PUMPKIN_STEM("minecraft:pumpkin_stem"),

    PURPLE_CANDLE("minecraft:purple_candle"),

    PURPLE_CANDLE_CAKE("minecraft:purple_candle_cake"),

    PURPLE_CARPET("minecraft:purple_carpet"),

    PURPLE_CONCRETE("minecraft:purple_concrete"),

    PURPLE_CONCRETE_DOUBLE_SLAB("minecraft:purple_concrete_double_slab"),

    PURPLE_CONCRETE_POWDER("minecraft:purple_concrete_powder"),

    PURPLE_CONCRETE_SLAB("minecraft:purple_concrete_slab"),

    PURPLE_CONCRETE_STAIRS("minecraft:purple_concrete_stairs"),

    PURPLE_GLAZED_TERRACOTTA("minecraft:purple_glazed_terracotta"),

    PURPLE_SHULKER_BOX("minecraft:purple_shulker_box"),

    PURPLE_STAINED_GLASS("minecraft:purple_stained_glass"),

    PURPLE_STAINED_GLASS_PANE("minecraft:purple_stained_glass_pane"),

    PURPLE_TERRACOTTA("minecraft:purple_terracotta"),

    PURPLE_WOOL("minecraft:purple_wool"),

    PURPLE_WOOL_DOUBLE_SLAB("minecraft:purple_wool_double_slab"),

    PURPLE_WOOL_SLAB("minecraft:purple_wool_slab"),

    PURPLE_WOOL_STAIRS("minecraft:purple_wool_stairs"),

    PURPUR_BLOCK("minecraft:purpur_block"),

    PURPUR_DOUBLE_SLAB("minecraft:purpur_double_slab"),

    PURPUR_PILLAR("minecraft:purpur_pillar"),

    PURPUR_SLAB("minecraft:purpur_slab"),

    PURPUR_STAIRS("minecraft:purpur_stairs"),

    QUARTZ_BLOCK("minecraft:quartz_block"),

    QUARTZ_BRICKS("minecraft:quartz_bricks"),

    QUARTZ_DOUBLE_SLAB("minecraft:quartz_double_slab"),

    QUARTZ_ORE("minecraft:quartz_ore"),

    QUARTZ_PILLAR("minecraft:quartz_pillar"),

    QUARTZ_SLAB("minecraft:quartz_slab"),

    QUARTZ_STAIRS("minecraft:quartz_stairs"),

    RAIL("minecraft:rail"),

    RAW_COPPER_BLOCK("minecraft:raw_copper_block"),

    RAW_GOLD_BLOCK("minecraft:raw_gold_block"),

    RAW_IRON_BLOCK("minecraft:raw_iron_block"),

    RED_CANDLE("minecraft:red_candle"),

    RED_CANDLE_CAKE("minecraft:red_candle_cake"),

    RED_CARPET("minecraft:red_carpet"),

    RED_CONCRETE("minecraft:red_concrete"),

    RED_CONCRETE_DOUBLE_SLAB("minecraft:red_concrete_double_slab"),

    RED_CONCRETE_POWDER("minecraft:red_concrete_powder"),

    RED_CONCRETE_SLAB("minecraft:red_concrete_slab"),

    RED_CONCRETE_STAIRS("minecraft:red_concrete_stairs"),

    RED_GLAZED_TERRACOTTA("minecraft:red_glazed_terracotta"),

    RED_MUSHROOM("minecraft:red_mushroom"),

    RED_MUSHROOM_BLOCK("minecraft:red_mushroom_block"),

    RED_NETHER_BRICK("minecraft:red_nether_brick"),

    RED_NETHER_BRICK_DOUBLE_SLAB("minecraft:red_nether_brick_double_slab"),

    RED_NETHER_BRICK_SLAB("minecraft:red_nether_brick_slab"),

    RED_NETHER_BRICK_STAIRS("minecraft:red_nether_brick_stairs"),

    RED_NETHER_BRICK_WALL("minecraft:red_nether_brick_wall"),

    RED_POPLAR_LEAVES("minecraft:red_poplar_leaves"),

    RED_SAND("minecraft:red_sand"),

    RED_SANDSTONE("minecraft:red_sandstone"),

    RED_SANDSTONE_DOUBLE_SLAB("minecraft:red_sandstone_double_slab"),

    RED_SANDSTONE_SLAB("minecraft:red_sandstone_slab"),

    RED_SANDSTONE_STAIRS("minecraft:red_sandstone_stairs"),

    RED_SANDSTONE_WALL("minecraft:red_sandstone_wall"),

    RED_SHRUB("minecraft:red_shrub"),

    RED_SHULKER_BOX("minecraft:red_shulker_box"),

    RED_STAINED_GLASS("minecraft:red_stained_glass"),

    RED_STAINED_GLASS_PANE("minecraft:red_stained_glass_pane"),

    RED_TERRACOTTA("minecraft:red_terracotta"),

    RED_TULIP("minecraft:red_tulip"),

    RED_WOOL("minecraft:red_wool"),

    RED_WOOL_DOUBLE_SLAB("minecraft:red_wool_double_slab"),

    RED_WOOL_SLAB("minecraft:red_wool_slab"),

    RED_WOOL_STAIRS("minecraft:red_wool_stairs"),

    REDSTONE_BLOCK("minecraft:redstone_block"),

    REDSTONE_LAMP("minecraft:redstone_lamp"),

    REDSTONE_ORE("minecraft:redstone_ore"),

    REDSTONE_TORCH("minecraft:redstone_torch"),

    REDSTONE_WIRE("minecraft:redstone_wire"),

    REEDS("minecraft:reeds"),

    REINFORCED_DEEPSLATE("minecraft:reinforced_deepslate"),

    REPEATING_COMMAND_BLOCK("minecraft:repeating_command_block"),

    RESERVED6("minecraft:reserved6"),

    RESIN_BLOCK("minecraft:resin_block"),

    RESIN_BRICK_DOUBLE_SLAB("minecraft:resin_brick_double_slab"),

    RESIN_BRICK_SLAB("minecraft:resin_brick_slab"),

    RESIN_BRICK_STAIRS("minecraft:resin_brick_stairs"),

    RESIN_BRICK_WALL("minecraft:resin_brick_wall"),

    RESIN_BRICKS("minecraft:resin_bricks"),

    RESIN_CLUMP("minecraft:resin_clump"),

    RESPAWN_ANCHOR("minecraft:respawn_anchor"),

    ROSE_BUSH("minecraft:rose_bush"),

    SAND("minecraft:sand"),

    SANDSTONE("minecraft:sandstone"),

    SANDSTONE_DOUBLE_SLAB("minecraft:sandstone_double_slab"),

    SANDSTONE_SLAB("minecraft:sandstone_slab"),

    SANDSTONE_STAIRS("minecraft:sandstone_stairs"),

    SANDSTONE_WALL("minecraft:sandstone_wall"),

    SCAFFOLDING("minecraft:scaffolding"),

    SCULK("minecraft:sculk"),

    SCULK_CATALYST("minecraft:sculk_catalyst"),

    SCULK_SENSOR("minecraft:sculk_sensor"),

    SCULK_SHRIEKER("minecraft:sculk_shrieker"),

    SCULK_VEIN("minecraft:sculk_vein"),

    SEA_LANTERN("minecraft:sea_lantern"),

    SEA_PICKLE("minecraft:sea_pickle"),

    SEAGRASS("minecraft:seagrass"),

    SHELF_MUSHROOM("minecraft:shelf_mushroom"),

    SHORT_DRY_GRASS("minecraft:short_dry_grass"),

    SHORT_GRASS("minecraft:short_grass"),

    SHROOMLIGHT("minecraft:shroomlight"),

    SILVER_GLAZED_TERRACOTTA("minecraft:silver_glazed_terracotta"),

    SKELETON_SKULL("minecraft:skeleton_skull"),

    SLIME("minecraft:slime"),

    SMALL_AMETHYST_BUD("minecraft:small_amethyst_bud"),

    SMALL_DRIPLEAF_BLOCK("minecraft:small_dripleaf_block"),

    SMITHING_TABLE("minecraft:smithing_table"),

    SMOKER("minecraft:smoker"),

    SMOOTH_BASALT("minecraft:smooth_basalt"),

    SMOOTH_QUARTZ("minecraft:smooth_quartz"),

    SMOOTH_QUARTZ_DOUBLE_SLAB("minecraft:smooth_quartz_double_slab"),

    SMOOTH_QUARTZ_SLAB("minecraft:smooth_quartz_slab"),

    SMOOTH_QUARTZ_STAIRS("minecraft:smooth_quartz_stairs"),

    SMOOTH_RED_SANDSTONE("minecraft:smooth_red_sandstone"),

    SMOOTH_RED_SANDSTONE_DOUBLE_SLAB("minecraft:smooth_red_sandstone_double_slab"),

    SMOOTH_RED_SANDSTONE_SLAB("minecraft:smooth_red_sandstone_slab"),

    SMOOTH_RED_SANDSTONE_STAIRS("minecraft:smooth_red_sandstone_stairs"),

    SMOOTH_SANDSTONE("minecraft:smooth_sandstone"),

    SMOOTH_SANDSTONE_DOUBLE_SLAB("minecraft:smooth_sandstone_double_slab"),

    SMOOTH_SANDSTONE_SLAB("minecraft:smooth_sandstone_slab"),

    SMOOTH_SANDSTONE_STAIRS("minecraft:smooth_sandstone_stairs"),

    SMOOTH_STONE("minecraft:smooth_stone"),

    SMOOTH_STONE_DOUBLE_SLAB("minecraft:smooth_stone_double_slab"),

    SMOOTH_STONE_SLAB("minecraft:smooth_stone_slab"),

    SNIFFER_EGG("minecraft:sniffer_egg"),

    SNOW("minecraft:snow"),

    SNOW_LAYER("minecraft:snow_layer"),

    SOUL_CAMPFIRE("minecraft:soul_campfire"),

    SOUL_FIRE("minecraft:soul_fire"),

    SOUL_LANTERN("minecraft:soul_lantern"),

    SOUL_SAND("minecraft:soul_sand"),

    SOUL_SOIL("minecraft:soul_soil"),

    SOUL_TORCH("minecraft:soul_torch"),

    SPONGE("minecraft:sponge"),

    SPORE_BLOSSOM("minecraft:spore_blossom"),

    SPRUCE_BUTTON("minecraft:spruce_button"),

    SPRUCE_DOOR("minecraft:spruce_door"),

    SPRUCE_DOUBLE_SLAB("minecraft:spruce_double_slab"),

    SPRUCE_FENCE("minecraft:spruce_fence"),

    SPRUCE_FENCE_GATE("minecraft:spruce_fence_gate"),

    SPRUCE_HANGING_SIGN("minecraft:spruce_hanging_sign"),

    SPRUCE_LEAVES("minecraft:spruce_leaves"),

    SPRUCE_LOG("minecraft:spruce_log"),

    SPRUCE_PLANKS("minecraft:spruce_planks"),

    SPRUCE_PRESSURE_PLATE("minecraft:spruce_pressure_plate"),

    SPRUCE_SAPLING("minecraft:spruce_sapling"),

    SPRUCE_SHELF("minecraft:spruce_shelf"),

    SPRUCE_SLAB("minecraft:spruce_slab"),

    SPRUCE_STAIRS("minecraft:spruce_stairs"),

    SPRUCE_STANDING_SIGN("minecraft:spruce_standing_sign"),

    SPRUCE_TRAPDOOR("minecraft:spruce_trapdoor"),

    SPRUCE_WALL_SIGN("minecraft:spruce_wall_sign"),

    SPRUCE_WOOD("minecraft:spruce_wood"),

    STANDING_BANNER("minecraft:standing_banner"),

    STANDING_SIGN("minecraft:standing_sign"),

    STICKY_PISTON("minecraft:sticky_piston"),

    STICKY_PISTON_ARM_COLLISION("minecraft:sticky_piston_arm_collision"),

    STONE("minecraft:stone"),

    STONE_BRICK_DOUBLE_SLAB("minecraft:stone_brick_double_slab"),

    STONE_BRICK_SLAB("minecraft:stone_brick_slab"),

    STONE_BRICK_STAIRS("minecraft:stone_brick_stairs"),

    STONE_BRICK_WALL("minecraft:stone_brick_wall"),

    STONE_BRICKS("minecraft:stone_bricks"),

    STONE_BUTTON("minecraft:stone_button"),

    STONE_PRESSURE_PLATE("minecraft:stone_pressure_plate"),

    STONE_STAIRS("minecraft:stone_stairs"),

    STONECUTTER("minecraft:stonecutter"),

    STONECUTTER_BLOCK("minecraft:stonecutter_block"),

    STRAW_BED("minecraft:straw_bed"),

    STRIPPED_ACACIA_LOG("minecraft:stripped_acacia_log"),

    STRIPPED_ACACIA_WOOD("minecraft:stripped_acacia_wood"),

    STRIPPED_BAMBOO_BLOCK("minecraft:stripped_bamboo_block"),

    STRIPPED_BIRCH_LOG("minecraft:stripped_birch_log"),

    STRIPPED_BIRCH_WOOD("minecraft:stripped_birch_wood"),

    STRIPPED_CHERRY_LOG("minecraft:stripped_cherry_log"),

    STRIPPED_CHERRY_WOOD("minecraft:stripped_cherry_wood"),

    STRIPPED_CRIMSON_HYPHAE("minecraft:stripped_crimson_hyphae"),

    STRIPPED_CRIMSON_STEM("minecraft:stripped_crimson_stem"),

    STRIPPED_DARK_OAK_LOG("minecraft:stripped_dark_oak_log"),

    STRIPPED_DARK_OAK_WOOD("minecraft:stripped_dark_oak_wood"),

    STRIPPED_JUNGLE_LOG("minecraft:stripped_jungle_log"),

    STRIPPED_JUNGLE_WOOD("minecraft:stripped_jungle_wood"),

    STRIPPED_MANGROVE_LOG("minecraft:stripped_mangrove_log"),

    STRIPPED_MANGROVE_WOOD("minecraft:stripped_mangrove_wood"),

    STRIPPED_OAK_LOG("minecraft:stripped_oak_log"),

    STRIPPED_OAK_WOOD("minecraft:stripped_oak_wood"),

    STRIPPED_PALE_OAK_LOG("minecraft:stripped_pale_oak_log"),

    STRIPPED_PALE_OAK_WOOD("minecraft:stripped_pale_oak_wood"),

    STRIPPED_POPLAR_LOG("minecraft:stripped_poplar_log"),

    STRIPPED_POPLAR_WOOD("minecraft:stripped_poplar_wood"),

    STRIPPED_SPRUCE_LOG("minecraft:stripped_spruce_log"),

    STRIPPED_SPRUCE_WOOD("minecraft:stripped_spruce_wood"),

    STRIPPED_WARPED_HYPHAE("minecraft:stripped_warped_hyphae"),

    STRIPPED_WARPED_STEM("minecraft:stripped_warped_stem"),

    STRUCTURE_BLOCK("minecraft:structure_block"),

    STRUCTURE_VOID("minecraft:structure_void"),

    SULFUR("minecraft:sulfur"),

    SULFUR_BRICK_DOUBLE_SLAB("minecraft:sulfur_brick_double_slab"),

    SULFUR_BRICK_SLAB("minecraft:sulfur_brick_slab"),

    SULFUR_BRICK_STAIRS("minecraft:sulfur_brick_stairs"),

    SULFUR_BRICK_WALL("minecraft:sulfur_brick_wall"),

    SULFUR_BRICKS("minecraft:sulfur_bricks"),

    SULFUR_DOUBLE_SLAB("minecraft:sulfur_double_slab"),

    SULFUR_SLAB("minecraft:sulfur_slab"),

    SULFUR_SPIKE("minecraft:sulfur_spike"),

    SULFUR_STAIRS("minecraft:sulfur_stairs"),

    SULFUR_WALL("minecraft:sulfur_wall"),

    SUNFLOWER("minecraft:sunflower"),

    SUSPICIOUS_GRAVEL("minecraft:suspicious_gravel"),

    SUSPICIOUS_SAND("minecraft:suspicious_sand"),

    SWEET_BERRY_BUSH("minecraft:sweet_berry_bush"),

    TALL_DRY_GRASS("minecraft:tall_dry_grass"),

    TALL_GRASS("minecraft:tall_grass"),

    TARGET("minecraft:target"),

    TINTED_GLASS("minecraft:tinted_glass"),

    TNT("minecraft:tnt"),

    TORCH("minecraft:torch"),

    TORCHFLOWER("minecraft:torchflower"),

    TORCHFLOWER_CROP("minecraft:torchflower_crop"),

    TRAPDOOR("minecraft:trapdoor"),

    TRAPPED_CHEST("minecraft:trapped_chest"),

    TRIAL_SPAWNER("minecraft:trial_spawner"),

    TRIP_WIRE("minecraft:trip_wire"),

    TRIPWIRE_HOOK("minecraft:tripwire_hook"),

    TUBE_CORAL("minecraft:tube_coral"),

    TUBE_CORAL_BLOCK("minecraft:tube_coral_block"),

    TUBE_CORAL_FAN("minecraft:tube_coral_fan"),

    TUBE_CORAL_WALL_FAN("minecraft:tube_coral_wall_fan"),

    TUFF("minecraft:tuff"),

    TUFF_BRICK_DOUBLE_SLAB("minecraft:tuff_brick_double_slab"),

    TUFF_BRICK_SLAB("minecraft:tuff_brick_slab"),

    TUFF_BRICK_STAIRS("minecraft:tuff_brick_stairs"),

    TUFF_BRICK_WALL("minecraft:tuff_brick_wall"),

    TUFF_BRICKS("minecraft:tuff_bricks"),

    TUFF_DOUBLE_SLAB("minecraft:tuff_double_slab"),

    TUFF_SLAB("minecraft:tuff_slab"),

    TUFF_STAIRS("minecraft:tuff_stairs"),

    TUFF_WALL("minecraft:tuff_wall"),

    TURTLE_EGG("minecraft:turtle_egg"),

    TWISTING_VINES("minecraft:twisting_vines"),

    UNDERWATER_TNT("minecraft:underwater_tnt"),

    UNDERWATER_TORCH("minecraft:underwater_torch"),

    UNDYED_SHULKER_BOX("minecraft:undyed_shulker_box"),

    UNKNOWN("minecraft:unknown"),

    UNLIT_REDSTONE_TORCH("minecraft:unlit_redstone_torch"),

    UNPOWERED_COMPARATOR("minecraft:unpowered_comparator"),

    UNPOWERED_REPEATER("minecraft:unpowered_repeater"),

    VAULT("minecraft:vault"),

    VERDANT_FROGLIGHT("minecraft:verdant_froglight"),

    VINE("minecraft:vine"),

    WALL_BANNER("minecraft:wall_banner"),

    WALL_SIGN("minecraft:wall_sign"),

    WARPED_BUTTON("minecraft:warped_button"),

    WARPED_DOOR("minecraft:warped_door"),

    WARPED_DOUBLE_SLAB("minecraft:warped_double_slab"),

    WARPED_FENCE("minecraft:warped_fence"),

    WARPED_FENCE_GATE("minecraft:warped_fence_gate"),

    WARPED_FUNGUS("minecraft:warped_fungus"),

    WARPED_HANGING_SIGN("minecraft:warped_hanging_sign"),

    WARPED_HYPHAE("minecraft:warped_hyphae"),

    WARPED_NYLIUM("minecraft:warped_nylium"),

    WARPED_PLANKS("minecraft:warped_planks"),

    WARPED_PRESSURE_PLATE("minecraft:warped_pressure_plate"),

    WARPED_ROOTS("minecraft:warped_roots"),

    WARPED_SHELF("minecraft:warped_shelf"),

    WARPED_SLAB("minecraft:warped_slab"),

    WARPED_STAIRS("minecraft:warped_stairs"),

    WARPED_STANDING_SIGN("minecraft:warped_standing_sign"),

    WARPED_STEM("minecraft:warped_stem"),

    WARPED_TRAPDOOR("minecraft:warped_trapdoor"),

    WARPED_WALL_SIGN("minecraft:warped_wall_sign"),

    WARPED_WART_BLOCK("minecraft:warped_wart_block"),

    WATER("minecraft:water"),

    WATERLILY("minecraft:waterlily"),

    WAXED_CHISELED_COPPER("minecraft:waxed_chiseled_copper"),

    WAXED_COPPER("minecraft:waxed_copper"),

    WAXED_COPPER_BARS("minecraft:waxed_copper_bars"),

    WAXED_COPPER_BULB("minecraft:waxed_copper_bulb"),

    WAXED_COPPER_CHAIN("minecraft:waxed_copper_chain"),

    WAXED_COPPER_CHEST("minecraft:waxed_copper_chest"),

    WAXED_COPPER_DOOR("minecraft:waxed_copper_door"),

    WAXED_COPPER_GOLEM_STATUE("minecraft:waxed_copper_golem_statue"),

    WAXED_COPPER_GRATE("minecraft:waxed_copper_grate"),

    WAXED_COPPER_LANTERN("minecraft:waxed_copper_lantern"),

    WAXED_COPPER_TRAPDOOR("minecraft:waxed_copper_trapdoor"),

    WAXED_CUT_COPPER("minecraft:waxed_cut_copper"),

    WAXED_CUT_COPPER_SLAB("minecraft:waxed_cut_copper_slab"),

    WAXED_CUT_COPPER_STAIRS("minecraft:waxed_cut_copper_stairs"),

    WAXED_DOUBLE_CUT_COPPER_SLAB("minecraft:waxed_double_cut_copper_slab"),

    WAXED_EXPOSED_CHISELED_COPPER("minecraft:waxed_exposed_chiseled_copper"),

    WAXED_EXPOSED_COPPER("minecraft:waxed_exposed_copper"),

    WAXED_EXPOSED_COPPER_BARS("minecraft:waxed_exposed_copper_bars"),

    WAXED_EXPOSED_COPPER_BULB("minecraft:waxed_exposed_copper_bulb"),

    WAXED_EXPOSED_COPPER_CHAIN("minecraft:waxed_exposed_copper_chain"),

    WAXED_EXPOSED_COPPER_CHEST("minecraft:waxed_exposed_copper_chest"),

    WAXED_EXPOSED_COPPER_DOOR("minecraft:waxed_exposed_copper_door"),

    WAXED_EXPOSED_COPPER_GOLEM_STATUE("minecraft:waxed_exposed_copper_golem_statue"),

    WAXED_EXPOSED_COPPER_GRATE("minecraft:waxed_exposed_copper_grate"),

    WAXED_EXPOSED_COPPER_LANTERN("minecraft:waxed_exposed_copper_lantern"),

    WAXED_EXPOSED_COPPER_TRAPDOOR("minecraft:waxed_exposed_copper_trapdoor"),

    WAXED_EXPOSED_CUT_COPPER("minecraft:waxed_exposed_cut_copper"),

    WAXED_EXPOSED_CUT_COPPER_SLAB("minecraft:waxed_exposed_cut_copper_slab"),

    WAXED_EXPOSED_CUT_COPPER_STAIRS("minecraft:waxed_exposed_cut_copper_stairs"),

    WAXED_EXPOSED_DOUBLE_CUT_COPPER_SLAB("minecraft:waxed_exposed_double_cut_copper_slab"),

    WAXED_EXPOSED_LIGHTNING_ROD("minecraft:waxed_exposed_lightning_rod"),

    WAXED_LIGHTNING_ROD("minecraft:waxed_lightning_rod"),

    WAXED_OXIDIZED_CHISELED_COPPER("minecraft:waxed_oxidized_chiseled_copper"),

    WAXED_OXIDIZED_COPPER("minecraft:waxed_oxidized_copper"),

    WAXED_OXIDIZED_COPPER_BARS("minecraft:waxed_oxidized_copper_bars"),

    WAXED_OXIDIZED_COPPER_BULB("minecraft:waxed_oxidized_copper_bulb"),

    WAXED_OXIDIZED_COPPER_CHAIN("minecraft:waxed_oxidized_copper_chain"),

    WAXED_OXIDIZED_COPPER_CHEST("minecraft:waxed_oxidized_copper_chest"),

    WAXED_OXIDIZED_COPPER_DOOR("minecraft:waxed_oxidized_copper_door"),

    WAXED_OXIDIZED_COPPER_GOLEM_STATUE("minecraft:waxed_oxidized_copper_golem_statue"),

    WAXED_OXIDIZED_COPPER_GRATE("minecraft:waxed_oxidized_copper_grate"),

    WAXED_OXIDIZED_COPPER_LANTERN("minecraft:waxed_oxidized_copper_lantern"),

    WAXED_OXIDIZED_COPPER_TRAPDOOR("minecraft:waxed_oxidized_copper_trapdoor"),

    WAXED_OXIDIZED_CUT_COPPER("minecraft:waxed_oxidized_cut_copper"),

    WAXED_OXIDIZED_CUT_COPPER_SLAB("minecraft:waxed_oxidized_cut_copper_slab"),

    WAXED_OXIDIZED_CUT_COPPER_STAIRS("minecraft:waxed_oxidized_cut_copper_stairs"),

    WAXED_OXIDIZED_DOUBLE_CUT_COPPER_SLAB("minecraft:waxed_oxidized_double_cut_copper_slab"),

    WAXED_OXIDIZED_LIGHTNING_ROD("minecraft:waxed_oxidized_lightning_rod"),

    WAXED_WEATHERED_CHISELED_COPPER("minecraft:waxed_weathered_chiseled_copper"),

    WAXED_WEATHERED_COPPER("minecraft:waxed_weathered_copper"),

    WAXED_WEATHERED_COPPER_BARS("minecraft:waxed_weathered_copper_bars"),

    WAXED_WEATHERED_COPPER_BULB("minecraft:waxed_weathered_copper_bulb"),

    WAXED_WEATHERED_COPPER_CHAIN("minecraft:waxed_weathered_copper_chain"),

    WAXED_WEATHERED_COPPER_CHEST("minecraft:waxed_weathered_copper_chest"),

    WAXED_WEATHERED_COPPER_DOOR("minecraft:waxed_weathered_copper_door"),

    WAXED_WEATHERED_COPPER_GOLEM_STATUE("minecraft:waxed_weathered_copper_golem_statue"),

    WAXED_WEATHERED_COPPER_GRATE("minecraft:waxed_weathered_copper_grate"),

    WAXED_WEATHERED_COPPER_LANTERN("minecraft:waxed_weathered_copper_lantern"),

    WAXED_WEATHERED_COPPER_TRAPDOOR("minecraft:waxed_weathered_copper_trapdoor"),

    WAXED_WEATHERED_CUT_COPPER("minecraft:waxed_weathered_cut_copper"),

    WAXED_WEATHERED_CUT_COPPER_SLAB("minecraft:waxed_weathered_cut_copper_slab"),

    WAXED_WEATHERED_CUT_COPPER_STAIRS("minecraft:waxed_weathered_cut_copper_stairs"),

    WAXED_WEATHERED_DOUBLE_CUT_COPPER_SLAB("minecraft:waxed_weathered_double_cut_copper_slab"),

    WAXED_WEATHERED_LIGHTNING_ROD("minecraft:waxed_weathered_lightning_rod"),

    WEATHERED_CHISELED_COPPER("minecraft:weathered_chiseled_copper"),

    WEATHERED_COPPER("minecraft:weathered_copper"),

    WEATHERED_COPPER_BARS("minecraft:weathered_copper_bars"),

    WEATHERED_COPPER_BULB("minecraft:weathered_copper_bulb"),

    WEATHERED_COPPER_CHAIN("minecraft:weathered_copper_chain"),

    WEATHERED_COPPER_CHEST("minecraft:weathered_copper_chest"),

    WEATHERED_COPPER_DOOR("minecraft:weathered_copper_door"),

    WEATHERED_COPPER_GOLEM_STATUE("minecraft:weathered_copper_golem_statue"),

    WEATHERED_COPPER_GRATE("minecraft:weathered_copper_grate"),

    WEATHERED_COPPER_LANTERN("minecraft:weathered_copper_lantern"),

    WEATHERED_COPPER_TRAPDOOR("minecraft:weathered_copper_trapdoor"),

    WEATHERED_CUT_COPPER("minecraft:weathered_cut_copper"),

    WEATHERED_CUT_COPPER_SLAB("minecraft:weathered_cut_copper_slab"),

    WEATHERED_CUT_COPPER_STAIRS("minecraft:weathered_cut_copper_stairs"),

    WEATHERED_DOUBLE_CUT_COPPER_SLAB("minecraft:weathered_double_cut_copper_slab"),

    WEATHERED_LIGHTNING_ROD("minecraft:weathered_lightning_rod"),

    WEB("minecraft:web"),

    WEEPING_VINES("minecraft:weeping_vines"),

    WET_SPONGE("minecraft:wet_sponge"),

    WHEAT("minecraft:wheat"),

    WHITE_CANDLE("minecraft:white_candle"),

    WHITE_CANDLE_CAKE("minecraft:white_candle_cake"),

    WHITE_CARPET("minecraft:white_carpet"),

    WHITE_CONCRETE("minecraft:white_concrete"),

    WHITE_CONCRETE_DOUBLE_SLAB("minecraft:white_concrete_double_slab"),

    WHITE_CONCRETE_POWDER("minecraft:white_concrete_powder"),

    WHITE_CONCRETE_SLAB("minecraft:white_concrete_slab"),

    WHITE_CONCRETE_STAIRS("minecraft:white_concrete_stairs"),

    WHITE_GLAZED_TERRACOTTA("minecraft:white_glazed_terracotta"),

    WHITE_SHULKER_BOX("minecraft:white_shulker_box"),

    WHITE_STAINED_GLASS("minecraft:white_stained_glass"),

    WHITE_STAINED_GLASS_PANE("minecraft:white_stained_glass_pane"),

    WHITE_TERRACOTTA("minecraft:white_terracotta"),

    WHITE_TULIP("minecraft:white_tulip"),

    WHITE_WOOL("minecraft:white_wool"),

    WHITE_WOOL_DOUBLE_SLAB("minecraft:white_wool_double_slab"),

    WHITE_WOOL_SLAB("minecraft:white_wool_slab"),

    WHITE_WOOL_STAIRS("minecraft:white_wool_stairs"),

    WILDFLOWERS("minecraft:wildflowers"),

    WITHER_ROSE("minecraft:wither_rose"),

    WITHER_SKELETON_SKULL("minecraft:wither_skeleton_skull"),

    WOODEN_BUTTON("minecraft:wooden_button"),

    WOODEN_DOOR("minecraft:wooden_door"),

    WOODEN_PRESSURE_PLATE("minecraft:wooden_pressure_plate"),

    YELLOW_CANDLE("minecraft:yellow_candle"),

    YELLOW_CANDLE_CAKE("minecraft:yellow_candle_cake"),

    YELLOW_CARPET("minecraft:yellow_carpet"),

    YELLOW_CONCRETE("minecraft:yellow_concrete"),

    YELLOW_CONCRETE_DOUBLE_SLAB("minecraft:yellow_concrete_double_slab"),

    YELLOW_CONCRETE_POWDER("minecraft:yellow_concrete_powder"),

    YELLOW_CONCRETE_SLAB("minecraft:yellow_concrete_slab"),

    YELLOW_CONCRETE_STAIRS("minecraft:yellow_concrete_stairs"),

    YELLOW_GLAZED_TERRACOTTA("minecraft:yellow_glazed_terracotta"),

    YELLOW_POPLAR_LEAVES("minecraft:yellow_poplar_leaves"),

    YELLOW_SHULKER_BOX("minecraft:yellow_shulker_box"),

    YELLOW_STAINED_GLASS("minecraft:yellow_stained_glass"),

    YELLOW_STAINED_GLASS_PANE("minecraft:yellow_stained_glass_pane"),

    YELLOW_TERRACOTTA("minecraft:yellow_terracotta"),

    YELLOW_WOOL("minecraft:yellow_wool"),

    YELLOW_WOOL_DOUBLE_SLAB("minecraft:yellow_wool_double_slab"),

    YELLOW_WOOL_SLAB("minecraft:yellow_wool_slab"),

    YELLOW_WOOL_STAIRS("minecraft:yellow_wool_stairs"),

    ZOMBIE_HEAD("minecraft:zombie_head");

    @Getter
    private final Identifier identifier;

    BlockId(String identifier) {
        this.identifier = new Identifier(identifier);
    }

    public static BlockId fromIdentifier(Identifier identifier) {
        try {
            return valueOf(identifier.path().toUpperCase(Locale.ENGLISH));
        } catch (IllegalArgumentException ignore) {
            return null;
        }
    }

    public BlockType<?> getBlockType() {
        return Registries.BLOCKS.get(this.getIdentifier());
    }
}
