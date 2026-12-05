package org.sosly.rivertale.cell.feature;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.ChannelSection.Profile;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.world.RiverCurrents;
import org.sosly.rivertale.world.RiverShaping;

final class CourseCarver {
    private static final int MAX_REACH = BankProfile.MAX_CHANNEL_HALF_WIDTH + BankProfile.MAX_CHANNEL_BANK_REACH;
    private static final int SAMPLES_PER_CELL_BLOCK = 3;

    private CourseCarver() {}

    static List<CarveProposal> carve(FeatureHandler handler, Cell cell, Watershed watershed, ChunkPos chunk, long seed) {
        OptionalDouble flow = watershed.flow(cell.pos());
        if (cell.cellY().isEmpty() || flow.isEmpty()) {
            return List.of();
        }
        List<Cell> entries = watershed.upstream(cell.pos()).stream().map(watershed::elevatedCell).toList();
        if (entries.size() > 1) {
            throw new IllegalArgumentException("A course cannot have multiple upstream cells");
        }
        Optional<Cell> exit = Optional.ofNullable(watershed.downstream(cell.pos())).map(watershed::elevatedCell);
        List<RiverSpline> reaches = watershed.waterlineSplines(cell.pos());
        if (reaches.isEmpty()) {
            reaches = handler.buildWaterlineSplines(cell, entries, exit, seed, RiverShaping.getSeaLevel());
        }
        double outflow = flow.getAsDouble();
        double inflow = entries.isEmpty() ? outflow : watershed.flow(entries.get(0).pos()).orElseThrow();
        return carve(reaches, inflow, outflow, chunk, CommonConfig.get().cellBlocks());
    }

    static List<CarveProposal> carve(List<RiverSpline> reaches, double inflow, double outflow, ChunkPos chunk, int cellBlocks) {
        return carve(reaches, inflow, outflow, chunk, cellBlocks, Profile.COURSE);
    }

    static List<CarveProposal> carve(List<RiverSpline> reaches, double inflow, double outflow, ChunkPos chunk, int cellBlocks,
                                     Profile profile) {
        return carveSegments(nearbySegments(reaches, chunk, SAMPLES_PER_CELL_BLOCK * cellBlocks, inflow, outflow, profile), chunk);
    }

    static List<CarveProposal> inlet(RiverSpline waterline, double flow, ChunkPos chunk) {
        Vec3 crossing = waterline.pointAt(0);
        Vec3 center = waterline.pointAt(1);
        return carve(List.of(waterline), flow, flow, chunk, CommonConfig.get().cellBlocks()).stream()
            .filter(cut -> (cut.x() + 0.5 - crossing.x) * (center.x - crossing.x)
                + (cut.z() + 0.5 - crossing.z) * (center.z - crossing.z) >= 0)
            .map(cut -> cut.bank() == null && cut.face() == null ? cut.asBedCeiling() : cut).toList();
    }

    private static List<CarveProposal> carveSegments(List<Segment> nearby, ChunkPos chunk) {
        if (nearby.isEmpty()) {
            return List.of();
        }

        List<CarveProposal> proposals = new ArrayList<>();
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                CarveProposal proposal = proposalAt(x, z, nearby);
                if (proposal != null) {
                    proposals.add(proposal);
                }
            }
        }
        for (Segment segment : nearby) {
            if (segment.steep()) {
                SteepFace.carve(segment.start(), segment.end(), segment.dimensions(), chunk, proposals);
            }
        }
        return proposals;
    }

    private static List<Segment> nearbySegments(List<RiverSpline> reaches, ChunkPos chunk, int budget,
                                                double inflow, double outflow, Profile profile) {
        double[] lengths = new double[reaches.size()];
        double total = 0;
        for (int i = 0; i < reaches.size(); i++) {
            RiverSpline reach = reaches.get(i);
            Vec3 start = reach.pointAt(0);
            Vec3 end = reach.pointAt(1);
            lengths[i] = Math.hypot(end.x - start.x, end.z - start.z);
            total += lengths[i];
        }
        List<Segment> nearby = new ArrayList<>();
        double distance = 0;
        for (int i = 0; i < reaches.size(); i++) {
            if (lengths[i] == 0) {
                continue;
            }
            double from = distance / total;
            distance += lengths[i];
            double to = distance / total;
            double startFlow = Mth.lerp(from, inflow, outflow);
            double endFlow = Mth.lerp(to, inflow, outflow);
            addSegments(nearby, reaches.get(i), chunk, Math.max(1, Mth.ceil(budget * (to - from))), startFlow, endFlow,
                profile.forReach(i == reaches.size() - 1));
        }
        return nearby;
    }

    private static void addSegments(List<Segment> nearby, RiverSpline spline, ChunkPos chunk, int steps,
                                    double startFlow, double endFlow, Profile profile) {
        Vec3 start = spline.pointAt(0);
        for (int i = 1; i <= steps; i++) {
            double startParam = (double) (i - 1) / steps;
            double endParam = (double) i / steps;
            Vec3 end = spline.pointAt(endParam);
            if (reachesChunk(start, end, chunk)) {
                ChannelSection.Range dimensions = new ChannelSection.Range(Mth.lerp(startParam, startFlow, endFlow),
                    Mth.lerp(endParam, startFlow, endFlow), profile.minimumShare(startParam), profile.minimumShare(endParam));
                boolean steep = spline.tunnelClearanceAt(startParam) == 0 && spline.tunnelClearanceAt(endParam) == 0
                    && SteepFace.applies(start, end);
                nearby.add(new Segment(start, end, spline, startParam, endParam, dimensions, steep,
                    RiverCurrents.heading(end.subtract(start))));
            }
            start = end;
        }
    }

    private static boolean reachesChunk(Vec3 start, Vec3 end, ChunkPos chunk) {
        return Math.min(start.x, end.x) <= chunk.getMaxBlockX() + 0.5 + MAX_REACH
            && Math.max(start.x, end.x) >= chunk.getMinBlockX() + 0.5 - MAX_REACH
            && Math.min(start.z, end.z) <= chunk.getMaxBlockZ() + 0.5 + MAX_REACH
            && Math.max(start.z, end.z) >= chunk.getMinBlockZ() + 0.5 - MAX_REACH;
    }

    private static CarveProposal proposalAt(int x, int z, List<Segment> segments) {
        double bestDistanceSquared = MAX_REACH * MAX_REACH;
        Segment nearest = null;
        double nearestFraction = 0;
        for (Segment segment : segments) {
            double u = segment.project(x + 0.5, z + 0.5);
            double dx = Mth.lerp(u, segment.start().x, segment.end().x) - (x + 0.5);
            double dz = Mth.lerp(u, segment.start().z, segment.end().z) - (z + 0.5);
            double distanceSquared = dx * dx + dz * dz;
            if (distanceSquared < bestDistanceSquared) {
                bestDistanceSquared = distanceSquared;
                nearest = segment;
                nearestFraction = u;
            }
        }

        if (nearest == null || nearest.steep()) {
            return null;
        }
        ChannelSection section = nearest.dimensions().at(nearestFraction);
        double halfWidth = section.halfWidth();
        double depth = section.depth();
        double influence = 1 - bestDistanceSquared / (halfWidth * halfWidth);
        double t = Mth.lerp(nearestFraction, nearest.startParam(), nearest.endParam());
        int waterY = Mth.floor(nearest.waterline().pointAt(t).y);
        int clearance = nearest.waterline().tunnelClearanceAt(t);
        if (influence * depth > 0.5) {
            double bedY = waterY - depth * influence;
            int lowering = nearest.waterline().surfaceLoweringAt(t, waterY);
            return clearance > 0
                ? CarveProposal.tunnelBed(x, z, bedY, influence, waterY, nearest.current(), lowering, waterY + clearance)
                : CarveProposal.wetBed(x, z, bedY, influence, waterY, nearest.current(), lowering);
        }
        if (clearance > 0) {
            return null;
        }
        double wetRadius = halfWidth * Math.sqrt(1 - 0.5 / depth);
        double distance = Math.sqrt(bestDistanceSquared) - wetRadius;
        double reach = BankProfile.channelReach(halfWidth);
        if (distance >= reach) {
            return null;
        }
        return CarveProposal.bank(x, z, waterY, Math.max(0, distance), reach);
    }

    private record Segment(Vec3 start, Vec3 end, RiverSpline waterline, double startParam, double endParam,
                           ChannelSection.Range dimensions, boolean steep, int current) {
        double project(double x, double z) {
            double dx = end.x - start.x;
            double dz = end.z - start.z;
            double lengthSquared = dx * dx + dz * dz;
            if (lengthSquared == 0) {
                return 0;
            }
            return Mth.clamp(((x - start.x) * dx + (z - start.z) * dz) / lengthSquared, 0, 1);
        }
    }
}
