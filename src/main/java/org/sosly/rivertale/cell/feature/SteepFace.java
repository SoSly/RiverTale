package org.sosly.rivertale.cell.feature;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.WaterSpeed;
import org.sosly.rivertale.world.RiverCurrents;

final class SteepFace {
    private static final double JOINT_OVERLAP = 0.5;
    static final double OUTWARD_CLEARANCE = 1;
    static final int EXTRA_INWARD_DEPTH = 1;

    private SteepFace() {}

    static boolean applies(Vec3 start, Vec3 end) {
        double run = Math.hypot(end.x - start.x, end.z - start.z);
        return run > 0 && start.y - end.y >= run;
    }

    static Vec3 across(Vec3 delta) {
        double run = Math.hypot(delta.x, delta.z);
        return run > 0 ? new Vec3(-delta.z / run, 0, delta.x / run) : new Vec3(0, 0, 1);
    }

    static void carve(Vec3 start, Vec3 end, ChannelSection.Range dimensions, @Nullable ChannelSection changed,
                      Vec3 originalStart, Vec3 originalEnd, double curvature, ChunkPos chunk, List<CarveProposal> proposals) {
        Vec3 delta = end.subtract(start);
        double length = delta.length();
        Vec3 along = delta.scale(1 / length);
        Vec3 across = across(delta);
        Vec3 inward = along.cross(across);
        double from = Math.max(0, start.subtract(originalStart).dot(inward));
        double to = Math.max(0, end.subtract(originalEnd).dot(inward));
        ChannelSection mid = changed == null ? dimensions.at(0.5) : changed;
        double bend = Mth.clamp(curvature * mid.wetRadius(), -1, 1);
        CurrentSlice velocity = CurrentSlice.measure(CrossSection.FACE, mid, mid, start.lerp(end, 0.5), across, bend, dimensions.flow(0.5));
        Frame frame = new Frame(start, along, across, inward, length, dimensions, changed, RiverCurrents.falling(along), from, to,
            velocity, mid);
        ChannelSection bounds = changed == null ? dimensions.bounds() : changed;
        double width = bounds.halfWidth();
        double depth = Math.max(OUTWARD_CLEARANCE + Math.max(from, to), bounds.depth() + EXTRA_INWARD_DEPTH);
        double reachX = width * Math.abs(across.x) + depth * Math.abs(inward.x) + JOINT_OVERLAP * Math.abs(along.x);
        double reachY = depth * Math.abs(inward.y) + JOINT_OVERLAP * Math.abs(along.y);
        double reachZ = width * Math.abs(across.z) + depth * Math.abs(inward.z) + JOINT_OVERLAP * Math.abs(along.z);
        int minX = Math.max(chunk.getMinBlockX(), Mth.ceil(Math.min(start.x, end.x) - reachX - 0.5));
        int maxX = Math.min(chunk.getMaxBlockX(), Mth.floor(Math.max(start.x, end.x) + reachX - 0.5));
        int minY = Mth.ceil(Math.min(start.y, end.y) - reachY - 0.5);
        int maxY = Mth.floor(Math.max(start.y, end.y) + reachY - 0.5);
        int minZ = Math.max(chunk.getMinBlockZ(), Mth.ceil(Math.min(start.z, end.z) - reachZ - 0.5));
        int maxZ = Math.min(chunk.getMaxBlockZ(), Mth.floor(Math.max(start.z, end.z) + reachZ - 0.5));
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                frame.carveColumn(x, z, minY, maxY, proposals);
            }
        }
    }

    private enum Cut { NONE, AIR, WATER }

    private record Frame(Vec3 origin, Vec3 along, Vec3 across, Vec3 inward, double length, ChannelSection.Range dimensions,
                         @Nullable ChannelSection changed, int current, double from, double to, CurrentSlice velocity, ChannelSection mid) {
        void carveColumn(int x, int z, int minY, int maxY, List<CarveProposal> proposals) {
            double dx = x + 0.5 - origin.x;
            double dz = z + 0.5 - origin.z;
            double lateral = dx * across.x + dz * across.z;
            double alongXZ = dx * along.x + dz * along.z;
            double inwardXZ = dx * inward.x + dz * inward.z;
            int first = minY;
            Cut previous = Cut.NONE;
            for (int y = minY; y <= maxY + 1; y++) {
                double dy = y + 0.5 - origin.y;
                Cut cut = y > maxY ? Cut.NONE : cutAt(alongXZ + dy * along.y, lateral, inwardXZ + dy * inward.y);
                if (cut == previous) {
                    continue;
                }
                if (previous == Cut.WATER) {
                    double widthShare = Math.max(0, 1 - Mth.square(lateral / mid.halfWidth()));
                    double lastWet = widthShare * (mid.depth() + EXTRA_INWARD_DEPTH);
                    WaterSpeed speed = new FaceSpeed(velocity, lateral, inwardXZ + (0.5 - origin.y) * inward.y, inward.y, lastWet);
                    proposals.add(CarveProposal.wetFace(x, z, first, y - 1, current).withWaterSpeed(speed));
                } else if (previous == Cut.AIR) {
                    proposals.add(CarveProposal.face(x, z, first, y - 1));
                }
                first = y;
                previous = cut;
            }
        }

        private Cut cutAt(double distance, double lateral, double depth) {
            if (distance < -JOINT_OVERLAP || distance > length + JOINT_OVERLAP) {
                return Cut.NONE;
            }
            double u = Mth.clamp(distance / length, 0, 1);
            ChannelSection section = changed == null ? dimensions.at(u) : changed;
            double offset = lateral / section.halfWidth();
            double profile = 1 - offset * offset;
            double channelDepth = section.depth();
            if (profile * channelDepth <= 0.5) {
                return Cut.NONE;
            }
            if (depth < -OUTWARD_CLEARANCE) {
                return depth >= -OUTWARD_CLEARANCE - Mth.lerp(u, from, to) ? Cut.AIR : Cut.NONE;
            }
            return depth < profile * (channelDepth + EXTRA_INWARD_DEPTH) ? Cut.WATER : Cut.NONE;
        }
    }

    private record FaceSpeed(CurrentSlice velocity, double across, double inset, double pitch, double lastWet) implements WaterSpeed {
        @Override
        public double at(int y, int bottom, int top) {
            double depth = inset + y * pitch;
            return velocity.at(across, (lastWet - depth) / (lastWet + OUTWARD_CLEARANCE));
        }
    }
}
