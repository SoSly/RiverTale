package org.sosly.rivertale.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import net.minecraftforge.common.ForgeConfigSpec;

public record CommonConfig(
    int regionSize,
    int cellSize,
    int samplesPerCell,
    boolean enableMetrics,
    boolean enableNudging,
    int nudgingLimit,
    int fallbackApproachCells,
    int awayStepAllowance,
    double riseRunRatio,
    double sourceFlow,
    double flowPerCell,
    SourceConfig sources,
    CacheConfig caches,
    boolean disableChunkSaving,
    int carvingSearchRadius,
    int maxLakeCells,
    int maxBacktrackCells,
    int maxBacktrackRise,
    double maxChannelAreaLoss
) {
    private static final int DEFAULT_MAX_BACKTRACK_CELLS = 4;
    private static final int DEFAULT_MAX_BACKTRACK_RISE = 4;
    private static final int DEFAULT_MAX_LAKE_CELLS = 4;
    private static final int DEFAULT_REGION_SIZE = 24;
    private static final int DEFAULT_CELL_SIZE = 4;
    private static final int DEFAULT_SAMPLES_PER_CELL = 5;
    private static final int MAX_SAMPLES_PER_CELL = 64;
    private static final boolean DEFAULT_ENABLE_METRICS = false;
    private static final boolean DEFAULT_ENABLE_NUDGING = true;
    private static final int DEFAULT_NUDGING_LIMIT = 16;
    private static final int DEFAULT_FALLBACK_APPROACH_CELLS = 5;
    private static final int DEFAULT_AWAY_STEP_ALLOWANCE = 1;
    private static final double DEFAULT_RISE_RUN_RATIO = 0.25;
    private static final double DEFAULT_SOURCE_FLOW = 1.0;
    private static final double DEFAULT_FLOW_PER_CELL = 0.5;
    private static final double DEFAULT_MAX_CHANNEL_AREA_LOSS = 0.25;
    private static final int DEFAULT_CARVING_SEARCH_RADIUS = 64;
    private static final int MAX_CARVING_SEARCH_RADIUS = 512;

    private static final ThreadLocal<CommonConfig> SCOPED_CONFIG = new ThreadLocal<>();
    private static volatile CommonConfig instance = new CommonConfig(
        DEFAULT_REGION_SIZE, DEFAULT_CELL_SIZE, DEFAULT_SAMPLES_PER_CELL,
        DEFAULT_ENABLE_METRICS, DEFAULT_ENABLE_NUDGING, DEFAULT_NUDGING_LIMIT, DEFAULT_FALLBACK_APPROACH_CELLS,
        DEFAULT_AWAY_STEP_ALLOWANCE, DEFAULT_RISE_RUN_RATIO, DEFAULT_SOURCE_FLOW, DEFAULT_FLOW_PER_CELL,
        SourceConfig.DEFAULT, CacheConfig.DEFAULT);

    public CommonConfig(int regionSize, int cellSize, int samplesPerCell, boolean enableMetrics, boolean enableNudging,
                        int nudgingLimit, int fallbackApproachCells, int awayStepAllowance, SourceConfig sources,
                        CacheConfig caches) {
        this(regionSize, cellSize, samplesPerCell, enableMetrics, enableNudging, nudgingLimit, fallbackApproachCells,
            awayStepAllowance, DEFAULT_RISE_RUN_RATIO, sources, caches);
    }

    public CommonConfig(int regionSize, int cellSize, int samplesPerCell, boolean enableMetrics, boolean enableNudging,
                        int nudgingLimit, int fallbackApproachCells, int awayStepAllowance, double riseRunRatio,
                        SourceConfig sources, CacheConfig caches) {
        this(regionSize, cellSize, samplesPerCell, enableMetrics, enableNudging, nudgingLimit, fallbackApproachCells,
            awayStepAllowance, riseRunRatio, DEFAULT_SOURCE_FLOW, DEFAULT_FLOW_PER_CELL, sources, caches);
    }

    public CommonConfig(int regionSize, int cellSize, int samplesPerCell, boolean enableMetrics, boolean enableNudging,
                        int nudgingLimit, int fallbackApproachCells, int awayStepAllowance, double riseRunRatio,
                        double sourceFlow, double flowPerCell, SourceConfig sources, CacheConfig caches) {
        this(regionSize, cellSize, samplesPerCell, enableMetrics, enableNudging, nudgingLimit, fallbackApproachCells,
            awayStepAllowance, riseRunRatio, sourceFlow, flowPerCell, sources, caches, false, DEFAULT_CARVING_SEARCH_RADIUS);
    }

    public CommonConfig(int regionSize, int cellSize, int samplesPerCell, boolean enableMetrics, boolean enableNudging,
                        int nudgingLimit, int fallbackApproachCells, int awayStepAllowance, double riseRunRatio,
                        double sourceFlow, double flowPerCell, SourceConfig sources, CacheConfig caches,
                        boolean disableChunkSaving, int carvingSearchRadius) {
        this(regionSize, cellSize, samplesPerCell, enableMetrics, enableNudging, nudgingLimit, fallbackApproachCells,
            awayStepAllowance, riseRunRatio, sourceFlow, flowPerCell, sources, caches, disableChunkSaving,
            carvingSearchRadius, DEFAULT_MAX_LAKE_CELLS, DEFAULT_MAX_BACKTRACK_CELLS, DEFAULT_MAX_BACKTRACK_RISE);
    }

    public CommonConfig(int regionSize, int cellSize, int samplesPerCell, boolean enableMetrics, boolean enableNudging,
                        int nudgingLimit, int fallbackApproachCells, int awayStepAllowance, double riseRunRatio,
                        double sourceFlow, double flowPerCell, SourceConfig sources, CacheConfig caches,
                        boolean disableChunkSaving, int carvingSearchRadius, int maxLakeCells, int maxBacktrackCells,
                        int maxBacktrackRise) {
        this(regionSize, cellSize, samplesPerCell, enableMetrics, enableNudging, nudgingLimit, fallbackApproachCells,
            awayStepAllowance, riseRunRatio, sourceFlow, flowPerCell, sources, caches, disableChunkSaving,
            carvingSearchRadius, maxLakeCells, maxBacktrackCells, maxBacktrackRise, DEFAULT_MAX_CHANNEL_AREA_LOSS);
    }

    public CommonConfig {
        if (!Double.isFinite(maxChannelAreaLoss) || maxChannelAreaLoss < 0 || maxChannelAreaLoss > 1) {
            throw new IllegalArgumentException("maxChannelAreaLoss must be 0-1");
        }
        if (maxBacktrackRise < 0) {
            throw new IllegalArgumentException("maxBacktrackRise must be nonnegative");
        }
        if (maxBacktrackCells < 0) {
            throw new IllegalArgumentException("maxBacktrackCells must be nonnegative");
        }
        if (maxLakeCells < 0) {
            throw new IllegalArgumentException("maxLakeCells must be nonnegative");
        }
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(caches, "caches");
        if (fallbackApproachCells < 0 || awayStepAllowance < 0 || awayStepAllowance == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Routing distances must be nonnegative and awayStepAllowance must leave room for one rejected step");
        }
        if (nudgingLimit < 0) {
            throw new IllegalArgumentException("nudgingLimit must be nonnegative");
        }
        if (!Double.isFinite(riseRunRatio) || riseRunRatio < 0) {
            throw new IllegalArgumentException("riseRunRatio must be finite and nonnegative");
        }
        if (!Double.isFinite(sourceFlow) || sourceFlow < 0) {
            throw new IllegalArgumentException("sourceFlow must be finite and nonnegative");
        }
        if (!Double.isFinite(flowPerCell) || flowPerCell < 0) {
            throw new IllegalArgumentException("flowPerCell must be finite and nonnegative");
        }
        GridSettings.validate(cellSize, regionSize);
        if (samplesPerCell < 1 || samplesPerCell > MAX_SAMPLES_PER_CELL) {
            throw new IllegalArgumentException("samplesPerCell must be 1-" + MAX_SAMPLES_PER_CELL);
        }
        if (carvingSearchRadius < 0 || carvingSearchRadius > MAX_CARVING_SEARCH_RADIUS) {
            throw new IllegalArgumentException("carvingSearchRadius must be 0-" + MAX_CARVING_SEARCH_RADIUS + " blocks");
        }
        samplesPerCell = Math.min(samplesPerCell, cellSize * cellSize);
    }

    public static CommonConfig get() {
        CommonConfig scoped = SCOPED_CONFIG.get();
        return scoped == null ? instance : scoped;
    }

    public static void set(CommonConfig config) {
        instance = config;
    }

    public static void runWithGrid(GridSettings grid, Runnable action) {
        CommonConfig previous = SCOPED_CONFIG.get();
        CommonConfig current = previous == null ? instance : previous;
        if (grid.equals(current.grid())) {
            action.run();
            return;
        }
        SCOPED_CONFIG.set(current.withGrid(grid, current.samplesPerCell()));
        try {
            action.run();
        } finally {
            if (previous == null) {
                SCOPED_CONFIG.remove();
            } else {
                SCOPED_CONFIG.set(previous);
            }
        }
    }

    public GridSettings grid() {
        return new GridSettings(cellSize, regionSize);
    }

    public CommonConfig withGrid(GridSettings grid, int samples) {
        return new CommonConfig(grid.regionSize(), grid.cellSize(), samples,
            enableMetrics, enableNudging, nudgingLimit, fallbackApproachCells, awayStepAllowance, riseRunRatio,
            sourceFlow, flowPerCell, sources, caches, disableChunkSaving, carvingSearchRadius, maxLakeCells,
            maxBacktrackCells, maxBacktrackRise, maxChannelAreaLoss);
    }

    public int cellBlocks() {
        return cellSize * 16;
    }

    public int regionBlocks() {
        return regionSize * cellBlocks();
    }

    public int cellsPerRegion() {
        return regionSize;
    }

    public static class Spec {
        public static final String FILE_NAME = "rivertale-common.toml";
        public static final ForgeConfigSpec SPEC;
        public static final ForgeConfigSpec.IntValue REGION_SIZE;
        public static final ForgeConfigSpec.IntValue CELL_SIZE;
        public static final ForgeConfigSpec.IntValue SAMPLES_PER_CELL;
        private static final ForgeConfigSpec.BooleanValue DISABLE_CHUNK_SAVING;
        public static final ForgeConfigSpec.BooleanValue ENABLE_METRICS;
        public static final ForgeConfigSpec.BooleanValue ENABLE_NUDGING;
        public static final ForgeConfigSpec.IntValue NUDGING_LIMIT;
        private static final ForgeConfigSpec.IntValue MAX_LAKE_CELLS;
        private static final ForgeConfigSpec.IntValue MAX_BACKTRACK_CELLS;
        private static final ForgeConfigSpec.IntValue MAX_BACKTRACK_RISE;
        public static final ForgeConfigSpec.IntValue FALLBACK_APPROACH_CELLS;
        public static final ForgeConfigSpec.IntValue AWAY_STEP_ALLOWANCE;
        public static final ForgeConfigSpec.DoubleValue RISE_RUN_RATIO;
        public static final ForgeConfigSpec.DoubleValue SOURCE_FLOW;
        public static final ForgeConfigSpec.DoubleValue FLOW_PER_CELL;
        private static final ForgeConfigSpec.DoubleValue MAX_CHANNEL_AREA_LOSS;
        private static final ForgeConfigSpec.IntValue CARVING_SEARCH_RADIUS;
        private static final SourceConfig.Spec SOURCES;
        private static final CacheConfig.Spec CACHES;

        static {
            ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

            REGION_SIZE = builder
                .comment("Cells per side of each region in new worlds. Existing worlds keep their saved value. Restart after editing.")
                .defineInRange("regionSize", DEFAULT_REGION_SIZE, GridSettings.MIN_REGION_SIZE, GridSettings.MAX_REGION_SIZE);

            CELL_SIZE = builder
                .comment("Chunks per side of each cell in new worlds. Existing worlds keep their saved value. Restart after editing.")
                .defineInRange("cellSize", DEFAULT_CELL_SIZE, GridSettings.MIN_CELL_SIZE, GridSettings.MAX_CELL_SIZE);

            SAMPLES_PER_CELL = builder
                .comment("Chunks sampled per cell (1 = center only). The effective count is capped at cellSize squared.")
                .defineInRange("samplesPerCell", DEFAULT_SAMPLES_PER_CELL, 1, MAX_SAMPLES_PER_CELL);

            DISABLE_CHUNK_SAVING = builder
                .comment(
                    "For development use only. Do not enable this setting unless directed by a RiverTale developer.",
                    "When enabled, chunk changes will not be saved to disk. Restart after editing.")
                .define("disableChunkSaving", false);

            ENABLE_METRICS = builder
                .comment("Enable detailed performance metrics. Useful for debugging but consumes memory.",
                    "Whole network build time is recorded even when this is off.")
                .define("enableMetrics", DEFAULT_ENABLE_METRICS);

            ENABLE_NUDGING = builder
                .comment("Allow river paths to rotate downhill directions toward their destination. Nudged steps may go uphill.")
                .define("enableNudging", DEFAULT_ENABLE_NUDGING);

            NUDGING_LIMIT = builder
                .comment("Maximum uphill rise in blocks per nudged step, measured between sampled average cell heights. Zero allows flat or downhill nudges. Direct approaches are unaffected.")
                .defineInRange("nudgingLimit", DEFAULT_NUDGING_LIMIT, 0, Integer.MAX_VALUE);

            MAX_BACKTRACK_CELLS = builder.comment("Maximum river steps to undo when trying another branch. Lakes are upstream boundaries.")
                .defineInRange("maxBacktrackCells", DEFAULT_MAX_BACKTRACK_CELLS, 0, Integer.MAX_VALUE);

            MAX_BACKTRACK_RISE = builder.comment("Maximum height above the dead end, in blocks, of any cell on the return path (inclusive).")
                .defineInRange("maxBacktrackRise", DEFAULT_MAX_BACKTRACK_RISE, 0, Integer.MAX_VALUE);

            MAX_LAKE_CELLS = builder.comment("Maximum cells in one tentative lake, excluding the spill lip. Zero disables fill-and-spill.")
                .defineInRange("maxLakeCells", DEFAULT_MAX_LAKE_CELLS, 0, Integer.MAX_VALUE);

            FALLBACK_APPROACH_CELLS = builder
                .comment("Direct fallback radius in cells, after downhill and nudged alternatives fail. Zero disables fallback. Fallback may climb without the nudging limit.")
                .defineInRange("fallbackApproachCells", DEFAULT_FALLBACK_APPROACH_CELLS, 0, Integer.MAX_VALUE);

            AWAY_STEP_ALLOWANCE = builder
                .comment("Maximum consecutive downhill steps that move farther from or equally far from the selected destination. A closer step resets the count. Zero requires every step to get closer. Forward tracing and upstream discovery share this limit.")
                .defineInRange("awayStepAllowance", DEFAULT_AWAY_STEP_ALLOWANCE, 0, Integer.MAX_VALUE - 1);

            RISE_RUN_RATIO = builder
                .comment("Minimum rise in water elevation per river cell step upriver. 0.25 raises the minimum one block every four cells; 2 raises it two blocks per cell. Zero disables the minimum grade.")
                .defineInRange("riseRunRatio", DEFAULT_RISE_RUN_RATIO, 0.0, Double.MAX_VALUE);

            SOURCE_FLOW = builder
                .comment("Starting flow at a watershed cell with no upstream links.")
                .defineInRange("sourceFlow", DEFAULT_SOURCE_FLOW, 0.0, Double.MAX_VALUE);

            FLOW_PER_CELL = builder
                .comment("Flow added once at each non-source watershed cell, after summing incoming flows.")
                .defineInRange("flowPerCell", DEFAULT_FLOW_PER_CELL, 0.0, Double.MAX_VALUE);

            MAX_CHANNEL_AREA_LOSS = builder
                .comment("Maximum fraction of the usual underwater cross-section that slope and local variation can remove together.",
                    "0 preserves area, 0.25 allows a 25% reduction, and 1 removes this limit.")
                .defineInRange("maxChannelAreaLoss", DEFAULT_MAX_CHANNEL_AREA_LOSS, 0.0, 1.0);

            CARVING_SEARCH_RADIUS = builder
                .comment("Minimum blocks beyond each chunk edge to search for river features. Banks and shores can require searching farther.")
                .defineInRange("carvingSearchRadius", DEFAULT_CARVING_SEARCH_RADIUS, 0, MAX_CARVING_SEARCH_RADIUS);

            builder.comment("Source classification thresholds. Preserve existing comparison boundaries and source precedence.").push("sources");
            SOURCES = new SourceConfig.Spec(builder);
            builder.pop();

            builder.comment("Cache entry limits. Larger values retain more data and use more memory. Restart after editing.").push("caches");
            CACHES = new CacheConfig.Spec(builder);
            builder.pop();

            SPEC = builder.build();
        }

        public static void load() {
            set(new CommonConfig(
                REGION_SIZE.get(),
                CELL_SIZE.get(),
                SAMPLES_PER_CELL.get(),
                ENABLE_METRICS.get(),
                ENABLE_NUDGING.get(),
                NUDGING_LIMIT.get(),
                FALLBACK_APPROACH_CELLS.get(),
                AWAY_STEP_ALLOWANCE.get(),
                RISE_RUN_RATIO.get(),
                SOURCE_FLOW.get(),
                FLOW_PER_CELL.get(),
                SOURCES.load(),
                CACHES.load(),
                DISABLE_CHUNK_SAVING.get(),
                CARVING_SEARCH_RADIUS.get(),
                MAX_LAKE_CELLS.get(),
                MAX_BACKTRACK_CELLS.get(),
                MAX_BACKTRACK_RISE.get(),
                MAX_CHANNEL_AREA_LOSS.get()
            ));
        }

        public static CommonConfig readTuning(Path path) throws IOException {
            CommentedConfig data;
            try (Reader file = Files.newBufferedReader(path)) {
                data = new TomlParser().parse(file);
            }
            if (data.contains("sources") && !(data.get("sources") instanceof UnmodifiableConfig)) {
                throw new IllegalArgumentException("sources must be a TOML table");
            }

            TuningConfigValues values = new TuningConfigValues(SPEC, data);
            CommonConfig active = get();
            return new CommonConfig(
                active.regionSize(),
                active.cellSize(),
                values.get(SAMPLES_PER_CELL),
                values.get(ENABLE_METRICS),
                values.get(ENABLE_NUDGING),
                values.get(NUDGING_LIMIT),
                values.get(FALLBACK_APPROACH_CELLS),
                values.get(AWAY_STEP_ALLOWANCE),
                values.get(RISE_RUN_RATIO),
                values.get(SOURCE_FLOW),
                values.get(FLOW_PER_CELL),
                SOURCES.load(values),
                active.caches(),
                active.disableChunkSaving(),
                values.get(CARVING_SEARCH_RADIUS),
                values.get(MAX_LAKE_CELLS),
                values.get(MAX_BACKTRACK_CELLS),
                values.get(MAX_BACKTRACK_RISE),
                values.get(MAX_CHANNEL_AREA_LOSS)
            );
        }
    }
}
