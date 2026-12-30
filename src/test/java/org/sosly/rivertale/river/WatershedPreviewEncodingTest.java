package org.sosly.rivertale.river;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.CellTag;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.client.ClientRegionCache;
import org.sosly.rivertale.config.CacheConfig;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.GridSettings;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.networking.RegionPacket;
import org.sosly.rivertale.networking.RiverPreviewEncoding;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.PreparedRiverData.CellData;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WatershedPreviewEncodingTest {
    private static final RegionPos CENTER = new RegionPos(0, 0);

    private CommonConfig originalConfig;

    @BeforeEach
    void setUp() {
        originalConfig = CommonConfig.get();
        CommonConfig.set(new CommonConfig(8, 1, 1, false, false, 16, 5, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
    }

    @AfterEach
    void tearDown() {
        CommonConfig.set(originalConfig);
    }

    @Test
    void sendsOnlyValidUnmergedFlowlinesInOrder() {
        Flowline first = flowline(0, 0, 1, 0, 2, 0);
        Flowline invalid = new Flowline(List.of(new CellPos(0, 5)), null, false);
        Flowline merged = flowline(3, 4, 4, 4);
        Flowline second = flowline(0, 7, 1, 7);
        Watershed watershed = Watershed.fromLinks(new CellPos(4, 4), Map.of(new CellPos(3, 4), new CellPos(4, 4)));

        ClientRegionCache.Region sent = send(List.of(first, invalid, merged, second), List.of(watershed));

        assertEquals(List.of(first.cells(), second.cells()), sent.paths().stream()
            .map(path -> path.points().stream().map(ClientRegionCache.Point::pos).toList())
            .toList());
    }

    @Test
    void sendsEachFlowlinePointWithItsPreparedHeight() {
        Flowline flowline = flowline(0, 0, 1, 1, 2, 1);

        ClientRegionCache.Region sent = send(List.of(flowline), List.of());

        assertEquals(List.of(point(0, 0), point(1, 1), point(2, 1)), sent.paths().get(0).points());
    }

    @Test
    void sendsWatershedLinksAsEdgesAndTerminusAsOutlet() {
        CellPos source = new CellPos(2, 2);
        CellPos middle = new CellPos(3, 2);
        CellPos terminus = new CellPos(4, 2);
        Watershed watershed = Watershed.fromLinks(terminus, Map.of(source, middle, middle, terminus));

        ClientRegionCache.Region sent = send(List.of(), List.of(watershed));

        assertEquals(Set.of(edge(source, middle), edge(middle, terminus)), new HashSet<>(sent.edges()));
        assertEquals(List.of(point(4, 2)), sent.outlets());
    }

    @Test
    void sendsAssignedElevationsForRiverBordersPathsAndMarkers() {
        CellPos source = new CellPos(2, 2);
        CellPos terminus = new CellPos(3, 2);
        CellPos other = new CellPos(1, 2);
        Map<CellPos, CellData> samples = Map.of(
            source, sample(source, Feature.NONE), terminus, sample(terminus, Feature.NONE));
        PreparedRiverData data = new PreparedRiverData(Map.of(), samples, Map.of(), Map.of(), Map.of(), Map.of(), 0, 63);
        int assignedY = height(source) - 4;
        Watershed watershed = Watershed.fromLinks(terminus, Map.of(source, terminus))
            .withElevations(data, 0.25, pos -> assignedY);

        ClientRegionCache.Region sent = send(List.of(flowline(1, 2, 2, 2, 3, 2)), List.of(watershed));

        ClientRegionCache.Point outlet = new ClientRegionCache.Point(terminus, assignedY);
        ClientRegionCache.Cell river = cell(sent, terminus);
        ClientRegionCache.Cell nonRiver = cell(sent, other);
        assertEquals(assignedY, river.y());
        assertEquals(OptionalInt.of(height(terminus)), river.averageY());
        assertEquals(OptionalInt.of(height(source)), cell(sent, source).averageY());
        assertEquals(height(other), nonRiver.y());
        assertEquals(OptionalInt.empty(), nonRiver.averageY());
        assertEquals(List.of(new ClientRegionCache.Edge(source, terminus, height(source), assignedY)), sent.edges());
        assertEquals(List.of(outlet), sent.outlets());
        assertEquals(List.of(point(1, 2), point(2, 2), outlet), sent.paths().get(0).points());
    }

    @Test
    void sendsSourceLabelHeightsOnlyForSourcesInAnElevatedWatershed() {
        CellPos source = new CellPos(2, 2);
        CellPos terminus = new CellPos(3, 2);
        CellPos outside = new CellPos(4, 2);
        Map<CellPos, CellData> samples = Map.of(
            source, sample(source, Feature.SNOWMELT), terminus, sample(terminus, Feature.NONE));
        PreparedRiverData data = new PreparedRiverData(Map.of(), samples, Map.of(), Map.of(), Map.of(), Map.of(), 0, 63);
        Watershed watershed = Watershed.fromLinks(terminus, Map.of(source, terminus))
            .withElevations(data, 0.25, pos -> height(terminus));

        ClientRegionCache.Region sent = send(List.of(), List.of(watershed),
            Map.of(source, Feature.SNOWMELT, outside, Feature.SNOWMELT));

        assertEquals(new ClientRegionCache.Cell(source, Feature.SNOWMELT, height(source), OptionalInt.of(height(source)),
            OptionalDouble.empty()), cell(sent, source));
        assertEquals(OptionalInt.empty(), cell(sent, outside).averageY());
    }

    @Test
    void sendsFractionalAndZeroFlowOnlyForWatershedCells() {
        CellPos source = new CellPos(2, 2);
        CellPos terminus = new CellPos(3, 2);
        CellPos outside = new CellPos(4, 2);
        Watershed watershed = Watershed.fromLinks(terminus, Map.of(source, terminus)).withFlowAccumulation(0.0, 0.5);

        ClientRegionCache.Region sent = send(List.of(), List.of(watershed));

        assertEquals(OptionalDouble.of(0.0), cell(sent, source).flow());
        assertEquals(OptionalDouble.of(0.5), cell(sent, terminus).flow());
        assertEquals(OptionalDouble.empty(), cell(sent, outside).flow());
    }

    @Test
    void sendsTheTrueFeatureAndEveryTagForATaggedWaterfall() {
        Region region = new Region(CENTER, RegionType.FLUVIAL);
        CellPos falls = region.cells().get(0);
        CellPos openFalls = region.cells().get(1);
        Map<CellPos, CellData> cells = new HashMap<>();
        for (CellPos pos : region.cells()) {
            cells.put(pos, sample(pos, Feature.NONE));
        }
        Set<CellTag> tags = Set.of(CellTag.SWALLET, CellTag.SUBTERRANEAN, CellTag.RESURGENCE);
        Cell waterfall = sample(falls, Feature.WATERFALL).cell().withAddedTags(tags);
        cells.put(falls, new CellData(waterfall, height(falls)));
        cells.put(openFalls, sample(openFalls, Feature.WATERFALL));
        CompoundTag encoded = RiverPreviewEncoding.encode(new RiverRegion(region, cells, List.of(), List.of()));
        ClientRegionCache.Region preview = ClientRegionCache.Region.decode(encoded);

        assertEquals(Feature.WATERFALL, cell(preview, falls).feature());
        assertEquals(tags, cell(preview, falls).tags());
        assertEquals(Feature.WATERFALL, cell(preview, openFalls).feature());
        assertTrue(cell(preview, openFalls).tags().isEmpty());
    }

    @Test
    void decodesALargeRegionWithinTheDefaultPacketBudget() {
        int side = 64;
        CommonConfig.set(new CommonConfig(side, 1, 1, false, false, 16, 5, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
        Region region = new Region(new RegionPos(-2, 1), RegionType.INLAND);
        CellPos corner = region.pos().getMinCell();
        Map<CellPos, CellData> cells = new HashMap<>();
        for (CellPos pos : region.cells()) {
            Feature feature = pos.equals(corner) ? Feature.SNOWMELT : Feature.NONE;
            cells.put(pos, sample(pos, feature));
        }

        List<CellPos> route = new ArrayList<>();
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                route.add(new CellPos(corner.x() + (z % 2 == 0 ? x : side - 1 - x), corner.z() + z));
            }
        }
        Map<CellPos, CellPos> links = new HashMap<>();
        Set<ClientRegionCache.Edge> expectedEdges = new HashSet<>();
        int edgeCount = 1_500;
        for (int i = 0; i < edgeCount; i++) {
            CellPos from = route.get(i);
            CellPos to = route.get(i + 1);
            links.put(from, to);
            expectedEdges.add(edge(from, to));
        }
        Watershed watershed = Watershed.fromLinks(route.get(edgeCount), links);
        RiverRegion snapshot = new RiverRegion(region, cells, List.of(), List.of(watershed));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            RegionPacket.CODEC.encode(buffer, new RegionPacket(snapshot));
            assertTrue(buffer.readableBytes() < 64 * 1024, "Payload size: " + buffer.readableBytes());
            CommonConfig.set(originalConfig);
            ClientRegionCache.Region decoded = ClientRegionCache.Region.decode(buffer.readNbt());

            assertEquals(region.pos(), decoded.pos());
            assertEquals(region.type(), decoded.type());
            assertEquals(4_096, decoded.cells().size());
            for (ClientRegionCache.Cell cell : decoded.cells()) {
                assertEquals(cells.get(cell.pos()).feature(), cell.feature());
                assertTrue(cell.tags().isEmpty());
                assertEquals(height(cell.pos()), cell.y());
            }
            assertEquals(expectedEdges, new HashSet<>(decoded.edges()));
            assertEquals(List.of(point(route.get(edgeCount).x(), route.get(edgeCount).z())), decoded.outlets());
        } finally {
            buffer.release();
        }
    }

    @Test
    void preparedWaterlinesAtMaximumGridSizeFitThePacketAndUseTheServerCoordinates() {
        int side = 64;
        CommonConfig.set(new CommonConfig(side, 8, 1, false, false, 16, 5, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
        Region region = new Region(new RegionPos(-2, 1), RegionType.INLAND);
        CellPos corner = region.pos().getMinCell();
        Map<CellPos, CellData> cells = new HashMap<>();
        Map<CellPos, CellPos> links = new HashMap<>();
        CellPos previous = null;
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                CellPos pos = new CellPos(corner.x() + (z % 2 == 0 ? x : side - 1 - x), corner.z() + z);
                cells.put(pos, new CellData(new Cell(pos, Set.of()).withFeature(Feature.RUN).withCellY(100), 100));
                if (previous != null) {
                    links.put(previous, pos);
                }
                previous = pos;
            }
        }
        Watershed watershed = Watershed.fromLinks(previous, links).withWaterlines(cells, pos -> 110, 63, 42, () -> { });
        RiverRegion snapshot = new RiverRegion(region, cells, List.of(), List.of(watershed));
        RiverSpline first = watershed.waterlineSplines(corner).get(0);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            RegionPacket.CODEC.encode(buffer, new RegionPacket(snapshot));
            assertTrue(buffer.readableBytes() < 2 * 1024 * 1024, "Payload size: " + buffer.readableBytes());
            CommonConfig.set(originalConfig);
            ClientRegionCache.Region decoded = ClientRegionCache.Region.decode(buffer.readNbt());
            assertEquals(new GridSettings(8, side), decoded.grid());
            assertEquals(side * side, decoded.waterlines().size());
            assertEquals(first.pointAt(0), decoded.waterlines().get(corner).get(0).get(0));
        } finally {
            buffer.release();
        }
    }

    private ClientRegionCache.Cell cell(ClientRegionCache.Region region, CellPos pos) {
        return region.cells().stream().filter(cell -> cell.pos().equals(pos)).findFirst().orElseThrow();
    }

    private ClientRegionCache.Region send(List<Flowline> flowlines, List<Watershed> watersheds) {
        return send(flowlines, watersheds, Map.of());
    }

    private ClientRegionCache.Region send(List<Flowline> flowlines, List<Watershed> watersheds,
                                          Map<CellPos, Feature> features) {
        Region region = new Region(CENTER, RegionType.FLUVIAL);
        Map<CellPos, CellData> cells = new HashMap<>();
        for (CellPos pos : region.cells()) {
            cells.put(pos, sample(pos, features.getOrDefault(pos, Feature.NONE)));
        }
        RiverRegion result = new RiverRegion(region, cells, flowlines, watersheds);
        return ClientRegionCache.Region.decode(RiverPreviewEncoding.encode(result));
    }

    private static CellData sample(CellPos pos, Feature feature) {
        return new CellData(new Cell(pos, Set.of(), List.of(), feature), height(pos));
    }

    private static int height(CellPos pos) {
        return 100 + pos.x() * 10 + pos.z();
    }

    private static ClientRegionCache.Point point(int x, int z) {
        CellPos pos = new CellPos(x, z);
        return new ClientRegionCache.Point(pos, height(pos));
    }

    private static ClientRegionCache.Edge edge(CellPos from, CellPos to) {
        return new ClientRegionCache.Edge(from, to, height(from), height(to));
    }

    private static Flowline flowline(int... coordinates) {
        List<CellPos> cells = new ArrayList<>();
        for (int i = 0; i < coordinates.length; i += 2) {
            cells.add(new CellPos(coordinates[i], coordinates[i + 1]));
        }
        return new Flowline(cells, cells.get(cells.size() - 1), true);
    }
}
