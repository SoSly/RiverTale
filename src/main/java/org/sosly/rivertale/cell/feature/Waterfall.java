package org.sosly.rivertale.cell.feature;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.CourseDrop;
import org.sosly.rivertale.river.CellCrossings;
import org.sosly.rivertale.river.CourseMeander;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.ChannelSection;
import org.sosly.rivertale.terrain.CourseCarver;
import org.sosly.rivertale.terrain.CourseCarver.LandingProfile;
import org.sosly.rivertale.terrain.CourseCarver.WetColumn;
import org.sosly.rivertale.terrain.SteepFace;

public class Waterfall implements FeatureHandler {
    private static final double FALL_WIDTH = 2;
    private static final double APPROACH_DROP = 1;
    private static final double POOL_WIDTH_SCALE = 3;
    private static final double POOL_DEPTH_SCALE = 2;
    private static final double BANK_SWAY = 0.22;
    private static final double INLET_SHARE = 0.2;
    private static final double OUTLET_SHARE = 1.0 / 3;
    private static final double TURN = 2 * Math.PI;
    private static final double MAX_POOL_WIDTH_SCALE = POOL_WIDTH_SCALE + (POOL_WIDTH_SCALE - 1) * BANK_SWAY;
    public static final int POOL_SEARCH_REACH = (int) Math.ceil(MAX_POOL_WIDTH_SCALE * BankProfile.MAX_CHANNEL_HALF_WIDTH)
        + BankProfile.MAX_CHANNEL_BANK_REACH;

    @Override
    public boolean classify(Cell cell, Watershed watershed) {
        return CourseDrop.classify(cell.pos(), watershed) == Feature.WATERFALL;
    }

    @Override
    public List<CarveProposal> carve(Cell cell, Watershed watershed, ChunkPos chunk, long meanderSeed, int seaLevel) {
        List<CarveProposal> cuts = carveCourse(cell, watershed, chunk, meanderSeed, seaLevel);
        if (watershed.tags(cell.pos()).contains(CellTag.SWALLET)) {
            return cuts.stream().map(cut -> markUnderground(cell, cut)).toList();
        }
        Optional<WaterfallHideout> hideout = watershed.waterfallHideout(cell.pos());
        if (hideout.isEmpty()) {
            return cuts;
        }
        List<CarveProposal> result = new ArrayList<>(cuts);
        result.addAll(hideout.get().carve(chunk));
        return result;
    }

    private List<CarveProposal> carveCourse(Cell cell, Watershed watershed, ChunkPos chunk, long meanderSeed, int seaLevel) {
        OptionalDouble poolEnd = watershed.plungePoolEnd(cell.pos());
        if (poolEnd.isEmpty()) {
            return CourseCarver.carve(this, cell, watershed, chunk, meanderSeed, seaLevel);
        }
        LandingProfile landing = poolShape(poolEnd.getAsDouble(), meanderSeed ^ cell.pos().toLong());
        return CourseCarver.carve(this, cell, watershed, chunk, meanderSeed, seaLevel, landing, POOL_SEARCH_REACH);
    }

    private static CarveProposal markUnderground(Cell cell, CarveProposal cut) {
        if ((cut.cave() != null || cut.roofY() != Integer.MAX_VALUE) && cell.pos().contains(new BlockPos(cut.x(), 0, cut.z()))) {
            return cut.withLushCave();
        }
        return cut;
    }

    @Override
    public List<RiverSpline> buildSplines(Cell cell, List<Cell> entries, Optional<Cell> exit, long meanderSeed) {
        if (entries.size() != 1 || exit.isEmpty()) {
            return FeatureHandler.super.buildSplines(cell, entries, exit, meanderSeed);
        }
        Vec3 start = CellCrossings.between(entries.get(0), cell);
        Vec3 center = CellCrossings.center(cell);
        Vec3 end = CellCrossings.between(cell, exit.get());
        Vec3 approach = start.add(center.subtract(start).normalize());
        double chord = Math.hypot(end.x - approach.x, end.z - approach.z);
        // On a quadratic bend, points equally spaced around t=0.5 are separated by their t-span times the chord.
        double halfSpan = FALL_WIDTH / (2 * chord);
        double lip = 0.5 - halfSpan;
        double foot = 0.5 + halfSpan;
        double lipY = Math.max(end.y, start.y - APPROACH_DROP);
        RiverSpline bend = CourseMeander.apply(cell.pos(), meanderSeed, start, end,
            t -> approach.lerp(center, t).lerp(center.lerp(end, t), t));
        return List.of(t -> start.lerp(approach, t),
            reach(bend, 0, lip, start.y, lipY),
            reach(bend, lip, foot, lipY, end.y),
            reach(bend, foot, 1, end.y, end.y));
    }

    /** Returns the foot of the falling sheet on the fitted waterline, whether or not it forms a pool. */
    public static Optional<BlockPos> impact(List<RiverSpline> reaches) {
        if (reaches.size() != 4) {
            return Optional.empty();
        }
        RiverSpline fall = reaches.get(2);
        Vec3 foot = reaches.get(3).pointAt(0);
        if (fall.tunnelClearanceAt(1) > 0 || !SteepFace.applies(fall.pointAt(0), foot)) {
            return Optional.empty();
        }
        return Optional.of(BlockPos.containing(foot));
    }

    /** Finds the end of the pool's blend on the final waterline reach, if the landing can hold a pool. */
    public static OptionalDouble planPoolEnd(List<RiverSpline> reaches, double inflow, double outflow, int cellBlocks, long seed,
                                             ToIntFunction<BlockPos> ground, Predicate<BlockPos> lakeWater, boolean swallet,
                                             Runnable checkCancelled) {
        if (reaches.size() != 4) {
            return OptionalDouble.empty();
        }
        RiverSpline fall = reaches.get(2);
        RiverSpline landing = reaches.get(3);
        Vec3 foot = landing.pointAt(0);
        boolean covered = landing.tunnelClearanceAt(0) > 0;
        if (!SteepFace.applies(fall.pointAt(0), foot) || fall.tunnelClearanceAt(1) > 0 || (covered && !swallet)
            || lakeWater.test(BlockPos.containing(foot))) {
            return OptionalDouble.empty();
        }
        double halfWidth = ChannelSection.course(outflow).halfWidth();
        Vec3 crossing = landing.pointAt(1);
        double run = Math.hypot(crossing.x - foot.x, crossing.z - foot.z);
        double extent = Math.min(2 * POOL_WIDTH_SCALE * halfWidth, run);
        if (extent < 3) {
            return OptionalDouble.empty();
        }
        int steps = Mth.ceil(3 * extent);
        double end = poolEnd(landing, extent / run, steps, foot, covered);
        if (end * run < 3) {
            return OptionalDouble.empty();
        }
        Bounds bounds = poolBounds(landing, end, steps, MAX_POOL_WIDTH_SCALE * halfWidth);
        Function<BlockPos, WetColumn> columns = CourseCarver.wetColumns(reaches, inflow, outflow, cellBlocks,
            poolShape(end, seed), POOL_SEARCH_REACH);
        return poolFits(bounds, columns, ground, lakeWater, covered, checkCancelled) ? OptionalDouble.of(end) : OptionalDouble.empty();
    }

    private static double poolEnd(RiverSpline landing, double limit, int steps, Vec3 foot, boolean covered) {
        int waterY = Mth.floor(foot.y);
        Vec3 previous = foot;
        double lastLevel = 0;
        double end = 0;
        for (int i = 1; i <= steps; i++) {
            double t = limit * i / steps;
            Vec3 point = landing.pointAt(t);
            if ((landing.tunnelClearanceAt(t) > 0) != covered || point.y > previous.y + 1e-9 || SteepFace.applies(previous, point)) {
                break;
            }
            if (Mth.floor(point.y) == waterY) {
                lastLevel = t;
            }
            end = t;
            previous = point;
        }
        return Math.min(end, lastLevel / (1 - OUTLET_SHARE));
    }

    private static Bounds poolBounds(RiverSpline landing, double end, int steps, double radius) {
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

    private static boolean poolFits(Bounds bounds, Function<BlockPos, WetColumn> columns, ToIntFunction<BlockPos> ground,
                                    Predicate<BlockPos> lakeWater, boolean covered, Runnable checkCancelled) {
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
                if ((covered && ground.applyAsInt(point) < point.getY() + 2) || lakeWater.test(point) || spills(point, columns, ground)) {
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
            if (next == null || (!next.river() && !next.expanded())) {
                return true;
            }
        }
        return false;
    }

    private static LandingProfile poolShape(double end, long seed) {
        double phase = new SplittableRandom(seed).nextDouble(TURN);
        return new LandingProfile(end, (course, t, leftBank) -> {
            if (t <= 0 || t >= end) {
                return course;
            }
            return poolSection(course, t / end, leftBank ? 1 : -1, phase);
        });
    }

    private static ChannelSection poolSection(ChannelSection course, double u, int bank, double phase) {
        double ellipse = 4 * u * (1 - u);
        double widthShare = Math.sqrt(ellipse) * neckBlend(u);
        double sway = BANK_SWAY * Math.sin(phase + TURN * u);
        double extraWidth = course.halfWidth() * (POOL_WIDTH_SCALE - 1) * widthShare;
        double width = course.halfWidth() + extraWidth * (1 + bank * sway);
        double depth = Mth.lerp(ellipse * ellipse, course.depth(), POOL_DEPTH_SCALE * course.depth());
        return new ChannelSection(width, depth);
    }

    private static double neckBlend(double u) {
        double ramp = Math.min(1, Math.min(u / INLET_SHARE, (1 - u) / OUTLET_SHARE));
        return ramp * ramp * (3 - 2 * ramp);
    }

    private record Bounds(int minX, int maxX, int minZ, int maxZ) {}

    private static RiverSpline reach(RiverSpline bend, double from, double to, double fromY, double toY) {
        return t -> {
            Vec3 point = bend.pointAt(t == 1 ? to : from + (to - from) * t);
            return new Vec3(point.x, fromY + (toY - fromY) * t, point.z);
        };
    }
}
