import com.YLFXM.rp.crossroads.road.RoadCrossings;
import com.YLFXM.rp.crossroads.road.RoadJointWork;
import com.YLFXM.rp.crossroads.road.RoadPlan;
import com.YLFXM.rp.crossroads.road.RoadSegment;
import com.YLFXM.rp.crossroads.road.SegmentKind;
import com.YLFXM.rp.crossroads.road.WalkRange;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Junction pavement: one material per junction pair, chosen identically on both sides.
 *
 * <p>The bug this pins: a road's whole length shared one "dominant" neighbour, so a
 * street that met a main road at one end was paved with that main road's gravel at
 * every flat junction, including the ones that only touched another street. The
 * pair rule and the candidate filter are pure functions, so they are checked here;
 * the actual cell writes need a level and are covered by T112–T116 in game.</p>
 */
public final class JunctionPavementRegression {
    private static int checks;

    private static void check(final boolean value, final String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }

    private static RoadPlan road(final String series, final int level, final String id,
                                 final BlockPos start, final int length, final Direction.Axis axis) {
        final RoadPlan plan = new RoadPlan(UUID.fromString(id), Level.OVERWORLD, start,
                Direction.NORTH, false, "minecolonies", series, 4, WalkRange.of(1, 2), 1, 4);
        plan.addSegment(new RoadSegment(start, length, axis, 0, SegmentKind.ROAD));
        plan.setUnitLevel(level);
        return plan;
    }

    public static void main(final String[] args) throws Exception {
        // Blocks and block entity types are registry-backed; the harness has to
        // bootstrap first, exactly like the other level-free regressions.
        net.minecraft.SharedConstants.tryDetectVersion();
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.Map.of());
        net.minecraft.server.Bootstrap.bootStrap();
        final BlockPos origin = new BlockPos(0, 64, 0);
        final RoadPlan streetA = road("streets", 1, "00000000-0000-4000-8000-00000000000a", origin, 21, Direction.Axis.Z);
        final RoadPlan streetB = road("streets", 1, "00000000-0000-4000-8000-00000000000b", origin, 21, Direction.Axis.X);
        final RoadPlan mainRoad = road("main", 1, "00000000-0000-4000-8000-00000000000c", origin, 21, Direction.Axis.X);

        // ---- 1. the pair winner is symmetric and follows tier > series > uuid ----
        final RoadPlan highTier = road("streets", 2, "00000000-0000-4000-8000-00000000000d", origin, 21, Direction.Axis.X);
        check(RoadCrossings.higherCanonical(streetA, highTier) == highTier, "the higher tier wins");
        check(RoadCrossings.higherCanonical(highTier, streetA) == highTier, "the higher tier wins both ways");
        check(RoadCrossings.higherCanonical(streetA, mainRoad) == mainRoad, "main wins a tier tie");
        check(RoadCrossings.higherCanonical(mainRoad, streetA) == mainRoad, "main wins a tier tie both ways");
        check(RoadCrossings.higherCanonical(streetA, streetB) == streetA, "an equal pair is decided by uuid, lower wins");
        check(RoadCrossings.higherCanonical(streetB, streetA) == streetA, "the same uuid wins from the other side");
        check(RoadCrossings.higherCanonical(streetB, streetA)
                        == RoadCrossings.higherCanonical(streetA, streetB),
                "both sides of one junction resolve the same owner");

        // ---- 2. only a neighbour that shares a walkable column is a candidate ----
        check(RoadCrossings.walkMeets(streetA, streetB), "crossing roads share walkable columns");
        final RoadPlan farAway = road("main", 1, "00000000-0000-4000-8000-00000000000e",
                new BlockPos(40, 64, 0), 21, Direction.Axis.X);
        check(!RoadCrossings.walkMeets(streetA, farAway), "a road elsewhere does not share columns");
        // A road whose body starts one column outside: bounds touch via kerbs, walks do not.
        final RoadPlan beside = road("main", 1, "00000000-0000-4000-8000-00000000000f",
                new BlockPos(0, 64, 0), 21, Direction.Axis.Z);
        beside.setMirror(true);
        check(!RoadCrossings.walkMeets(streetA, beside),
                "mirrored parallel roads may touch bodies but never share a walkable column");

        // ---- 3. the tile entity keeps (or regains) its id ----
        final var blockEntityId = RoadJointWork.class.getDeclaredMethod("blockEntityId",
                net.minecraft.world.level.block.state.BlockState.class);
        blockEntityId.setAccessible(true);
        check("minecraft:chest".equals(blockEntityId.invoke(null, Blocks.CHEST.defaultBlockState())),
                "a block with a block entity yields its registry name");
        check(((String) blockEntityId.invoke(null, Blocks.STONE.defaultBlockState())).isEmpty(),
                "a plain block yields none instead of inventing one");

        // ---- 4. wiring: no per-road pavement, per-pair log ----
        final String crossings = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/road/RoadCrossings.java"));
        check(!crossings.contains("final RoadJointWork.Cell pavement="),
                "decorate no longer computes one pavement for the whole road");
        check(crossings.contains("Junction pavement: self={} pair={} dominant="),
                "each junction pair logs its dominant road and material");
        check(crossings.contains("if(tile.getString(\"id\").isEmpty())")
                        || Files.readString(Path.of("src/main/java/com/YLFXM/rp/crossroads/road/RoadJointWork.java"))
                        .contains("if(tile.getString(\"id\").isEmpty())"),
                "a copied tile entity without id is repaired before it is written");

        System.out.println("JunctionPavementRegression: " + checks + " checks passed");
    }
}
