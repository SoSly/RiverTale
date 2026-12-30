package org.sosly.rivertale.density;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.world.RiverShaping;
import raccoonman.reterraforged.world.worldgen.RTFRandomState;

public class RtfGameTest {
    @GameTest(template = "minecraft:igloo/top")
    public static void samplesNativeTerrainWithoutNativeRivers(GameTestHelper test) {
        var level = test.getLevel();
        var state = level.getChunkSource().randomState();
        test.assertTrue(RiverTale.hasReTerraForged() && level.getSeed() == 116, "Expected seed-116 ReTerraForged");
        test.assertTrue(RiverShaping.isActive(state) && SampleCache.get().provider() instanceof RtfSampleProvider,
            "RiverTale did not activate its ReTerraForged sampler");
        var context = ((RTFRandomState) (Object) state).generatorContext();
        test.assertTrue(context.preset.rivers().riverCount == 0, "ReTerraForged native rivers must be disabled");
        var sample = SampleCache.get().provider().sampleCore(new ChunkPos(-14, -14));
        test.assertTrue(!level.isOutsideBuildHeight(sample.terrainHeight()), "Invalid terrain height");
        RiverTale.LOGGER.info("Seed-116 ReTerraForged sample: {}", sample);
        test.succeed();
    }
}
