import com.YLFXM.rp.crossroads.road.RoadManager;
import com.YLFXM.rp.crossroads.road.TerrainOrders;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The dig/fill ledger: one cleanup pass, and the round trip through the save.
 *
 * <p>The rule is driven against a temporary directory rather than a server: which
 * rows survive one pass is the whole behaviour, and it needs neither a level nor a
 * clock. The clock and "is this path ordered" are parameters for exactly that
 * reason.</p>
 */
public final class TerrainLedgerRegression {
    private static int checks;

    private static void check(final boolean value, final String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }

    public static void main(final String[] args) throws Exception {
        final BlockPos a = new BlockPos(100, 64, -20);
        final BlockPos b = new BlockPos(105, 70, -15);
        final String relative = "generated/" + TerrainOrders.stem(a, b, false) + ".blueprint";

        final Path root = Files.createTempDirectory("terrain-ledger");
        Files.createDirectories(root.resolve("generated"));
        final Path file = root.resolve(relative);
        Files.write(file, new byte[]{0});

        final RoadManager manager = new RoadManager();
        final UUID owner = UUID.fromString("11111111-2222-3333-4444-555555555555");
        final var prune = TerrainOrders.class.getDeclaredMethod("prune", Path.class, RoadManager.class,
                Predicate.class, long.class, int.class);
        prune.setAccessible(true);
        final Predicate<String> notOrdered = path -> false;
        final Predicate<String> isOrdered = path -> path.equals(relative);

        // fresh PREPARED: kept, file untouched
        manager.putTerrain(new RoadManager.TerrainEntry(owner, relative, a, 6, 7, 6, false, 10L,
                RoadManager.TerrainState.PREPARED));
        check((Integer) prune.invoke(null, root, manager, notOrdered, 10L, 7) == 0,
                "a fresh PREPARED row is kept");
        check(Files.isRegularFile(file), "its file is not touched while it is still fresh");

        // an order references it: promoted, never deleted
        prune.invoke(null, root, manager, isOrdered, 10L, 7);
        check(manager.terrain(relative) != null
                        && manager.terrain(relative).state() == RoadManager.TerrainState.ORDERED,
                "an order reference promotes the row instead of deleting it");
        check(Files.isRegularFile(file), "an ordered blueprint stays on disk until the build ends");

        // the order is gone: DONE means delete file + row
        prune.invoke(null, root, manager, notOrdered, 11L, 7);
        check(manager.terrain(relative) == null && !Files.exists(file),
                "a finished order deletes the file and the row");

        // expiry: day 10 + 7 stays, + 8 goes
        Files.write(file, new byte[]{0});
        manager.putTerrain(new RoadManager.TerrainEntry(owner, relative, a, 6, 7, 6, false, 10L,
                RoadManager.TerrainState.PREPARED));
        check((Integer) prune.invoke(null, root, manager, notOrdered, 17L, 7) == 0,
                "the seventh day is still inside the retention window");
        check((Integer) prune.invoke(null, root, manager, notOrdered, 18L, 7) == 1,
                "the eighth day expires a PREPARED blueprint");
        check(!Files.exists(file) && manager.terrain(relative) == null, "expiry deletes file and row");

        // ttl 0 never expires
        Files.write(file, new byte[]{0});
        manager.putTerrain(new RoadManager.TerrainEntry(owner, relative, a, 6, 7, 6, false, 0L,
                RoadManager.TerrainState.PREPARED));
        check((Integer) prune.invoke(null, root, manager, notOrdered, 4000L, 0) == 0,
                "ttl 0 keeps unused blueprints forever");

        // a row whose file vanished is dropped
        Files.delete(file);
        prune.invoke(null, root, manager, notOrdered, 1L, 7);
        check(manager.terrain(relative) == null, "a row without its file is dropped");

        // the ledger round-trips through the save
        manager.putTerrain(new RoadManager.TerrainEntry(owner, relative, a, 6, 7, 6, true, 42L,
                RoadManager.TerrainState.ORDERED));
        final CompoundTag saved = manager.save(new CompoundTag(), null);
        final var load = RoadManager.class.getDeclaredMethod("load", CompoundTag.class,
                net.minecraft.core.HolderLookup.Provider.class);
        load.setAccessible(true);
        final RoadManager restored = (RoadManager) load.invoke(null, saved, null);
        final RoadManager.TerrainEntry back = restored.terrain(relative);
        check(back != null, "a saved ledger row is loaded back");
        check(back != null && back.player().equals(owner) && back.min().equals(a)
                        && back.sizeX() == 6 && back.sizeY() == 7 && back.sizeZ() == 6
                        && back.fill() && back.createdDay() == 42L
                        && back.state() == RoadManager.TerrainState.ORDERED,
                "every ledger field round-trips");

        // wiring: cleanup follows the recorded path, and a restart rebuilds PENDING
        final String terrain = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/road/TerrainOrders.java"));
        check(terrain.contains("resolve(entry.path())"), "cleanup deletes the recorded path");
        check(terrain.contains("public static void restore("), "the ledger rebuilds pending selections");
        check(!terrain.contains("UUID.randomUUID() + \".blueprint\""), "stems no longer carry a random uuid");
        final String pack = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/CustomRoadPack.java"));
        check(pack.contains("TerrainOrders.restore("), "server start restores pending selections");
        final String config = Files.readString(
                Path.of("src/main/java/com/YLFXM/rp/crossroads/Config.java"));
        check(config.contains("terrainBlueprintTtlDays"), "the expiry is configurable");

        // Re-issuing a box that already has an order must be refused before the file
        // is rewritten: MineColonies drops the old order on a same-path placement,
        // so overwriting silently cancels a queued build.
        check(terrain.indexOf("if (ordered(relative))") > 0
                        && terrain.indexOf("if (ordered(relative))") < terrain.indexOf("NbtIo.writeCompressed"),
                "prepare refuses a selection whose order is still alive, before writing");
        for (final String lang : new String[]{"zh_cn.json", "en_us.json"}) {
            final String json = Files.readString(
                    Path.of("src/main/resources/assets/rp_crossroads/lang/" + lang));
            check(json.contains("rp_crossroads.terrain.already_ordered"),
                    "the refusal has a message in " + lang);
        }

        // Re-issuing a box that already has an order must be refused before the file
        // is rewritten: MineColonies drops the old order on a same-path placement,
        // so overwriting silently cancels a queued build.
        check(terrain.indexOf("if (ordered(relative))") > 0
                        && terrain.indexOf("if (ordered(relative))") < terrain.indexOf("NbtIo.writeCompressed"),
                "prepare refuses a selection whose order is still alive, before writing");
        for (final String lang : new String[]{"zh_cn.json", "en_us.json"}) {
            final String json = Files.readString(
                    Path.of("src/main/resources/assets/rp_crossroads/lang/" + lang));
            check(json.contains("rp_crossroads.terrain.already_ordered"),
                    "the refusal has a message in " + lang);
        }

        System.out.println("TerrainLedgerRegression: " + checks + " checks passed");
    }
}
