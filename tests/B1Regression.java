import com.YLFXM.rp.crossroads.ClientRoadRenderer;
import com.YLFXM.rp.crossroads.client.RoadSelectionClient;
import com.YLFXM.rp.crossroads.road.*;
import com.YLFXM.rp.crossroads.road.common.RoadAxisMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * B1 (1.0.0-fix.2): a DRAFT re-pick no longer takes the render thread down, and a
 * settings-only change no longer validates the Wand's working copy.
 *
 * <p>Both defects come from the same shape: the client profiled a selection that does
 * not describe a road, and the server validated a selection that belongs to another
 * road. The assertions below pin the pure rules, the two behaviours that used to
 * throw, and the wiring each one depends on.</p>
 */
public final class B1Regression {
    private static int checks;

    private static void check(final boolean value, final String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }

    private static RoadPlan plan() {
        return new RoadPlan(UUID.randomUUID(), Level.OVERWORLD, new BlockPos(10, 65, 20),
                Direction.NORTH, false, "minecolonies", "street", 4, WalkRange.of(1, 2), 1, 4);
    }

    public static void main(final String[] args) throws Exception {
        // --- the anchor-inside rule: the pure form of what RoadPlanBuilder enforces ---
        final BlockPos anchor = new BlockPos(10, 65, 20);
        check(RoadAxisMath.anchorInsideSpan(Direction.Axis.Z, anchor,
                        new BlockPos(10, 64, 10), new BlockPos(10, 64, 30)),
                "an anchor between both ends is a road");
        check(!RoadAxisMath.anchorInsideSpan(Direction.Axis.Z, anchor,
                        new BlockPos(10, 64, 30), new BlockPos(10, 64, 40)),
                "both ends beyond the anchor describe no road");
        check(!RoadAxisMath.anchorInsideSpan(Direction.Axis.Z, anchor,
                        new BlockPos(12, 64, 10), new BlockPos(12, 64, 30)),
                "a span off the anchor line describes no road");
        check(RoadAxisMath.pairAxis(new BlockPos(10, 64, 10), new BlockPos(10, 64, 30)) == Direction.Axis.Z,
                "shared x means the pair runs along z");
        check(RoadAxisMath.pairAxis(new BlockPos(10, 64, 10), new BlockPos(30, 64, 10)) == Direction.Axis.X,
                "shared z means the pair runs along x");
        check(RoadAxisMath.pairAxis(new BlockPos(10, 64, 10), new BlockPos(10, 64, 10)) == null,
                "the same cell describes no axis");
        check(RoadAxisMath.pairAxis(new BlockPos(10, 64, 10), new BlockPos(30, 64, 30)) == null,
                "a diagonal describes no axis");

        // --- the profile stops throwing at the client ---
        final RoadPlan outside = plan();
        outside.addSegment(new RoadSegment(new BlockPos(10, 64, 30), 11, Direction.Axis.Z, 0, SegmentKind.ROAD));
        check(RoadHeightProfile.tryOf(outside).isEmpty(),
                "an anchor outside the endpoints has no profile");
        try {
            RoadHeightProfile.of(outside);
            throw new AssertionError("the strict form must keep refusing the same plan");
        } catch (final IllegalArgumentException expected) {
            checks++;
        }
        check(RoadHeightProfile.editSignature(outside).endsWith(":-"),
                "the shape key of a plan without a profile carries a placeholder");
        final RoadPlan inside = plan();
        inside.addSegment(new RoadSegment(new BlockPos(10, 64, 10), 31, Direction.Axis.Z, 0, SegmentKind.ROAD));
        check(RoadHeightProfile.tryOf(inside).isPresent(), "a valid plan still yields a profile");
        check(!RoadHeightProfile.editSignature(inside).endsWith(":-"),
                "a valid plan fingerprints its row heights");

        // --- a preview failure is reported once per message, never per frame ---
        check(ClientRoadRenderer.notePreviewFailure(
                        new IllegalArgumentException("Road anchor must be inside the endpoints.")),
                "the first preview failure is reported");
        check(!ClientRoadRenderer.notePreviewFailure(
                        new IllegalArgumentException("Road anchor must be inside the endpoints.")),
                "the same preview failure is not repeated");
        check(ClientRoadRenderer.notePreviewFailure(new IllegalArgumentException("another reason")),
                "a different preview failure is reported");

        // --- a settings change rebuilds from the plan, never from the payload ---
        final RoadPlan settings = plan();
        settings.addSegment(new RoadSegment(new BlockPos(10, 64, 0), 41, Direction.Axis.Z, 0, SegmentKind.ROAD));
        settings.setEndpoints(new BlockPos(10, 64, 0), new BlockPos(10, 64, 40));
        final BlockPos[] own = RoadReplanning.settingsEndpoints(settings);
        check(own != null && own[0].equals(new BlockPos(10, 64, 0)) && own[1].equals(new BlockPos(10, 64, 40)),
                "settings endpoints are the plan's own pair");
        settings.setEndpoints(null, null);
        final BlockPos[] derived = RoadReplanning.settingsEndpoints(settings);
        check(derived != null && derived[0].equals(new BlockPos(10, 64, 0)) && derived[1].equals(new BlockPos(10, 64, 40)),
                "a plan without endpoints falls back to its segment span");
        check(RoadReplanning.settingsEndpoints(plan()) == null,
                "a plan with neither endpoints nor segment has none");

        // --- the cached selection is dropped only when it contradicts the plan's axis ---
        final RoadPlan zRoad = plan();
        zRoad.setEndpoints(new BlockPos(10, 64, 0), new BlockPos(10, 64, 40));
        final RoadPlan other = plan();
        RoadSelectionClient.bindTo(zRoad);
        RoadSelectionClient.setA(new BlockPos(-590, 62, 134));
        RoadSelectionClient.setB(new BlockPos(-556, 63, 134));
        RoadSelectionClient.bindTo(other);
        RoadSelectionClient.bindTo(zRoad);
        check(RoadSelectionClient.a().equals(new BlockPos(10, 64, 0))
                        && RoadSelectionClient.b().equals(new BlockPos(10, 64, 40)),
                "a cached pair on the other axis is replaced by the plan's own");
        RoadSelectionClient.setA(new BlockPos(10, 64, 4));
        RoadSelectionClient.setB(new BlockPos(10, 64, 36));
        RoadSelectionClient.bindTo(other);
        RoadSelectionClient.bindTo(zRoad);
        check(RoadSelectionClient.a().equals(new BlockPos(10, 64, 4))
                        && RoadSelectionClient.b().equals(new BlockPos(10, 64, 36)),
                "a same-axis pair is the player's unfinished pick and survives");

        // --- the ghost is drawn against the frame the image was authored on ---
        // Generation runs on a snapshot; binding the primary there (first bind of a
        // draft, or a mirror flip) used to leave the caller on the old cell, and the
        // ghost landed one binding delta away from the pavement it describes.
        final var adoptFrame = RoadJointWork.class.getDeclaredMethod(
                "adoptFrame", RoadPlan.class, RoadPlan.class);
        adoptFrame.setAccessible(true);
        final RoadPlan draft = plan();
        check(draft.blueprintAnchor() == null, "a fresh draft records no frame yet");
        final RoadPlan firstBind = plan();
        firstBind.setBlueprintAnchor(new BlockPos(11, 65, 20));
        adoptFrame.invoke(null, draft, firstBind);
        check(new BlockPos(11, 65, 20).equals(draft.blueprintAnchor()),
                "the frame the image was authored on lands on the caller's plan");
        final RoadPlan flipped = plan();
        flipped.setBlueprintAnchor(new BlockPos(9, 65, 20));
        adoptFrame.invoke(null, draft, flipped);
        check(new BlockPos(9, 65, 20).equals(draft.blueprintAnchor()),
                "a mirror flip moves the caller's frame to the other side");
        final RoadPlan kept = plan();
        kept.setBlueprintAnchor(new BlockPos(11, 65, 20));
        adoptFrame.invoke(null, kept, plan());
        check(new BlockPos(11, 65, 20).equals(kept.blueprintAnchor()),
                "a snapshot without a frame never clears the caller's");

        // --- every player-visible reason is mapped ---
        for (final String message : new String[]{
                "This road cannot change axis; keep the same x or z as before.",
                "This road cannot move sideways; keep the original road line.",
                "Select two endpoints first.",
                "No bundled road unit matches this plan's series, style and width.",
                "These roads do not overlap.",
                "The roads no longer overlap.",
                "The other road is unavailable or cannot be managed.",
                "Both roads must be editable and authorized to change their shared platform.",
                "Both roads must be editable to change their shared platform.",
                "A shared platform requires a same-level junction.",
                "The crossing height cannot be edited now.",
                "The foreign road cannot be modified without consent.",
                "Could not regenerate the road proposal.",
                "A road builder order requires management permission in its controller's colony.",
                "Not an interrupted native operation",
                "Empty footprint",
                "Rect needs four bounds",
                "Invalid bridge span.",
                "Invalid crossing order",
                "Oversized terrain profile"}) {
            final String key = RoadReasons.keyFor(message);
            check(key != null && !RoadReasons.INTERNAL.equals(key), "reason mapped: " + message);
        }

        // --- the wiring each behaviour depends on ---
        final String renderer = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/ClientRoadRenderer.java"));
        check(renderer.contains("safePreviewPlan()") && renderer.contains("catch (final IllegalArgumentException ex)"),
                "the preview call is guarded on the render thread");
        final String preview = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/client/ClientRoadPreview.java"));
        check(preview.contains("anchorInsideSpan"),
                "the preview checks the anchor before profiling the selection");
        final String network = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/network/Network.java"));
        check(network.contains("RoadReplanning.settingsEndpoints(old)"),
                "a settings change rebuilds from the plan's endpoints");
        final String reasons = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/road/RoadReasons.java"));
        check(reasons.contains("This road cannot change axis; keep the same x or z as before."),
                "the replanning axis refusal is mapped");
        final String joint = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/road/RoadJointWork.java"));
        check(joint.split("adoptFrame\\(proposed,primary\\)", -1).length == 3,
                "both ghost projections report the frame they authored against");

        System.out.println("B1Regression: " + checks + " checks passed");
    }
}
