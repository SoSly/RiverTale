package org.sosly.rivertale.cell.feature;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.world.RiverCurrents;

final class SteepFace {
    private static final double JOINT_OVERLAP = 0.5;
    private static final double OUTWARD_CLEARANCE = 1;
    private static final int EXTRA_INWARD_DEPTH = 1;

    private SteepFace() {}

    static boolean applies(Vec3 start, Vec3 end) {
        double run = Math.hypot(end.x - start.x, end.z - start.z);
        return run > 0 && start.y - end.y >= run;
    }

    static void carve(Vec3 start, Vec3 end, ChannelSection.Range dimensions, ChunkPos chunk, List<CarveProposal> proposals) {
        Vec3 delta = end.subtract(start);
        double length = delta.length();
        Vec3 along = delta.scale(1 / length);
        double run = Math.hypot(delta.x, delta.z);
        Vec3 across = new Vec3(-delta.z / run, 0, delta.x / run);
        Vec3 inward = along.cross(across);
        Frame frame = new Frame(start, along, across, inward, length, dimensions, RiverCurrents.falling(along));
        ChannelSection bounds = dimensions.bounds();
        double width = bounds.halfWidth();
        double depth = Math.max(OUTWARD_CLEARANCE, bounds.depth() + EXTRA_INWARD_DEPTH);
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

    private record Frame(Vec3 origin, Vec3 along, Vec3 across, Vec3 inward, double length, ChannelSection.Range dimensions,
                         int current) {
        void carveColumn(int x, int z, int minY, int maxY, List<CarveProposal> proposals) {
            double dx = x + 0.5 - origin.x;
            double dz = z + 0.5 - origin.z;
            double lateral = dx * across.x + dz * across.z;
            double alongXZ = dx * along.x + dz * along.z;
            double inwardXZ = dx * inward.x + dz * inward.z;
            int first = minY;
            boolean cutting = false;
            for (int y = minY; y <= maxY; y++) {
                double dy = y + 0.5 - origin.y;
                boolean inside = contains(alongXZ + dy * along.y, lateral, inwardXZ + dy * inward.y);
                if (inside && !cutting) {
                    first = y;
                } else if (!inside && cutting) {
                    proposals.add(CarveProposal.wetFace(x, z, first, y - 1, current));
                }
                cutting = inside;
            }
            if (cutting) {
                proposals.add(CarveProposal.wetFace(x, z, first, maxY, current));
            }
        }

        private boolean contains(double distance, double lateral, double depth) {
            if (distance < -JOINT_OVERLAP || distance > length + JOINT_OVERLAP || depth < -OUTWARD_CLEARANCE) {
                return false;
            }
            ChannelSection section = dimensions.at(Mth.clamp(distance / length, 0, 1));
            double offset = lateral / section.halfWidth();
            double profile = 1 - offset * offset;
            double channelDepth = section.depth();
            return profile * channelDepth > 0.5 && depth < profile * (channelDepth + EXTRA_INWARD_DEPTH);
        }
    }
}
