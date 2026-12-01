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
package com.YLFXM.rp.crossroads.road;

import com.YLFXM.rp.crossroads.Crossroads;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Per-dimension road index. MVP only uses the overworld, but the data is stored
 * on the level it belongs to.
 */
public final class RoadManager extends SavedData {
    private static final String DATA_NAME = "rp_crossroads_roads";
    private static final SavedData.Factory<RoadManager> FACTORY =
            new SavedData.Factory<>(RoadManager::new, RoadManager::load);

    private final Map<UUID, RoadPlan> roads = new HashMap<>();
    /** Per-dimension junction table; see {@link RoadJunctions}. */
    private final Map<String, RoadJunctions.Junction> junctions = new java.util.LinkedHashMap<>();

    /**
     * Lifecycle of one dig/fill blueprint.
     *
     * <p>{@code DONE} is a transition, not a resting state: reaching it means "delete
     * the file and the row", so it is never written back. Keeping it in the enum is
     * what makes the rule readable at the call site.</p>
     */
    public enum TerrainState { PREPARED, ORDERED, DONE }

    /**
     * One dig/fill blueprint this save still owns.
     *
     * <p>The file lives under the structure pack's {@code generated/}, which every
     * joining client receives; the ledger is what keeps it honest across a restart:
     * without it the file survived but nobody knew it existed, so it could neither
     * be shown to the player again nor ever be cleaned up.</p>
     *
     * <p>{@code createdDay} is the level's day counter, not ticks: expiry is a
     * day-granular rule, and storing ticks would bake in today's day length.</p>
     */
    public record TerrainEntry(UUID player, String path, BlockPos min,
                               int sizeX, int sizeY, int sizeZ, boolean fill,
                               long createdDay, TerrainState state) {
        public TerrainEntry withState(final TerrainState next) {
            return new TerrainEntry(player, path, min, sizeX, sizeY, sizeZ, fill, createdDay, next);
        }
    }

    /** Dig/fill blueprints, keyed by their pack-relative path. */
    private final Map<String, TerrainEntry> terrain = new java.util.LinkedHashMap<>();

    public java.util.Collection<TerrainEntry> terrain() {
        return java.util.List.copyOf(terrain.values());
    }

    public TerrainEntry terrain(final String path) {
        return path == null ? null : terrain.get(path);
    }

    public void putTerrain(final TerrainEntry entry) {
        terrain.put(entry.path(), entry);
        setDirty();
    }

    public void removeTerrain(final String path) {
        if (terrain.remove(path) != null) {
            setDirty();
        }
    }

    public static RoadManager get(final ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public Collection<RoadPlan> all() {
        return Collections.unmodifiableCollection(roads.values());
    }

    public RoadPlan get(final UUID id) {
        return roads.get(id);
    }

    public RoadPlan findByController(final net.minecraft.core.BlockPos controllerPos) {
        for (final RoadPlan plan : roads.values()) {
            if (plan.controllerPos().equals(controllerPos)) {
                return plan;
            }
        }
        return null;
    }

    public void add(final RoadPlan plan) {
        roads.put(plan.id(), plan);
        setDirty();
    }

    public void remove(final UUID id) {
        if (roads.remove(id) != null) {
            setDirty();
        }
    }

    Map<String, RoadJunctions.Junction> junctionTable() {
        return junctions;
    }

    void junctionsChanged() {
        setDirty();
    }

    /** Synchronous checkpoint used before retiring a multi-road redo record. */
    public void checkpoint(ServerLevel level) throws java.io.IOException {
        var root=level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
        var folder=net.minecraft.world.level.dimension.DimensionType.getStorageFolder(level.dimension(),root);
        CompoundTag wrapper=new CompoundTag();
        wrapper.put("data",save(new CompoundTag(),level.registryAccess()));
        wrapper.putInt("DataVersion",net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        RoadAtomicNbt.write(folder.resolve("data").resolve(DATA_NAME+".dat"),wrapper);
        setDirty(false);
    }

    @Override
    public CompoundTag save(final CompoundTag tag, final HolderLookup.Provider provider) {
        final ListTag list = new ListTag();
        for (final RoadPlan plan : roads.values()) {
            list.add(plan.save());
        }
        tag.put("roads", list);
        tag.put("junctions", RoadJunctions.saveAll(junctions.values()));
        final ListTag pending = new ListTag();
        for (final TerrainEntry entry : terrain.values()) {
            final CompoundTag row = new CompoundTag();
            row.putUUID("player", entry.player());
            row.putString("path", entry.path());
            row.put("min", NbtUtils.writeBlockPos(entry.min()));
            row.putInt("sizeX", entry.sizeX());
            row.putInt("sizeY", entry.sizeY());
            row.putInt("sizeZ", entry.sizeZ());
            row.putBoolean("fill", entry.fill());
            row.putLong("createdDay", entry.createdDay());
            row.putString("state", entry.state().name());
            pending.add(row);
        }
        tag.put("terrain", pending);
        return tag;
    }

    private static RoadManager load(final CompoundTag tag, final HolderLookup.Provider provider) {
        final RoadManager manager = new RoadManager();
        final ListTag list = tag.getList("roads", 10);
        for (int i = 0; i < list.size(); i++) {
            // One unreadable entry must not cost the whole dimension its roads: a save
            // written before the row-level model is rejected on purpose, and the other
            // roads in the list are still perfectly valid.
            try {
                final RoadPlan plan = RoadPlan.load(list.getCompound(i));
                manager.roads.put(plan.id(), plan);
            } catch (final RuntimeException ex) {
                Crossroads.LOGGER.warn("Skipping unreadable road at index {}: {}", i, ex.getMessage());
            }
        }
        manager.junctions.putAll(RoadJunctions.loadAll(tag.getList("junctions", 10)));
        final ListTag pending = tag.getList("terrain", 10);
        for (int i = 0; i < pending.size(); i++) {
            final CompoundTag row = pending.getCompound(i);
            final String path = row.getString("path");
            // A row without a path can be neither cleaned nor restored; skip it rather
            // than keep a permanently unreachable entry.
            if (path.isBlank()) continue;
            try {
                manager.terrain.put(path, new TerrainEntry(
                        row.getUUID("player"), path,
                        NbtUtils.readBlockPos(row, "min").orElse(BlockPos.ZERO),
                        row.getInt("sizeX"), row.getInt("sizeY"), row.getInt("sizeZ"),
                        row.getBoolean("fill"), row.getLong("createdDay"),
                        TerrainState.valueOf(row.getString("state"))));
            } catch (final RuntimeException ex) {
                Crossroads.LOGGER.warn("Skipping unreadable terrain blueprint entry {}: {}", path, ex.getMessage());
            }
        }
        return manager;
    }
}
