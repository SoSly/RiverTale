package org.sosly.rivertale.cell.feature;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.ChannelSection;
import org.sosly.rivertale.terrain.SteepFace;

public record WaterfallHideout(Vec3 entrance, Vec3 inward, double curtainDepth, int floor) {
    private static final int MIN_DROP = 12;
    private static final double MAX_DRIFT = 2;
    private static final int ODDS = 10;
    private static final long SALT = 0x53312D2FCE90AEB3L;
    private static final int ROOM_TOP = 7;
    private static final int SHELL = 2;
    private static final double WIDTH = 3.5;
    private static final double DEPTH = 7;

    public static Optional<WaterfallHideout> plan(CellPos cell, List<RiverSpline> reaches, double flow, long seed,
                                                   ToIntFunction<BlockPos> ground) {
        if (reaches.size() != 4 || !selected(cell, seed)) {
            return Optional.empty();
        }
        RiverSpline fall = reaches.get(2);
        Vec3 lip = fall.pointAt(0);
        Vec3 foot = fall.pointAt(1);
        if (lip.y - foot.y < MIN_DROP || !vertical(fall, lip)) {
            return Optional.empty();
        }
        Vec3 delta = lip.subtract(foot);
        Vec3 inward = new Vec3(delta.x, 0, delta.z).normalize();
        if (inward.equals(Vec3.ZERO)) {
            delta = reaches.get(1).pointAt(0).subtract(reaches.get(3).pointAt(1));
            inward = new Vec3(delta.x, 0, delta.z).normalize();
        }
        if (inward.equals(Vec3.ZERO)) {
            return Optional.empty();
        }
        int floor = Mth.floor(foot.y) + 2;
        Vec3 entrance = atHeight(fall, floor + 2);
        double curtainDepth = ChannelSection.course(flow).depth() + SteepFace.EXTRA_INWARD_DEPTH;
        WaterfallHideout cave = new WaterfallHideout(entrance, inward, curtainDepth, floor);
        return cave.enclosed(ground) ? Optional.of(cave) : Optional.empty();
    }

    static boolean selected(CellPos cell, long seed) {
        return new SplittableRandom(seed ^ cell.toLong() ^ SALT).nextInt(ODDS) == 0;
    }

    private static boolean vertical(RiverSpline fall, Vec3 lip) {
        int steps = Math.max(16, Mth.ceil(lip.y - fall.pointAt(1).y));
        Vec3 previous = lip;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            Vec3 point = fall.pointAt(t);
            double run = Math.hypot(point.x - previous.x, point.z - previous.z);
            if (Math.hypot(point.x - lip.x, point.z - lip.z) > MAX_DRIFT + 1e-9 || fall.tunnelClearanceAt(t) > 0
                || (i > 0 && (point.y >= previous.y || previous.y - point.y < run))) {
                return false;
            }
            previous = point;
        }
        return true;
    }

    private static Vec3 atHeight(RiverSpline fall, double y) {
        double low = 0;
        double high = 1;
        for (int i = 0; i < 16; i++) {
            double mid = (low + high) / 2;
            if (fall.pointAt(mid).y > y) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return fall.pointAt((low + high) / 2);
    }

    private boolean enclosed(ToIntFunction<BlockPos> ground) {
        int reach = Mth.ceil(curtainDepth + DEPTH + WIDTH + SHELL);
        int x = Mth.floor(entrance.x);
        int z = Mth.floor(entrance.z);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                Offset offset = offset(x + dx, z + dz);
                if (offset.inward() < curtainDepth - 1 || !inside(offset, SHELL)) {
                    continue;
                }
                if (ground.applyAsInt(new BlockPos(x + dx, floor, z + dz)) < floor + ROOM_TOP + SHELL) {
                    return false;
                }
            }
        }
        return true;
    }

    List<CarveProposal> carve(ChunkPos chunk) {
        List<CarveProposal> cuts = new ArrayList<>();
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                Offset offset = offset(x, z);
                if (offset.inward() < 0 || !inside(offset, 0)) {
                    continue;
                }
                double behindCurtain = offset.inward() - curtainDepth;
                int step = behindCurtain <= 1.5 ? 1 : behindCurtain <= 3 ? 2 : 3;
                int top = switch (step) {
                    case 1 -> behindCurtain <= 0.5 ? 2 : 4;
                    case 2 -> 5;
                    default -> ROOM_TOP;
                };
                cuts.add(CarveProposal.face(x, z, floor + step, floor + top).withLushCave());
            }
        }
        return cuts;
    }

    private boolean inside(Offset offset, double shell) {
        double along = offset.inward() - curtainDepth;
        if (along <= 1.5 - shell) {
            return Math.abs(offset.sideways()) <= 0.9 + shell;
        }
        double center = (DEPTH + 1) / 2;
        return Mth.square((along - center + 1) / (center + shell)) + Mth.square(offset.sideways() / (WIDTH + shell)) <= 1
            || (along <= 2 && Math.abs(offset.sideways()) <= 0.9 + shell);
    }

    private Offset offset(int x, int z) {
        double dx = x + 0.5 - entrance.x;
        double dz = z + 0.5 - entrance.z;
        return new Offset(dx * inward.x + dz * inward.z, dx * inward.z - dz * inward.x);
    }

    private record Offset(double inward, double sideways) {}
}
