package org.sosly.rivertale.world;

import com.mojang.serialization.Lifecycle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.terrain.BankProfile;
import org.sosly.rivertale.terrain.CarveProposal;
import org.sosly.rivertale.terrain.CaveSection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LushCaveDecorationTest {
    private static final ChunkPos POS = new ChunkPos(-2, 4);
    private static HolderLookup.Provider vanilla;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Blocks.STONE.defaultBlockState().initCache();
        Blocks.WATER.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        vanilla = VanillaRegistries.createLookup();
    }

    @Test
    void runsVanillaClayPoolsMossAndVinesInsideTheCaveWithoutChangingTheWaterfallOrSurface() {
        Registry<Biome> biomes = biomes();
        CaveChunk chunk = cliff(biomes);
        BlockPos curtain = POS.getBlockAt(2, 43, 7);
        BlockPos plunge = POS.getBlockAt(13, 43, 10);
        List<CarveProposal> cuts = new ArrayList<>();
        cuts.add(CarveProposal.wetFace(curtain.getX(), curtain.getZ(), 39, 48, RiverCurrents.STILL));
        cuts.add(CarveProposal.tunnelBed(plunge.getX(), plunge.getZ(), 39, 1, 43, RiverCurrents.STILL, 0, 47).withLushCave());
        for (BlockPos column : BlockPos.betweenClosed(POS.getBlockAt(2, 0, 3), POS.getBlockAt(11, 0, 12))) {
            cuts.add(CarveProposal.face(column.getX(), column.getZ(), 40, 45).withLushCave());
        }
        RiverChunkData water = ChunkCarving.applyWet(chunk, POS, cuts, Blocks.STONE.defaultBlockState(), null);
        chunk.rivertaleSetRiverData(water);
        LushCaveFootprint shape = LushCaveFootprint.get(chunk);
        assertNotNull(shape);
        CompoundTag tag = new CompoundTag();
        shape.write(tag);
        LushCaveFootprint.set(chunk, null);
        LushCaveFootprint.load(chunk, tag);
        assertTrue(LushCaveFootprint.get(chunk).contains(POS.getBlockAt(7, 44, 7)));
        assertFalse(LushCaveFootprint.get(chunk).permits(POS.getBlockAt(7, 52, 7)));
        assertTrue(LushCaveFootprint.get(chunk).permitsPool(POS.getBlockAt(5, 39, 7)));

        decorateWithStoneTags(chunk, biomes);

        assertTrue(anyInRoom(chunk, state -> state.is(Blocks.CLAY)));
        assertTrue(anyInRoom(chunk, state -> !state.getFluidState().isEmpty()));
        assertTrue(anyInRoom(chunk, state -> state.is(Blocks.MOSS_BLOCK)));
        assertTrue(anyInRoom(chunk, CaveVines::hasGlowBerries));
        assertEquals(Blocks.WATER, chunk.getBlockState(curtain).getBlock());
        assertEquals(Blocks.WATER, chunk.getBlockState(plunge).getBlock());
        assertEquals(water, chunk.rivertaleGetRiverData());
        assertTrue(chunk.getNoiseBiome(POS.x * 4 + 3, 10, POS.z * 4 + 2).is(Biomes.LUSH_CAVES));
        assertTrue(chunk.getNoiseBiome(POS.x * 4 + 1, 11, POS.z * 4 + 1).is(Biomes.LUSH_CAVES));
        assertTrue(chunk.getNoiseBiome(POS.x * 4 + 1, 13, POS.z * 4 + 1).is(Biomes.PLAINS));
        assertEquals(Blocks.STONE, chunk.getBlockState(POS.getBlockAt(12, 42, 7)).getBlock());
        assertNull(LushCaveFootprint.get(chunk));
    }

    @Test
    void swalletDecorationKeepsTheOriginalRockVolumeShelfAndWater() {
        Registry<Biome> biomes = biomes();
        CaveChunk original = cliff(biomes);
        CaveChunk decorated = cliff(biomes);
        List<CarveProposal> cuts = new ArrayList<>();
        BlockPos pool = POS.getBlockAt(12, 43, 10);
        cuts.add(CarveProposal.tunnelBed(pool.getX(), pool.getZ(), 39, 1, 43, RiverCurrents.STILL, 0, 47));
        CaveSection shelf = new CaveSection(1, new BankProfile(39, 2, 10), 6, 0);
        for (BlockPos column : BlockPos.betweenClosed(POS.getBlockAt(3, 0, 3), POS.getBlockAt(11, 0, 12))) {
            cuts.add(CarveProposal.cave(column.getX(), column.getZ(), shelf));
        }
        var stone = Blocks.STONE.defaultBlockState();
        ChunkCarving.applyWet(original, POS, cuts, stone, null);
        decorated.rivertaleSetRiverData(ChunkCarving.applyWet(decorated, POS, cuts.stream().map(CarveProposal::withLushCave).toList(), stone, null));
        decorateWithStoneTags(decorated, biomes);

        for (BlockPos pos : BlockPos.betweenClosed(POS.getBlockAt(0, 35, 0), POS.getBlockAt(15, 52, 15))) {
            assertEquals(original.getBlockState(pos).isCollisionShapeFullBlock(original, pos),
                decorated.getBlockState(pos).isCollisionShapeFullBlock(decorated, pos), pos::toShortString);
            assertEquals(original.getFluidState(pos), decorated.getFluidState(pos), pos::toShortString);
        }
        assertTrue(anyInRoom(decorated, state -> state.is(Blocks.MOSS_BLOCK)));
        assertTrue(anyInRoom(decorated, CaveVines::hasGlowBerries));
        assertEquals(Blocks.CLAY, decorated.getBlockState(pool.below(4)).getBlock());
        assertTrue(decorated.getNoiseBiome(POS.x * 4 + 3, 10, POS.z * 4 + 2).is(Biomes.LUSH_CAVES));
    }

    private static CaveChunk cliff(Registry<Biome> biomes) {
        CaveChunk chunk = new CaveChunk(biomes);
        for (BlockPos block : BlockPos.betweenClosed(POS.getBlockAt(0, 35, 0), POS.getBlockAt(15, 52, 15))) {
            chunk.setBlockState(block, Blocks.STONE.defaultBlockState(), false);
        }
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
        return chunk;
    }

    private static void decorateWithStoneTags(CaveChunk chunk, Registry<Biome> biomes) {
        var blocks = BuiltInRegistries.BLOCK;
        Map<TagKey<Block>, List<Holder<Block>>> before = new HashMap<>();
        blocks.getTags().forEach(entry -> before.put(entry.getFirst(), entry.getSecond().stream().toList()));
        Map<TagKey<Block>, List<Holder<Block>>> tags = new HashMap<>(before);
        tags.put(BlockTags.MOSS_REPLACEABLE, List.of(blocks.wrapAsHolder(Blocks.STONE)));
        tags.put(BlockTags.LUSH_GROUND_REPLACEABLE, List.of(blocks.wrapAsHolder(Blocks.STONE)));
        blocks.bindTags(tags);
        try {
            LushCaveDecoration.apply(region(chunk, biomes), chunk, mock(ChunkGenerator.class));
        } finally {
            blocks.resetTags();
            blocks.bindTags(before);
        }
    }

    private static boolean anyInRoom(ProtoChunk chunk, Predicate<BlockState> matches) {
        for (BlockPos pos : BlockPos.betweenClosed(POS.getBlockAt(4, 36, 3), POS.getBlockAt(11, 46, 12))) {
            if (matches.test(chunk.getBlockState(pos))) {
                return true;
            }
        }
        return false;
    }

    private static Registry<Biome> biomes() {
        MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        var lookup = vanilla.lookupOrThrow(Registries.BIOME);
        biomes.register(Biomes.PLAINS, lookup.getOrThrow(Biomes.PLAINS).value(), RegistrationInfo.BUILT_IN);
        biomes.register(Biomes.LUSH_CAVES, lookup.getOrThrow(Biomes.LUSH_CAVES).value(), RegistrationInfo.BUILT_IN);
        return biomes.freeze();
    }

    @SuppressWarnings("unchecked")
    private static WorldGenRegion region(CaveChunk chunk, Registry<Biome> biomes) {
        WorldGenRegion level = mock(WorldGenRegion.class);
        RegistryAccess access = mock(RegistryAccess.class);
        Registry<ConfiguredFeature<?, ?>> features = mock(Registry.class);
        var lookup = vanilla.lookupOrThrow(Registries.CONFIGURED_FEATURE);
        when(access.registryOrThrow(Registries.BIOME)).thenReturn(biomes);
        when(access.registryOrThrow(Registries.CONFIGURED_FEATURE)).thenReturn(features);
        when(features.getOrThrow(any())).thenAnswer(args -> {
            ResourceKey<ConfiguredFeature<?, ?>> key = args.getArgument(0);
            return lookup.getOrThrow(key).value();
        });
        when(level.registryAccess()).thenReturn(access);
        when(level.getBlockState(any())).thenAnswer(args -> chunk.getBlockState(args.getArgument(0)));
        when(level.getFluidState(any())).thenAnswer(args -> chunk.getFluidState(args.getArgument(0)));
        when(level.isEmptyBlock(any())).thenAnswer(args -> chunk.getBlockState(args.getArgument(0)).isAir());
        when(level.isStateAtPosition(any(), any())).thenAnswer(args -> {
            Predicate<BlockState> filter = args.getArgument(1);
            return filter.test(chunk.getBlockState(args.getArgument(0)));
        });
        when(level.ensureCanWrite(any())).thenReturn(true);
        when(level.setBlock(any(), any(), anyInt())).thenAnswer(args -> {
            BlockPos pos = args.getArgument(0);
            BlockState block = args.getArgument(1);
            if (!LushCaveDecoration.permitsWrite(pos, block)) {
                return false;
            }
            assertEquals(POS, new ChunkPos(pos));
            chunk.setBlockState(pos, block, false);
            return true;
        });
        return level;
    }

    private static final class CaveChunk extends ProtoChunk implements LushCaveFootprint.Storage, RiverChunkStorage {
        @Nullable
        private LushCaveFootprint cave;
        private RiverChunkData riverData = RiverChunkData.EMPTY;

        CaveChunk(Registry<Biome> biomes) {
            super(POS, UpgradeData.EMPTY, LevelHeightAccessor.create(0, 64), biomes, null);
            setPersistedStatus(ChunkStatus.CARVERS);
        }

        @Override
        @Nullable
        public LushCaveFootprint rivertaleGetLushCave() {
            return cave;
        }

        @Override
        public void rivertaleSetLushCave(@Nullable LushCaveFootprint cave) {
            this.cave = cave;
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
