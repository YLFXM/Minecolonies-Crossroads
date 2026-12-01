import com.YLFXM.rp.crossroads.road.RoadNames;
import net.minecraft.core.BlockPos;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Blueprint file names: the renamed initial blueprint and dig/fill stems.
 *
 * <p>Road stems are covered by {@link TierBlueprintRegression}; this file keeps the
 * two things B2 introduced: the shipped initial blueprint is called {@code anchor},
 * and a dig/fill selection is named after its own corners. The road stem is still
 * asserted for its four-letter tag, because "drop the tag" looks like a harmless
 * cleanup and is not one.</p>
 */
public final class BlueprintNamingRegression {
    private static int checks;

    private static void check(final boolean value, final String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }

    public static void main(final String[] args) throws Exception {
        // ---- dig/fill stems read like the selection ----
        final BlockPos a = new BlockPos(100, 64, -20);
        final BlockPos b = new BlockPos(105, 70, -15);
        check(com.YLFXM.rp.crossroads.road.TerrainOrders.stem(a, b, false)
                        .equals("dig-100_64_-20-105_70_-15"),
                "a dig stem names both corners");
        check(com.YLFXM.rp.crossroads.road.TerrainOrders.stem(a, b, true)
                        .equals("fill-100_64_-20-105_70_-15"),
                "a fill stem differs only in the prefix");
        check(com.YLFXM.rp.crossroads.road.TerrainOrders.stem(b, a, false)
                        .equals("dig-105_70_-15-100_64_-20"),
                "corner order follows the clicks, it is not sorted");
        final String negative = com.YLFXM.rp.crossroads.road.TerrainOrders
                .stem(new BlockPos(-12, 64, 5), new BlockPos(-8, 70, 9), false);
        check(negative.equals("dig--12_64_5--8_70_9"), "negative coordinates keep their sign: " + negative);
        final String huge = com.YLFXM.rp.crossroads.road.TerrainOrders
                .stem(new BlockPos(-30000000, 320, -30000000), new BlockPos(30000000, -64, 30000000), true);
        check(huge.length() == 48 && huge.startsWith("fill-"), "an over-long stem keeps its prefix at 48");

        // ---- the shipped initial blueprint is `anchor`, and old saves migrate ----
        final String pack = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/CustomRoadPack.java"));
        check(pack.contains("\"initial/anchor.blueprint\""), "the initial blueprint is anchor.blueprint");
        check(pack.contains("LEGACY_BLUEPRINT_PATH = \"initial/road.blueprint\""),
                "the old name survives only as the migration source");
        check(pack.contains("Files.deleteIfExists(legacy)"), "migration removes the old file");
        check(pack.contains("(revisionBump || migrated)"), "a migration moves the pack revision");
        final String survival = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/RoadAnchorSurvivalHandler.java"));
        check(survival.contains("\"anchor\".equals(blueprint.getFileName())"),
                "survival placement recognises the renamed blueprint");

        // ---- the road stem keeps its four-letter tag ----
        // Dropping it looks like a cosmetic cleanup, but the tag is the last
        // uniqueness left after the name is stripped of digits and truncated.
        final String names = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/road/RoadNames.java"));
        check(names.contains("idTag(plan)"), "the road stem still appends its id tag");
        final com.YLFXM.rp.crossroads.road.RoadPlan plan = new com.YLFXM.rp.crossroads.road.RoadPlan(
                java.util.UUID.randomUUID(), net.minecraft.world.level.Level.OVERWORLD,
                new BlockPos(10, 65, 20), net.minecraft.core.Direction.NORTH, false,
                "minecolonies", "street", 4,
                com.YLFXM.rp.crossroads.road.WalkRange.of(1, 2), 1, 4);
        plan.setRoadName("Oak Road");
        plan.setDisplayName(RoadNames.compose("colony", "Oak Road"));
        check(RoadNames.blueprintBase(plan).matches(".+-[a-p]{4}"),
                "the four-letter tag is still in the stem: " + RoadNames.blueprintBase(plan));

        System.out.println("BlueprintNamingRegression: " + checks + " checks passed");
    }
}
