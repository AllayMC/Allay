package org.allaymc.api.block.property.type;

import java.util.List;
import org.allaymc.api.annotation.MinecraftVersionSensitive;
import org.allaymc.api.block.property.enums.Attachment;
import org.allaymc.api.block.property.enums.BambooLeafSize;
import org.allaymc.api.block.property.enums.BambooStalkThickness;
import org.allaymc.api.block.property.enums.BigDripleafTilt;
import org.allaymc.api.block.property.enums.CauldronLiquid;
import org.allaymc.api.block.property.enums.CrackedState;
import org.allaymc.api.block.property.enums.CreakingHeartState;
import org.allaymc.api.block.property.enums.DripstoneThickness;
import org.allaymc.api.block.property.enums.LeverDirection;
import org.allaymc.api.block.property.enums.MinecraftBlockFace;
import org.allaymc.api.block.property.enums.MinecraftCardinalDirection;
import org.allaymc.api.block.property.enums.MinecraftCorner;
import org.allaymc.api.block.property.enums.MinecraftFacingDirection;
import org.allaymc.api.block.property.enums.MinecraftVerticalHalf;
import org.allaymc.api.block.property.enums.Orientation;
import org.allaymc.api.block.property.enums.PaleMossCarpetSide;
import org.allaymc.api.block.property.enums.PillarAxis;
import org.allaymc.api.block.property.enums.PortalAxis;
import org.allaymc.api.block.property.enums.PotentSulfurState;
import org.allaymc.api.block.property.enums.RedstoneSide;
import org.allaymc.api.block.property.enums.SeaGrassType;
import org.allaymc.api.block.property.enums.StructureBlockType;
import org.allaymc.api.block.property.enums.TorchFacingDirection;
import org.allaymc.api.block.property.enums.TurtleEggCount;
import org.allaymc.api.block.property.enums.VaultState;
import org.allaymc.api.block.property.enums.WallConnectionType;

@MinecraftVersionSensitive
public interface BlockPropertyTypes {
    BooleanPropertyType ACTIVE = BooleanPropertyType.of("active", false);

    IntPropertyType AGE_16 = IntPropertyType.of("age", 0, 15, 0);

    IntPropertyType AGE_3 = IntPropertyType.of("age", 0, 2, 0);

    IntPropertyType AGE_4 = IntPropertyType.of("age", 0, 3, 0);

    IntPropertyType AGE_6 = IntPropertyType.of("age", 0, 5, 0);

    BooleanPropertyType AGE_BIT = BooleanPropertyType.of("age_bit", false);

    BooleanPropertyType ATTACHED_BIT = BooleanPropertyType.of("attached_bit", false);

    EnumPropertyType<Attachment> ATTACHMENT = EnumPropertyType.of("attachment", Attachment.class, Attachment.values()[0]);

    EnumPropertyType<BambooLeafSize> BAMBOO_LEAF_SIZE = EnumPropertyType.of("bamboo_leaf_size", BambooLeafSize.class, BambooLeafSize.values()[0]);

    EnumPropertyType<BambooStalkThickness> BAMBOO_STALK_THICKNESS = EnumPropertyType.of("bamboo_stalk_thickness", BambooStalkThickness.class, BambooStalkThickness.values()[0]);

    BooleanPropertyType BIG_DRIPLEAF_HEAD = BooleanPropertyType.of("big_dripleaf_head", false);

    EnumPropertyType<BigDripleafTilt> BIG_DRIPLEAF_TILT = EnumPropertyType.of("big_dripleaf_tilt", BigDripleafTilt.class, BigDripleafTilt.values()[0]);

    IntPropertyType BITE_COUNTER = IntPropertyType.of("bite_counter", 0, 6, 0);

    BooleanPropertyType BLOOM = BooleanPropertyType.of("bloom", false);

    IntPropertyType BOOKS_STORED = IntPropertyType.of("books_stored", 0, 63, 0);

    BooleanPropertyType BREWING_STAND_SLOT_A_BIT = BooleanPropertyType.of("brewing_stand_slot_a_bit", false);

    BooleanPropertyType BREWING_STAND_SLOT_B_BIT = BooleanPropertyType.of("brewing_stand_slot_b_bit", false);

    BooleanPropertyType BREWING_STAND_SLOT_C_BIT = BooleanPropertyType.of("brewing_stand_slot_c_bit", false);

    IntPropertyType BRUSHED_PROGRESS = IntPropertyType.of("brushed_progress", 0, 3, 0);

    BooleanPropertyType BUTTON_PRESSED_BIT = BooleanPropertyType.of("button_pressed_bit", false);

    BooleanPropertyType CAN_SUMMON = BooleanPropertyType.of("can_summon", false);

    IntPropertyType CANDLES = IntPropertyType.of("candles", 0, 3, 0);

    EnumPropertyType<CauldronLiquid> CAULDRON_LIQUID = EnumPropertyType.of("cauldron_liquid", CauldronLiquid.class, CauldronLiquid.values()[0]);

    IntPropertyType CLUSTER_COUNT = IntPropertyType.of("cluster_count", 0, 3, 0);

    IntPropertyType COMPOSTER_FILL_LEVEL = IntPropertyType.of("composter_fill_level", 0, 8, 0);

    BooleanPropertyType CONDITIONAL_BIT = BooleanPropertyType.of("conditional_bit", false);

    IntPropertyType CORAL_DIRECTION = IntPropertyType.of("coral_direction", 0, 3, 0);

    IntPropertyType CORAL_FAN_DIRECTION = IntPropertyType.of("coral_fan_direction", 0, 1, 0);

    BooleanPropertyType COVERED_BIT = BooleanPropertyType.of("covered_bit", false);

    EnumPropertyType<CrackedState> CRACKED_STATE = EnumPropertyType.of("cracked_state", CrackedState.class, CrackedState.values()[0]);

    BooleanPropertyType CRAFTING = BooleanPropertyType.of("crafting", false);

    EnumPropertyType<CreakingHeartState> CREAKING_HEART_STATE = EnumPropertyType.of("creaking_heart_state", CreakingHeartState.class, CreakingHeartState.values()[0]);

    BooleanPropertyType DEAD_BIT = BooleanPropertyType.of("dead_bit", false);

    IntPropertyType DEPRECATED = IntPropertyType.of("deprecated", 0, 3, 0);

    IntPropertyType DIRECTION_16 = IntPropertyType.of("direction", 0, 15, 0);

    IntPropertyType DIRECTION_4 = IntPropertyType.of("direction", 0, 3, 0);

    BooleanPropertyType DISARMED_BIT = BooleanPropertyType.of("disarmed_bit", false);

    BooleanPropertyType DOOR_HINGE_BIT = BooleanPropertyType.of("door_hinge_bit", false);

    BooleanPropertyType DRAG_DOWN = BooleanPropertyType.of("drag_down", false);

    EnumPropertyType<DripstoneThickness> DRIPSTONE_THICKNESS = EnumPropertyType.of("dripstone_thickness", DripstoneThickness.class, DripstoneThickness.values()[0]);

    BooleanPropertyType END_PORTAL_EYE_BIT = BooleanPropertyType.of("end_portal_eye_bit", false);

    BooleanPropertyType EXPLODE_BIT = BooleanPropertyType.of("explode_bit", false);

    BooleanPropertyType EXTINGUISHED = BooleanPropertyType.of("extinguished", false);

    IntPropertyType FACING_DIRECTION = IntPropertyType.of("facing_direction", 0, 5, 0);

    IntPropertyType FILL_LEVEL = IntPropertyType.of("fill_level", 0, 6, 0);

    IntPropertyType GROUND_SIGN_DIRECTION = IntPropertyType.of("ground_sign_direction", 0, 15, 0);

    IntPropertyType GROWING_PLANT_AGE = IntPropertyType.of("growing_plant_age", 0, 25, 0);

    IntPropertyType GROWTH_2 = IntPropertyType.of("growth", 0, 1, 0);

    IntPropertyType GROWTH_8 = IntPropertyType.of("growth", 0, 7, 0);

    BooleanPropertyType HANGING = BooleanPropertyType.of("hanging", false);

    BooleanPropertyType HEAD_PIECE_BIT = BooleanPropertyType.of("head_piece_bit", false);

    IntPropertyType HEIGHT = IntPropertyType.of("height", 0, 7, 0);

    IntPropertyType HONEY_LEVEL = IntPropertyType.of("honey_level", 0, 5, 0);

    IntPropertyType HUGE_MUSHROOM_BITS = IntPropertyType.of("huge_mushroom_bits", 0, 15, 0);

    BooleanPropertyType IN_WALL_BIT = BooleanPropertyType.of("in_wall_bit", false);

    BooleanPropertyType INFINIBURN_BIT = BooleanPropertyType.of("infiniburn_bit", false);

    BooleanPropertyType ITEM_FRAME_MAP_BIT = BooleanPropertyType.of("item_frame_map_bit", false);

    BooleanPropertyType ITEM_FRAME_PHOTO_BIT = BooleanPropertyType.of("item_frame_photo_bit", false);

    IntPropertyType KELP_AGE = IntPropertyType.of("kelp_age", 0, 25, 0);

    EnumPropertyType<LeverDirection> LEVER_DIRECTION = EnumPropertyType.of("lever_direction", LeverDirection.class, LeverDirection.values()[0]);

    IntPropertyType LIQUID_DEPTH = IntPropertyType.of("liquid_depth", 0, 15, 0);

    BooleanPropertyType LIT = BooleanPropertyType.of("lit", false);

    EnumPropertyType<MinecraftBlockFace> MINECRAFT_BLOCK_FACE = EnumPropertyType.of("minecraft:block_face", MinecraftBlockFace.class, MinecraftBlockFace.values()[0]);

    EnumPropertyType<MinecraftCardinalDirection> MINECRAFT_CARDINAL_DIRECTION = EnumPropertyType.of("minecraft:cardinal_direction", MinecraftCardinalDirection.class, MinecraftCardinalDirection.values()[0]);

    BooleanPropertyType MINECRAFT_CONNECTION_DOWN = BooleanPropertyType.of("minecraft:connection_down", false);

    BooleanPropertyType MINECRAFT_CONNECTION_EAST = BooleanPropertyType.of("minecraft:connection_east", false);

    BooleanPropertyType MINECRAFT_CONNECTION_NORTH = BooleanPropertyType.of("minecraft:connection_north", false);

    BooleanPropertyType MINECRAFT_CONNECTION_SOUTH = BooleanPropertyType.of("minecraft:connection_south", false);

    BooleanPropertyType MINECRAFT_CONNECTION_UP = BooleanPropertyType.of("minecraft:connection_up", false);

    BooleanPropertyType MINECRAFT_CONNECTION_WEST = BooleanPropertyType.of("minecraft:connection_west", false);

    EnumPropertyType<MinecraftCorner> MINECRAFT_CORNER = EnumPropertyType.of("minecraft:corner", MinecraftCorner.class, MinecraftCorner.values()[0]);

    EnumPropertyType<MinecraftFacingDirection> MINECRAFT_FACING_DIRECTION = EnumPropertyType.of("minecraft:facing_direction", MinecraftFacingDirection.class, MinecraftFacingDirection.values()[0]);

    EnumPropertyType<MinecraftVerticalHalf> MINECRAFT_VERTICAL_HALF = EnumPropertyType.of("minecraft:vertical_half", MinecraftVerticalHalf.class, MinecraftVerticalHalf.values()[0]);

    IntPropertyType MOISTURIZED_AMOUNT = IntPropertyType.of("moisturized_amount", 0, 7, 0);

    IntPropertyType MULTI_FACE_DIRECTION_BITS = IntPropertyType.of("multi_face_direction_bits", 0, 63, 0);

    BooleanPropertyType NATURAL = BooleanPropertyType.of("natural", false);

    BooleanPropertyType OCCUPIED_BIT = BooleanPropertyType.of("occupied_bit", false);

    BooleanPropertyType OMINOUS = BooleanPropertyType.of("ominous", false);

    BooleanPropertyType OPEN_BIT = BooleanPropertyType.of("open_bit", false);

    EnumPropertyType<Orientation> ORIENTATION = EnumPropertyType.of("orientation", Orientation.class, Orientation.values()[0]);

    BooleanPropertyType OUTPUT_LIT_BIT = BooleanPropertyType.of("output_lit_bit", false);

    BooleanPropertyType OUTPUT_SUBTRACT_BIT = BooleanPropertyType.of("output_subtract_bit", false);

    EnumPropertyType<PaleMossCarpetSide> PALE_MOSS_CARPET_SIDE_EAST = EnumPropertyType.of("pale_moss_carpet_side_east", PaleMossCarpetSide.class, PaleMossCarpetSide.values()[0]);

    EnumPropertyType<PaleMossCarpetSide> PALE_MOSS_CARPET_SIDE_NORTH = EnumPropertyType.of("pale_moss_carpet_side_north", PaleMossCarpetSide.class, PaleMossCarpetSide.values()[0]);

    EnumPropertyType<PaleMossCarpetSide> PALE_MOSS_CARPET_SIDE_SOUTH = EnumPropertyType.of("pale_moss_carpet_side_south", PaleMossCarpetSide.class, PaleMossCarpetSide.values()[0]);

    EnumPropertyType<PaleMossCarpetSide> PALE_MOSS_CARPET_SIDE_WEST = EnumPropertyType.of("pale_moss_carpet_side_west", PaleMossCarpetSide.class, PaleMossCarpetSide.values()[0]);

    BooleanPropertyType PERSISTENT_BIT = BooleanPropertyType.of("persistent_bit", false);

    EnumPropertyType<PillarAxis> PILLAR_AXIS = EnumPropertyType.of("pillar_axis", PillarAxis.class, PillarAxis.values()[0]);

    EnumPropertyType<PortalAxis> PORTAL_AXIS = EnumPropertyType.of("portal_axis", PortalAxis.class, PortalAxis.values()[0]);

    EnumPropertyType<PotentSulfurState> POTENT_SULFUR_STATE = EnumPropertyType.of("potent_sulfur_state", PotentSulfurState.class, PotentSulfurState.values()[0]);

    BooleanPropertyType POWERED_BIT = BooleanPropertyType.of("powered_bit", false);

    IntPropertyType POWERED_SHELF_TYPE = IntPropertyType.of("powered_shelf_type", 0, 3, 0);

    IntPropertyType PROPAGULE_STAGE = IntPropertyType.of("propagule_stage", 0, 4, 0);

    BooleanPropertyType RAIL_DATA_BIT = BooleanPropertyType.of("rail_data_bit", false);

    IntPropertyType RAIL_DIRECTION_10 = IntPropertyType.of("rail_direction", 0, 9, 0);

    IntPropertyType RAIL_DIRECTION_6 = IntPropertyType.of("rail_direction", 0, 5, 0);

    EnumPropertyType<RedstoneSide> REDSTONE_EAST = EnumPropertyType.of("redstone_east", RedstoneSide.class, RedstoneSide.values()[0]);

    EnumPropertyType<RedstoneSide> REDSTONE_NORTH = EnumPropertyType.of("redstone_north", RedstoneSide.class, RedstoneSide.values()[0]);

    IntPropertyType REDSTONE_SIGNAL = IntPropertyType.of("redstone_signal", 0, 15, 0);

    EnumPropertyType<RedstoneSide> REDSTONE_SOUTH = EnumPropertyType.of("redstone_south", RedstoneSide.class, RedstoneSide.values()[0]);

    EnumPropertyType<RedstoneSide> REDSTONE_WEST = EnumPropertyType.of("redstone_west", RedstoneSide.class, RedstoneSide.values()[0]);

    IntPropertyType REHYDRATION_LEVEL = IntPropertyType.of("rehydration_level", 0, 3, 0);

    IntPropertyType REPEATER_DELAY = IntPropertyType.of("repeater_delay", 0, 3, 0);

    IntPropertyType RESPAWN_ANCHOR_CHARGE = IntPropertyType.of("respawn_anchor_charge", 0, 4, 0);

    IntPropertyType ROTATION = IntPropertyType.of("rotation", 0, 3, 0);

    IntPropertyType SCULK_SENSOR_PHASE = IntPropertyType.of("sculk_sensor_phase", 0, 2, 0);

    EnumPropertyType<SeaGrassType> SEA_GRASS_TYPE = EnumPropertyType.of("sea_grass_type", SeaGrassType.class, SeaGrassType.values()[0]);

    IntPropertyType STABILITY = IntPropertyType.of("stability", 0, 7, 0);

    BooleanPropertyType STABILITY_CHECK = BooleanPropertyType.of("stability_check", false);

    EnumPropertyType<StructureBlockType> STRUCTURE_BLOCK_TYPE = EnumPropertyType.of("structure_block_type", StructureBlockType.class, StructureBlockType.values()[0]);

    BooleanPropertyType SUSPENDED_BIT = BooleanPropertyType.of("suspended_bit", false);

    BooleanPropertyType TIP = BooleanPropertyType.of("tip", false);

    BooleanPropertyType TOGGLE_BIT = BooleanPropertyType.of("toggle_bit", false);

    EnumPropertyType<TorchFacingDirection> TORCH_FACING_DIRECTION = EnumPropertyType.of("torch_facing_direction", TorchFacingDirection.class, TorchFacingDirection.values()[0]);

    IntPropertyType TRIAL_SPAWNER_STATE = IntPropertyType.of("trial_spawner_state", 0, 5, 0);

    BooleanPropertyType TRIGGERED_BIT = BooleanPropertyType.of("triggered_bit", false);

    EnumPropertyType<TurtleEggCount> TURTLE_EGG_COUNT = EnumPropertyType.of("turtle_egg_count", TurtleEggCount.class, TurtleEggCount.values()[0]);

    IntPropertyType TWISTING_VINES_AGE = IntPropertyType.of("twisting_vines_age", 0, 25, 0);

    BooleanPropertyType UPDATE_BIT = BooleanPropertyType.of("update_bit", false);

    BooleanPropertyType UPPER_BLOCK_BIT = BooleanPropertyType.of("upper_block_bit", false);

    BooleanPropertyType UPSIDE_DOWN_BIT = BooleanPropertyType.of("upside_down_bit", false);

    EnumPropertyType<VaultState> VAULT_STATE = EnumPropertyType.of("vault_state", VaultState.class, VaultState.values()[0]);

    IntPropertyType VINE_DIRECTION_BITS = IntPropertyType.of("vine_direction_bits", 0, 15, 0);

    EnumPropertyType<WallConnectionType> WALL_CONNECTION_TYPE_EAST = EnumPropertyType.of("wall_connection_type_east", WallConnectionType.class, WallConnectionType.values()[0]);

    EnumPropertyType<WallConnectionType> WALL_CONNECTION_TYPE_NORTH = EnumPropertyType.of("wall_connection_type_north", WallConnectionType.class, WallConnectionType.values()[0]);

    EnumPropertyType<WallConnectionType> WALL_CONNECTION_TYPE_SOUTH = EnumPropertyType.of("wall_connection_type_south", WallConnectionType.class, WallConnectionType.values()[0]);

    EnumPropertyType<WallConnectionType> WALL_CONNECTION_TYPE_WEST = EnumPropertyType.of("wall_connection_type_west", WallConnectionType.class, WallConnectionType.values()[0]);

    BooleanPropertyType WALL_POST_BIT = BooleanPropertyType.of("wall_post_bit", false);

    IntPropertyType WEEPING_VINES_AGE = IntPropertyType.of("weeping_vines_age", 0, 25, 0);

    IntPropertyType WEIRDO_DIRECTION = IntPropertyType.of("weirdo_direction", 0, 3, 0);

    List<BlockPropertyType<?>> VALUES = List.of(ACTIVE, AGE_16, AGE_3, AGE_4, AGE_6, AGE_BIT, ATTACHED_BIT, ATTACHMENT, BAMBOO_LEAF_SIZE, BAMBOO_STALK_THICKNESS, BIG_DRIPLEAF_HEAD, BIG_DRIPLEAF_TILT, BITE_COUNTER, BLOOM, BOOKS_STORED, BREWING_STAND_SLOT_A_BIT, BREWING_STAND_SLOT_B_BIT, BREWING_STAND_SLOT_C_BIT, BRUSHED_PROGRESS, BUTTON_PRESSED_BIT, CAN_SUMMON, CANDLES, CAULDRON_LIQUID, CLUSTER_COUNT, COMPOSTER_FILL_LEVEL, CONDITIONAL_BIT, CORAL_DIRECTION, CORAL_FAN_DIRECTION, COVERED_BIT, CRACKED_STATE, CRAFTING, CREAKING_HEART_STATE, DEAD_BIT, DEPRECATED, DIRECTION_16, DIRECTION_4, DISARMED_BIT, DOOR_HINGE_BIT, DRAG_DOWN, DRIPSTONE_THICKNESS, END_PORTAL_EYE_BIT, EXPLODE_BIT, EXTINGUISHED, FACING_DIRECTION, FILL_LEVEL, GROUND_SIGN_DIRECTION, GROWING_PLANT_AGE, GROWTH_2, GROWTH_8, HANGING, HEAD_PIECE_BIT, HEIGHT, HONEY_LEVEL, HUGE_MUSHROOM_BITS, IN_WALL_BIT, INFINIBURN_BIT, ITEM_FRAME_MAP_BIT, ITEM_FRAME_PHOTO_BIT, KELP_AGE, LEVER_DIRECTION, LIQUID_DEPTH, LIT, MINECRAFT_BLOCK_FACE, MINECRAFT_CARDINAL_DIRECTION, MINECRAFT_CONNECTION_DOWN, MINECRAFT_CONNECTION_EAST, MINECRAFT_CONNECTION_NORTH, MINECRAFT_CONNECTION_SOUTH, MINECRAFT_CONNECTION_UP, MINECRAFT_CONNECTION_WEST, MINECRAFT_CORNER, MINECRAFT_FACING_DIRECTION, MINECRAFT_VERTICAL_HALF, MOISTURIZED_AMOUNT, MULTI_FACE_DIRECTION_BITS, NATURAL, OCCUPIED_BIT, OMINOUS, OPEN_BIT, ORIENTATION, OUTPUT_LIT_BIT, OUTPUT_SUBTRACT_BIT, PALE_MOSS_CARPET_SIDE_EAST, PALE_MOSS_CARPET_SIDE_NORTH, PALE_MOSS_CARPET_SIDE_SOUTH, PALE_MOSS_CARPET_SIDE_WEST, PERSISTENT_BIT, PILLAR_AXIS, PORTAL_AXIS, POTENT_SULFUR_STATE, POWERED_BIT, POWERED_SHELF_TYPE, PROPAGULE_STAGE, RAIL_DATA_BIT, RAIL_DIRECTION_10, RAIL_DIRECTION_6, REDSTONE_EAST, REDSTONE_NORTH, REDSTONE_SIGNAL, REDSTONE_SOUTH, REDSTONE_WEST, REHYDRATION_LEVEL, REPEATER_DELAY, RESPAWN_ANCHOR_CHARGE, ROTATION, SCULK_SENSOR_PHASE, SEA_GRASS_TYPE, STABILITY, STABILITY_CHECK, STRUCTURE_BLOCK_TYPE, SUSPENDED_BIT, TIP, TOGGLE_BIT, TORCH_FACING_DIRECTION, TRIAL_SPAWNER_STATE, TRIGGERED_BIT, TURTLE_EGG_COUNT, TWISTING_VINES_AGE, UPDATE_BIT, UPPER_BLOCK_BIT, UPSIDE_DOWN_BIT, VAULT_STATE, VINE_DIRECTION_BITS, WALL_CONNECTION_TYPE_EAST, WALL_CONNECTION_TYPE_NORTH, WALL_CONNECTION_TYPE_SOUTH, WALL_CONNECTION_TYPE_WEST, WALL_POST_BIT, WEEPING_VINES_AGE, WEIRDO_DIRECTION);
}
