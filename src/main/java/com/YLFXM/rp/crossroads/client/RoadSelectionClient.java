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
package com.YLFXM.rp.crossroads.client;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/**
 * Client-only endpoint selection for the Road Wand.
 */
public final class RoadSelectionClient {
    private static BlockPos a = BlockPos.ZERO;
    private static BlockPos b = BlockPos.ZERO;
    /**
     * Terrain corners exactly as clicked.
     *
     * <p>{@link #a}/{@link #b} always hold the normalized box, so writing a raw corner
     * over them is not reversible: after normalization the raw cell may equal neither
     * corner, and a repeated delivery of the same press would shrink the box. Keeping the
     * clicks separately makes "set the same corner again" a genuine no-op.</p>
     */
    private static BlockPos rawA = BlockPos.ZERO;
    private static BlockPos rawB = BlockPos.ZERO;
    private static BlockPos controllerPos = BlockPos.ZERO;
    private static boolean mirror;
    private static java.util.UUID roadId;
    private static String dimension = "";
    private record Key(String dimension, java.util.UUID road) { }
    private record Selection(BlockPos a, BlockPos b, boolean mirror) { }
    private static final java.util.Map<Key, Selection> saved = new java.util.HashMap<>();

    private static void remember() {
        if (roadId != null) saved.put(new Key(dimension, roadId), new Selection(a, b, mirror));
    }

    public static java.util.UUID roadId() { return roadId; }

    public static void bindTo(final com.YLFXM.rp.crossroads.road.RoadPlan plan) {
        final String dim = plan.dimension().location().toString();
        if (!plan.id().equals(roadId) || !dim.equals(dimension)) {
            remember();
            a = BlockPos.ZERO; b = BlockPos.ZERO;
            roadId = plan.id(); dimension = dim;
            mirror = plan.mirror();
            final Selection previous = saved.get(new Key(dim, roadId));
            if (previous != null && !offAxis(previous, plan)) {
                a = previous.a(); b = previous.b(); mirror = previous.mirror();
            } else if (plan.hasEndpoints()) {
                // DRAFT geometry saved by settings/row edits is just as real as
                // confirmed geometry. A local partial/cleared selection wins.
                //
                // A cached pair that describes another axis is not "the player's
                // unfinished selection" - it is a leftover from when this road or
                // another one ran the other way, and keeping it made every settings
                // change for this road fail validation. The plan's own pair wins then.
                a = plan.endpointA(); b = plan.endpointB();
            }
            remember();
            ClientRoadPreviewRenderer.clear();
        }
        controllerPos = plan.controllerPos();
    }

    /**
     * Whether a cached pair contradicts the plan's own endpoints.
     *
     * <p>Only an axis contradiction counts. Same-axis differences are the player's
     * own unfinished pick and must survive (that is what the working copy is for);
     * a pair that runs along the other axis cannot be completed into this road at
     * all, so it is discarded instead of being sent to the server forever.</p>
     */
    private static boolean offAxis(final Selection cached, final com.YLFXM.rp.crossroads.road.RoadPlan plan) {
        if (plan == null || !plan.hasEndpoints() || cached == null) return false;
        final net.minecraft.core.Direction.Axis mine =
                com.YLFXM.rp.crossroads.road.common.RoadAxisMath.pairAxis(cached.a(), cached.b());
        final net.minecraft.core.Direction.Axis theirs =
                com.YLFXM.rp.crossroads.road.common.RoadAxisMath.pairAxis(plan.endpointA(), plan.endpointB());
        return mine != null && theirs != null && mine != theirs;
    }

    public static void removed(final java.util.UUID id) {
        saved.keySet().removeIf(key -> key.road().equals(id));
        if (id.equals(roadId)) { resetActive(); ClientRoadPreviewRenderer.clear(); }
    }

    /** The server sends the complete authorized index, independent of survey scope. */
    public static void retain(final java.util.Collection<com.YLFXM.rp.crossroads.road.RoadPlan> roads,
                              final java.util.Set<java.util.UUID> manageable, final String dim) {
        final java.util.Set<Key> allowed = new java.util.HashSet<>();
        for (final var plan : roads) if (manageable.contains(plan.id()))
            allowed.add(new Key(plan.dimension().location().toString(), plan.id()));
        saved.keySet().retainAll(allowed);
        if (roadId != null && (!dimension.equals(dim) || !allowed.contains(new Key(dimension, roadId)))) {
            resetActive(); ClientRoadPreviewRenderer.clear();
        }
    }

    public static void setA(final BlockPos pos) {
        a = pos.immutable();
        remember();
    }

    public static void setB(final BlockPos pos) {
        b = pos.immutable();
        remember();
    }

    /**
     * Records one terrain corner as clicked and keeps A/B on the box's minimum corner.
     *
     * <p>A blueprint origin is the anchor and cannot grow towards negative coordinates, so
     * the pair has to be ordered whichever corner came first. Ordering here — instead of at
     * the call site — is what makes a repeated press harmless: the same click recomputes
     * the same pair, while writing the raw cell into {@link #b} again would not.</p>
     *
     * @return true when the box changed
     */
    public static boolean setTerrainCorner(final boolean second, final BlockPos pos) {
        final BlockPos next = pos.immutable();
        if (second) {
            rawB = next;
        } else {
            rawA = next;
        }
        final BlockPos beforeA = a;
        final BlockPos beforeB = b;
        if (rawA.equals(BlockPos.ZERO) || rawB.equals(BlockPos.ZERO)) {
            a = rawA;
            b = rawB;
        } else {
            a = new BlockPos(Math.min(rawA.getX(), rawB.getX()), Math.min(rawA.getY(), rawB.getY()),
                    Math.min(rawA.getZ(), rawB.getZ()));
            b = new BlockPos(Math.max(rawA.getX(), rawB.getX()), Math.max(rawA.getY(), rawB.getY()),
                    Math.max(rawA.getZ(), rawB.getZ()));
        }
        remember();
        return !a.equals(beforeA) || !b.equals(beforeB);
    }

    public static void setControllerPos(final BlockPos pos) {
        controllerPos = pos.immutable();
    }

    public static BlockPos controllerPos() {
        return controllerPos;
    }

    public static void setMirror(final boolean mirrored) {
        mirror = mirrored;
        remember();
    }

    public static boolean mirror() {
        return mirror;
    }

    public static BlockPos a() {
        return a;
    }

    public static BlockPos b() {
        return b;
    }

    public static boolean hasBoth() {
        return !a.equals(BlockPos.ZERO) && !b.equals(BlockPos.ZERO);
    }

    /**
     * Puts the road's own endpoints back for road mode.
     *
     * <p>A/B belong to the plan ({@code endpointA/B} persist with it); this class only
     * keeps a per-player working copy. Dig and fill clear that copy because their
     * corners describe a terrain box, but coming back to road mode must show the road
     * again instead of leaving the wand empty — that is what "reload" is for. A plan
     * without endpoints (a draft nobody finished) has nothing to restore, so the copy
     * stays empty.</p>
     */
    public static void reloadFromRoad(final com.YLFXM.rp.crossroads.road.RoadPlan plan) {
        if (plan == null) {
            clear();
            return;
        }
        bindTo(plan);
        if (!plan.hasEndpoints()) {
            clear();
            return;
        }
        a = plan.endpointA();
        b = plan.endpointB();
        mirror = plan.mirror();
        remember();
        ClientRoadPreviewRenderer.clear();
    }

    public static void clear() {
        a = BlockPos.ZERO;
        b = BlockPos.ZERO;
        rawA = BlockPos.ZERO;
        rawB = BlockPos.ZERO;
        remember();
        ClientRoadPreviewRenderer.clear();
    }

    public static void clearAll() {
        saved.clear();
        resetActive();
    }

    private static void resetActive() {
        a = BlockPos.ZERO; b = BlockPos.ZERO;
        rawA = BlockPos.ZERO; rawB = BlockPos.ZERO;
        controllerPos = BlockPos.ZERO;
        mirror = false;
        roadId = null; dimension = "";
    }

    public static Component summary() {
        return Component.literal("A=" + shortPos(a) + "  B=" + shortPos(b));
    }

    private static String shortPos(final BlockPos pos) {
        return pos.equals(BlockPos.ZERO) ? "-" : pos.getX() + "," + pos.getZ();
    }

    private RoadSelectionClient() {
    }
}
