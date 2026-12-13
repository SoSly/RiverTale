package org.sosly.rivertale.river;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.config.CacheConfig;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.core.BoundaryType;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.FlowDirection;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.metric.Store;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RootPathsTest {
    private static final RegionPos CENTER = new RegionPos(0, 0);
    private static final Set<RegionPos> NINE = Set.copyOf(CENTER.neighborhood());
    private final Map<RegionPos, Region> regions = new HashMap<>();
    private final Map<CellPos, Cell> cells = new HashMap<>();
    private final Set<RegionPos> inspectedRegions = new HashSet<>();
    private final Set<CellPos> inspectedCells = new HashSet<>();
    private CommonConfig original;

    @BeforeEach
    void setUp() {
        original = CommonConfig.get();
        CommonConfig.set(new CommonConfig(8, 1, 1, true, false, 0, 0, 16, 0, 512, 0.5,
            SourceConfig.DEFAULT, CacheConfig.DEFAULT, false, 64, 0, 16, 4));
        Store.clear();
    }

    @AfterEach
    void tearDown() {
        CommonConfig.set(original);
        Store.clear();
    }

    @Test
    void anOutsideCoastSuppliesTheOutletWithoutStartingAReverseSearchThere() {
        CellPos head = new CellPos(15, 3);
        CellPos mouth = new CellPos(29, 3);
        CellPos sibling = new CellPos(26, -3);
        CellPos remoteJoin = new CellPos(26, 3);
        BlockPos seaOutlet = new CellPos(30, 3).getMiddleBlockPosition(96);
        putRegion(head.getRegion(), RegionType.INLAND);
        putRegion(new RegionPos(2, 0), RegionType.FLUVIAL);
        putRegion(sibling.getRegion(), RegionType.FLUVIAL);
        putRegion(mouth.getRegion(), RegionType.COASTAL, ocean(mouth, FlowDirection.EAST));
        east(head, mouth);
        south(sibling, remoteJoin);
        source(head, FlowDirection.EAST);
        source(sibling, FlowDirection.SOUTH);
        FinalizedPaths cache = new FinalizedPaths();

        RiverPreparation.Selection selected = select(NINE, cache);
        assertEquals(Set.of(head), sources(selected));
        assertFalse(inspectedRegions.contains(sibling.getRegion()));
        assertFalse(inspectedCells.contains(sibling));
        assertEquals(1, Store.getTimer(FlowlineTracer.class, "trace").count());
        Map<RegionPos, RiverRegion> first = assembleToSea(NINE, selected, cache, seaOutlet);
        assertEquals(NINE, first.keySet());
        assertFalse(first.containsKey(mouth.getRegion()));
        Watershed watershed = first.get(head.getRegion()).watershedAt(head);
        assertEquals(mouth, watershed.terminus(head).orElseThrow());
        assertEquals(1, watershed.upstream(remoteJoin).size());
        List<RiverSpline> mouthSplines = watershed.waterlineSplines(mouth);
        assertFalse(mouthSplines.isEmpty());
        assertEquals(seaOutlet.getY(), mouthSplines.get(mouthSplines.size() - 1).pointAt(1).y);
        assertEquals(seaOutlet.getX() + 0.5, mouthSplines.get(mouthSplines.size() - 1).pointAt(1).x);

        Set<RegionPos> coastalRoot = Set.of(mouth.getRegion());
        RiverPreparation.Selection fromCoast = select(coastalRoot, cache);
        assertEquals(Set.of(head, sibling), sources(fromCoast));
        assertTrue(inspectedCells.contains(sibling));
        Map<RegionPos, RiverRegion> later = assembleToSea(coastalRoot, fromCoast, cache, seaOutlet);
        assertEquals(2, later.get(mouth.getRegion()).watershedAt(sibling).upstream(remoteJoin).size());
        RiverRegion rebuilt = assembleToSea(NINE, select(NINE, cache), cache, seaOutlet).get(head.getRegion());
        assertSame(watershed.waterlineSplines(head).get(0), rebuilt.watershedAt(head).waterlineSplines(head).get(0));
        FinalizedPaths reverse = new FinalizedPaths();
        assembleToSea(coastalRoot, select(coastalRoot, reverse), reverse, seaOutlet);
        RiverRegion afterCoast = assembleToSea(NINE, select(NINE, reverse), reverse, seaOutlet).get(head.getRegion());
        assertEquals(points(watershed, head), points(afterCoast.watershedAt(head), head));
    }

    @Test
    void anOutsideJunctionDiscoversOnlyItsPlausibleFeedersWhenCarveCrossesTheRootEdge() {
        CellPos head = new CellPos(15, 6);
        CellPos feeder = new CellPos(32, 10);
        CellPos unrelatedInland = new CellPos(36, 15);
        CellPos unrelatedFluvial = new CellPos(29, 15);
        CellPos junction = new CellPos(16, 10);
        CellPos mouth = new CellPos(16, 14);
        CellPos separateMouth = new CellPos(22, 15);
        configureBend(head, mouth, separateMouth);
        putRegion(feeder.getRegion(), RegionType.INLAND);
        west(feeder, junction);
        source(feeder, FlowDirection.WEST);
        west(unrelatedInland, separateMouth);
        source(unrelatedInland, FlowDirection.WEST);
        source(unrelatedFluvial, FlowDirection.WEST);
        ToIntFunction<BlockPos> crossing = pos -> pos.equals(new CellPos(17, 10).getCrossingBlockPosition(junction, 0)) ? 95 : 98;
        Set<RegionPos> coastalRoot = Set.of(mouth.getRegion());

        FinalizedPaths firstCache = new FinalizedPaths();
        RiverPreparation.Selection first = select(NINE, firstCache);
        assertEquals(Set.of(head, feeder), sources(first));
        assertEquals(2, Store.getTimer(FlowlineTracer.class, "trace").count());
        assertFalse(inspectedCells.contains(unrelatedFluvial));
        assertFalse(inspectedCells.contains(unrelatedInland));
        RiverRegion insideFirst = assemble(NINE, first, firstCache, crossing).get(head.getRegion());
        Watershed plan = insideFirst.watershedAt(junction);
        assertEquals(2, plan.upstream(junction).size());
        CarveProposal firstCut = edgeCut(insideFirst);
        assertEquals(94, firstCut.water().topY());

        RiverPreparation.Selection coastal = select(coastalRoot, firstCache);
        assertEquals(Set.of(head, feeder, unrelatedInland, unrelatedFluvial), sources(coastal));
        RiverRegion coastLater = assemble(coastalRoot, coastal, firstCache, crossing).get(mouth.getRegion());
        assertEquals(firstCut, edgeCut(coastLater));

        FinalizedPaths reverseCache = new FinalizedPaths();
        RiverRegion coastFirst = assemble(coastalRoot, select(coastalRoot, reverseCache), reverseCache, crossing).get(mouth.getRegion());
        RiverRegion insideLater = assemble(NINE, select(NINE, reverseCache), reverseCache, crossing).get(head.getRegion());
        assertEquals(firstCut, edgeCut(coastFirst));
        assertEquals(firstCut, edgeCut(insideLater));
    }

    @Test
    void aPlausibleFeedersPreferredSeparateMouthIsValidatedWithoutPublishingThatPath() {
        CellPos head = new CellPos(15, 6);
        CellPos candidate = new CellPos(25, 10);
        CellPos junction = new CellPos(16, 10);
        CellPos mouth = new CellPos(16, 14);
        CellPos separateMouth = new CellPos(20, 12);
        configureBend(head, mouth, separateMouth);
        west(new CellPos(24, 10), junction);
        source(candidate, FlowDirection.SOUTHWEST, FlowDirection.WEST);
        flow(new CellPos(24, 11), FlowDirection.SOUTHWEST);
        west(new CellPos(23, 12), separateMouth);
        CellPos lastBeforeMouth = new CellPos(21, 12);
        Region coast = regions.get(mouth.getRegion());
        regions.put(coast.pos(), coast.withBoundaries(List.of(ocean(mouth, FlowDirection.SOUTH),
            new Boundary(separateMouth, separateMouth.relative(FlowDirection.SOUTH), BoundaryType.BASIN))));

        RiverPreparation.Selection separate = select(NINE, new FinalizedPaths());
        assertEquals(Set.of(head), sources(separate));
        assertTrue(inspectedCells.contains(lastBeforeMouth));
        assertFalse(separate.terrain().cells().containsKey(lastBeforeMouth));
        assertEquals(2, Store.getTimer(FlowlineTracer.class, "trace").count());

        cells.put(lastBeforeMouth, RiverWorld.land(lastBeforeMouth, 100, Feature.NONE, List.of()));
        RiverPreparation.Selection diverted = select(NINE, new FinalizedPaths());
        assertEquals(Set.of(head, candidate), sources(diverted));
        assertTrue(diverted.paths().stream().filter(path -> path.cells().get(0).equals(candidate))
            .allMatch(path -> path.terminus().equals(mouth)));
    }

    @Test
    void sameTypeCoastsDoNotOpenAnUpstreamFluvialSearch() {
        RegionPos root = new RegionPos(0, 0);
        putRegion(root, RegionType.COASTAL);
        putRegion(new RegionPos(1, 0), RegionType.COASTAL);
        CellPos mouth = new CellPos(22, 3);
        putRegion(mouth.getRegion(), RegionType.COASTAL, ocean(mouth, FlowDirection.SOUTH));
        CellPos source = new CellPos(24, 3);
        putRegion(source.getRegion(), RegionType.FLUVIAL);
        west(source, mouth);
        source(source, FlowDirection.WEST);

        assertTrue(select(Set.of(root), new FinalizedPaths()).paths().isEmpty());
        assertFalse(inspectedRegions.contains(source.getRegion()));
        assertFalse(inspectedCells.contains(source));
        assertEquals(Set.of(source), sources(select(Set.of(mouth.getRegion()), new FinalizedPaths())));
    }

    private void configureBend(CellPos head, CellPos mouth, CellPos separateMouth) {
        putRegion(head.getRegion(), RegionType.INLAND);
        putRegion(new RegionPos(2, 0), RegionType.FLUVIAL);
        putRegion(new RegionPos(3, 1), RegionType.FLUVIAL);
        putRegion(new RegionPos(1, 1), RegionType.COASTAL);
        putRegion(mouth.getRegion(), RegionType.COASTAL, ocean(mouth, FlowDirection.SOUTH), ocean(separateMouth, FlowDirection.SOUTH));
        source(head, FlowDirection.EAST);
        south(new CellPos(16, 6), mouth);
    }

    private CarveProposal edgeCut(RiverRegion region) {
        CellPos course = new CellPos(16, 11);
        BlockPos column = new BlockPos(255, 0, 191);
        assertTrue(NINE.contains(new RegionPos(column)));
        assertFalse(NINE.contains(course.getRegion()));
        Watershed watershed = region.watershedAt(course);
        Cell cell = region.cells().get(course).cell();
        return cell.feature().handler.carve(cell, watershed, new ChunkPos(column), 0, 63).stream()
            .filter(cut -> cut.x() == column.getX() && cut.z() == column.getZ() && cut.water() != null)
            .findFirst().orElseThrow();
    }

    private RiverPreparation.Selection select(Set<RegionPos> roots, FinalizedPaths paths) {
        return RiverPreparation.select(roots, RiverGraph.directed(pos -> {
            inspectedRegions.add(pos);
            return region(pos);
        }, pos -> region(pos).type(), pos -> cells.containsKey(pos) ? cells.get(pos).flowDirections() : List.of(), pos -> {
            inspectedCells.add(pos);
            return cells.containsKey(pos) ? cells.get(pos) : RiverWorld.land(pos, 100, Feature.NONE, List.of());
        }, 0, CommonConfig.get().awayStepAllowance(), 63), paths, () -> { });
    }

    private static Map<RegionPos, RiverRegion> assemble(Set<RegionPos> roots, RiverPreparation.Selection selected,
                                                        FinalizedPaths paths, ToIntFunction<BlockPos> ground) {
        return RiverNetwork.assemble(roots, selected, ground, bound -> Optional.empty(), 0, () -> { }, paths);
    }

    private static Map<RegionPos, RiverRegion> assembleToSea(Set<RegionPos> roots, RiverPreparation.Selection selected,
                                                             FinalizedPaths paths, BlockPos seaOutlet) {
        return RiverNetwork.assemble(roots, selected, pos -> 98, bound -> Optional.of(seaOutlet), 0, () -> { }, paths);
    }

    private static List<Vec3> points(Watershed watershed, CellPos cell) {
        return watershed.waterlineSplines(cell).stream().flatMap(path -> path.previewPoints().stream()).toList();
    }

    private static Set<CellPos> sources(RiverPreparation.Selection selection) {
        Set<CellPos> result = new HashSet<>();
        selection.paths().forEach(path -> result.add(path.cells().get(0)));
        return result;
    }

    private void putRegion(RegionPos pos, RegionType type, Boundary... boundaries) {
        regions.put(pos, new Region(pos, type, List.of(boundaries)));
    }

    private Region region(RegionPos pos) {
        return regions.getOrDefault(pos, new Region(pos, RegionType.OCEANIC));
    }

    private Boundary ocean(CellPos land, FlowDirection direction) {
        return new Boundary(land, land.relative(direction), BoundaryType.OCEAN);
    }

    private void source(CellPos pos, FlowDirection... directions) {
        cells.put(pos, RiverWorld.land(pos, 100, Feature.SNOWMELT, List.of(directions)));
    }

    private void flow(CellPos pos, FlowDirection direction) {
        cells.put(pos, RiverWorld.land(pos, 100, Feature.NONE, List.of(direction)));
    }

    private void east(CellPos start, CellPos end) {
        for (int x = start.x(); x < end.x(); x++) {
            flow(new CellPos(x, start.z()), FlowDirection.EAST);
        }
    }

    private void west(CellPos start, CellPos end) {
        for (int x = start.x(); x > end.x(); x--) {
            flow(new CellPos(x, start.z()), FlowDirection.WEST);
        }
    }

    private void south(CellPos start, CellPos end) {
        for (int z = start.z(); z < end.z(); z++) {
            flow(new CellPos(start.x(), z), FlowDirection.SOUTH);
        }
    }
}
