package org.sosly.rivertale.lithosphere;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.config.CacheConfig;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.SourceConfig;
import org.sosly.rivertale.core.Boundary;
import org.sosly.rivertale.core.BoundaryType;
import org.sosly.rivertale.core.CellPos;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LithosphereShoreTest {
    private static final int SEA_LEVEL = 71;
    private final LithosphereShore shoreline = new LithosphereShore(SEA_LEVEL);
    private CommonConfig originalConfig;

    @BeforeEach
    void setUp() {
        originalConfig = CommonConfig.get();
        CommonConfig.set(new CommonConfig(8, 2, 1, false, false, 16, 5, 10, SourceConfig.DEFAULT, CacheConfig.DEFAULT));
    }

    @AfterEach
    void tearDown() {
        CommonConfig.set(originalConfig);
    }

    @Test
    void skipsTheCutoffAndStopsAtTheFirstLowerStationForBothBoundaryTypes() {
        int waterY = SEA_LEVEL - 1;
        var land = new CellPos(-1, -1);
        int x = land.getMiddleBlockX();
        int z = land.getMiddleBlockZ();
        var firstBelow = new BlockPos(x - 4, waterY, z + 1);
        for (BoundaryType type : BoundaryType.values()) {
            var shore = new Boundary(land, new CellPos(-2, -1), type);
            List<BlockPos> samples = new ArrayList<>();
            var result = shoreline.find(shore, (sampleX, sampleZ) -> {
                samples.add(new BlockPos(sampleX, waterY, sampleZ));
                return samples.size() == 1 ? waterY : waterY - 1;
            });
            assertEquals(List.of(new BlockPos(x, waterY, z), firstBelow), samples);
            assertEquals(Optional.of(firstBelow), result);
        }
    }

    @Test
    void returnsEmptyWhenNoStationThroughTheWaterCellsCenterChunkQualifies() {
        int waterY = SEA_LEVEL - 1;
        var land = new CellPos(-1, 2);
        var water = new CellPos(-1, 3);
        for (BoundaryType type : BoundaryType.values()) {
            var shore = new Boundary(land, water, type);
            List<BlockPos> samples = new ArrayList<>();
            var result = shoreline.find(shore, (x, z) -> {
                samples.add(new BlockPos(x, waterY, z));
                return waterY;
            });
            assertEquals(Optional.empty(), result);
            assertEquals(land.getMiddleBlockPosition(waterY), samples.get(0));
            assertEquals(new ChunkPos(water.getMiddleBlockPosition(waterY)).getMiddleBlockPosition(waterY),
                samples.get(samples.size() - 1));
        }
    }
}
