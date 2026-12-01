/*
 * Copyright (C) 2026 YLFXM
 *
 * MineColonies: Crossroads - a feature expansion addon for MineColonies.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.YLFXM.rp.crossroads;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.ConfigValue<String> ROAD_ANCHOR_BLOCK = BUILDER
            .comment("Temporary visible anchor/post block next to the decoration controller; replaced by a lamp in the final road.")
            .define("roadAnchorBlock", "minecraft:dirt");

    private static final ModConfigSpec.IntValue LAMP_SPACING = BUILDER
            .comment("Default lamp spacing in road units (0 disables lamps).")
            .defineInRange("lampSpacing", 4, 0, 8);

    private static final ModConfigSpec.IntValue DEFAULT_LAMP_RESERVE_HEIGHT = BUILDER
            .comment("Reserved lamp height used by the road preview when no lampunit template is available.")
            .defineInRange("defaultLampReserveHeight", 6, 0, 32);

    private static final ModConfigSpec.IntValue MAX_ROAD_LENGTH = BUILDER
            .comment("Maximum road length in road units for one plan.")
            .defineInRange("maxRoadLength", 256, 1, 2048);

    private static final ModConfigSpec.IntValue WILDERNESS_WORKER_MAX_DISTANCE = BUILDER
            .comment("Maximum distance from the hired builder hut to every wilderness demolition target. No teleportation.")
            .defineInRange("wildernessWorkerMaxDistance", 256, 16, 2048);

    public static int wildernessWorkerMaxDistance() { return WILDERNESS_WORKER_MAX_DISTANCE.get(); }

    private static final ModConfigSpec.IntValue MAX_GENERATED_BLUEPRINT_VOLUME = BUILDER
            .comment("Maximum generated road blueprint volume, checked before allocating the native blueprint.")
            .defineInRange("maxGeneratedBlueprintVolume",1048576,1024,16777216);

    public static int maxGeneratedBlueprintVolume() { return MAX_GENERATED_BLUEPRINT_VOLUME.get(); }

    private static final ModConfigSpec.IntValue GHOST_RENDER_DISTANCE = BUILDER
            .comment("Maximum distance (blocks) at which road ghost previews are drawn. Client side.")
            .defineInRange("ghostRenderDistance", 64, 16, 256);

    private static final ModConfigSpec.IntValue MAX_TERRAIN_ORDER_VOLUME = BUILDER
            .comment("Maximum volume of one terrain dig/fill work order.")
            .defineInRange("maxTerrainOrderVolume", 32768, 64, 1048576);

    private static final ModConfigSpec.IntValue TERRAIN_BLUEPRINT_TTL_DAYS = BUILDER
            .comment("Days a dig/fill blueprint nobody ordered is kept before it is cleaned up.",
                    "Counted in level days; the file is removed once currentDay - createdDay > this.",
                    "0 keeps them forever.")
            .defineInRange("terrainBlueprintTtlDays", 7, 0, 365);

    private static final ModConfigSpec.BooleanValue DEBUG_LOG = BUILDER
            .comment("Log road plan/AABB generation details.")
            .define("debugLog", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    public static String roadAnchorBlock() {
        return ROAD_ANCHOR_BLOCK.get();
    }

    public static int lampSpacing() {
        return LAMP_SPACING.get();
    }

    public static int defaultLampReserveHeight() {
        return DEFAULT_LAMP_RESERVE_HEIGHT.get();
    }

    public static int maxRoadLength() {
        return MAX_ROAD_LENGTH.get();
    }

    public static boolean debugLog() {
        return DEBUG_LOG.get();
    }

    public static int ghostRenderDistance() {
        // RoadRenderRange is a plain geometry predicate also exercised by the
        // regression harness, where no config is loaded yet; fall back to the
        // declared default instead of throwing.
        if (!SPEC.isLoaded()) return (Integer) GHOST_RENDER_DISTANCE.getDefault();
        return GHOST_RENDER_DISTANCE.get();
    }

    public static int maxTerrainOrderVolume() {
        return MAX_TERRAIN_ORDER_VOLUME.get();
    }

    /** Days an unordered dig/fill blueprint survives; {@code 0} means never expire. */
    public static int terrainBlueprintTtlDays() {
        // Same guard as the other accessors: the regression harness runs without a
        // loaded config, and expiry must not throw there.
        if (!SPEC.isLoaded()) return (Integer) TERRAIN_BLUEPRINT_TTL_DAYS.getDefault();
        return TERRAIN_BLUEPRINT_TTL_DAYS.get();
    }

    private Config() {
    }
}
