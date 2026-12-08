package org.sosly.rivertale.cell.feature;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.terrain.BankProfile;

/** A widening and deepening of the open channel directly below a waterfall. */
public final class PlungePool {
    private static final double WIDTH_SCALE = 1.5;
    private static final double EXTRA_DEPTH = 2;
    private static final int MAX_HILLSIDE_CUT = 4;
    public static final int SEARCH_REACH = (int) (WIDTH_SCALE * BankProfile.MAX_CHANNEL_HALF_WIDTH)
        + BankProfile.MAX_CHANNEL_BANK_REACH;

    private final double end;

    private PlungePool(double end) {
        this.end = end;
    }

    @Nullable
    public static PlungePool plan(List<RiverSpline> reaches, double inflow, double outflow, int cellBlocks,
                                  ToIntFunction<BlockPos> ground, Predicate<BlockPos> lakeWater, Runnable checkCancelled) {
        if (reaches.size() != 4) {
            return null;
        }
        RiverSpline fall = reaches.get(2);
        RiverSpline landing = reaches.get(3);
        Vec3 foot = landing.pointAt(0);
        if (!SteepFace.applies(fall.pointAt(0), foot) || fall.tunnelClearanceAt(1) > 0
            || lakeWater.test(BlockPos.containing(foot))) {
            return null;
        }
        double halfWidth = ChannelSection.course(outflow).halfWidth();
        Vec3 crossing = landing.pointAt(1);
        double run = Math.hypot(crossing.x - foot.x, crossing.z - foot.z);
        double extent = Math.min(3 * halfWidth, run);
        if (extent < 3) {
            return null;
        }
        int steps = Mth.ceil(3 * extent);
        double end = levelEnd(landing, extent / run, steps, Mth.floor(foot.y));
        if (end * run < 3) {
            return null;
        }
        PlungePool pool = new PlungePool(end);
        Bounds bounds = bounds(landing, end, steps, WIDTH_SCALE * halfWidth);
        Function<BlockPos, WetColumn> columns = CourseCarver.wetColumns(reaches, inflow, outflow, cellBlocks, pool);
        return fits(bounds, columns, ground, lakeWater, checkCancelled) ? pool : null;
    }

    private static double levelEnd(RiverSpline landing, double limit, int steps, int waterY) {
        for (int i = 0; i <= steps; i++) {
            double t = limit * i / steps;
            if (landing.tunnelClearanceAt(t) > 0 || Mth.floor(landing.pointAt(t).y) != waterY) {
                return limit * Math.max(0, i - 1) / steps;
            }
        }
        return limit;
    }

    private static Bounds bounds(RiverSpline landing, double end, int steps, double radius) {
        Vec3 foot = landing.pointAt(0);
        double minX = foot.x;
        double maxX = foot.x;
        double minZ = foot.z;
        double maxZ = foot.z;
        for (int i = 1; i <= steps; i++) {
            Vec3 point = landing.pointAt(end * i / steps);
            minX = Math.min(minX, point.x);
            maxX = Math.max(maxX, point.x);
            minZ = Math.min(minZ, point.z);
            maxZ = Math.max(maxZ, point.z);
        }
        return new Bounds(Mth.floor(minX - radius - 1), Mth.ceil(maxX + radius + 1),
            Mth.floor(minZ - radius - 1), Mth.ceil(maxZ + radius + 1));
    }

    private static boolean fits(Bounds bounds, Function<BlockPos, WetColumn> columns, ToIntFunction<BlockPos> ground,
                                Predicate<BlockPos> lakeWater, Runnable checkCancelled) {
        boolean widened = false;
        for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            checkCancelled.run();
            for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                WetColumn column = columns.apply(new BlockPos(x, 0, z));
                if (column == null || column.river() || !column.expanded()) {
                    continue;
                }
                widened = true;
                BlockPos point = new BlockPos(x, column.waterY(), z);
                if (lakeWater.test(point) || ground.applyAsInt(point) - column.waterY() > MAX_HILLSIDE_CUT
                    || spills(point, columns, ground)) {
                    return false;
                }
            }
        }
        return widened;
    }

    private static boolean spills(BlockPos point, Function<BlockPos, WetColumn> columns, ToIntFunction<BlockPos> ground) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = point.relative(direction);
            if (ground.applyAsInt(neighbor) >= point.getY()) {
                continue;
            }
            WetColumn next = columns.apply(neighbor);
            if (next == null || (!next.river() && (!next.expanded() || next.waterY() < point.getY()))) {
                return true;
            }
        }
        return false;
    }

    ChannelSection expand(ChannelSection course, double t) {
        double share = share(t);
        if (share == 0) {
            return course;
        }
        return new ChannelSection(course.halfWidth() * (1 + (WIDTH_SCALE - 1) * share), course.depth() + EXTRA_DEPTH * share);
    }

    double maxBankCut(double t) {
        return MAX_HILLSIDE_CUT * share(t);
    }

    private double share(double t) {
        if (t <= 0 || t >= end) {
            return 0;
        }
        double u = t / end;
        double envelope = 4 * u * (1 - u);
        return envelope * envelope;
    }

    private record Bounds(int minX, int maxX, int minZ, int maxZ) {}

    record WetColumn(int waterY, boolean river, boolean expanded) {}
}
