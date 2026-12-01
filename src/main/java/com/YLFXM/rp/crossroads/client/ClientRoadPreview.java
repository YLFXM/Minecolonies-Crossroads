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

import com.YLFXM.rp.crossroads.ModRegistry;
import com.YLFXM.rp.crossroads.network.*;
import com.YLFXM.rp.crossroads.road.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.network.PacketDistributor;

/** Bound-road display session; a filtered overview never owns Wand selection. */
public final class ClientRoadPreview {
    private static RoadPlan preview;
    private static String lastKey;
    /**
     * Last selection already reported as "anchor outside".
     *
     * <p>{@link #plan()} runs every frame, so an unthrottled notice would be a
     * per-frame action bar. The key is the pair itself: moving either end is a new
     * attempt and earns a new line, holding still does not.</p>
     */
    private static String lastBlocked;
    private static long requestedAt;
    private static String modeKey = "";
    private static java.util.UUID jointRoad,jointPeer;
    public static boolean jointSelected(java.util.UUID road,java.util.UUID peer) {return road.equals(jointRoad) && peer.equals(jointPeer);}
    public static void joint(java.util.UUID road,java.util.UUID peer) {
        jointRoad=road;jointPeer=peer;lastKey=null;ClientRoadPreviewRenderer.clear();
    }
    private static java.util.UUID jointPeer(java.util.UUID road) {return road.equals(jointRoad) && jointPeer!=null ? jointPeer : new java.util.UUID(0,0);}

    public static String mode() {
        final var mc = Minecraft.getInstance();
        // Also reached from diagnostics outside a running client (regressions call the
        // preview handler directly), where there is no Minecraft instance at all.
        if (mc == null || mc.player == null) return "none";
        final var main = mc.player.getMainHandItem();
        final var off = mc.player.getOffhandItem();
        if (main.is(ModRegistry.ROAD_WAND.get())) return "wand";
        if (main.is(ModRegistry.ROAD_SURVEYOR.get())) return "surveyor";
        if (off.is(ModRegistry.ROAD_WAND.get())) return "wand";
        return off.is(ModRegistry.ROAD_SURVEYOR.get()) ? "surveyor" : "none";
    }

    public static RoadPlan plan() {
        final var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return null;
        final String mode = mode();
        final BlockPos controller = RoadWandBinding.heldController(mc.player.getInventory());
        final RoadPlan base = ClientRoadCache.findByController(controller);
        if(base!=null && base.id().equals(jointRoad) && jointPeer!=null) {
            var peer=ClientRoadCache.roads().stream().filter(p -> p.id().equals(jointPeer)).findFirst().orElse(null);
            if(peer==null || peer.state()==RoadState.REMOVED || peer.segments().isEmpty() || !peer.dimension().equals(base.dimension())
                    || !ClientRoadCache.canManage(peer.id()) && base.planning().access(peer.id())!=2
                    || base.segments().isEmpty() || RoadCrossingGeometry.body(base).intersect(RoadCrossingGeometry.body(peer))==null) {
                jointRoad=null;jointPeer=null;lastKey=null;ClientRoadPreviewRenderer.clear();
                com.YLFXM.rp.crossroads.road.RoadNotices.actionBar(mc.player,"rp_crossroads.crossing.preview_ended");
            }
        }
        final String context = mc.level.dimension().location() + ":" + mode + ":"+mc.player.isCreative()+":"
                + (base == null ? controller : base.id()) + ":"
                + com.YLFXM.rp.crossroads.RoadToolContext.key(mc.player.getInventory());
        if (!context.equals(modeKey)) {
            modeKey = context;
            ClientRoadPreviewRenderer.clear();
            if ("surveyor".equals(mode)) ClientRoadCache.expectSurvey(
                    com.YLFXM.rp.crossroads.RoadToolContext.key(mc.player.getInventory()));
            PacketDistributor.sendToServer(new RequestRoadsPayload("surveyor".equals(mode)));
            com.YLFXM.rp.crossroads.Crossroads.LOGGER.info("Road display session: {}", context);
        }
        if (!"wand".equals(mode) || base == null || !base.dimension().equals(mc.level.dimension())
                || !RoadRules.canEdit(base) || ClientNativeBuildTracker.isActive()) {
            preview = null;
            ClientRoadPreviewRenderer.clear();
            return null;
        }
        if (TerrainClientState.isTerrain()) {
            // Dig/fill corners are not a road selection: no ghost and no preview
            // request. Kept after the tool/index bookkeeping above so the surveyor
            // and the road index still follow a tool switch during terrain work.
            preview = null;
            ClientRoadPreviewRenderer.clear();
            return null;
        }
        RoadSelectionClient.bindTo(base);
        if (!RoadSelectionClient.hasBoth()) {
            preview = null; ClientRoadPreviewRenderer.clear(); return null;
        }
        final BlockPos a = RoadSelectionClient.a(), b = RoadSelectionClient.b();
        final boolean x = a.getZ() == b.getZ(), z = a.getX() == b.getX();
        if (x == z) { preview = null; ClientRoadPreviewRenderer.clear(); return null; }
        final Direction.Axis axis = x ? Direction.Axis.X : Direction.Axis.Z;
        final int length = (x ? Math.abs(a.getX()-b.getX()) : Math.abs(a.getZ()-b.getZ())) + 1;
        if (!com.YLFXM.rp.crossroads.road.common.RoadAxisMath.anchorInsideSpan(axis, base.anchorPos(), a, b)) {
            // Both ends on one side of the anchor (or off its line) is not a road: the
            // server refuses it in RoadPlanBuilder, and profiling it here threw
            // "Road anchor must be inside the endpoints" on the render thread, every
            // frame, until the client died. Show no ghost and say it once instead.
            preview = null;
            ClientRoadPreviewRenderer.clear();
            warnAnchorOutside(base.anchorPos(), a, b);
            return null;
        }
        final boolean mirror = RoadSelectionClient.mirror();
        preview = new RoadPlan(base.id(), base.dimension(), base.anchorPos(), base.controllerPos(),
                base.controllerFacing(), mirror, base.pack(), base.variant(), base.width(), base.walkRange(),
                mirror ? -1 : 1, base.lampSpacing());
        preview.addSegment(new RoadSegment(new BlockPos(Math.min(a.getX(),b.getX()),base.anchorPos().getY()-1,
                Math.min(a.getZ(),b.getZ())),length,axis,0,SegmentKind.ROAD));
        if(base.segments().isEmpty() || base.axis()==axis) {
            preview.adoptPlanning(base.planning());
            preview.adoptCommittedRows(base.rowOverrides()); preview.adoptPendingRows(base.pendingRows());
            preview.setTravelDir(base.state()==RoadState.DRAFT ? (x ? Integer.signum(b.getX()-a.getX()) : Integer.signum(b.getZ()-a.getZ())) : base.travelDir());
        }
        final String peerRevision=ClientRoadCache.roads().stream().filter(p -> p.id().equals(jointPeer(base.id())))
                .map(p -> RoadHeightProfile.editSignature(p)+":"+p.state()+":"+p.minAlong()+":"+p.maxAlong()+":"+p.widthSide()+":"+p.lampSpacing()).findFirst().orElse("");
        final String relations=ClientRoadCache.roads().stream().filter(p -> !p.id().equals(base.id()) && p.dimension().equals(base.dimension()) && !p.segments().isEmpty()
                && RoadCrossingGeometry.body(preview).intersect(RoadCrossingGeometry.body(p))!=null)
                .sorted(java.util.Comparator.comparing(RoadPlan::id)).map(p -> p.id()+":"+RoadAutoPlanning.geometryKey(p)+":"+RoadHeightProfile.editSignature(p)+":"+base.syncedJunctions().get(p.id())+":"+base.planning().access(p.id()))
                .collect(java.util.stream.Collectors.joining(";"));
        // Series, tier and width belong in the key: switching them changes which
        // units build the road while nothing else in this signature moves, so
        // without them the ghost would keep asking for the previous shape.
        final String key = base.id()+":"+a+":"+b+":"+mirror+":"+base.unitStyle()+":"+base.variant()
                +":"+base.unitLevel()+":"+base.width()
                +":"+base.lampSpacing()+":"+RoadHeightProfile.editSignature(preview)+":"+jointPeer(base.id())+":"+peerRevision+":"+relations;
        final long now = mc.level.getGameTime();
        if (!key.equals(lastKey) || (!ClientRoadPreviewRenderer.isLoaded() && now-requestedAt >= 40)) {
            lastKey = key; requestedAt = now;
            final long sequence = ClientRoadPreviewRenderer.nextSequence();
            ClientRoadPreviewRenderer.expect(base.id(), sequence);
            PacketDistributor.sendToServer(new RequestRoadPreviewPayload(base.controllerPos(),base.anchorPos(),
                    a,b,mirror,base.width(),base.lampSpacing(),sequence,base.id(),jointPeer(base.id())));
            // One line per refresh: without it, "the ghost never changed" cannot be told
            // apart from "the client never asked".
            com.YLFXM.rp.crossroads.Crossroads.LOGGER.info("Road preview request: road={} seq={} revision={} key={}",
                    base.id(),sequence,preview.planning().revision(),Integer.toHexString(key.hashCode()));
        }
        return preview;
    }

    static void invalidateRequest() { lastKey = null; }
    public static void reset() { preview = null; modeKey = ""; lastKey = null;jointRoad=null;jointPeer=null;lastBlocked=null; }

    /**
     * Reports a selection that describes no road, once per pair.
     *
     * <p>The rule matches what the server refuses, so the player gets the reason here
     * instead of an unexplained missing ghost (and instead of a crash).</p>
     */
    private static void warnAnchorOutside(final BlockPos anchor, final BlockPos a, final BlockPos b) {
        final String key = anchor + "|" + a + "|" + b;
        if (key.equals(lastBlocked)) return;
        lastBlocked = key;
        final var mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            com.YLFXM.rp.crossroads.road.RoadNotices.actionBar(mc.player, "rp_crossroads.select.anchor_outside");
        }
        com.YLFXM.rp.crossroads.Crossroads.LOGGER.info(
                "Road preview blocked: anchor={} must lie between a={} and b={}", anchor, a, b);
    }

    private ClientRoadPreview() { }
}
