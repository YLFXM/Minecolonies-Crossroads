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

import com.YLFXM.rp.crossroads.Config;
import com.YLFXM.rp.crossroads.CustomRoadPack;
import com.YLFXM.rp.crossroads.Crossroads;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintUtil;
import com.minecolonies.api.colony.IColony;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Terrain dig and fill, expressed as a normal colony work order.
 *
 * <p>The player never digs or places anything. A selection becomes a blueprint
 * and a {@link WorkOrderDecoration}; a builder runs the native CLEAR/PLACE
 * stages on it. Two consequences worth stating, because both are load-bearing:</p>
 *
 * <ul>
 *   <li>Air in a blueprint means "this cell has to become air", so an all-air
 *       blueprint is a dig order. That is the same rule the native fixed-size
 *       digging works by, and the same one our road repair relies on.</li>
 *   <li>Materials for a fill come out of the colony's inventory through the
 *       native resource stage; this class never touches items.</li>
 * </ul>
 */
public final class TerrainOrders {
    /** Sub-path inside the structure pack, next to the road blueprints. */
    private static final String ROOT = "generated";
    /** Dig and fill stems, so the build tool says which action the entry performs. */
    private static final String DIG_PREFIX = "dig-";
    private static final String FILL_PREFIX = "fill-";
    /** File names are capped here; the native list truncates them anyway. */
    private static final int MAX_STEM = 48;

    /**
     * One prepared selection waiting for the player to place it in the native tool.
     *
     * <p>{@code anchor} is the blueprint origin (the box's minimum corner) and is
     * also what the tool marks, so the marker sits on the first cell of the
     * volume.</p>
     */
    public record Prepared(UUID id, String relative, BlockPos anchor,
                           int sizeX, int sizeY, int sizeZ, boolean fill, double packVersion,
                           net.minecraft.nbt.CompoundTag blueprint) {
    }

    /**
     * Players with a prepared selection, by player.
     *
     * <p>Session-scoped on purpose: the blueprint is regenerated from the
     * selection, so a restart simply means picking the corners again. A new
     * preparation replaces the previous one and deletes its file.</p>
     */
    private static final Map<UUID, Prepared> PENDING = new ConcurrentHashMap<>();

    /**
     * Builds the blueprint for a selection; does not place any order.
     *
     * <p>The player has to see the volume first. The blueprint goes into the
     * pack and the preview data goes back to the client, which draws the box and
     * only then offers "open build tool". Placement itself is the native flow —
     * the tool confirms through Structurize, which creates the decoration order.</p>
     *
     * @return the prepared selection, or {@code null} when the request was refused
     */
    public static Prepared prepare(final ServerLevel level, final ServerPlayer player,
                                   final BlockPos a, final BlockPos b, final boolean fill) {
        final BlockPos min = anchor(a, b);
        final BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()),
                Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        final int sizeX = max.getX() - min.getX() + 1;
        final int sizeY = max.getY() - min.getY() + 1;
        final int sizeZ = max.getZ() - min.getZ() + 1;
        // A side longer than a short cannot be expressed in the native
        // blueprint at all; the practical limit is far below that anyway.
        if (sizeX > 256 || sizeY > 256 || sizeZ > 256
                || level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)) {
            RoadNotices.chat(player, null, "terrain_size", "rp_crossroads.terrain.too_large",
                    (long) sizeX * sizeY * sizeZ, Config.maxTerrainOrderVolume());
            return null;
        }
        final long volume = (long) sizeX * sizeY * sizeZ;
        if (volume > Config.maxTerrainOrderVolume()) {
            RoadNotices.chat(player, null, "terrain_size", "rp_crossroads.terrain.too_large",
                    volume, Config.maxTerrainOrderVolume());
            return null;
        }

        // Fill writes the placeholder, not a concrete block: the builder resolves
        // `blocksolidsubstitution` through getSolidSubstitution(), which is the
        // colony's own "filling block" setting. Reading that setting here would
        // duplicate the native rule and freeze today's value into the blueprint.
        final BlockState filler = fill
                ? com.ldtteam.structurize.blocks.ModBlocks.blockSolidSubstitution.get().defaultBlockState()
                : Blocks.AIR.defaultBlockState();

        // The blueprint origin is the anchor, so the marker and the first cell are
        // the same point. This has to be written explicitly: with no anchor block
        // in the blueprint, Structurize's default primary offset is
        // (sizeX/2, 0, sizeZ/2), which would place the volume half a box off in
        // X/Z. The corners are ordered above (A = minimum), so zero is correct;
        // the subtraction keeps it right even if that ordering ever goes away.
        final Blueprint blueprint = solidBlueprint(sizeX, sizeY, sizeZ, filler, level);
        blueprint.setCachePrimaryOffset(a.subtract(min));
        // The name is the selection itself, in the order the player clicked: the
        // build tool shows it verbatim, so a uuid or a "terrain_" prefix is noise
        // the player can neither read nor check. Re-preparing the same box
        // overwrites the same file, which is what "one order, one entry" means.
        final String relative = ROOT + "/" + stem(a, b, fill) + ".blueprint";
        // Re-issuing the same box would collide with the live order: MineColonies'
        // WorkManager removes an existing order when a new one has the same
        // position, structure path and pack, so the queued build would vanish
        // without a word. Deterministic file names made that reachable (the old
        // uuid stem gave every attempt its own path), so refuse here instead.
        if (ordered(relative)) {
            RoadNotices.chat(player, null, "terrain_ordered", "rp_crossroads.terrain.already_ordered");
            return null;
        }
        final Path path = CustomRoadPack.packRoot(level.getServer()).resolve(relative);
        try {
            Files.createDirectories(path.getParent());
            NbtIo.writeCompressed(BlueprintUtil.writeBlueprintToNBT(blueprint), path);
        } catch (final IOException ex) {
            Crossroads.LOGGER.error("Could not write terrain blueprint {}", path, ex);
            RoadNotices.chat(player, null, "terrain_write", "rp_crossroads.terrain.failed");
            return null;
        }
        // The pack has to list the new file before the tool can load it.
        final double version = CustomRoadPack.install(level.getServer());

        final Prepared prepared = new Prepared(UUID.randomUUID(), relative, min,
                sizeX, sizeY, sizeZ, fill, version, BlueprintUtil.writeBlueprintToNBT(blueprint));
        // The previous preparation is kept on purpose: the player may still have it
        // open in the build tool, and rewriting the same box already replaced that
        // file. Deleting it here is what used to leave a restart with a file nobody
        // could name.
        PENDING.put(player.getUUID(), prepared);
        final RoadManager manager = ledger(level.getServer());
        final RoadManager.TerrainEntry existing = manager.terrain(relative);
        manager.putTerrain(new RoadManager.TerrainEntry(player.getUUID(), relative, min,
                sizeX, sizeY, sizeZ, fill,
                // Re-preparing the same box must not reset its age, or a player could
                // keep an unused file alive forever by clicking again.
                existing != null ? existing.createdDay() : currentDay(level),
                RoadManager.TerrainState.PREPARED));
        Crossroads.LOGGER.info("Terrain {} prepared: {}x{}x{} at {} by {}",
                fill ? "fill" : "dig", sizeX, sizeY, sizeZ, min, player.getName().getString());
        return prepared;
    }

    /** The selection this player prepared most recently, or {@code null}. */
    public static Prepared pending(final UUID player) {
        return PENDING.get(player);
    }

    /**
     * Sends the prepared blueprint to the player and opens the native tool.
     *
     * <p>The tool runs with no selection callback, so confirming it goes through
     * Structurize's own placement message and MineColonies creates the order.
     * This mod does not place anything and does not admit the order.</p>
     */
    public static boolean openTool(final ServerLevel level, final ServerPlayer player) {
        final Prepared prepared = PENDING.get(player.getUUID());
        if (prepared == null) {
            RoadNotices.chat(player, null, "terrain_missing", "rp_crossroads.terrain.not_prepared");
            return false;
        }
        RoadNativeBuildTool.openTerrain(player, prepared);
        return true;
    }

    /**
     * Advances the ledger: marks ordered blueprints, removes finished and expired ones.
     *
     * <p>Every decision is taken from the ledger's own {@code path}, never from a
     * prefix scan: {@code generated/} also holds road blueprints, and a prefix
     * sweep would eventually eat one of them.</p>
     *
     * <p>{@code ORDERED} is what separates "the builder has it" from "nobody picked
     * it up yet". Deleting on "no order references it" alone would remove a
     * blueprint the player is still placing, so a file is only removed after it has
     * been seen in an order at least once.</p>
     */
    public static void sweep(final MinecraftServer server) {
        final RoadManager manager = ledger(server);
        prune(CustomRoadPack.packRoot(server), manager, TerrainOrders::ordered,
                currentDay(server.overworld()), Config.terrainBlueprintTtlDays());
        // A pending selection whose row is gone must not come back in the tool.
        final java.util.Set<String> live = new java.util.HashSet<>();
        manager.terrain().forEach(entry -> live.add(entry.path()));
        PENDING.values().removeIf(prepared -> !live.contains(prepared.relative()));
    }

    /**
     * The whole expiry/cleanup rule, with the level, the clock and "is it ordered"
     * supplied by the caller.
     *
     * <p>Split out so the rule can be exercised against a temporary directory: the
     * interesting part is which rows survive one pass, and that does not need a
     * running server.</p>
     *
     * @return how many files were removed
     */
    static int prune(final Path root, final RoadManager manager,
                     final java.util.function.Predicate<String> ordered,
                     final long today, final int ttl) {
        int removed = 0;
        for (final RoadManager.TerrainEntry entry : manager.terrain()) {
            final Path path = root.resolve(entry.path());
            if (!Files.isRegularFile(path)) {
                // The file is the blueprint; a row without it can only be stale.
                manager.removeTerrain(entry.path());
                Crossroads.LOGGER.warn("Terrain blueprint {} is gone; dropping its ledger row", entry.path());
                continue;
            }
            if (entry.state() == RoadManager.TerrainState.PREPARED) {
                if (ordered.test(entry.path())) {
                    manager.putTerrain(entry.withState(RoadManager.TerrainState.ORDERED));
                    continue;
                }
                // Day granularity on purpose: a blueprint prepared late in a day must
                // not expire the next morning just because ticks ran out.
                if (ttl > 0 && today - entry.createdDay() > ttl) {
                    removed += remove(root, manager, entry,
                            "expired after " + (today - entry.createdDay()) + " day(s)");
                }
                continue;
            }
            if (entry.state() == RoadManager.TerrainState.ORDERED && !ordered.test(entry.path())) {
                removed += remove(root, manager, entry, "work order finished");
            }
        }
        return removed;
    }

    /** Reaches {@code DONE}: deletes the file and the row. */
    private static int remove(final Path root, final RoadManager manager,
                              final RoadManager.TerrainEntry entry, final String why) {
        manager.putTerrain(entry.withState(RoadManager.TerrainState.DONE));
        deleteQuietly(root.resolve(entry.path()));
        manager.removeTerrain(entry.path());
        Crossroads.LOGGER.info("Terrain blueprint {} removed ({})", entry.path(), why);
        return 1;
    }

    /** True when some colony holds an order pointing at this pack path. */
    private static boolean ordered(final String relative) {
        for (final IColony colony : com.minecolonies.api.colony.IColonyManager.getInstance().getAllColonies()) {
            for (final var order : colony.getWorkManager().getWorkOrders().values()) {
                final String path = order.getStructurePath() == null ? ""
                        : order.getStructurePath().replace('\\', '/');
                if (path.equals(relative)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Removes this player's terrain blueprints and ledger rows.
     *
     * <p>Called when a road blueprint is applied and when the wand is bound to
     * another road: at that point the player has moved on, and the file is no
     * longer needed - the order already carries its own copy.</p>
     */
    public static void clearFor(final MinecraftServer server, final UUID player) {
        PENDING.remove(player);
        final RoadManager manager = ledger(server);
        final Path root = CustomRoadPack.packRoot(server);
        int removed = 0;
        for (final RoadManager.TerrainEntry entry : manager.terrain()) {
            if (!entry.player().equals(player)) {
                continue;
            }
            if (deleteQuietly(root.resolve(entry.path()))) {
                removed++;
            }
            manager.removeTerrain(entry.path());
        }
        if (removed > 0) {
            Crossroads.LOGGER.info("Cleared {} terrain blueprint(s) for {}", removed, player);
        }
    }

    /**
     * File stem of one selection: {@code dig-/fill-} plus both corners.
     *
     * <p>Corner order follows the player's clicks, not {@link #anchor}: the two
     * corners are what the player saw while dragging, and a name that reorders them
     * would not match the box on screen. Negative coordinates keep their sign
     * ({@code dig--12_64_5--8_70_9}).</p>
     */
    public static String stem(final BlockPos a, final BlockPos b, final boolean fill) {
        final String name = (fill ? FILL_PREFIX : DIG_PREFIX) + xyz(a) + "-" + xyz(b);
        // Truncation never eats the prefix: the tool has to tell a dig from a fill
        // even when the box sits at the edge of the world.
        return name.length() <= MAX_STEM ? name : name.substring(0, MAX_STEM);
    }

    private static String xyz(final BlockPos pos) {
        return pos.getX() + "_" + pos.getY() + "_" + pos.getZ();
    }

    /** Day counter of a level; expiry is day-granular, so ticks never enter the ledger. */
    public static long currentDay(final ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    /** Terrain blueprints are global (one pack per save), so the overworld owns the ledger. */
    private static RoadManager ledger(final MinecraftServer server) {
        return RoadManager.get(server.overworld());
    }

    /**
     * Rebuilds the in-memory pending selections from the ledger after a restart.
     *
     * <p>The blueprint NBT is read from the file on demand, never stored in the save:
     * the file is the blueprint, and a second copy would be the thing that drifts. A
     * row whose file is gone is dropped here as well as in {@link #sweep}, because a
     * player must never be offered a box that cannot load.</p>
     */
    public static void restore(final MinecraftServer server, final long packVersion) {
        final RoadManager manager = ledger(server);
        final Path root = CustomRoadPack.packRoot(server);
        final List<RoadManager.TerrainEntry> rows = new ArrayList<>(manager.terrain());
        // Oldest first, so the newest preparation of a player wins the PENDING slot.
        rows.sort(java.util.Comparator.comparingLong(RoadManager.TerrainEntry::createdDay));
        for (final RoadManager.TerrainEntry entry : rows) {
            final Path path = root.resolve(entry.path());
            if (!Files.isRegularFile(path)) {
                manager.removeTerrain(entry.path());
                Crossroads.LOGGER.warn("Terrain blueprint {} vanished before restore; dropping it", entry.path());
                continue;
            }
            try {
                final CompoundTag tag = NbtIo.readCompressed(path,
                        net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                PENDING.put(entry.player(), new Prepared(UUID.randomUUID(), entry.path(), entry.min(),
                        entry.sizeX(), entry.sizeY(), entry.sizeZ(), entry.fill(), packVersion, tag));
            } catch (final IOException ex) {
                Crossroads.LOGGER.warn("Could not read terrain blueprint {}; dropping it", entry.path(), ex);
                manager.removeTerrain(entry.path());
            }
        }
    }

    /** Minimum corner of the selection: the blueprint origin and the order location. */
    public static BlockPos anchor(final BlockPos a, final BlockPos b) {
        return new BlockPos(Math.min(a.getX(), b.getX()),
                Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
    }

    private static Blueprint solidBlueprint(final int sizeX, final int sizeY, final int sizeZ,
                                            final BlockState state, final ServerLevel level) {
        // One palette entry and an all-zero index array: every cell is that
        // block. For a dig that is air, which the builder's CLEAR stage reads as
        // "remove whatever is here".
        return new Blueprint((short) sizeX, (short) sizeY, (short) sizeZ, (short) 1,
                new ArrayList<>(List.of(state)),
                new short[sizeY][sizeZ][sizeX], new CompoundTag[0], new ArrayList<>(),
                level.registryAccess());
    }

    private static boolean deleteQuietly(final Path path) {
        try {
            return Files.deleteIfExists(path);
        } catch (final IOException ex) {
            Crossroads.LOGGER.warn("Could not delete terrain blueprint {}", path, ex);
            return false;
        }
    }

    private TerrainOrders() { }
}
