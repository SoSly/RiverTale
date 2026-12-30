package org.sosly.rivertale.density;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.storage.WorldData;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.config.GridSettings;
import org.sosly.rivertale.world.RiverChunkStorage;
import org.sosly.rivertale.world.RiverShaping;
import org.sosly.rivertale.world.RiverWorldGrid;

public class VanillaGameTest {
    @GameTest(template = "minecraft:igloo/top")
    public static void standardOverworldActivatesWithoutTerrainMods(GameTestHelper test) {
        var level = test.getLevel();
        test.assertTrue(!RiverTale.hasReTerraForged(), "Unexpected terrain mod");
        test.assertTrue(RiverShaping.isActive(level.getChunkSource().randomState()) && SampleCache.isInitialized(), "Vanilla terrain did not activate");
        test.assertTrue(!level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION)
            .containsKey(ResourceLocation.fromNamespaceAndPath("lithosphere", "river_mask")), "Lithosphere functions leaked into vanilla");
        test.succeed();
    }

    @GameTest(template = "minecraft:igloo/top")
    public static void worldGridRoundTripsThroughLevelData(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        WorldData world = server.getWorldData();
        GridSettings initial = CommonConfig.get().grid();
        test.assertTrue(initial.equals(RiverWorldGrid.get(world)), "New world did not capture the configured grid");

        var tag = world.createTag(level.registryAccess(), null);
        GridSettings different = new GridSettings(initial.cellSize() == 1 ? 2 : 1, initial.regionSize() == 8 ? 9 : 8);
        for (boolean marked : new boolean[] {true, false}) {
            if (!marked) {
                tag.remove(RiverWorldGrid.TAG);
            }
            var data = new Dynamic<>(NbtOps.INSTANCE, tag);
            var reopened = PrimaryLevelData.parse(data, world.getLevelSettings(), PrimaryLevelData.SpecialWorldProperty.NONE,
                world.worldGenOptions(), Lifecycle.stable());
            ((RiverWorldGrid) (Object) reopened).rivertaleOpen(different);
            test.assertTrue(marked ? initial.equals(RiverWorldGrid.get(reopened)) : RiverWorldGrid.get(reopened) == null,
                marked ? "Reopened world lost its grid" : "Existing unmarked world was marked on load");
        }
        test.succeed();
    }

    @GameTest(template = "minecraft:igloo/top", timeoutTicks = 6000)
    public static void replacesNativeChannelsWithoutChangingOffChannelTerrain(GameTestHelper test) {
        var level = test.getLevel();
        var registries = level.registryAccess();
        var source = level.getChunkSource();
        var vanilla = new NoiseBasedChunkGenerator(MultiNoiseBiomeSource.createFromPreset(registries
            .registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD)),
            registries.registryOrThrow(Registries.NOISE_SETTINGS).getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD));
        var original = RandomState.create(vanilla.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), level.getSeed());
        int filled = 0;
        int controls = 0;
        int accurate = 0;
        int checked = 0;
        var samples = SampleCache.get().provider();
        for (int x = -512; x <= 512; x += 32) {
            for (int z = -512; z <= 512; z += 32) {
                var point = new SinglePointContext(x, 63, z);
                int before = vanilla.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, original);
                var biome = vanilla.getBiomeSource().getNoiseBiome(x >> 2, before >> 2, z >> 2, original.sampler());
                int after = source.getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, source.randomState());
                var land = source.getGenerator().getBiomeSource().getNoiseBiome(x >> 2, after >> 2, z >> 2, source.randomState().sampler());
                test.assertTrue(!isNativeRiver(land), "Native biome survived at " + point);
                if (!isNativeRiver(biome) && awayFromChannel(original, x, z)) {
                    test.assertTrue(before == after && biome.equals(land), "Off-channel terrain changed at " + point + ": " + before + " -> " + after);
                    controls++;
                }
                if (isNativeRiver(biome) && before < level.getSeaLevel() && after >= level.getSeaLevel()) {
                    filled++;
                }
                if (Math.abs(samples.estimatedHeight(x, z) - (after - 1)) <= 2) {
                    accurate++;
                }
                checked++;
            }
        }
        test.assertTrue(filled > 0 && controls > 0, "Expected both filled river beds and unchanged controls: " + filled + ", " + controls);
        test.assertTrue(accurate * 10 >= checked * 9, "Too many estimates disagree with noise-stage height: " + accurate + "/" + checked);
        test.succeed();
    }

    private static boolean awayFromChannel(RandomState vanilla, int x, int z) {
        for (int dx = -32; dx <= 32; dx += 8) {
            for (int dz = -32; dz <= 32; dz += 8) {
                if (Math.abs(vanilla.router().ridges().compute(new SinglePointContext(x + dx, 63, z + dz))) < 0.3) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isNativeRiver(Holder<Biome> biome) {
        return biome.is(Biomes.RIVER) || biome.is(Biomes.FROZEN_RIVER);
    }

    @GameTest(template = "minecraft:igloo/top", timeoutTicks = 6000)
    public static void generatesRiverTaleWater(GameTestHelper test) {
        var level = test.getLevel();
        test.assertTrue(level.getSeed() == 116, "Expected the seed-116 vanilla fixture");
        BlockPos edge = new BlockPos(-224, 65, -210);
        for (BlockPos water : new BlockPos[]{edge.west(), edge}) {
            var chunk = level.getChunkAt(water);
            var currents = RiverChunkStorage.currents(chunk);
            test.assertTrue(currents.at(water) != null && !chunk.getFluidState(water).isEmpty(),
                "River channel interrupted at chunk border " + water);
        }
        test.succeed();
    }
}
