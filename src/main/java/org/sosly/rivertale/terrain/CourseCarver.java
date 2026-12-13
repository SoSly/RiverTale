package org.sosly.rivertale.terrain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.FeatureHandler;
import org.sosly.rivertale.cell.feature.LakeInlet;
import org.sosly.rivertale.cell.feature.Rapids;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.CarveProposal.SurfaceFlow;
import org.sosly.rivertale.terrain.ChannelSection.Profile;
import org.sosly.rivertale.world.RiverCurrents;

public final class CourseCarver {
    private static final int MAX_REACH = BankProfile.MAX_CHANNEL_HALF_WIDTH + BankProfile.MAX_CHANNEL_BANK_REACH;
    private static final int SAMPLES_PER_CELL_BLOCK = 3;
    private static final double BEND_LOOKAROUND = 4;
    private static final SectionShape USUAL_SHAPE = (usual, segment, fraction, cut) -> usual;

    private CourseCarver() {}

    public static List<CarveProposal> carve(FeatureHandler handler, Cell cell, Watershed watershed, ChunkPos chunk, long seed,
                                           int seaLevel) {
        return carve(handler, cell, watershed, chunk, seed, seaLevel, Profile.COURSE);
    }

    public static List<CarveProposal> carve(FeatureHandler handler, Cell cell, Watershed watershed, ChunkPos chunk, long seed,
                                           int seaLevel, Profile profile) {
        return carve(handler, cell, watershed, chunk, seed, seaLevel, profile, null, searchReach(profile));
    }

    public static List<CarveProposal> carve(FeatureHandler handler, Cell cell, Watershed watershed, ChunkPos chunk, long seed,
                                           int seaLevel, LandingProfile landing, int reach) {
        return carve(handler, cell, watershed, chunk, seed, seaLevel, Profile.COURSE, landing, reach);
    }

    private static List<CarveProposal> carve(FeatureHandler handler, Cell cell, Watershed watershed, ChunkPos chunk, long seed,
                                             int seaLevel, Profile profile, @Nullable LandingProfile landing, int reach) {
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
            reaches = handler.buildWaterlineSplines(cell, entries, exit, seed, seaLevel);
        }
        double outflow = flow.getAsDouble();
        double inflow = entries.isEmpty() ? outflow : watershed.flow(entries.get(0).pos()).orElseThrow();
        Profile sizing = profile == Profile.OPEN_COURSE ? openProfile(cell, watershed, exit) : profile;
        ChannelVariation variation = variation(cell, watershed, seed, exit);
        return carve(reaches, inflow, outflow, chunk, CommonConfig.get().cellBlocks(), sizing, landing, reach, variation,
            handler instanceof Rapids);
    }

    public static Profile openProfile(Cell cell, Watershed watershed, Optional<Cell> exit) {
        if (watershed.hasUnderground(cell.pos())
            || exit.filter(next -> next.feature().handler instanceof LakeInlet).isPresent()) {
            return Profile.COURSE;
        }
        return Profile.OPEN_COURSE;
    }

    public static List<CarveProposal> carve(List<RiverSpline> reaches, double inflow, double outflow, ChunkPos chunk, int cellBlocks) {
        return carve(reaches, inflow, outflow, chunk, cellBlocks, Profile.COURSE);
    }

    public static List<CarveProposal> carve(List<RiverSpline> reaches, double inflow, double outflow, ChunkPos chunk, int cellBlocks,
                                           Profile profile) {
        return carve(reaches, inflow, outflow, chunk, cellBlocks, profile, null);
    }

    public static List<CarveProposal> carve(List<RiverSpline> reaches, double inflow, double outflow, ChunkPos chunk, int cellBlocks,
                                           Profile profile, @Nullable ChannelVariation variation) {
        return carve(reaches, inflow, outflow, chunk, cellBlocks, profile, null, searchReach(profile), variation, false);
    }

    @Nullable
    public static ChannelVariation variation(Cell cell, Watershed watershed, long seed, Optional<Cell> exit) {
        if (exit.filter(next -> next.feature().handler instanceof LakeInlet).isPresent()) {
            return null;
        }
        return ChannelVariation.plan(watershed, cell.pos(), seed, CommonConfig.get().maxChannelAreaLoss());
    }

    private static int searchReach(Profile profile) {
        return profile == Profile.OPEN_COURSE ? BankProfile.MAX_OPEN_CHANNEL_REACH : MAX_REACH;
    }

    private static List<CarveProposal> carve(List<RiverSpline> reaches, double inflow, double outflow, ChunkPos chunk, int cellBlocks,
                                             Profile profile, @Nullable LandingProfile landing, int reach, @Nullable ChannelVariation variation,
                                             boolean rapids) {
        List<Segment> segments = nearbySegments(reaches, chunk, SAMPLES_PER_CELL_BLOCK * cellBlocks, inflow, outflow, profile, reach, variation);
        if (segments.isEmpty()) {
            return List.of();
        }
        SectionShape shape = shape(variation, landing, reaches.get(reaches.size() - 1));
        return carveSegments(segments, chunk, landing, reach, shape, rapids);
    }

    private static SectionShape shape(@Nullable ChannelVariation variation, @Nullable LandingProfile landing, RiverSpline lastReach) {
        if (variation == null) {
            return USUAL_SHAPE;
        }
        Vec3 foot = lastReach.pointAt(0);
        Vec3 poolEnd = landing == null ? foot : lastReach.pointAt(landing.end());
        SectionShape varied = (usual, segment, fraction, cut) -> {
            double t = segment.parameter(fraction);
            RiverSpline waterline = segment.waterline();
            if (waterline.tunnelClearanceAt(t) > 0) {
                return usual;
            }
            Vec3 point = waterline.pointAt(t);
            double strength = 1;
            if (landing != null) {
                if (segment.landing()) {
                    strength = t <= landing.end() ? 0
                        : ChannelVariation.smooth(point.distanceTo(poolEnd) / ChannelVariation.POOL_BLEND_REACH);
                } else {
                    strength = ChannelVariation.smooth(point.distanceTo(foot) / ChannelVariation.POOL_BLEND_REACH);
                }
            }
            double maxHalfWidth = segment.trunk() ? BankProfile.MAX_OPEN_CHANNEL_HALF_WIDTH : BankProfile.MAX_CHANNEL_HALF_WIDTH;
            return variation.at(usual, point, strength, maxHalfWidth, cut, segment.localGrade());
        };
        Map<Segment, Map<Double, ChannelSection>> sections = new IdentityHashMap<>();
        return (usual, segment, fraction, cut) -> {
            if (cut == CrossSection.FACE) {
                return varied.at(usual, segment, fraction, cut);
            }
            return sections.computeIfAbsent(segment, ignored -> new HashMap<>())
                .computeIfAbsent(fraction, t -> varied.at(usual, segment, t, cut));
        };
    }

    public static Function<BlockPos, WetColumn> wetColumns(List<RiverSpline> reaches, double inflow, double outflow,
                                                            int cellBlocks, LandingProfile landing, int reach) {
        List<Segment> segments = nearbySegments(reaches, null, SAMPLES_PER_CELL_BLOCK * cellBlocks, inflow, outflow, Profile.COURSE, reach, null);
        return point -> {
            Projection nearest = nearestAt(point.getX(), point.getZ(), segments, reach);
            if (nearest == null || nearest.segment().steep() || nearest.beyondLip(point.getX(), point.getZ())) {
                return null;
            }
            ChannelSection section = nearest.section();
            ChannelSection expanded = nearest.adjusted(section, landing);
            return new WetColumn(nearest.waterY(), nearest.depth(section) > 0.5, nearest.depth(expanded) > 0.5);
        };
    }

    public static List<CarveProposal> inlet(RiverSpline waterline, double flow, ChunkPos chunk) {
        Vec3 crossing = waterline.pointAt(0);
        Vec3 center = waterline.pointAt(1);
        return carve(List.of(waterline), flow, flow, chunk, CommonConfig.get().cellBlocks()).stream()
            .filter(cut -> (cut.x() + 0.5 - crossing.x) * (center.x - crossing.x)
                + (cut.z() + 0.5 - crossing.z) * (center.z - crossing.z) >= 0)
            .map(cut -> Double.isFinite(cut.bedY()) ? cut.asBedCeiling() : cut).toList();
    }

    private static List<CarveProposal> carveSegments(List<Segment> nearby, ChunkPos chunk, @Nullable LandingProfile landing, int reach,
                                                     SectionShape shape, boolean rapids) {
        List<CarveProposal> proposals = new ArrayList<>();
        Map<Segment, Map<Double, CurrentSlice>> slices = new IdentityHashMap<>();
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                Projection nearest = nearestAt(x, z, nearby, reach);
                if (nearest == null || nearest.segment().steep()) {
                    continue;
                }
                proposeColumn(x, z, nearest, nearby, reach, landing, shape, slices, proposals, rapids);
            }
        }
        for (Segment segment : nearby) {
            if (segment.steep()) {
                RiverSpline original = segment.waterline() instanceof FaceInset.Fitted fitted ? fitted.path() : segment.waterline();
                ChannelSection usual = segment.dimensions().bounds();
                ChannelSection changed = shape.at(usual, segment, 0.5, CrossSection.FACE);
                ChannelSection face = changed.equals(usual) ? null : changed;
                SteepFace.carve(segment.start(), segment.end(), segment.dimensions(), face, original.pointAt(segment.startParam()),
                    original.pointAt(segment.endParam()), segment.curvature(), chunk, proposals);
            }
        }
        return proposals;
    }

    private static List<Segment> nearbySegments(List<RiverSpline> reaches, @Nullable ChunkPos chunk, int budget, double inflow,
                                                double outflow, Profile profile, int reach, @Nullable ChannelVariation variation) {
        List<Segment> nearby = new ArrayList<>();
        visitReaches(reaches, budget, inflow, outflow, profile, (i, steps, startFlow, endFlow, section) ->
            addSegments(nearby, reaches.get(i), chunk, steps, startFlow, endFlow, section, i == reaches.size() - 1, reach, variation));
        return nearby;
    }

    static List<RiverSpline> faceTracks(List<RiverSpline> reaches, double inflow, double outflow, Profile profile) {
        List<RiverSpline> fitted = new ArrayList<>(reaches);
        int budget = SAMPLES_PER_CELL_BLOCK * CommonConfig.get().cellBlocks();
        visitReaches(reaches, budget, inflow, outflow, profile, (i, steps, startFlow, endFlow, section) ->
            fitted.set(i, new FaceInset(reaches.get(i), steps, startFlow, endFlow, section)));
        return List.copyOf(fitted);
    }

    private static void visitReaches(List<RiverSpline> reaches, int budget, double inflow, double outflow, Profile profile,
                                     ReachVisitor visitor) {
        double[] lengths = new double[reaches.size()];
        double total = 0;
        for (int i = 0; i < reaches.size(); i++) {
            RiverSpline spline = reaches.get(i);
            Vec3 start = spline.pointAt(0);
            Vec3 end = spline.pointAt(1);
            lengths[i] = Math.hypot(end.x - start.x, end.z - start.z);
            total += lengths[i];
        }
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
            boolean landing = i == reaches.size() - 1;
            visitor.visit(i, Math.max(1, Mth.ceil(budget * (to - from))), startFlow, endFlow, profile.forReach(landing));
        }
    }

    private static void addSegments(List<Segment> nearby, RiverSpline spline, @Nullable ChunkPos chunk, int steps,
                                    double startFlow, double endFlow, Profile profile, boolean landing, int reach,
                                    @Nullable ChannelVariation variation) {
        boolean trunk = profile == Profile.OPEN_COURSE && supportsTrunk(spline, steps);
        Vec3 start = spline.pointAt(0);
        Vec3 endOfReach = spline.pointAt(1);
        double run = Math.hypot(endOfReach.x - start.x, endOfReach.z - start.z);
        double bendWindow = Math.min(0.25, BEND_LOOKAROUND / run);
        for (int i = 1; i <= steps; i++) {
            double startParam = (double) (i - 1) / steps;
            double endParam = (double) i / steps;
            Vec3 end = spline.pointAt(endParam);
            if (chunk == null || reachesChunk(start, end, chunk, reach)) {
                ChannelSection.Range dimensions = new ChannelSection.Range(Mth.lerp(startParam, startFlow, endFlow),
                    Mth.lerp(endParam, startFlow, endFlow), profile.minimumShare(startParam), profile.minimumShare(endParam));
                boolean open = spline.tunnelClearanceAt(startParam) == 0 && spline.tunnelClearanceAt(endParam) == 0;
                boolean steep = open && SteepFace.applies(start, end);
                double middle = (startParam + endParam) / 2;
                double localGrade = variation == null ? 0 : ChannelVariation.localGrade(spline, middle);
                double curvature = bend(spline, middle, bendWindow);
                nearby.add(new Segment(start, end, spline, startParam, endParam, dimensions, steep, trunk, landing, localGrade,
                    curvature, RiverCurrents.heading(end.subtract(start))));
            }
            start = end;
        }
    }

    private static double bend(RiverSpline path, double t, double window) {
        Vec3 middle = path.pointAt(t);
        Vec3 incoming = middle.subtract(path.pointAt(Math.max(0, t - window)));
        Vec3 outgoing = path.pointAt(Math.min(1, t + window)).subtract(middle);
        double run = (Math.hypot(incoming.x, incoming.z) + Math.hypot(outgoing.x, outgoing.z)) / 2;
        if (run <= 1e-6) {
            return 0;
        }
        double signedTurn = Math.atan2(incoming.x * outgoing.z - incoming.z * outgoing.x, incoming.x * outgoing.x + incoming.z * outgoing.z);
        return -signedTurn / run;
    }

    private static boolean supportsTrunk(RiverSpline spline, int steps) {
        if (spline instanceof FaceInset.Fitted) {
            return false;
        }
        for (int i = 0; i <= steps; i++) {
            if (spline.tunnelClearanceAt((double) i / steps) > 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean reachesChunk(Vec3 start, Vec3 end, ChunkPos chunk, int reach) {
        return Math.min(start.x, end.x) <= chunk.getMaxBlockX() + 0.5 + reach
            && Math.max(start.x, end.x) >= chunk.getMinBlockX() + 0.5 - reach
            && Math.min(start.z, end.z) <= chunk.getMaxBlockZ() + 0.5 + reach
            && Math.max(start.z, end.z) >= chunk.getMinBlockZ() + 0.5 - reach;
    }

    @Nullable
    private static Projection nearestAt(int x, int z, List<Segment> segments, int reach) {
        double bestDistanceSquared = reach * reach;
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

        return nearest == null ? null : new Projection(nearest, nearestFraction, bestDistanceSquared, nearest.leftOf(x + 0.5, z + 0.5));
    }

    private static void proposeColumn(int x, int z, Projection nearest, List<Segment> nearby, int reach,
                                      @Nullable LandingProfile landing, SectionShape shape, Map<Segment, Map<Double, CurrentSlice>> slices,
                                      List<CarveProposal> proposals, boolean rapids) {
        ChannelSection usual = shape.at(nearest.section(), nearest.segment(), nearest.fraction(), CrossSection.BED);
        ChannelSection section = nearest.adjusted(usual, landing);
        int waterY = nearest.waterY();
        double t = nearest.parameter();
        RiverSpline waterline = nearest.segment().waterline();
        int clearance = waterline.tunnelClearanceAt(t);
        if (clearance > 0) {
            clearance = proposeCave(x, z, nearest, section, waterline.mouthProgressAt(t), waterY, clearance, proposals);
        }
        double depth = nearest.depth(section);
        if (depth > 0.5) {
            if (nearest.beyondLip(x, z)) {
                return;
            }
            double bedY = waterY - depth;
            double influence = nearest.influence(section);
            int current = nearest.segment().current();
            if (clearance == 0 && Math.round(waterY - section.depth()) == waterY - 1
                && spillsDown(x, z, nearest, nearby, reach, waterY, landing, shape)) {
                bedY = waterY - 2;
                current = RiverCurrents.falling(nearest.segment().end().subtract(nearest.segment().start()));
            }
            int lowering = waterline.surfaceLoweringAt(t, waterY);
            CarveProposal wet = clearance > 0
                ? CarveProposal.tunnelBed(x, z, bedY, influence, waterY, current, lowering, waterY + clearance)
                : CarveProposal.wetBed(x, z, bedY, influence, waterY, current, lowering);
            CurrentSlice slice = slices.computeIfAbsent(nearest.segment(), ignored -> new HashMap<>())
                .computeIfAbsent(nearest.fraction(), ignored -> nearest.current(usual, landing));
            double across = Math.sqrt(nearest.distanceSquared()) * (nearest.leftBank() ? 1 : -1);
            double surfaceFlow = (slice.wetLeft() + slice.wetRight()) * slice.speedScale();
            proposals.add(wet.withFlow(slice.column(across), new SurfaceFlow(surfaceFlow, rapids)));
            return;
        }
        if (clearance > 0) {
            return;
        }
        proposeBank(x, z, waterY, nearest, section, proposals);
    }

    private static boolean spillsDown(int x, int z, Projection upper, List<Segment> nearby, int reach, int waterY,
                                      @Nullable LandingProfile landing, SectionShape shape) {
        Vec3 along = upper.segment().end().subtract(upper.segment().start());
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            int dx = direction.getStepX();
            int dz = direction.getStepZ();
            if (dx * along.x + dz * along.z <= 0) {
                continue;
            }
            Projection lower = nearestAt(x + dx, z + dz, nearby, reach);
            if (lower == null || lower.segment().steep() || lower.beyondLip(x + dx, z + dz) || lower.waterY() != waterY - 1
                || lower.segment().waterline().tunnelClearanceAt(lower.parameter()) > 0) {
                continue;
            }
            if (lower.depth(lower.shaped(shape, landing)) > 0.5) {
                return true;
            }
        }
        return false;
    }

    private static void proposeBank(int x, int z, int waterY, Projection nearest, ChannelSection section, List<CarveProposal> proposals) {
        BankProfile bank = bankProfile(nearest, section, waterY);
        if (bank.distance() < bank.reach()) {
            proposals.add(CarveProposal.bank(x, z, waterY, bank.distance(), bank.reach()));
        }
    }

    private static int proposeCave(int x, int z, Projection nearest, ChannelSection section, double progress,
                                   int waterY, int clearance, List<CarveProposal> proposals) {
        BankProfile bank = bankProfile(nearest, section, waterY);
        if (bank.distance() >= bank.reach() || (progress >= 1 && bank.distance() >= CaveSection.MAX_SHOULDER)) {
            return clearance;
        }
        double offset = Math.sqrt(nearest.distanceSquared());
        CaveSection cave = CaveSection.at(x, z, offset, section.wetRadius(), clearance, progress, bank);
        if (progress < 1 || (bank.distance() > 0 && cave.headroom() > cave.shelfRise())) {
            proposals.add(CarveProposal.cave(x, z, cave));
        }
        return Math.max(1, cave.headroom());
    }

    private static BankProfile bankProfile(Projection nearest, ChannelSection section, int waterY) {
        double distance = Math.max(0, Math.sqrt(nearest.distanceSquared()) - section.wetRadius());
        return new BankProfile(waterY, distance, BankProfile.channelReach(section.halfWidth()));
    }

    @FunctionalInterface
    private interface ReachVisitor {
        void visit(int index, int steps, double startFlow, double endFlow, Profile profile);
    }

    @FunctionalInterface
    private interface SectionShape {
        ChannelSection at(ChannelSection usual, Segment segment, double fraction, CrossSection cut);
    }

    public record LandingProfile(double end, PoolShape profile) {}

    @FunctionalInterface
    public interface PoolShape {
        ChannelSection apply(ChannelSection course, double t, boolean leftBank);
    }

    public record WetColumn(int waterY, boolean river, boolean expanded) {}

    private record Projection(Segment segment, double fraction, double distanceSquared, boolean leftBank) {
        ChannelSection section() {
            if (segment.trunk() && segment.waterline().tunnelClearanceAt(parameter()) == 0) {
                return segment.dimensions().openAt(fraction);
            }
            return segment.dimensions().at(fraction);
        }

        ChannelSection shaped(SectionShape shape, @Nullable LandingProfile landing) {
            return adjusted(shape.at(section(), segment, fraction, CrossSection.BED), landing);
        }

        ChannelSection adjusted(ChannelSection section, @Nullable LandingProfile landing) {
            return adjusted(section, landing, leftBank);
        }

        CurrentSlice current(ChannelSection section, @Nullable LandingProfile landing) {
            ChannelSection left = adjusted(section, landing, true);
            ChannelSection right = adjusted(section, landing, false);
            Vec3 across = SteepFace.across(segment.end().subtract(segment.start()));
            Vec3 center = segment.start().lerp(segment.end(), fraction);
            double bend = Mth.clamp(segment.curvature() * (left.wetRadius() + right.wetRadius()) / 2, -1, 1);
            return CurrentSlice.measure(CrossSection.BED, left, right, center, across, bend, segment.dimensions().flow(fraction));
        }

        private ChannelSection adjusted(ChannelSection section, @Nullable LandingProfile landing, boolean left) {
            return landing == null || !segment.landing() ? section : landing.profile().apply(section, parameter(), left);
        }

        double depth(ChannelSection section) {
            return section.depth() * influence(section);
        }

        double influence(ChannelSection section) {
            return 1 - distanceSquared / (section.halfWidth() * section.halfWidth());
        }

        boolean beyondLip(int x, int z) {
            if (fraction != 1 || segment.endParam() != 1 || !(segment.waterline() instanceof FaceInset.Fitted fitted) || !fitted.endsAtFall()) {
                return false;
            }
            Vec3 end = segment.end();
            return (x + 0.5 - end.x) * (end.x - segment.start().x) + (z + 0.5 - end.z) * (end.z - segment.start().z) > 0;
        }

        double parameter() {
            return segment.parameter(fraction);
        }

        int waterY() {
            return Mth.floor(segment.waterline().pointAt(parameter()).y);
        }
    }

    private record Segment(Vec3 start, Vec3 end, RiverSpline waterline, double startParam, double endParam,
                           ChannelSection.Range dimensions, boolean steep, boolean trunk, boolean landing, double localGrade,
                           double curvature, int current) {
        double parameter(double fraction) {
            return Mth.lerp(fraction, startParam, endParam);
        }

        boolean leftOf(double x, double z) {
            return (end.x - start.x) * (z - start.z) >= (end.z - start.z) * (x - start.x);
        }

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
