package org.sosly.rivertale.world;

import com.mojang.serialization.Lifecycle;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.CaveCarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;
import net.minecraft.world.level.levelgen.heightproviders.ConstantHeight;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.cell.Cell;
import org.sosly.rivertale.cell.feature.Feature;
import org.sosly.rivertale.cell.feature.Waterfall;
import org.sosly.rivertale.config.CommonConfig;
import org.sosly.rivertale.core.CellPos;
import org.sosly.rivertale.region.Region;
import org.sosly.rivertale.region.RegionType;
import org.sosly.rivertale.river.Flowline.Lake;
import org.sosly.rivertale.river.PreparedRiverData.CellData;
import org.sosly.rivertale.river.RiverRegion;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.Watershed;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.CaveSection;
import org.sosly.rivertale.terrain.LakeCarver;
import org.sosly.rivertale.terrain.LakeFloodplain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChunkCarvingTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Blocks.STONE.defaultBlockState().initCache();
        Blocks.DEEPSLATE.defaultBlockState().initCache();
        Blocks.WATER.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        Blocks.LAVA.defaultBlockState().initCache();
    }

    @Test
    void cutsToWeightedBedWithoutRaisingLowTerrainOrChangingOtherColumns() {
        ChunkPos pos = new ChunkPos(-2, 1);
        ProtoChunk chunk = chunk(pos);
        fillColumn(chunk, 0, 0, 86);
        fillColumn(chunk, 1, 0, 75);
        fillColumn(chunk, 2, 0, 86);
        int x = pos.getMinBlockX();
        int z = pos.getMinBlockZ();
        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x, 78, z)).getBlock());
        assertEquals(86, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 0, 0));
        assertEquals(86, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 0, 0));

        LevelChunkSection noiseSection = chunk.getSection(chunk.getSectionIndex(86));
        noiseSection.acquire();
        try {
            apply(chunk, List.of(new CarveProposal(x, z, 78, 1), new CarveProposal(x, z, 82, 0.5),
                new CarveProposal(x + 1, z, 78, 1), new CarveProposal(x + 16, z, 78, 1)));
        } finally {
            noiseSection.release();
        }

        assertEquals(78, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 0, 0));
        assertEquals(78, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 0, 0));
        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x, 78, z)).getBlock());
        assertTrue(chunk.getBlockState(new BlockPos(x, 79, z)).isAir());
        assertEquals(75, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 1, 0));
        assertEquals(86, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 2, 0));
    }

    @Test
    void sealsBedGapsAndFluidsWithGeneratorGroundWithoutFillingTheWholeCave() {
        ChunkPos pos = new ChunkPos(0, 0);
        ProtoChunk chunk = chunk(pos);
        for (int x = 0; x <= 3; x++) {
            fillColumn(chunk, x, 0, 86);
        }
        setBlock(chunk, 0, 80, 0, Blocks.AIR.defaultBlockState());
        setBlock(chunk, 0, 79, 0, Blocks.WATER.defaultBlockState());
        setBlock(chunk, 0, 78, 0, Blocks.LAVA.defaultBlockState());
        setBlock(chunk, 0, 76, 0, Blocks.AIR.defaultBlockState());
        for (int y = 70; y <= 80; y++) {
            setBlock(chunk, 1, y, 0, Blocks.AIR.defaultBlockState());
        }
        setBlock(chunk, 2, 80, 0, Blocks.AIR.defaultBlockState());
        setBlock(chunk, 3, 80, 0, Blocks.AIR.defaultBlockState());

        ChunkCarving.apply(chunk, pos, List.of(new CarveProposal(0, 0, 80, 1),
            new CarveProposal(1, 0, 80, 1).asBedCeiling(), CarveProposal.bank(2, 0, 80, 0, 16)),
            Blocks.DEEPSLATE.defaultBlockState());

        for (int y = 78; y <= 80; y++) {
            assertEquals(Blocks.DEEPSLATE, chunk.getBlockState(new BlockPos(0, y, 0)).getBlock());
        }
        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(0, 77, 0)).getBlock());
        assertTrue(chunk.getBlockState(new BlockPos(0, 76, 0)).isAir());
        for (int y = 73; y <= 80; y++) {
            assertEquals(Blocks.DEEPSLATE, chunk.getBlockState(new BlockPos(1, y, 0)).getBlock());
        }
        assertTrue(chunk.getBlockState(new BlockPos(1, 72, 0)).isAir());
        assertTrue(chunk.getBlockState(new BlockPos(2, 80, 0)).isAir());
        assertTrue(chunk.getBlockState(new BlockPos(3, 80, 0)).isAir());
        assertEquals(80, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 0, 0));
        assertEquals(80, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 0, 0));
        assertEquals(86, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 3, 0));
    }

    @Test
    void protectsFinishedBedsBanksLakeFloorsAndGroovesWithoutMarkingThemCarved() {
        ChunkPos pos = new ChunkPos(0, 0);
        ProtectedProtoChunk chunk = new ProtectedProtoChunk(pos, biomeRegistry());
        for (int x : List.of(0, 1, 2, 3, 4, 5)) {
            fillColumn(chunk, x, 3, x == 2 ? 78 : 90);
        }
        ChunkCarving.applyWet(chunk, pos, List.of(
            new CarveProposal(0, 3, 80, 1), new CarveProposal(0, 3, 89, 0.5),
            CarveProposal.bank(1, 3, 80, 0, 4), CarveProposal.flood(2, 3, 83, RiverCurrents.STILL),
            CarveProposal.wetFace(3, 3, 78, 85, RiverCurrents.STILL), new CarveProposal(4, 3, 100, 1)
        ), Blocks.STONE.defaultBlockState(), null);

        CompoundTag tag = new CompoundTag();
        RiverCarverProtection.get(chunk).write(tag);
        ProtectedProtoChunk reloaded = new ProtectedProtoChunk(pos, biomeRegistry());
        RiverCarverProtection.load(reloaded, tag);
        CarvingMask mask = new CarvingMask(chunk.getHeight(), chunk.getMinBuildHeight());
        CarvingMask.Mask vanillaMask = (x, y, z) -> x == 5 && y == 88 && z == 3;
        mask.setAdditionalMask(RiverCarverProtection.get(reloaded).combine(reloaded, ignored -> RiverCurrents.EMPTY, vanillaMask));
        int[] floors = {81, 80, 78, 77};
        for (int x = 0; x < floors.length; x++) {
            assertFalse(mask.get(x, floors[x] + 1, 3));
            for (int depth = 0; depth < 3; depth++) {
                assertTrue(mask.get(x, floors[x] - depth, 3));
            }
            assertFalse(mask.get(x, floors[x] - 3, 3));
        }
        assertFalse(mask.get(4, 90, 3));
        assertTrue(mask.get(5, 88, 3));
        assertEquals(0, mask.stream(pos).count());
        assertEquals(0, mask.toArray().length);
    }

    @Test
    void sealsOnlyTheBankFaceTouchingRiverWaterAcrossAChunkBorder() {
        ChunkPos wetPos = new ChunkPos(-1, 1);
        ChunkPos bankPos = new ChunkPos(0, 1);
        BlockPos bankFace = bankPos.getBlockAt(0, 83, 8);
        for (boolean wetFirst : List.of(true, false)) {
            ProtectedProtoChunk wet = new ProtectedProtoChunk(wetPos, biomeRegistry());
            ProtectedProtoChunk bank = new ProtectedProtoChunk(bankPos, biomeRegistry());
            int x = bankFace.getX();
            int z = bankFace.getZ();
            List<ProtectedProtoChunk> order = wetFirst ? List.of(wet, bank) : List.of(bank, wet);
            for (ProtectedProtoChunk chunk : order) {
                if (chunk == wet) {
                    for (int localZ = 8; localZ <= 10; localZ++) {
                        fillColumn(wet, 15, localZ, 90);
                    }
                    RiverChunkStorage.set(wet, ChunkCarving.applyWet(wet, wetPos, List.of(
                        CarveProposal.wetBed(x - 1, z, 77, 1, 83, RiverCurrents.STILL),
                        CarveProposal.wetBed(x - 1, z + 1, 77, 1, 83, RiverCurrents.STILL),
                        CarveProposal.wetBed(x - 1, z + 2, 77, 1, 83, RiverCurrents.STILL)
                    ), Blocks.STONE.defaultBlockState(), null));
                } else {
                    for (int localZ = 8; localZ <= 10; localZ++) {
                        fillColumn(bank, 0, localZ, 77);
                    }
                    RiverChunkStorage.set(bank, ChunkCarving.applyWet(bank, bankPos, List.of(
                        CarveProposal.bank(x, z, 82, 0, 4), CarveProposal.bank(x + 1, z, 82, 1, 4),
                        CarveProposal.bank(x, z + 1, 82, 0, 4), CarveProposal.wetBed(x, z + 1, 76, 1, 78, RiverCurrents.STILL),
                        CarveProposal.bank(x, z + 2, 82, 0, 4), CarveProposal.wetFace(x, z + 2, 78, 81, RiverCurrents.STILL)
                    ), Blocks.STONE.defaultBlockState(), null));
                }
            }
            CompoundTag tag = new CompoundTag();
            RiverCarverProtection.get(bank).write(tag);
            RiverCarverProtection.load(bank, tag);
            RiverCarverProtection protection = RiverCarverProtection.get(bank);
            Function<ChunkPos, RiverCurrents> neighbors = pos -> pos.equals(wetPos) ? RiverChunkStorage.currents(wet) : RiverCurrents.EMPTY;
            CarvingMask.Mask vanilla = (localX, y, localZ) -> false;
            assertFalse(protection.combine(bank, neighbors, vanilla).test(0, 83, 8));

            protection.sealBanks(bank, neighbors, Blocks.DEEPSLATE.defaultBlockState());

            for (int y = 78; y <= 83; y++) {
                assertEquals(Blocks.DEEPSLATE, bank.getBlockState(bankPos.getBlockAt(0, y, 8)).getBlock());
            }
            assertEquals(83, bank.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 0, 8));
            assertEquals(Blocks.STONE, bank.getBlockState(bankFace.below(6)).getBlock());
            assertTrue(bank.getBlockState(bankFace.above()).isAir());
            assertTrue(bank.getBlockState(bankFace.east()).isAir());
            assertTrue(bank.getBlockState(bankFace.south()).isAir());
            assertTrue(bank.getBlockState(bankFace.south(2)).isAir());
            assertEquals(Blocks.WATER, bank.getBlockState(bankFace.south(2).below(2)).getBlock());
            assertTrue(protection.combine(bank, neighbors, vanilla).test(0, 83, 8));
        }
    }

    @Test
    void caveCannotBreachSidewallsAcrossAChunkBorderInEitherGenerationOrder() {
        ChunkPos westPos = new ChunkPos(-1, 1);
        ChunkPos eastPos = new ChunkPos(0, 1);
        BlockPos water = westPos.getBlockAt(15, 81, 8);
        for (boolean westFirst : List.of(true, false)) {
            ProtectedProtoChunk west = new ProtectedProtoChunk(westPos, biomeRegistry());
            ProtectedProtoChunk east = new ProtectedProtoChunk(eastPos, biomeRegistry());
            List<ProtectedProtoChunk> order = westFirst ? List.of(west, east) : List.of(east, west);
            for (ProtectedProtoChunk chunk : order) {
                for (int x = 0; x < 16; x++) {
                    fillColumn(chunk, x, 8, 90);
                }
                if (chunk == west) {
                    RiverChunkStorage.set(west, ChunkCarving.applyWet(west, westPos, List.of(
                        CarveProposal.wetBed(water.getX(), water.getZ(), 80, 1, 84, RiverCurrents.STILL, 8)
                    ), Blocks.STONE.defaultBlockState(), null));
                } else {
                    setBlock(east, 1, water.getY(), 8, Blocks.WATER.defaultBlockState());
                }
            }

            Map<ChunkPos, ProtectedProtoChunk> neighbors = Map.of(westPos, west, eastPos, east);
            TestCaveCarver cave = new TestCaveCarver();
            for (ProtectedProtoChunk chunk : order) {
                CarvingMask mask = new CarvingMask(chunk.getHeight(), chunk.getMinBuildHeight());
                CarvingMask.Mask additional = RiverCarverProtection.get(chunk).combine(chunk,
                    pos -> RiverChunkStorage.currents(neighbors.get(pos)), (x, y, z) -> false);
                mask.setAdditionalMask(additional);
                cave.carveAcrossBorder(chunk, water.east(), mask);
                BlockPos wall = chunk == west ? water.west() : water.east();
                assertEquals(Blocks.STONE, chunk.getBlockState(wall).getBlock());
                assertFalse(mask.stream(chunk.getPos()).anyMatch(wall::equals));
                if (chunk == west) {
                    assertFalse(mask.stream(westPos).anyMatch(water::equals));
                }
            }
            for (int up = 0; up < 4; up++) {
                assertEquals(Blocks.WATER, west.getBlockState(water.above(up)).getBlock());
            }
            assertTrue(RiverChunkStorage.get(west).tapers().matches(water.above(3), west.getFluidState(water.above(3))));
            assertEquals(Blocks.STONE, west.getBlockState(water.below(3)).getBlock());
            assertTrue(west.getBlockState(water.below(4)).isAir());
            assertTrue(east.getBlockState(water.east(2)).isAir());
            assertTrue(east.getBlockState(water.east().below()).isAir());
        }
    }

    @Test
    void tunnelBankBlendsToTheSs2CaveFloorWithoutClosingItsAirspace() {
        ChunkPos pos = new ChunkPos(-2, 38);
        ProtectedProtoChunk chunk = new ProtectedProtoChunk(pos, biomeRegistry());
        int x = -28;
        int z = 621;
        for (int distance = 0; distance <= 8; distance++) {
            caveFloor(chunk, x + distance, z, distance == 0 ? 64 : 59);
            chunk.setBlockState(new BlockPos(x + distance, 73, z), Blocks.STONE.defaultBlockState(), false);
        }
        shapeTunnel(chunk, x, z, 65, 66);
        assertTrue(chunk.getBlockState(new BlockPos(x, 65, z)).isAir());

        RiverCarverProtection.prepareBanks(chunk, ignored -> null, Blocks.DEEPSLATE.defaultBlockState());

        assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(x, 66, z)).getBlock());
        assertEquals(Blocks.DEEPSLATE, chunk.getBlockState(new BlockPos(x, 65, z)).getBlock());
        int[] crests = {66, 66, 64, 60};
        for (int distance = 1; distance <= crests.length; distance++) {
            int crest = crests[distance - 1];
            for (int y = 60; y <= crest; y++) {
                assertEquals(Blocks.DEEPSLATE, chunk.getBlockState(new BlockPos(x + distance, y, z)).getBlock());
            }
            assertTrue(chunk.getBlockState(new BlockPos(x + distance, crest + 1, z)).isAir());
            assertTrue(chunk.getBlockState(new BlockPos(x + distance, 67, z)).isAir());
            assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x + distance, 59, z)).getBlock());
            assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x + distance, 73, z)).getBlock());
        }
        assertTrue(chunk.getBlockState(new BlockPos(x + 5, 60, z)).isAir());
        CarvingMask.Mask mask = RiverCarverProtection.get(chunk).combine(chunk, ignored -> RiverCurrents.EMPTY, (a, b, c) -> false);
        assertTrue(mask.test((x + 3) & 15, 59, z & 15));
        assertTrue(mask.test((x + 3) & 15, 60, z & 15));
        assertFalse(mask.test((x + 3) & 15, 67, z & 15));
    }

    @Test
    void floorAtBedMinusSixteenJoinsAcrossAChunkBorderAfterEitherSurfaceOrderAndReload() {
        ChunkPos west = new ChunkPos(-1, 0);
        ChunkPos east = new ChunkPos(0, 0);
        for (boolean westFirst : List.of(true, false)) {
            ProtectedProtoChunk water = new ProtectedProtoChunk(west, biomeRegistry());
            ProtectedProtoChunk bank = new ProtectedProtoChunk(east, biomeRegistry());
            for (int x = -2; x <= 13; x++) {
                caveFloor(x < 0 ? water : bank, x, 8, 49);
            }
            shapeTunnel(water, -2, 8, 65, 66);
            CaveBankTerrain.captureIfSupported(bank, null, new BitSet());
            for (ProtectedProtoChunk chunk : List.of(water, bank)) {
                CompoundTag tag = new CompoundTag();
                CaveBankTerrain.get(chunk).write(tag);
                CaveBankTerrain.set(chunk, null);
                CaveBankTerrain.load(chunk, tag);
            }

            Map<ChunkPos, ProtectedProtoChunk> neighbors = Map.of(west, water, east, bank);
            for (ProtectedProtoChunk chunk : westFirst ? List.of(water, bank) : List.of(bank, water)) {
                RiverCarverProtection.prepareBanks(chunk, neighbors::get, Blocks.DEEPSLATE.defaultBlockState());
            }

            assertEquals(Blocks.DEEPSLATE, water.getBlockState(new BlockPos(-2, 50, 8)).getBlock());
            assertEquals(Blocks.DEEPSLATE, water.getBlockState(new BlockPos(-1, 66, 8)).getBlock());
            assertEquals(Blocks.DEEPSLATE, bank.getBlockState(new BlockPos(0, 66, 8)).getBlock());
            assertTrue(bank.getBlockState(new BlockPos(0, 67, 8)).isAir());
            assertEquals(Blocks.DEEPSLATE, bank.getBlockState(new BlockPos(5, 50, 8)).getBlock());
            assertEquals(Blocks.STONE, bank.getBlockState(new BlockPos(13, 49, 8)).getBlock());
            assertTrue(bank.getBlockState(new BlockPos(13, 50, 8)).isAir());

            CarvingMask.Mask mask = RiverCarverProtection.get(bank).combine(bank, ignored -> RiverCurrents.EMPTY, (a, b, c) -> false);
            assertTrue(mask.test(0, 48, 8));
            assertTrue(mask.test(0, 50, 8));
            assertFalse(mask.test(0, 67, 8));
        }
    }

    @Test
    void caveShelfWaversAlongTheReachWithBenchesBeyondItsTwoToFourBlockLip() {
        ProtectedProtoChunk chunk = new ProtectedProtoChunk(new ChunkPos(0, 0), biomeRegistry());
        List<CarveProposal> proposals = new ArrayList<>();
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                caveFloor(chunk, x, z, 54);
            }
            proposals.add(CarveProposal.tunnelBed(0, z, 68, 1, 70, RiverCurrents.STILL, 0, 75));
        }
        RiverChunkStorage.set(chunk, ChunkCarving.applyWet(chunk, chunk.getPos(), proposals, Blocks.DEEPSLATE.defaultBlockState(), null));
        RiverCarverProtection.prepareBanks(chunk, ignored -> null, Blocks.DEEPSLATE.defaultBlockState());

        BitSet widths = new BitSet();
        boolean bench = false;
        int previousWidth = 0;
        for (int z = 0; z < 16; z++) {
            int width = 0;
            int previousCrest = 70;
            for (int x = 1; x < 16; x++) {
                int crest = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                assertTrue(crest <= previousCrest);
                if (crest == 70) {
                    width++;
                } else if (crest == previousCrest && crest > 54) {
                    bench = true;
                }
                previousCrest = crest;
            }
            assertTrue(width >= 2 && width <= 4);
            assertTrue(z == 0 || Math.abs(width - previousWidth) <= 1);
            widths.set(width);
            previousWidth = width;
        }
        assertEquals(3, widths.cardinality());
        assertTrue(bench);
    }

    @Test
    void unsupportedBedAndBankStayUnfilledWhenFloorIsSeventeenBelowBed() {
        ProtectedProtoChunk chunk = new ProtectedProtoChunk(new ChunkPos(0, 0), biomeRegistry());
        for (int x = 3; x <= 11; x++) {
            caveFloor(chunk, x, 8, 48);
        }
        shapeTunnel(chunk, 3, 8, 65, 66);

        CaveBankShaping.Result result = CaveBankShaping.apply(chunk, ignored -> null, Blocks.DEEPSLATE.defaultBlockState());

        assertTrue(result.protectedBlocks().isEmpty());
        assertTrue(result.unsupportedFaces() > 0);
        assertEquals(1, result.unsupportedBeds());
        assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(3, 66, 8)).getBlock());
        assertTrue(chunk.getBlockState(new BlockPos(3, 65, 8)).isAir());
        assertTrue(chunk.getBlockState(new BlockPos(4, 66, 8)).isAir());
        assertTrue(chunk.getBlockState(new BlockPos(4, 49, 8)).isAir());
    }

    @Test
    void deepOpeningBlendsOnlyIntoAContiguousWallBelowTheWaterline() {
        for (boolean contiguous : List.of(true, false)) {
            ProtectedProtoChunk chunk = new ProtectedProtoChunk(new ChunkPos(0, 0), biomeRegistry());
            for (int x = 4; x <= 11; x++) {
                caveFloor(chunk, x, 8, 45);
            }
            for (int y = 46; y <= 84; y++) {
                if (contiguous || y != 61) {
                    chunk.setBlockState(new BlockPos(7, y, 8), Blocks.STONE.defaultBlockState(), false);
                }
                chunk.setBlockState(new BlockPos(8, y, 8), Blocks.STONE.defaultBlockState(), false);
            }
            shapeTunnel(chunk, 4, 8, 65, 67);

            RiverCarverProtection.prepareBanks(chunk, ignored -> null, Blocks.DEEPSLATE.defaultBlockState());

            assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(4, 66, 8)).getBlock());
            assertTrue(chunk.getBlockState(new BlockPos(5, 68, 8)).isAir());
            assertTrue(chunk.getBlockState(new BlockPos(5, 63, 8)).isAir());
            assertTrue(chunk.getBlockState(new BlockPos(6, 61, 8)).isAir());
            assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(7, 64, 8)).getBlock());
            assertEquals(!contiguous, chunk.getBlockState(new BlockPos(4, 65, 8)).isAir());
            assertEquals(!contiguous, chunk.getBlockState(new BlockPos(5, 67, 8)).isAir());
            assertEquals(!contiguous, chunk.getBlockState(new BlockPos(6, 66, 8)).isAir());
            CarvingMask.Mask mask = RiverCarverProtection.get(chunk).combine(chunk, ignored -> RiverCurrents.EMPTY, (a, b, c) -> false);
            assertEquals(contiguous, mask.test(7, 60, 8));
            assertFalse(mask.test(7, 68, 8));
        }
    }

    private static void caveFloor(ProtoChunk chunk, int x, int z, int top) {
        for (int y = top - 2; y <= top; y++) {
            chunk.setBlockState(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState(), false);
        }
    }

    private static void shapeTunnel(ProtectedProtoChunk chunk, int x, int z, int bed, int water) {
        List<CarveProposal> proposals = List.of(CarveProposal.tunnelBed(x, z, bed, 1, water, RiverCurrents.STILL, 0, water + 5));
        RiverChunkStorage.set(chunk, ChunkCarving.applyWet(chunk, chunk.getPos(), proposals, Blocks.DEEPSLATE.defaultBlockState(), null));
    }

    @Test
    void levelCourseFillsWithSourceBlocksAndCarriesDownstreamCurrentAcrossChunks() {
        int size = CommonConfig.get().cellBlocks();
        Cell west = new Cell(new CellPos(0, 0), Set.of()).withCellY(81);
        Cell east = new Cell(new CellPos(1, 0), Set.of()).withCellY(81);
        Watershed watershed = mock(Watershed.class);
        when(watershed.downstream(west.pos())).thenReturn(east.pos());
        when(watershed.upstream(east.pos())).thenReturn(Set.of(west.pos()));
        when(watershed.elevatedCell(west.pos())).thenReturn(west);
        when(watershed.elevatedCell(east.pos())).thenReturn(east);
        when(watershed.flow(west.pos())).thenReturn(OptionalDouble.of(1));
        when(watershed.flow(east.pos())).thenReturn(OptionalDouble.of(1));
        int z = size / 2;
        when(watershed.waterlineSplines(west.pos())).thenReturn(List.of(t -> new Vec3(size * t, 80, z + 0.5)));
        when(watershed.waterlineSplines(east.pos())).thenReturn(List.of(t -> new Vec3(size + size * t, 80, z + 0.5)));

        for (int x : List.of(size - 1, size)) {
            ChunkPos pos = new ChunkPos(x >> 4, z >> 4);
            ProtoChunk chunk = chunk(pos);
            fillColumn(chunk, x & 15, z & 15, 86);
            List<CarveProposal> proposals = new ArrayList<>(Feature.RUN.handler.carve(west, watershed, pos, 42, 63));
            proposals.addAll(Feature.RUN.handler.carve(east, watershed, pos, 42, 63));
            RiverCurrents currents = ChunkCarving.applyWet(chunk, pos, proposals, Blocks.STONE.defaultBlockState(), null).currents();

            for (int y = 78; y <= 80; y++) {
                BlockPos wet = new BlockPos(x, y, z);
                assertEquals(Blocks.WATER.defaultBlockState(), chunk.getBlockState(wet));
                assertEquals(new Vec3(1, 0, 0), currents.at(wet));
            }
            assertEquals(77, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x & 15, z & 15));
            assertEquals(80, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15));
            assertNull(currents.at(new BlockPos(x, 81, z)));
            assertNull(currents.at(new BlockPos(x, 80, z + 6)));
        }
    }

    @Test
    void ordinaryChannelGrowsFromTheReferenceSpringBranchToTheLastRunBeforeItsMouth() {
        Cell cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(81);
        Watershed watershed = mock(Watershed.class);
        int z = 32;
        int x = 8;
        int waterY = 80;
        when(watershed.waterlineSplines(cell.pos())).thenReturn(List.of(t -> new Vec3(32 * t, waterY, z + 0.5)));

        int[] widths = new int[3];
        int[] depths = new int[3];
        double[] flows = {3.5, 24, 49.5};
        for (int i = 0; i < flows.length; i++) {
            when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(flows[i]));
            for (int cz = 0; cz <= 4; cz++) {
                ChunkPos pos = new ChunkPos(0, cz);
                ProtoChunk chunk = chunk(pos);
                for (int dz = 0; dz < 16; dz++) {
                    fillColumn(chunk, x, dz, 86);
                }
                List<CarveProposal> cuts = Feature.RUN.handler.carve(cell, watershed, pos, 42, 63);
                ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null);
                for (int dz = 0; dz < 16; dz++) {
                    BlockPos top = pos.getBlockAt(x, waterY, dz);
                    if (chunk.getFluidState(top).is(Fluids.WATER)) {
                        widths[i]++;
                        assertTrue(chunk.getBlockState(top.above()).isAir());
                    }
                }
                if (cz == z >> 4) {
                    depths[i] = waterY - chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z & 15);
                }
            }
        }
        assertEquals(5, widths[0]);
        assertEquals(3, depths[0]);
        assertTrue(widths[1] > widths[0] && widths[1] < widths[2]);
        assertTrue(depths[1] > depths[0] && depths[1] < depths[2]);
        assertTrue(widths[2] >= 30 && widths[2] <= 40);
        assertTrue(depths[2] >= 10 && depths[2] <= 12);
    }

    @Test
    void actualSourceBlocksInThePinchedSliceKeepTheRequiredAreaAndWaterline() {
        Cell cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(81);
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(32));
        when(watershed.waterlineSplines(cell.pos())).thenReturn(List.of(t -> new Vec3(32 * t, 80, 32.5)));
        int[] usual = filledSlice(cell, watershed);
        when(watershed.channelGrade(cell.pos())).thenReturn(OptionalDouble.of(0.15));
        int[] pinched = filledSlice(cell, watershed);
        assertTrue(pinched[0] < usual[0]);
        assertTrue(pinched[1] >= Math.ceil((1 - CommonConfig.get().maxChannelAreaLoss()) * usual[1]));
    }

    private int[] filledSlice(Cell cell, Watershed watershed) {
        int x = 20;
        int wide = 0;
        int area = 0;
        for (int cz = 0; cz < 4; cz++) {
            ChunkPos pos = new ChunkPos(x >> 4, cz);
            ProtoChunk chunk = chunk(pos);
            for (int z = 0; z < 16; z++) {
                fillColumn(chunk, x & 15, z, 86);
            }
            List<CarveProposal> cuts = Feature.RUN.handler.carve(cell, watershed, pos, 42, 63);
            ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null);
            for (int z = 0; z < 16; z++) {
                BlockPos top = pos.getBlockAt(x & 15, 80, z);
                if (chunk.getFluidState(top).isSource()) {
                    wide++;
                    assertTrue(chunk.getBlockState(top.above()).isAir());
                    BlockPos cursor = top;
                    while (chunk.getFluidState(cursor).isSource()) {
                        area++;
                        cursor = cursor.below();
                    }
                }
            }
        }
        return new int[]{wide, area};
    }

    @Test
    void generatedSourceBlocksCarryTheCalibratedTotalAcrossChunkEdges() {
        Cell cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(81);
        Watershed watershed = mock(Watershed.class);
        double flow = 32;
        when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(flow));
        when(watershed.channelGrade(cell.pos())).thenReturn(OptionalDouble.of(0.12));
        when(watershed.waterlineSplines(cell.pos())).thenReturn(List.of(t -> new Vec3(32 * t, 80, 32.5)));
        double total = 0;
        for (int cz = 0; cz < 4; cz++) {
            ChunkPos pos = new ChunkPos(1, cz);
            ProtoChunk chunk = chunk(pos);
            int x = 4;
            for (int z = 0; z < 16; z++) {
                fillColumn(chunk, x, z, 86);
            }
            var cuts = Feature.RUN.handler.carve(cell, watershed, pos, 42, 63);
            var currents = ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null).currents();
            for (int z = 0; z < 16; z++) {
                BlockPos water = pos.getBlockAt(x, 80, z);
                while (chunk.getFluidState(water).isSource()) {
                    assertEquals(new Vec3(1, 0, 0), currents.at(water));
                    total += currents.velocityAt(water).x;
                    water = water.below();
                }
            }
        }
        assertEquals(flow / 4, total, 1e-5);
    }

    @Test
    void taperedTopIsShallowFlowingWaterAndRetainsItsCurrentAcrossSerialization() {
        ChunkPos pos = new ChunkPos(-2, 1);
        ProtoChunk chunk = chunk(pos);
        fillColumn(chunk, 0, 0, 86);
        int x = pos.getMinBlockX();
        int z = pos.getMinBlockZ();
        Vec3 east = new Vec3(1, 0, 0);
        RiverChunkData water = ChunkCarving.applyWet(chunk, pos, List.of(
            CarveProposal.wetBed(x, z, 77, 1, 80, RiverCurrents.heading(east), 8)), Blocks.STONE.defaultBlockState(), null);
        CompoundTag tag = new CompoundTag();
        water.write(tag);
        RiverChunkData reloaded = RiverChunkData.read(tag);
        BlockPos surface = new BlockPos(x, 80, z);

        FluidState top = chunk.getFluidState(surface);
        assertFalse(top.isSource());
        assertEquals(Fluids.FLOWING_WATER, top.getType());
        assertEquals(4.0F / 9, top.getHeight(chunk, surface));
        assertTrue(chunk.getFluidState(surface.below()).isSource());
        assertEquals(77, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 0, 0));
        assertEquals(east, reloaded.currents().at(surface));
        assertTrue(reloaded.tapers().matches(surface, top));
        assertFalse(reloaded.tapers().matches(surface, Fluids.WATER.getSource(false)));
        assertFalse(reloaded.tapers().matches(surface, Fluids.FLOWING_WATER.getFlowing(5, false)));
        assertFalse(reloaded.tapers().matches(surface, Fluids.FLOWING_WATER.getFlowing(4, true)));
        assertFalse(reloaded.tapers().matches(surface.below(), top));
        assertFalse(reloaded.tapers().matches(surface.east(), top));
    }

    @Test
    void fillKeepsBanksDryAndBoundsFallAndBasinCurrentsAfterSerialization() {
        ChunkPos pos = new ChunkPos(-2, 1);
        ProtoChunk chunk = chunk(pos);
        int x = pos.getMinBlockX();
        int z = pos.getMinBlockZ();
        for (int localX : List.of(0, 4, 8)) {
            fillColumn(chunk, localX, 0, 86);
        }
        Vec3 east = new Vec3(1, 0, 0);
        RiverCurrents currents = ChunkCarving.applyWet(chunk, pos, List.of(
            CarveProposal.bank(x, z, 80, 0, 4),
            CarveProposal.wetFace(x + 4, z, 76, 80, RiverCurrents.falling(east)),
            CarveProposal.wetBed(x + 8, z, 74, 1, 78, RiverCurrents.STILL),
            CarveProposal.wetBed(x + 8, z, 74, 1, 81, RiverCurrents.heading(east))), Blocks.STONE.defaultBlockState(), null).currents();
        CompoundTag tag = new CompoundTag();
        currents.write(tag);
        RiverCurrents reloaded = RiverCurrents.read(tag);

        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x, 80, z)).getBlock());
        assertTrue(chunk.getBlockState(new BlockPos(x, 81, z)).isAir());
        assertNull(reloaded.at(new BlockPos(x, 80, z)));
        assertTrue(chunk.getBlockState(new BlockPos(x + 4, 81, z)).isAir());
        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x + 4, 75, z)).getBlock());
        assertEquals(Blocks.WATER.defaultBlockState(), chunk.getBlockState(new BlockPos(x + 4, 76, z)));
        assertTrue(reloaded.at(new BlockPos(x + 4, 76, z)).y < 0);
        assertNull(reloaded.at(new BlockPos(x + 4, 81, z)));
        assertEquals(Blocks.WATER.defaultBlockState(), chunk.getBlockState(new BlockPos(x + 8, 78, z)));
        assertEquals(Vec3.ZERO, reloaded.at(new BlockPos(x + 8, 78, z)));
        assertTrue(chunk.getBlockState(new BlockPos(x + 8, 79, z)).isAir());
        assertNull(reloaded.at(new BlockPos(x + 8, 79, z)));
    }

    @Test
    void riverBiomesFollowLocalTemperatureWithoutChangingThePaintedFootprint() {
        ChunkPos pos = new ChunkPos(-2, 1);
        Registry<Biome> registry = biomeRegistry();
        var plains = registry.getHolderOrThrow(Biomes.PLAINS);
        var river = registry.getHolderOrThrow(Biomes.RIVER);
        var frozen = registry.getHolderOrThrow(Biomes.FROZEN_RIVER);
        ProtoChunk chunk = chunk(pos, registry);
        int x = pos.getMinBlockX();
        int z = pos.getMinBlockZ();
        for (int localX : List.of(0, 4, 5, 8, 12)) {
            fillColumn(chunk, localX, 0, 86);
        }
        List<BlockPos> sampled = new ArrayList<>();
        RiverBiomes riverBiomes = new RiverBiomes(river, frozen, (original, point) -> {
            assertSame(plains.value(), original);
            sampled.add(point);
            return switch (point.getX() - x) {
                case 2 -> false;
                case 6, 10 -> true;
                default -> throw new AssertionError("Unexpected climate sample at " + point);
            };
        });

        ChunkCarving.applyWet(chunk, pos, List.of(CarveProposal.wetBed(x, z, 79, 1, 82, RiverCurrents.STILL),
            CarveProposal.bank(x + 4, z, 79, 0, 4), CarveProposal.wetBed(x + 5, z, 79, 1, 82, RiverCurrents.STILL),
            CarveProposal.face(x + 9, z + 1, 76, 80), CarveProposal.face(x + 8, z, 76, 80), new CarveProposal(x + 12, z, 91, 1)),
            Blocks.STONE.defaultBlockState(), riverBiomes);

        assertEquals(3, sampled.size());
        assertEquals(Set.of(new BlockPos(x + 2, 82, z + 2), new BlockPos(x + 6, 82, z + 2), new BlockPos(x + 10, 80, z + 2)), Set.copyOf(sampled));
        assertEquals(Blocks.WATER.defaultBlockState(), chunk.getBlockState(new BlockPos(x + 5, 82, z)));
        for (int localX : List.of(0, 4, 8)) {
            var expected = localX == 0 ? river : frozen;
            assertEquals(expected, chunk.getNoiseBiome((x + localX) >> 2, 79 >> 2, z >> 2));
            assertEquals(expected, chunk.getNoiseBiome((x + localX) >> 2, 80 >> 2, z >> 2));
            assertEquals(plains, chunk.getNoiseBiome((x + localX) >> 2, 84 >> 2, z >> 2));
        }
        assertEquals(plains, chunk.getNoiseBiome((x + 12) >> 2, 91 >> 2, z >> 2));
        assertEquals(plains, chunk.getNoiseBiome(x >> 2, 75 >> 2, z >> 2));
        assertEquals(plains, chunk.getNoiseBiome(x >> 2, 79 >> 2, (z + 4) >> 2));
    }

    @Test
    void stackedReachesUseTheirOwnWaterSurfaceAndNeverSamplePaintedBiomes() {
        ChunkPos pos = new ChunkPos(-1, -3);
        var registry = biomeRegistry();
        var plains = registry.getHolderOrThrow(Biomes.PLAINS);
        var peaks = registry.getHolderOrThrow(Biomes.FROZEN_PEAKS);
        var river = registry.getHolderOrThrow(Biomes.RIVER);
        var frozen = registry.getHolderOrThrow(Biomes.FROZEN_RIVER);
        int x = pos.getMinBlockX() + 2;
        int z = pos.getMinBlockZ() + 2;
        for (boolean upperFirst : List.of(false, true)) {
            var chunk = chunk(pos, registry);
            chunk.getSection(chunk.getSectionIndex(252)).fillBiomesFromNoise((qx, qy, qz, sampler) -> peaks, null, x >> 2, 60, z >> 2);
            var painter = new RiverBiomePainting(chunk, pos, new RiverBiomes(river, frozen, (original, surface) -> {
                if (surface.getY() == 252) {
                    assertSame(peaks.value(), original);
                    return true;
                }
                assertEquals(new BlockPos(x, 82, z), surface);
                assertSame(plains.value(), original);
                return false;
            }));
            if (upperFirst) {
                painter.paintWater(0, 0, 78, 252);
            }
            painter.paintWater(1, 0, 76, 82);
            if (!upperFirst) {
                painter.paintWater(0, 0, 78, 252);
            }
            painter.apply();
            assertEquals(river, chunk.getNoiseBiome(x >> 2, 82 >> 2, z >> 2));
            assertEquals(frozen, chunk.getNoiseBiome(x >> 2, 252 >> 2, z >> 2));
            assertEquals(frozen, chunk.getNoiseBiome(x >> 2, 100 >> 2, z >> 2));
        }
    }

    @Test
    void neighboringChunksCarveAContinuousRunInEitherOrder() {
        int size = CommonConfig.get().cellBlocks();
        Cell west = new Cell(new CellPos(0, 0), Set.of()).withCellY(80);
        Cell east = new Cell(new CellPos(1, 0), Set.of()).withCellY(80);
        Watershed watershed = mock(Watershed.class);
        when(watershed.downstream(west.pos())).thenReturn(east.pos());
        when(watershed.upstream(east.pos())).thenReturn(Set.of(west.pos()));
        when(watershed.elevatedCell(west.pos())).thenReturn(west);
        when(watershed.elevatedCell(east.pos())).thenReturn(east);
        for (Cell cell : List.of(west, east)) {
            when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(24));
        }
        ChunkPos left = new ChunkPos(size / 16 - 1, size / 32);
        ChunkPos right = new ChunkPos(size / 16, size / 32);

        ProtoChunk leftFirst = carveRunChunk(left, west, east, watershed);
        ProtoChunk rightSecond = carveRunChunk(right, west, east, watershed);
        ProtoChunk rightFirst = carveRunChunk(right, west, east, watershed);
        ProtoChunk leftSecond = carveRunChunk(left, west, east, watershed);

        int z = (size / 2) & 15;
        assertEquals(74, leftFirst.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 15, z));
        assertEquals(74, rightFirst.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 0, z));
        int bankZ = z <= 4 ? z + 11 : z - 8;
        int bankY = leftFirst.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 15, bankZ);
        assertTrue(bankY >= 79 && bankY < 86);
        assertEquals(bankY, rightFirst.getHeight(Heightmap.Types.WORLD_SURFACE_WG, 0, bankZ));
        assertSameSurface(leftFirst, leftSecond);
        assertSameSurface(rightFirst, rightSecond);
    }

    @Test
    void banksOnlyCutRaisedDryGroundAndNeverReplaceABedProposal() {
        ChunkPos pos = new ChunkPos(0, 0);
        ProtoChunk chunk = chunk(pos);
        fillColumn(chunk, 0, 0, 90);
        fillColumn(chunk, 1, 0, 128);
        fillColumn(chunk, 2, 0, 75);
        fillColumn(chunk, 3, 0, 108);
        apply(chunk, List.of(
            CarveProposal.bank(0, 0, 80, 8, 16), CarveProposal.bank(1, 0, 80, 8, 16),
            CarveProposal.bank(2, 0, 80, 0, 16), CarveProposal.bank(3, 0, 75, 0, 16), new CarveProposal(3, 0, 78, 1)));

        assertEquals(85, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 0, 0));
        assertEquals(128, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 1, 0));
        assertEquals(75, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 2, 0));
        assertEquals(78, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 3, 0));
    }

    @Test
    void tunnelCrossesAChunkEdgeWithoutRemovingOrProtectingItsRoof() {
        Cell cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(81).withFeature(Feature.RUN);
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(1));
        RiverSpline tunnel = new RiverSpline() {
            @Override
            public Vec3 pointAt(double t) {
                return new Vec3(10 + 12 * t, 80, 8.5);
            }

            @Override
            public int tunnelClearanceAt(double t) {
                return 5;
            }
        };
        when(watershed.waterlineSplines(cell.pos())).thenReturn(List.of(tunnel));
        for (int chunkX : List.of(1, 0)) {
            ChunkPos pos = new ChunkPos(chunkX, 0);
            ProtectedProtoChunk chunk = new ProtectedProtoChunk(pos, biomeRegistry());
            int x = chunkX == 0 ? 15 : 0;
            int worldX = pos.getBlockX(x);
            for (int z = 4; z <= 12; z++) {
                fillColumn(chunk, x, z, 120);
            }
            List<CarveProposal> cuts = Feature.RUN.handler.carve(cell, watershed, pos, 42, 63);
            assertTrue(cuts.stream().noneMatch(cut -> cut.bank() != null));
            RiverChunkStorage.set(chunk, ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null));
            assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(worldX, 80, 8)).getBlock());
            for (int y = 81; y <= 83; y++) {
                assertTrue(chunk.getBlockState(new BlockPos(worldX, y, 8)).isAir());
            }
            assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(worldX, 86, 8)).getBlock());
            assertEquals(120, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, 8));
            assertEquals(120, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, 12));
            CarvingMask.Mask mask = RiverCarverProtection.get(chunk).combine(chunk, ignored -> RiverCurrents.EMPTY,
                (localX, y, z) -> false);
            assertTrue(mask.test(x, 77, 8));
            assertTrue(mask.test(x, 80, 8));
            assertFalse(mask.test(x, 81, 8));
            assertFalse(mask.test(x, 86, 8));
        }
    }

    @Test
    void coveredReachHasVaryingSideRecessesAndAnArchedCeilingWithoutWideningTheWater() {
        Cell cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(81).withFeature(Feature.RUN);
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(1));
        RiverSpline tunnel = new RiverSpline() {
            @Override
            public Vec3 pointAt(double t) {
                return new Vec3(64 * t, 80, 8.5);
            }

            @Override
            public int tunnelClearanceAt(double t) {
                return 6;
            }
        };
        when(watershed.waterlineSplines(cell.pos())).thenReturn(List.of(tunnel));
        Set<Integer> leftWalls = new HashSet<>();
        Set<Integer> rightWalls = new HashSet<>();
        Set<Integer> crowns = new HashSet<>();
        for (int chunkX : List.of(2, 1)) {
            ProtoChunk chunk = chunk(new ChunkPos(chunkX, 0));
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    fillColumn(chunk, x, z, z == 4 ? 82 : 105);
                }
            }
            List<CarveProposal> cuts = Feature.RUN.handler.carve(cell, watershed, chunk.getPos(), 42, 63);
            ChunkCarving.applyWet(chunk, chunk.getPos(), cuts, Blocks.STONE.defaultBlockState(), null);
            for (int x = chunk.getPos().getMinBlockX(); x <= chunk.getPos().getMaxBlockX(); x++) {
                int crown = 81;
                while (crown <= 86 && chunk.getBlockState(new BlockPos(x, crown, 8)).isAir()) {
                    crown++;
                }
                assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x, crown, 8)).getBlock());
                crowns.add(crown);
                int left = 8;
                int right = 8;
                while (left > 0 && chunk.getBlockState(new BlockPos(x, 81, left)).isAir()) {
                    left--;
                }
                while (right < 15 && chunk.getBlockState(new BlockPos(x, 81, right)).isAir()) {
                    right++;
                }
                leftWalls.add(left);
                rightWalls.add(right);
                assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x, 82, 4)).getBlock());
                assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x, crown - 1, right)).getBlock());
                for (int z = 0; z < 16; z++) {
                    assertEquals(Math.abs(z - 8) <= 2 ? Blocks.WATER : Blocks.STONE,
                        chunk.getBlockState(new BlockPos(x, 80, z)).getBlock());
                }
            }
        }
        assertTrue(crowns.size() > 1);
        assertTrue(leftWalls.size() > 1 && rightWalls.size() > 1);
    }

    @Test
    void banksTrimOnlyTheOverlappingRoofWithoutChangingBedOrWater() {
        ChunkPos pos = new ChunkPos(0, 0);
        ProtectedProtoChunk chunk = new ProtectedProtoChunk(pos, biomeRegistry());
        List<CarveProposal> proposals = new ArrayList<>();
        for (int x = 0; x < 5; x++) {
            int nativeSurface = x == 4 ? 67 : 72;
            for (int y = 50; y <= nativeSurface; y++) {
                setBlock(chunk, x, y, 4, Blocks.STONE.defaultBlockState());
            }
            proposals.add(CarveProposal.tunnelBed(x, 4, 59, 1, 62, RiverCurrents.STILL, 0, 66));
        }
        proposals.add(CarveProposal.bank(0, 4, 62, 0, 16));
        proposals.add(CarveProposal.bank(1, 4, 66.7, 0, 16));
        proposals.add(CarveProposal.bank(2, 4, 69, 0, 16));
        proposals.add(CarveProposal.bank(2, 4, 68, 0, 16));
        proposals.add(CarveProposal.bank(3, 4, 62, 16, 16));

        ChunkCarving.applyWet(chunk, pos, proposals, Blocks.STONE.defaultBlockState(), null);

        CaveBankTerrain terrain = CaveBankTerrain.get(chunk);
        int[] surfaces = {62, 62, 68, 72, 67};
        for (int x = 0; x < surfaces.length; x++) {
            assertEquals(surfaces[x], chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, 4));
            assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(x, 59, 4)).getBlock());
            for (int y = 60; y <= 62; y++) {
                assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(x, y, 4)).getBlock());
            }
            assertEquals(x >= 2, terrain.tunnel(x, 4));
            assertEquals(x >= 2, chunk.getBlockState(new BlockPos(x, 67, 4)).is(Blocks.STONE));
        }
    }

    @Test
    void openBankTrimsACoveredReachAcrossACellBoundary() {
        Cell upstream = new Cell(new CellPos(0, 0), Set.of()).withCellY(63).withFeature(Feature.RUN);
        Cell downstream = new Cell(new CellPos(1, 0), Set.of()).withCellY(63).withFeature(Feature.RUN);
        int edge = downstream.pos().getMinBlockX();
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(upstream.pos())).thenReturn(OptionalDouble.of(1));
        when(watershed.flow(downstream.pos())).thenReturn(OptionalDouble.of(1));
        RiverSpline open = t -> new Vec3(edge - 4.5, 62, 1.5 + 12 * t);
        RiverSpline covered = new RiverSpline() {
            @Override
            public Vec3 pointAt(double t) {
                return new Vec3(edge - 16 + 33 * t, 62, 8.5);
            }

            @Override
            public int tunnelClearanceAt(double t) {
                return 5;
            }
        };
        when(watershed.waterlineSplines(upstream.pos())).thenReturn(List.of(open));
        when(watershed.waterlineSplines(downstream.pos())).thenReturn(List.of(covered));

        for (int x : List.of(edge, edge - 1)) {
            ChunkPos pos = new ChunkPos(x >> 4, 0);
            ProtoChunk chunk = chunk(pos);
            for (int localX = 0; localX < 16; localX++) {
                for (int y = 50; y <= 72; y++) {
                    setBlock(chunk, localX, y, 8, Blocks.STONE.defaultBlockState());
                }
            }
            List<CarveProposal> proposals = new ArrayList<>(Feature.RUN.handler.carve(upstream, watershed, pos, 42, 63));
            proposals.addAll(Feature.RUN.handler.carve(downstream, watershed, pos, 42, 63));
            ChunkCarving.applyWet(chunk, pos, proposals, Blocks.STONE.defaultBlockState(), null);

            assertEquals(62, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, 8));
            assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(x, 62, 8)).getBlock());
            if (x == edge) {
                assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(edge + 12, 70, 8)).getBlock());
            }
        }
    }

    @Test
    void caveMouthDoesNotDeepenAnAlreadyCarvedBank() {
        ChunkPos pos = new ChunkPos(0, 0);
        CarveProposal bank = CarveProposal.bank(3, 4, 84, 0, 16);
        CarveProposal cave = CarveProposal.cave(3, 4, new CaveSection(0, new BankProfile(80, 1, 16), 5, 1));
        for (List<CarveProposal> proposals : List.of(List.of(bank, cave), List.of(cave, bank))) {
            ProtoChunk chunk = chunk(pos);
            fillColumn(chunk, 3, 4, 100);
            ChunkCarving.applyWet(chunk, pos, proposals, Blocks.STONE.defaultBlockState(), null);
            assertEquals(84, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 3, 4));
            assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(3, 84, 4)).getBlock());
        }
    }

    @Test
    void caveMouthArchesOverTheStreamAndBreaksUpTheWholeCliffAcrossAChunkEdge() {
        Cell cell = new Cell(new CellPos(0, 0), Set.of()).withCellY(81).withFeature(Feature.RUN);
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(24));
        RiverSpline mouth = new RiverSpline() {
            @Override
            public Vec3 pointAt(double t) {
                return new Vec3(32 * t, 80, 8.5);
            }

            @Override
            public int tunnelClearanceAt(double t) {
                return 32 * t < 16 ? 0 : 5;
            }

            @Override
            public double mouthProgressAt(double t) {
                return Math.max(0, (32 * t - 16) / 20);
            }
        };
        when(watershed.waterlineSplines(cell.pos())).thenReturn(List.of(mouth));
        ProtoChunk[] chunks = {chunk(new ChunkPos(0, 0)), chunk(new ChunkPos(1, 0))};
        for (ProtoChunk chunk : List.of(chunks[1], chunks[0])) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    fillColumn(chunk, x, z, 140);
                }
            }
            List<CarveProposal> cuts = Feature.RUN.handler.carve(cell, watershed, chunk.getPos(), 42, 63);
            ChunkCarving.applyWet(chunk, chunk.getPos(), cuts, Blocks.STONE.defaultBlockState(), null);
        }
        for (int x = 0; x < 32; x++) {
            assertEquals(Blocks.STONE, chunks[x / 16].getBlockState(new BlockPos(x, 77, 8)).getBlock());
            assertEquals(Blocks.WATER, chunks[x / 16].getBlockState(new BlockPos(x, 80, 8)).getBlock());
        }
        int openBank = chunks[0].getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 15, 0);
        assertTrue(openBank < 140);
        assertEquals(openBank, chunks[1].getHeight(Heightmap.Types.OCEAN_FLOOR_WG, 0, 0));
        Set<Integer> upperFaceDepths = new HashSet<>();
        for (int y = 107; y <= 140; y++) {
            for (int z = 2; z <= 14; z++) {
                int x = 16;
                while (x < 32 && chunks[x / 16].getBlockState(new BlockPos(x, y, z)).isAir()) {
                    x++;
                }
                assertTrue(x > 16 && x < 32);
                upperFaceDepths.add(x);
            }
        }
        assertTrue(upperFaceDepths.size() >= 5);
        assertTrue(chunks[1].getBlockState(new BlockPos(26, 86, 8)).isAir());
        assertEquals(Blocks.STONE, chunks[1].getBlockState(new BlockPos(26, 86, 1)).getBlock());
        assertEquals(Blocks.STONE, chunks[1].getBlockState(new BlockPos(31, 90, 8)).getBlock());
    }

    @Test
    void steepGrooveCrossesAChunkEdgeWithOpenSkyAndIntactSidewalls() {
        Cell falls = new Cell(new CellPos(0, 0), Set.of()).withCellY(84).withFeature(Feature.WATERFALL);
        List<RiverSpline> paths = List.of(t -> new Vec3(10 + 5 * t, 84, 8.5),
            t -> new Vec3(15 + 2 * t, 84 - 8 * t, 8.5), t -> new Vec3(17 + 5 * t, 76, 8.5));
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(falls.pos())).thenReturn(OptionalDouble.of(1));
        when(watershed.waterlineSplines(falls.pos())).thenReturn(paths);
        ProtoChunk upper = chunk(new ChunkPos(0, 0));
        ProtoChunk lower = chunk(new ChunkPos(1, 0));
        for (ProtoChunk chunk : List.of(lower, upper)) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    fillColumn(chunk, x, z, 86);
                }
            }
            apply(chunk, Feature.WATERFALL.handler.carve(falls, watershed, chunk.getPos(), 42, 63));
        }

        assertTrue(upper.getBlockState(new BlockPos(14, 84, 8)).isAir());
        assertTrue(upper.getBlockState(new BlockPos(15, 84, 8)).isAir());
        assertTrue(upper.getBlockState(new BlockPos(15, 80, 8)).isAir());
        assertTrue(upper.getBlockState(new BlockPos(15, 85, 8)).isAir());
        assertEquals(Blocks.STONE, upper.getBlockState(new BlockPos(15, 80, 11)).getBlock());
        assertTrue(upper.getBlockState(new BlockPos(14, 80, 8)).isAir());
        assertEquals(Blocks.STONE, upper.getBlockState(new BlockPos(11, 80, 8)).getBlock());
        assertTrue(lower.getBlockState(new BlockPos(16, 76, 8)).isAir());
        assertTrue(lower.getBlockState(new BlockPos(17, 76, 8)).isAir());
        assertEquals(Blocks.STONE, lower.getBlockState(new BlockPos(17, 73, 8)).getBlock());
    }

    @Test
    void everyFallingColumnHasClearSkyOnBothSidesOfAChunkBoundary() {
        Cell falls = new Cell(new CellPos(0, 0), Set.of()).withCellY(84).withFeature(Feature.WATERFALL);
        List<RiverSpline> paths = List.of(t -> new Vec3(10 + 5 * t, 84, 8.5),
            t -> new Vec3(15 + 2 * t, 84 - 8 * t, 8.5), t -> new Vec3(17 + 5 * t, 76, 8.5));
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(falls.pos())).thenReturn(OptionalDouble.of(1));
        when(watershed.waterlineSplines(falls.pos())).thenReturn(paths);
        for (int chunkX : List.of(1, 0)) {
            ChunkPos pos = new ChunkPos(chunkX, 0);
            ProtoChunk chunk = chunk(pos);
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    fillColumn(chunk, x, z, 86);
                }
            }
            var proposals = Feature.WATERFALL.handler.carve(falls, watershed, pos, 42, 63);
            RiverCurrents currents = ChunkCarving.applyWet(chunk, pos, proposals, Blocks.STONE.defaultBlockState(), null).currents();
            int falling = 0;
            for (var cut : proposals) {
                if (cut.face() == null || cut.water() == null) {
                    continue;
                }
                BlockPos top = new BlockPos(cut.x(), cut.face().maxY(), cut.z());
                assertTrue(chunk.getBlockState(top).is(Blocks.WATER));
                if (currents.at(top).y < 0) {
                    falling++;
                }
                for (int y = top.getY() + 1; y <= 86; y++) {
                    var state = chunk.getBlockState(new BlockPos(top.getX(), y, top.getZ()));
                    assertTrue(state.isAir() || state.is(Blocks.WATER), "Terrain bridge at " + top + " at Y=" + y);
                }
            }
            assertTrue(falling > 0, "No wet waterfall face in " + pos);
        }
    }

    @Test
    void shallowStepsShareWaterAcrossTheChunkSeamWithoutRaisingTheLowerSurface() {
        Cell spring = new Cell(new CellPos(0, 0), Set.of()).withCellY(101).withFeature(Feature.SPRING);
        Cell exit = new Cell(new CellPos(1, 0), Set.of()).withCellY(96);
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(spring.pos())).thenReturn(OptionalDouble.of(1));
        when(watershed.downstream(spring.pos())).thenReturn(exit.pos());
        when(watershed.elevatedCell(exit.pos())).thenReturn(exit);
        RiverSpline steps = t -> new Vec3(12.5 + 8 * t, 100.75 - 4 * t, 8.5);
        RiverSpline outlet = t -> steps.pointAt(1).add(8 * t, 0, 0);
        when(watershed.waterlineSplines(spring.pos())).thenReturn(List.of(steps, outlet));
        ProtoChunk upper = chunk(new ChunkPos(0, 0));
        ProtoChunk lower = chunk(new ChunkPos(1, 0));
        BlockPos lip = new BlockPos(15, 99, 8);
        for (ProtoChunk chunk : List.of(lower, upper)) {
            for (int x = 0; x < 16; x++) {
                fillColumn(chunk, x, 8, 102);
            }
            RiverCurrents currents = ChunkCarving.applyWet(chunk, chunk.getPos(),
                Feature.SPRING.handler.carve(spring, watershed, chunk.getPos(), 42, 63), Blocks.STONE.defaultBlockState(), null).currents();
            if (chunk == upper) {
                assertTrue(currents.at(lip.below()).y < 0);
            }
        }
        assertFalse(upper.getFluidState(lip).isEmpty());
        assertFalse(upper.getFluidState(lip.below()).isEmpty());
        assertFalse(lower.getFluidState(lip.below().east()).isEmpty());
        assertTrue(lower.getBlockState(lip.east()).isAir());
        assertEquals(Blocks.STONE, upper.getBlockState(lip.below(2)).getBlock());
        assertEquals(Blocks.STONE, upper.getBlockState(lip.west().below()).getBlock());
    }

    @Test
    void surfaceFallsRemoveTerrainBridgesEvenBetweenWetIntervalsOrUnderAnOverlappingBed() {
        ProtoChunk chunk = chunk(new ChunkPos(0, 0));
        for (int x = 6; x <= 10; x++) {
            fillColumn(chunk, x, 8, 200);
            chunk.setBlockState(new BlockPos(x, 199, 8), Blocks.DIORITE.defaultBlockState(), false);
        }
        int current = RiverCurrents.falling(new Vec3(1, -1, 0));
        RiverCurrents currents = ChunkCarving.applyWet(chunk, chunk.getPos(), List.of(CarveProposal.wetFace(8, 8, 189, 195, current),
            CarveProposal.wetFace(9, 8, 189, 195, current), CarveProposal.wetBed(9, 8, 199, 1, 200, current),
            CarveProposal.wetFace(8, 8, 180, 183, current), CarveProposal.face(7, 8, 189, 195),
            CarveProposal.tunnelBed(10, 8, 180, 1, 183, current, 0, 189)), Blocks.STONE.defaultBlockState(), null).currents();
        assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(8, 195, 8)).getBlock());
        for (int y = 196; y <= 200; y++) {
            assertTrue(chunk.getBlockState(new BlockPos(8, y, 8)).isAir());
        }
        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(8, 179, 8)).getBlock());
        assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(8, 183, 8)).getBlock());
        for (int y = 184; y < 189; y++) {
            BlockPos gap = new BlockPos(8, y, 8);
            assertTrue(chunk.getBlockState(gap).isAir());
            assertNull(currents.at(gap));
        }
        assertEquals(Blocks.DIORITE, chunk.getBlockState(new BlockPos(6, 199, 8)).getBlock());
        assertEquals(Blocks.DIORITE, chunk.getBlockState(new BlockPos(7, 199, 8)).getBlock());
        assertTrue(chunk.getBlockState(new BlockPos(9, 199, 8)).isAir());
        assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(9, 200, 8)).getBlock());
        assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(10, 183, 8)).getBlock());
        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(10, 190, 8)).getBlock());
    }

    @Test
    void shallowConfluenceFaceDoesNotRaiseTheWaterAfterTheDrop() {
        Cell join = new Cell(new CellPos(0, 0), Set.of()).withCellY(65).withFeature(Feature.CONFLUENCE);
        Cell east = new Cell(new CellPos(1, 0), Set.of()).withCellY(65);
        Cell north = new Cell(new CellPos(0, -1), Set.of()).withCellY(64);
        Cell west = new Cell(new CellPos(-1, 0), Set.of()).withCellY(64);
        Watershed watershed = mock(Watershed.class);
        when(watershed.upstream(join.pos())).thenReturn(Set.of(east.pos(), north.pos()));
        when(watershed.downstream(join.pos())).thenReturn(west.pos());
        for (Cell cell : List.of(east, north, west)) {
            when(watershed.elevatedCell(cell.pos())).thenReturn(cell);
        }
        when(watershed.flow(east.pos())).thenReturn(OptionalDouble.of(17.5));
        when(watershed.flow(north.pos())).thenReturn(OptionalDouble.of(2));
        when(watershed.flow(join.pos())).thenReturn(OptionalDouble.of(20));
        RiverSpline inlet = t -> new Vec3(48 - 32 * t, 65 - Math.max(0, 1 - (1 - t) * 128), 8.5);
        RiverSpline tributary = t -> new Vec3(24 - 8 * t, 64, -24 + 32.5 * t);
        RiverSpline outlet = t -> new Vec3(16 - 16 * t, 64, 8.5);
        when(watershed.waterlineSplines(join.pos())).thenReturn(List.of(inlet, tributary, outlet));

        for (int chunkX : List.of(0, 1)) {
            ChunkPos pos = new ChunkPos(chunkX, 0);
            ProtoChunk chunk = chunk(pos);
            for (int x = 0; x < 16; x++) {
                fillColumn(chunk, x, 8, 76);
            }
            List<CarveProposal> cuts = Feature.CONFLUENCE.handler.carve(join, watershed, pos, 42, 63);
            RiverCurrents currents = ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null).currents();
            for (int x : chunkX == 0 ? List.of(14, 15) : List.of(16, 17)) {
                BlockPos surface = new BlockPos(x, 64, 8);
                assertTrue(chunk.getBlockState(surface.above()).isAir(), "x=" + x);
                assertFalse(chunk.getFluidState(surface).isEmpty(), "x=" + x);
                assertEquals(new Vec3(-1, 0, 0), currents.at(surface), "x=" + x);
            }
            if (chunkX == 1) {
                assertFalse(chunk.getFluidState(new BlockPos(30, 65, 8)).isEmpty());
            }
        }
    }

    @Test
    void fillsThePlungePoolWiderAndDeeperAtTheSameLevelAsTheOutlet() {
        Cell falls = new Cell(new CellPos(0, 0), Set.of()).withCellY(100).withFeature(Feature.WATERFALL);
        List<RiverSpline> paths = List.of(t -> new Vec3(5.5 + t, 100, 8.5), t -> new Vec3(6.5 + 9 * t, 100, 8.5),
            t -> new Vec3(15.5 + 2 * t, 100 - 20 * t, 8.5), t -> new Vec3(17.5 + 14 * t, 80, 8.5));
        OptionalDouble pool = Waterfall.planPoolEnd(paths, 1, 1, CommonConfig.get().cellBlocks(), 42,
            ignored -> 84, ignored -> false, false, () -> { });
        assertTrue(pool.isPresent());
        Watershed watershed = mock(Watershed.class);
        when(watershed.flow(falls.pos())).thenReturn(OptionalDouble.of(1));
        when(watershed.waterlineSplines(falls.pos())).thenReturn(paths);
        when(watershed.plungePoolEnd(falls.pos())).thenReturn(pool);
        ChunkPos pos = new ChunkPos(1, 0);
        ProtoChunk landing = chunk(pos);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                fillColumn(landing, x, z, 84);
            }
        }
        List<CarveProposal> cuts = Feature.WATERFALL.handler.carve(falls, watershed, pos, 42, 63);
        BlockPos impact = Waterfall.impact(paths).orElseThrow();
        RiverChunkData water = ChunkCarving.applyWet(landing, pos, cuts, Blocks.STONE.defaultBlockState(), null, List.of(impact));
        Map<RiverAudioData.Kind, Set<BlockPos>> samples = new HashMap<>();
        water.audio().forEach(pos, (x, y, z, kind, flow) -> samples.computeIfAbsent(kind, ignored -> new HashSet<>())
            .add(new BlockPos(x, y, z)));
        assertEquals(Set.of(impact), samples.get(RiverAudioData.Kind.WATERFALL));
        assertTrue(samples.get(RiverAudioData.Kind.CHANNEL).contains(new BlockPos(24, 80, 8)));
        assertTrue(samples.values().stream().flatMap(Set::stream).allMatch(point -> landing.getBlockState(point).is(Blocks.WATER)));

        assertEquals(Blocks.WATER, landing.getBlockState(new BlockPos(24, 75, 8)).getBlock());
        assertEquals(Blocks.WATER, landing.getBlockState(new BlockPos(24, 80, 14)).getBlock());
        assertTrue(landing.getBlockState(new BlockPos(24, 81, 14)).isAir());
        assertEquals(Blocks.STONE, landing.getBlockState(new BlockPos(18, 80, 0)).getBlock());
        assertEquals(Blocks.WATER, landing.getBlockState(new BlockPos(31, 80, 8)).getBlock());
        assertEquals(Blocks.STONE, landing.getBlockState(new BlockPos(31, 76, 8)).getBlock());
    }

    @Test
    void riverBedEntersLakeWithoutClimbingOverTheShore() {
        CellPos lakePos = new CellPos(0, 0);
        Cell river = new Cell(new CellPos(-1, 0), Set.of()).withFeature(Feature.RUN).withCellY(80);
        int z = lakePos.getMiddleBlockZ();
        for (Feature type : List.of(Feature.KETTLE, Feature.ENDORHEIC)) {
            Cell lake = new Cell(lakePos, Set.of()).withFeature(type).withCellY(80).withOverFill(4);
            CellData data = new CellData(lake, 79);
            Watershed watershed = mock(Watershed.class);
            when(watershed.downstream(river.pos())).thenReturn(lakePos);
            when(watershed.upstream(lakePos)).thenReturn(Set.of(river.pos()));
            for (Cell cell : List.of(river, lake)) {
                when(watershed.elevatedCell(cell.pos())).thenReturn(cell);
                when(watershed.flow(cell.pos())).thenReturn(OptionalDouble.of(24));
            }
            int previous = 76;
            for (int chunkX = -1; chunkX <= lakePos.getMiddleBlockX() >> 4; chunkX++) {
                ChunkPos pos = new ChunkPos(chunkX, z >> 4);
                ProtoChunk chunk = chunk(pos);
                List<CarveProposal> cuts = new ArrayList<>(Feature.RUN.handler.carve(river, watershed, pos, 42, 63));
                cuts.addAll(LakeCarver.carve(lakePos, data, Map.of(lakePos, data), List.of(), pos, 42, 79));
                cuts.addAll(type.handler.carve(lake, watershed, pos, 42, 63));
                for (int x = 0; x < 16; x++) {
                    fillColumn(chunk, x, z & 15, 86);
                }
                RiverCurrents currents = ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null).currents();
                for (int x = Math.max(-1, pos.getMinBlockX()); x <= Math.min(lakePos.getMiddleBlockX(), pos.getMaxBlockX()); x++) {
                    int bed = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x & 15, z & 15);
                    assertEquals(79, chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15));
                    if (x == lakePos.getMiddleBlockX()) {
                        assertEquals(Vec3.ZERO, currents.at(new BlockPos(x, 79, z)));
                    }
                    assertTrue(bed <= previous, type + " inlet rose from " + previous + " to " + bed + " at x=" + x);
                    if (x == -1 || x == 0) {
                        assertEquals(76, bed);
                    }
                    previous = bed;
                }
            }
            assertEquals(79 - CommonConfig.get().maxLakeCells(), previous);
            ChunkPos shore = new ChunkPos(0, 0);
            assertTrue(type.handler.carve(lake, watershed, shore, 42, 63).stream()
                .noneMatch(cut -> cut.bank() == null && cut.x() == 0 && cut.z() == 0));
        }
    }

    @Test
    void coastalSpillwayCutsThroughTheShoreWithoutLoweringTheLakeSurface() {
        CellPos pos = new CellPos(0, 0);
        CellPos sill = new CellPos(1, 0);
        Cell lake = new Cell(pos, Set.of()).withFeature(Feature.KETTLE).withCellY(80).withOverFill(4);
        CellData data = new CellData(lake, 76);
        int z = pos.getMiddleBlockZ();
        Watershed watershed = mock(Watershed.class);
        when(watershed.hasSpillway(pos)).thenReturn(true);
        when(watershed.flow(pos)).thenReturn(OptionalDouble.of(24));
        when(watershed.waterlineSplines(pos)).thenReturn(List.of(t -> new Vec3(
            pos.getMiddleBlockX() + t * (sill.getMinBlockX() - pos.getMiddleBlockX()), 79, z)));

        ChunkPos chunkPos = new ChunkPos((sill.getMinBlockX() - 1) >> 4, z >> 4);
        ProtoChunk chunk = chunk(chunkPos);
        for (int x = 0; x < 16; x++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                fillColumn(chunk, x, localZ, 86);
            }
        }
        List<CarveProposal> cuts = new ArrayList<>(LakeCarver.carve(pos, data, Map.of(pos, data), List.of(), chunkPos, 42, 79));
        cuts.addAll(Feature.KETTLE.handler.carve(lake, watershed, chunkPos, 42, 63));
        ChunkCarving.applyWet(chunk, chunkPos, cuts, Blocks.STONE.defaultBlockState(), null);

        int edge = sill.getMinBlockX() - 1;
        assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(edge, 79, z)).getBlock());
        assertTrue(chunk.getBlockState(new BlockPos(edge, 80, z)).isAir());
        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(edge, 79, chunkPos.getMaxBlockZ())).getBlock());
    }

    @Test
    void floodWaterFillsAboveTheRealFloorWithoutCarvingOrFillingTheOtherSideOfARidge() {
        ChunkPos pos = new ChunkPos(0, 0);
        ProtoChunk chunk = chunk(pos);
        fillColumn(chunk, 6, 8, 74);
        fillColumn(chunk, 7, 8, 81);
        fillColumn(chunk, 8, 8, 74);
        List<CarveProposal> cuts = List.of(CarveProposal.flood(6, 8, 79, RiverCurrents.STILL),
            CarveProposal.flood(7, 8, 79, RiverCurrents.STILL));
        RiverCurrents currents = ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null).currents();

        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(6, 74, 8)).getBlock());
        assertEquals(Blocks.WATER, chunk.getBlockState(new BlockPos(6, 79, 8)).getBlock());
        assertEquals(Vec3.ZERO, currents.at(new BlockPos(6, 79, 8)));
        assertEquals(Blocks.STONE, chunk.getBlockState(new BlockPos(7, 79, 8)).getBlock());
        assertTrue(chunk.getBlockState(new BlockPos(8, 79, 8)).isAir());
    }

    @Test
    void disconnectedBowlSpreadsToItsShoreAtTheSpillCapButStopsAtTheRidge() {
        CellPos seed = new CellPos(-1, -1);
        CellPos pocket = new CellPos(0, 0);
        Lake lake = new Lake(Feature.KETTLE, Map.of(seed, 10, pocket, 4));
        Map<CellPos, CellData> members = Map.of(
            seed, new CellData(new Cell(seed, Set.of()).withFeature(Feature.KETTLE).withOverFill(10), 74),
            pocket, new CellData(new Cell(pocket, Set.of()).withFeature(Feature.KETTLE).withOverFill(4), 80));
        BlockPos pocketWater = pocket.getMiddleBlockPosition(79);
        BlockPos cornerWater = new BlockPos(0, 79, -1);
        BlockPos wetShore = new BlockPos(pocket.getMaxBlockX(), 79, pocket.getMiddleBlockZ());
        BlockPos ridge = wetShore.east(2);
        BlockPos dryGround = ridge.east();
        BlockPos diagonalLowGround = ridge.south();
        BlockPos escape = seed.getMiddleBlockPosition(0).offset(-50, 0, 0);
        ToIntFunction<BlockPos> ground = point -> {
            if (point.equals(escape)) {
                return 60;
            }
            if (point.getZ() == escape.getZ() && point.getX() > escape.getX() && point.getX() <= seed.getMiddleBlockX()) {
                return 79;
            }
            if (point.equals(diagonalLowGround.atY(0))) {
                return 74;
            }
            if (point.getZ() == wetShore.getZ() && point.getX() >= pocket.getMiddleBlockX() && point.getX() <= dryGround.getX()) {
                return point.getX() == ridge.getX() ? 79 : 74;
            }
            return 100;
        };
        LakeFloodplain.Result flood = LakeFloodplain.plan(lake, members, chunk -> LakeFloodplain.sample(chunk, ground),
            42, 83, 62, escape::equals, () -> { });
        assertEquals(79, flood.surfaceY());
        List<BlockPos> wet = List.of(pocketWater, cornerWater, wetShore, wetShore.east());
        for (BlockPos point : wet) {
            assertFalse(new LakeFloodplain.Fill(flood.surfaceY(), flood.primaryColumns().getOrDefault(new ChunkPos(point), new BitSet()))
                .covers(point));
        }
        assertFalse(lake.depths().containsKey(new CellPos(cornerWater)));
        assertFalse(lake.depths().containsKey(new CellPos(wetShore)));
        Map<CellPos, Integer> waterlines = Map.of(seed, flood.surfaceY(), pocket, flood.surfaceY());
        Map<ChunkPos, ProtoChunk> chunks = new HashMap<>();
        for (BlockPos point : wet) {
            chunks.computeIfAbsent(new ChunkPos(point), pos -> {
                ProtoChunk chunk = new ProtectedProtoChunk(pos, biomeRegistry());
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        fillColumn(chunk, x, z, ground.applyAsInt(pos.getBlockAt(x, 0, z)));
                    }
                }
                List<CarveProposal> cuts = RiverShaping.carveNearby(pos, LakeCarver.searchReach(CommonConfig.get().cellBlocks()), 42, 63,
                    region -> new RiverRegion(new Region(region, RegionType.INLAND), members, List.of(), List.of(), List.of(lake),
                        waterlines, Map.of()), feature -> feature.handler);
                if (pos.equals(new ChunkPos(wetShore))) {
                    assertTrue(cuts.stream().anyMatch(cut -> cut.x() == wetShore.getX() && cut.z() == wetShore.getZ() && cut.bank() != null));
                    assertFalse(cuts.stream().anyMatch(cut -> cut.x() == wetShore.getX() && cut.z() == wetShore.getZ() && cut.bank() == null));
                }
                flood.byRegion().values().stream().map(owned -> owned.get(pos)).filter(columns -> columns != null)
                    .forEach(columns -> new LakeFloodplain.Fill(flood.surfaceY(), columns).propose(pos, cuts));
                RiverChunkStorage.set(chunk, ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null));
                return chunk;
            });
        }
        chunks.values().forEach(chunk -> RiverCarverProtection.get(chunk).sealBanks(chunk,
            pos -> chunks.containsKey(pos) ? RiverChunkStorage.currents(chunks.get(pos)) : RiverCurrents.EMPTY, Blocks.STONE.defaultBlockState()));
        for (BlockPos point : wet) {
            ProtoChunk chunk = chunks.get(new ChunkPos(point));
            int floor = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, point.getX() & 15, point.getZ() & 15);
            assertTrue(floor < point.getY());
            for (int y = floor + 1; y <= point.getY(); y++) {
                assertEquals(Blocks.WATER, chunk.getBlockState(point.atY(y)).getBlock());
            }
            assertEquals(Vec3.ZERO, RiverChunkStorage.currents(chunk).at(point));
            assertTrue(chunk.getBlockState(point.above()).isAir());
        }
        ProtoChunk shore = chunks.get(new ChunkPos(wetShore));
        assertEquals(74, shore.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, wetShore.getX() & 15, wetShore.getZ() & 15));
        assertEquals(Blocks.STONE, shore.getBlockState(ridge).getBlock());
        assertTrue(shore.getBlockState(dryGround).isAir());
        assertTrue(shore.getBlockState(diagonalLowGround).isAir());
    }

    @Test
    void lakeBowlOnlyOffersFillWhenTheCombinedBedIsBelowTheLakeWaterline() {
        ChunkPos pos = new ChunkPos(0, 0);
        ProtoChunk chunk = chunk(pos);
        fillColumn(chunk, 0, 0, 90);
        fillColumn(chunk, 1, 0, 90);
        int current = RiverCurrents.heading(new Vec3(1, 0, 0));
        List<CarveProposal> cuts = List.of(
            CarveProposal.lakeBed(0, 0, 80, 1, 79, RiverCurrents.STILL),
            CarveProposal.wetBed(0, 0, 80, 1, 83, current),
            CarveProposal.lakeBed(1, 0, 80, 1, 79, RiverCurrents.STILL),
            CarveProposal.wetBed(1, 0, 76, 1, 83, current));

        RiverCurrents currents = ChunkCarving.applyWet(chunk, pos, cuts, Blocks.STONE.defaultBlockState(), null).currents();

        BlockPos riverTop = new BlockPos(0, 83, 0);
        BlockPos lakeTop = new BlockPos(1, 79, 0);
        assertEquals(Blocks.WATER, chunk.getBlockState(riverTop).getBlock());
        assertFalse(Vec3.ZERO.equals(currents.at(riverTop)));
        assertEquals(Blocks.WATER, chunk.getBlockState(lakeTop).getBlock());
        assertEquals(Vec3.ZERO, currents.at(lakeTop));
        assertTrue(chunk.getBlockState(lakeTop.above()).isAir());
    }

    private void assertSameSurface(ProtoChunk first, ProtoChunk second) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                assertEquals(first.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z),
                    second.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z));
            }
        }
    }

    private ProtoChunk carveRunChunk(ChunkPos pos, Cell west, Cell east, Watershed watershed) {
        ProtoChunk chunk = chunk(pos);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                fillColumn(chunk, x, z, 86);
            }
        }
        List<CarveProposal> proposals = new ArrayList<>(Feature.RUN.handler.carve(west, watershed, pos, 42, 63));
        proposals.addAll(Feature.RUN.handler.carve(east, watershed, pos, 42, 63));
        apply(chunk, proposals);
        return chunk;
    }

    private void apply(ProtoChunk chunk, List<CarveProposal> proposals) {
        ChunkCarving.apply(chunk, chunk.getPos(), proposals, Blocks.STONE.defaultBlockState());
    }

    private ProtoChunk chunk(ChunkPos pos) {
        return chunk(pos, biomeRegistry());
    }

    private Registry<Biome> biomeRegistry() {
        Registry<Biome> registry = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        Registry.register(registry, Biomes.PLAINS, mock(Biome.class));
        Registry.register(registry, Biomes.RIVER, mock(Biome.class));
        Registry.register(registry, Biomes.FROZEN_RIVER, mock(Biome.class));
        Registry.register(registry, Biomes.FROZEN_PEAKS, mock(Biome.class));
        return registry.freeze();
    }

    private ProtoChunk chunk(ChunkPos pos, Registry<Biome> registry) {
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, LevelHeightAccessor.create(-64, 384), registry, null);
        chunk.setPersistedStatus(ChunkStatus.BIOMES);
        return chunk;
    }

    private void fillColumn(ProtoChunk chunk, int x, int z, int top) {
        for (int y = 70; y <= top; y++) {
            setBlock(chunk, x, y, z, Blocks.STONE.defaultBlockState());
        }
    }

    private void setBlock(ProtoChunk chunk, int x, int y, int z, BlockState state) {
        chunk.setBlockState(new BlockPos(chunk.getPos().getBlockX(x), y, chunk.getPos().getBlockZ(z)), state, false);
    }

    private static final class TestCaveCarver extends CaveWorldCarver {
        private TestCaveCarver() {
            super(CaveCarverConfiguration.CODEC);
        }

        void carveAcrossBorder(ProtoChunk chunk, BlockPos center, CarvingMask mask) {
            CarvingContext context = mock(CarvingContext.class);
            when(context.getMinGenY()).thenReturn(chunk.getMinBuildHeight());
            when(context.getGenDepth()).thenReturn(chunk.getHeight());
            ConstantFloat one = ConstantFloat.of(1);
            VerticalAnchor bottom = VerticalAnchor.absolute(chunk.getMinBuildHeight());
            CaveCarverConfiguration config = new CaveCarverConfiguration(1, ConstantHeight.of(bottom), one, bottom,
                HolderSet.direct(Blocks.STONE.builtInRegistryHolder(), Blocks.WATER.builtInRegistryHolder()),
                one, one, ConstantFloat.of(-1));
            Aquifer dry = Aquifer.createDisabled((x, y, z) -> new Aquifer.FluidStatus(chunk.getMinBuildHeight(), Blocks.WATER.defaultBlockState()));
            assertTrue(carveEllipsoid(context, config, chunk, pos -> chunk.getNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2),
                dry, center.getX() + 0.5, center.getY() - 0.5, center.getZ() + 0.5, 3, 6, mask,
                (ignored, dx, dy, dz, y) -> dx * dx + dy * dy + dz * dz >= 1));
        }
    }

    private static final class ProtectedProtoChunk extends ProtoChunk implements RiverCarverProtection.Storage, RiverChunkStorage,
        CaveBankTerrain.Storage {
        private RiverCarverProtection protection;
        private RiverChunkData riverData = RiverChunkData.EMPTY;
        private CaveBankTerrain caveBankTerrain;

        private ProtectedProtoChunk(ChunkPos pos, Registry<Biome> registry) {
            super(pos, UpgradeData.EMPTY, LevelHeightAccessor.create(-64, 384), registry, null);
            setPersistedStatus(ChunkStatus.BIOMES);
        }

        @Override
        public RiverCarverProtection rivertaleGetCarverProtection() {
            return protection;
        }

        @Override
        public void rivertaleSetCarverProtection(RiverCarverProtection protection) {
            this.protection = protection;
        }

        @Override
        public CaveBankTerrain rivertaleGetCaveBankTerrain() {
            return caveBankTerrain;
        }

        @Override
        public void rivertaleSetCaveBankTerrain(CaveBankTerrain terrain) {
            caveBankTerrain = terrain;
        }

        @Override
        public RiverChunkData rivertaleGetRiverData() {
            return riverData;
        }

        @Override
        public void rivertaleSetRiverData(RiverChunkData data) {
            riverData = data;
        }
    }
}
