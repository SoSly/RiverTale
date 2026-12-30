package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.RandomState;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.cell.CellCache;
import org.sosly.rivertale.cell.CellClassifier;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.cell.feature.FeatureHandler;
import org.sosly.rivertale.cell.feature.Waterfall;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.region.RegionCache;
import org.sosly.rivertale.region.RegionTypeCache;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.RiverRegion;
import org.sosly.rivertale.river.RiverRegionCache;
import org.sosly.rivertale.river.RiverRegionFiles;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.LakeCarver;
import org.sosly.rivertale.terrain.LakeFloodplain;

public final class RiverShaping {
    private static final ResourceLocation CRATER_RANDOM = ResourceLocation.fromNamespaceAndPath(RiverTale.MOD_ID, "crater");
    private final CellClassifier classifier;
    private final long meanderSeed;
    private final RiverRegionCache rivers;
    @Nullable
    private final RiverBiomes riverBiomes;

    private RiverShaping(CellClassifier classifier, long meanderSeed, @Nullable RiverBiomes riverBiomes, @Nullable RiverRegionFiles files) {
        this.classifier = classifier;
        this.meanderSeed = meanderSeed;
        this.rivers = new RiverRegionCache(meanderSeed, classifier, files);
        this.riverBiomes = riverBiomes;
    }

    public static void init(int seaLevel, RandomState state, long meanderSeed, @Nullable RiverBiomes riverBiomes) {
        init(seaLevel, state, meanderSeed, riverBiomes, null);
    }

    public static void init(int seaLevel, RandomState state, long meanderSeed, @Nullable RiverBiomes riverBiomes,
                            @Nullable RiverRegionFiles files) {
        RiverWorldStorage storage = Objects.requireNonNull(RiverWorldStorage.from(state), "Missing river storage on RandomState");
        CellClassifier classifier = new CellClassifier(seaLevel, state.getOrCreateRandomFactory(CRATER_RANDOM));
        storage.rivertaleSetRiverShaping(new RiverShaping(classifier, meanderSeed, riverBiomes, files));
    }

    public static void shutdown(@Nullable RandomState state) {
        RiverWorldStorage storage = RiverWorldStorage.from(state);
        if (storage == null) {
            return;
        }
        RiverShaping active = storage.rivertaleGetRiverShaping();
        if (active != null) {
            active.rivers.shutdown();
            storage.rivertaleSetRiverShaping(null);
        }
    }

    public static boolean isActive(RandomState state) {
        return activeWorld(state) != null;
    }

    public static OptionalInt seaLevel(RandomState state) {
        RiverShaping active = activeWorld(state);
        return active == null ? OptionalInt.empty() : OptionalInt.of(active.classifier.seaLevel());
    }

    @Nullable
    private static RiverShaping activeWorld(RandomState state) {
        RiverWorldStorage storage = RiverWorldStorage.from(state);
        return storage == null ? null : storage.rivertaleGetRiverShaping();
    }

    public static void shape(ChunkAccess chunk, RandomState state, BlockState ground) {
        RiverShaping active = activeWorld(state);
        if (active == null) {
            return;
        }

        ChunkPos pos = chunk.getPos();
        if (new RegionPos(pos.getMiddleBlockPosition(0)).containsOutOfBoundsCells()) {
            return;
        }

        List<BlockPos> impacts = new ArrayList<>();
        List<CarveProposal> proposals = proposals(pos, active, impacts::add);
        if (proposals.isEmpty() && impacts.isEmpty()) {
            CaveBankTerrain.captureIfSupported(chunk, null, new BitSet());
            return;
        }
        RiverChunkStorage.set(chunk, ChunkCarving.applyWet(chunk, pos, proposals, ground, active.riverBiomes, impacts));
    }

    static List<CarveProposal> proposals(ChunkPos pos, RandomState state) {
        RiverShaping active = activeWorld(state);
        if (active == null || new RegionPos(pos.getMiddleBlockPosition(0)).containsOutOfBoundsCells()) {
            return List.of();
        }
        return proposals(pos, active, impact -> { });
    }

    private static List<CarveProposal> proposals(ChunkPos pos, RiverShaping active, Consumer<BlockPos> impacts) {
        CommonConfig config = CommonConfig.get();
        int minimumReach = Math.max(Waterfall.POOL_SEARCH_REACH, LakeCarver.searchReach(config.cellBlocks()));
        int shoreReach = config.cellBlocks() / 2 + 8 + BankProfile.MAX_OPEN_CHANNEL_REACH;
        int reach = Math.max(shoreReach, Math.max(minimumReach, config.carvingSearchRadius()));
        List<CarveProposal> proposals = carveNearby(pos, reach, active.meanderSeed, active.classifier.seaLevel(),
            active.rivers::getOrBuild, feature -> feature.handler, impacts);
        if (config.maxLakeCells() > 0) {
            floodNearby(pos, active.rivers::getOrBuild, proposals);
        }
        return proposals;
    }

    static List<CarveProposal> carveNearby(ChunkPos chunk, int radius, long seed, int seaLevel,
                                          Function<RegionPos, RiverRegion> regions, Function<Feature, FeatureHandler> handlers) {
        return carveNearby(chunk, radius, seed, seaLevel, regions, handlers, impact -> { });
    }

    private static List<CarveProposal> carveNearby(ChunkPos chunk, int radius, long seed, int seaLevel,
                                                   Function<RegionPos, RiverRegion> regions, Function<Feature, FeatureHandler> handlers,
                                                   Consumer<BlockPos> impacts) {
        CellPos min = new CellPos(new BlockPos(chunk.getMinBlockX() - radius, 0, chunk.getMinBlockZ() - radius));
        CellPos max = new CellPos(new BlockPos(chunk.getMaxBlockX() + radius, 0, chunk.getMaxBlockZ() + radius));
        RegionPos first = min.getRegion();
        RegionPos last = max.getRegion();
        List<CarveProposal> proposals = new ArrayList<>();
        for (int x = first.x(); x <= last.x(); x++) {
            for (int z = first.z(); z <= last.z(); z++) {
                RegionPos pos = new RegionPos(x, z);
                if (pos.containsOutOfBoundsCells()) {
                    continue;
                }
                carveRegion(regions.apply(pos), min, max, chunk, seed, seaLevel, handlers, proposals, impacts);
            }
        }
        return proposals;
    }

    private static void floodNearby(ChunkPos chunk, Function<RegionPos, RiverRegion> regions, List<CarveProposal> proposals) {
        int reach = LakeFloodplain.SEARCH_REACH;
        RegionPos min = new RegionPos(new BlockPos(chunk.getMinBlockX() - reach, 0, chunk.getMinBlockZ() - reach));
        RegionPos max = new RegionPos(new BlockPos(chunk.getMaxBlockX() + reach, 0, chunk.getMaxBlockZ() + reach));
        for (int x = min.x(); x <= max.x(); x++) {
            for (int z = min.z(); z <= max.z(); z++) {
                RegionPos pos = new RegionPos(x, z);
                if (!pos.containsOutOfBoundsCells()) {
                    regions.apply(pos).lakeFills().getOrDefault(chunk, List.of()).forEach(fill -> fill.propose(chunk, proposals));
                }
            }
        }
    }

    private static void carveRegion(RiverRegion region, CellPos min, CellPos max, ChunkPos chunk, long meanderSeed, int seaLevel,
                                    Function<Feature, FeatureHandler> handlers, List<CarveProposal> proposals,
                                    Consumer<BlockPos> impacts) {
        CellPos start = region.region().pos().getMinCell();
        int side = CommonConfig.get().cellsPerRegion();
        int maxX = Math.min(max.x(), start.x() + side - 1);
        int maxZ = Math.min(max.z(), start.z() + side - 1);
        for (int x = Math.max(min.x(), start.x()); x <= maxX; x++) {
            for (int z = Math.max(min.z(), start.z()); z <= maxZ; z++) {
                CellPos pos = new CellPos(x, z);
                CellData data = region.cells().get(pos);
                if (data == null || data.feature() == Feature.NONE || data.feature() == Feature.DIVIDE) {
                    continue;
                }
                if (data.feature() == Feature.KETTLE || data.feature() == Feature.ENDORHEIC) {
                    proposals.addAll(LakeCarver.carve(pos, data, region.cells(), region.lakes(), chunk, meanderSeed,
                        region.lakeWaterlines().get(pos)));
                }
                Watershed watershed = region.watershedAt(pos);
                if (watershed == null) {
                    continue;
                }
                proposals.addAll(handlers.apply(data.feature()).carve(data.cell(), watershed, chunk, meanderSeed, seaLevel));
                if (data.feature() == Feature.WATERFALL) {
                    Waterfall.impact(watershed.waterlineSplines(pos)).filter(impact -> new ChunkPos(impact).equals(chunk))
                        .ifPresent(impacts);
                }
            }
        }
    }

    public static void prepareNearby(RegionPos center, RandomState state) {
        RiverShaping active = activeWorld(state);
        if (active != null) {
            active.rivers.prepareNearby(center);
        }
    }

    public static boolean rebuild(RegionPos center, RandomState state, CommonConfig tuning) {
        RiverShaping active = activeWorld(state);
        if (active == null) {
            return false;
        }
        active.rivers.rebuild(center, () -> {
            CommonConfig.set(tuning);
            clearTerrainCaches();
        });
        return true;
    }

    private static void clearTerrainCaches() {
        RegionCache.get().clear();
        RegionTypeCache.get().clear();
        CellCache.get().clear();
        SampleCache.get().clear();
    }

    public static RiverRegion getReady(RegionPos pos, RandomState state) {
        RiverShaping active = activeWorld(state);
        return active == null ? null : active.rivers.getReady(pos);
    }

    public static Cell preclassify(CellPos pos, RandomState state) {
        RiverShaping active = Objects.requireNonNull(activeWorld(state), "River shaping is not active");
        return active.classifier.preclassify(pos);
    }
}
