package org.sosly.rivertale.lithosphere;

import java.io.IOException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.RegisterGameTestsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.core.RegionPos;
import org.sosly.rivertale.density.SampleCache;
import org.sosly.rivertale.river.RiverRegionCache;
import org.sosly.rivertale.cell.CellClassifier;
import org.sosly.rivertale.world.RiverChunkStorage;
import org.sosly.rivertale.world.RiverCurrents;
import org.sosly.rivertale.world.RiverShaping;

@Mod.EventBusSubscriber(modid = RiverTale.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public class LithosphereGameTest {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (Boolean.getBoolean("rivertale.testLithosphere")) {
            event.register(LithosphereGameTest.class);
        }
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void lithosphereWithoutRtf(GameTestHelper test) throws IOException {
        ServerLevel level = test.getLevel();
        var source = level.getChunkSource();
        var state = source.randomState();
        test.assertTrue(!ModList.get().isLoaded("reterraforged"), "RTF leaked onto the Lithosphere launch classpath");
        test.assertTrue(RiverShaping.isActive(state), "Lithosphere was not selected");
        var densities = level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION);
        var seed = LithosphereTerrain.seed(state);
        var mask = densities.get(new ResourceLocation("lithosphere", "river_mask")).mapAll(seed);
        var valleys = new DensityFunctions.HolderHolder(densities.getHolderOrThrow(LithosphereTerrain.RIVER_VALLEYS)).mapAll(seed);
        var stock = new OriginalLithosphere(level);
        var nativeMask = stock.field("river_mask");
        var nativeValleys = stock.field("river_valleys");
        test.assertTrue(samplesPeakUnchanged(level, stock, 3840, -6784), "Seed-116 native mountain peak was changed");
        var samples = SampleCache.get().provider();
        int matched = 0;
        for (int x = -256; x <= 256; x += 32) {
            int z = 40 - x;
            int predicted = samples.estimatedHeight(x, z);
            int actual = source.getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, state) - 1;
            if (Math.abs(predicted - actual) <= 2) {
                matched++;
            }
            var biome = source.getGenerator().getBiomeSource().getNoiseBiome(x >> 2, actual >> 2, z >> 2, state.sampler());
            test.assertTrue(!biome.is(Biomes.RIVER) && !biome.is(Biomes.FROZEN_RIVER), "Native river biome at " + x + ", " + z);
            var point = new SinglePointContext(x, actual, z);
            test.assertTrue(mask.compute(point) == nativeMask.compute(point), "Lithosphere's river mask changed");
            test.assertTrue(valleys.compute(point) == nativeValleys.compute(point), "Native valley signal changed outside the channel cap");
        }
        test.assertTrue(matched >= 14, "Base height disagreed with noise-stage surface: " + matched + "/17 within two blocks");
        test.succeed();
    }

    private static boolean samplesPeakUnchanged(ServerLevel level, OriginalLithosphere stock, int x, int z) throws IOException {
        int sea = level.getSeaLevel();
        double slope = stock.field("sloped_cheese").compute(new SinglePointContext(x, sea, z));
        int before = (int) Math.ceil(sea + 144 * slope) - 1;
        return before > 300 && SampleCache.get().provider().estimatedHeight(x, z) == before;
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void fillsNativeCutsAndPreservesControlTerrain(GameTestHelper test) throws IOException {
        ServerLevel level = test.getLevel();
        var pack = new OriginalLithosphere(level);
        var original = pack.field("sloped_cheese");
        var channelMask = pack.field("river_mask");
        var samples = SampleCache.get().provider();
        int sea = RiverShaping.seaLevel(level.getChunkSource().randomState()).orElseThrow();
        int controls = 0;
        int mountainControls = 0;
        int coastControls = 0;
        for (int x = -8192; x <= 8192; x += 256) {
            for (int z = -8192; z <= 8192; z += 256) {
                var point = new SinglePointContext(x, sea, z);
                double slope = original.compute(point);
                int before = (int) Math.ceil(sea + 144 * slope) - 1;
                int after = samples.estimatedHeight(x, z);
                test.assertTrue(after >= before && (before < 150 || after == before), "Modified mountain or lowered ground at " + x + ", " + z);
                if (after == before) {
                    controls++;
                    if (before >= 110) {
                        mountainControls++;
                    }
                    if (Math.abs(before - sea) <= 4) {
                        coastControls++;
                    }
                }
            }
        }
        record NativeBed(int x, int z, int minimumRise) {}
        for (var bed : new NativeBed[]{new NativeBed(-1276, -1488, 12), new NativeBed(768, -1536, 12), new NativeBed(-512, -512, 4)}) {
            int x = bed.x();
            int z = bed.z();
            var point = new SinglePointContext(x, sea, z);
            int before = (int) Math.ceil(sea + 144 * original.compute(point)) - 1;
            test.assertTrue(before < sea - 1 && channelMask.compute(point) < 0.5, "Expected a submerged native channel at " + bed);
            var source = level.getChunkSource();
            int actual = source.getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, source.randomState()) - 1;
            int predicted = samples.estimatedHeight(x, z);
            test.assertTrue(actual >= sea && Math.abs(predicted - actual) <= 2,
                "Expected dry terrain at " + bed + " (native=" + before + ", actual=" + actual + ", predicted=" + predicted + ")");
            test.assertTrue(actual >= before + bed.minimumRise(), "Native cut was not filled at " + bed);
            var chunk = level.getChunk(x >> 4, z >> 4);
            var ground = new BlockPos(x, actual - 2, z);
            test.assertTrue(chunk.getBlockState(ground).isSolid() && RiverChunkStorage.currents(chunk).at(ground) == null, "Expected solid bank at " + ground);
            var biome = chunk.getNoiseBiome(x >> 2, actual >> 2, z >> 2);
            test.assertTrue(!biome.is(Biomes.RIVER) && !biome.is(Biomes.FROZEN_RIVER), "Native biome strip survived at " + ground);
        }
        test.assertTrue(mountainControls > 0 && coastControls > 0, "Unchanged control columns: high ground=" + mountainControls + ", near sea=" + coastControls);
        test.assertTrue(controls > 2112, "Off-channel terrain changed: only " + controls + "/4225 columns retained their original Y");
        test.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top", timeoutTicks = 6000)
    public static void joinsNativeStandingWater(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var source = level.getChunkSource();
        RegionPos region = new RegionPos(new BlockPos(95, 74, -224));
        var state = source.randomState();
        var classifier = new CellClassifier(RiverShaping.seaLevel(state).orElseThrow(),
            state.getOrCreateRandomFactory(new ResourceLocation("rivertale", "crater")));
        var regions = new RiverRegionCache(BiomeManager.obfuscateSeed(level.getSeed()), classifier);
        try {
            var ready = regions.getOrBuild(region);
            for (var flowline : ready.flowlines()) {
                var shore = flowline.terminus();
                if (shore == null || ready.watershedAt(shore) == null) {
                    continue;
                }
                var paths = ready.watershedAt(shore).waterlineSplines(shore);
                if (paths.isEmpty()) {
                    continue;
                }
                BlockPos end = BlockPos.containing(paths.get(paths.size() - 1).pointAt(1));
                var nativeColumn = source.getGenerator().getBaseColumn(end.getX(), end.getZ(), level, source.randomState());
                if (nativeColumn.getBlock(end.getY()).getFluidState().is(FluidTags.WATER) && nativeColumn.getBlock(end.getY() + 1).isAir()) {
                    RiverTale.LOGGER.info("Seed-116 river meets native water at {}", end);
                    test.succeed();
                    return;
                }
            }
            test.fail("No planned outlet met the top of native standing water");
        } finally {
            regions.shutdown();
        }
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void generatesRiverWater(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        test.assertTrue(level.getSeed() == 116, "Use the seeded Lithosphere GameTest launch");
        for (int x = 5; x <= 14; x++) {
            for (int z = -14; z <= -10; z++) {
                var chunk = level.getChunk(x, z);
                RiverCurrents currents = RiverChunkStorage.currents(chunk);
                if (currents == RiverCurrents.EMPTY) {
                    continue;
                }
                ChunkPos pos = chunk.getPos();
                for (int dx = 0; dx < 16; dx++) {
                    for (int dz = 0; dz < 16; dz++) {
                        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, dx, dz);
                        BlockPos water = pos.getBlockAt(dx, y, dz);
                        if (currents.at(water) != null && !chunk.getFluidState(water).isEmpty()) {
                            RiverTale.LOGGER.info("Seed-116 generated RiverTale water at {}", water);
                            test.succeed();
                            return;
                        }
                    }
                }
            }
        }
        test.fail("No RiverTale water in the seed-116 river fixture");
    }
}
