package org.sosly.rivertale.terrain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellType;
import org.sosly.rivertale.cell.feature.LakeInlet;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;

public final class ChannelVariation {
    static final double POOL_BLEND_REACH = 8;
    private static final double JOIN_REACH = 16;
    private static final double GRADE_WINDOW = 8;
    private static final double GRADE_RESPONSE = 18;
    private static final double WIDTH_SCALE = 48;
    private static final double DEPTH_SCALE = 64;
    private static final double SLOPE_WIDTH_LOSS = 0.20;
    private static final double SLOPE_DEPTH_LOSS = 0.16;
    private static final double LOCAL_WIDTH_RANGE = 0.32;
    private static final double LOCAL_DEPTH_RANGE = 0.20;

    private final ImprovedNoise noise;
    private final double grade;
    private final double allowedLoss;
    private final List<Join> joins;

    private ChannelVariation(long seed, double grade, double allowedLoss, List<Join> joins) {
        noise = new ImprovedNoise(RandomSource.create(seed ^ 0xCAB85EC710L));
        this.grade = grade;
        this.allowedLoss = allowedLoss;
        this.joins = joins;
    }

    @Nullable
    static ChannelVariation plan(Watershed watershed, CellPos cell, long seed, double allowedLoss) {
        OptionalDouble local = watershed.channelGrade(cell);
        if (local.isEmpty() || watershed.hasUnderground(cell)) {
            return null;
        }
        double grade = local.getAsDouble();
        List<CellPos> neighbors = new ArrayList<>(watershed.upstream(cell));
        CellPos downstream = watershed.downstream(cell);
        if (downstream != null) {
            neighbors.add(downstream);
        }
        neighbors.sort(Comparator.comparingLong(CellPos::toLong));
        List<Join> joins = new ArrayList<>();
        for (CellPos neighbor : neighbors) {
            OptionalDouble adjacent = watershed.channelGrade(neighbor);
            boolean out = neighbor.equals(downstream);
            Vec3 crossing = crossing(watershed, cell, neighbor, out);
            boolean protectedJoin = fixed(watershed, neighbor) || (!out && poolNearOutlet(watershed, neighbor));
            joins.add(new Join(crossing, (grade + adjacent.orElse(grade)) * 0.5, protectedJoin));
        }
        return new ChannelVariation(seed, grade, allowedLoss, joins);
    }

    private static Vec3 crossing(Watershed watershed, CellPos cell, CellPos neighbor, boolean out) {
        BlockPos nominal = cell.getCrossingBlockPosition(neighbor, 0);
        Vec3 midpoint = Vec3.atLowerCornerOf(nominal);
        Vec3 best = midpoint;
        double closest = Double.POSITIVE_INFINITY;
        for (RiverSpline here : watershed.waterlineSplines(cell)) {
            Vec3 end = here.pointAt(out ? 1 : 0);
            for (RiverSpline there : watershed.waterlineSplines(neighbor)) {
                Vec3 other = there.pointAt(out ? 0 : 1);
                double distance = horizontalDistance(end, midpoint);
                if (end.distanceToSqr(other) < 1e-8 && distance < closest) {
                    closest = distance;
                    best = end;
                }
            }
        }
        return best;
    }

    private static boolean fixed(Watershed watershed, CellPos pos) {
        Cell cell = watershed.elevatedCell(pos);
        CellPos downstream = watershed.downstream(pos);
        Cell exit = downstream == null ? null : watershed.elevatedCell(downstream);
        return watershed.hasUnderground(pos)
            || (cell != null && (cell.feature().type == CellType.SOURCE || cell.feature().handler instanceof LakeInlet))
            || (exit != null && exit.feature().handler instanceof LakeInlet);
    }

    private static boolean poolNearOutlet(Watershed watershed, CellPos cell) {
        OptionalDouble end = watershed.plungePoolEnd(cell);
        if (end.isEmpty()) {
            return false;
        }
        List<RiverSpline> reaches = watershed.waterlineSplines(cell);
        if (reaches.isEmpty()) {
            return false;
        }
        RiverSpline landing = reaches.get(reaches.size() - 1);
        return landing.pointAt(end.getAsDouble()).distanceTo(landing.pointAt(1)) <= POOL_BLEND_REACH;
    }

    ChannelSection at(ChannelSection usual, Vec3 point, double strength, double maxHalfWidth, CrossSection cut, double localGrade) {
        strength *= strengthAt(point);
        if (strength <= 0) {
            return usual;
        }
        double steepness = -Math.expm1(-GRADE_RESPONSE * Math.max(0, gradeAt(point) + localGrade));
        double width = LOCAL_WIDTH_RANGE * noise.noise(point.x / WIDTH_SCALE, 0, point.z / WIDTH_SCALE) - SLOPE_WIDTH_LOSS * steepness;
        double depth = LOCAL_DEPTH_RANGE * noise.noise(point.x / DEPTH_SCALE, 13, point.z / DEPTH_SCALE) - SLOPE_DEPTH_LOSS * steepness;
        double wetRadius = usual.wetRadius() * (1 + strength * width);
        double targetDepth = Math.max(1, usual.depth() * (1 + strength * depth));
        return cut.limit(usual, wetRadius, targetDepth, maxHalfWidth, allowedLoss);
    }

    private double gradeAt(Vec3 point) {
        double weighted = grade;
        double total = 1;
        for (Join join : joins) {
            double distance = horizontalDistance(point, join.point());
            if (distance <= 1e-6) {
                return join.grade();
            }
            if (distance < JOIN_REACH) {
                double weight = JOIN_REACH * smooth(1 - distance / JOIN_REACH) / distance;
                weighted += weight * join.grade();
                total += weight;
            }
        }
        return weighted / total;
    }

    private double strengthAt(Vec3 point) {
        double strength = 1;
        for (Join join : joins) {
            if (join.fixed()) {
                strength = Math.min(strength, smooth(horizontalDistance(point, join.point()) / JOIN_REACH));
            }
        }
        return strength;
    }

    static double localGrade(RiverSpline path, double t) {
        Vec3 start = path.pointAt(0);
        Vec3 end = path.pointAt(1);
        double run = horizontalDistance(start, end);
        if (run <= 2 * GRADE_WINDOW || t == 0 || t == 1) {
            return 0;
        }
        double window = GRADE_WINDOW / run;
        Vec3 before = path.pointAt(Math.max(0, t - window));
        Vec3 after = path.pointAt(Math.min(1, t + window));
        double localRun = horizontalDistance(before, after);
        if (localRun == 0) {
            return 0;
        }
        double relative = (before.y - after.y) / localRun - (start.y - end.y) / run;
        return relative * smooth(Math.min(t, 1 - t) / window);
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    static double smooth(double t) {
        double x = Mth.clamp(t, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private record Join(Vec3 point, double grade, boolean fixed) {}
}
