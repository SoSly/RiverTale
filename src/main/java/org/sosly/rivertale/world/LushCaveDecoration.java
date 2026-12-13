package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.CaveFeatures;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

public final class LushCaveDecoration {
    private static final long DECORATION_SALT = 0x092C311D7A3B6EE4L;
    private static final int FEATURE_SPACING = 6;
    private static final int POOL_RADIUS = 2;
    private static final ThreadLocal<WriteScope> WRITES = new ThreadLocal<>();

    private final WorldGenRegion level;
    private final ChunkGenerator generator;
    private final ChunkAccess chunk;
    private final LushCaveFootprint cave;
    private final RandomSource random;
    private final Registry<ConfiguredFeature<?, ?>> features;

    private LushCaveDecoration(WorldGenRegion level, ChunkAccess chunk, ChunkGenerator generator, LushCaveFootprint cave) {
        this.level = level;
        this.generator = generator;
        this.chunk = chunk;
        this.cave = cave;
        this.random = RandomSource.create(level.getSeed() ^ chunk.getPos().toLong() ^ DECORATION_SALT);
        this.features = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
    }

    public static void apply(WorldGenRegion level, ChunkAccess chunk, ChunkGenerator generator) {
        LushCaveFootprint cave = LushCaveFootprint.get(chunk);
        if (cave == null) {
            return;
        }
        new LushCaveDecoration(level, chunk, generator, cave).decorate();
        LushCaveFootprint.set(chunk, null);
    }

    private void decorate() {
        List<BlockPos> floors = new ArrayList<>();
        List<BlockPos> wetFloors = new ArrayList<>();
        List<BlockPos> ceilings = new ArrayList<>();
        Set<BlockPos> quarts = new HashSet<>();
        RiverCurrents currents = RiverChunkStorage.currents(chunk);
        cave.forEachInterior(pos -> {
            boolean air = chunk.getBlockState(pos).isAir();
            boolean river = currents.at(pos) != null;
            if (air || river) {
                quarts.add(new BlockPos(QuartPos.fromBlock(pos.getX()) & 3, QuartPos.fromBlock(pos.getY()), QuartPos.fromBlock(pos.getZ()) & 3));
            }
            if (river) {
                BlockPos bed = pos.below();
                BlockState state = chunk.getBlockState(bed);
                if (state.is(BlockTags.LUSH_GROUND_REPLACEABLE) && state.isCollisionShapeFullBlock(chunk, bed)) {
                    wetFloors.add(bed);
                }
            }
            if (!air) {
                return;
            }
            if (cave.permits(pos.below()) && surfaceAt(pos.below(), Direction.UP)) {
                floors.add(pos.immutable());
            }
            if (cave.permits(pos.above()) && surfaceAt(pos.above(), Direction.DOWN)) {
                ceilings.add(pos.immutable());
            }
        });
        lineWetFloors(wetFloors);
        decorateFloors(floors);
        decorateCeilings(ceilings);
        paint(quarts);
    }

    private boolean surfaceAt(BlockPos pos, Direction face) {
        return level.getBlockState(pos).isFaceSturdy(level, pos, face);
    }

    private void decorateFloors(List<BlockPos> floors) {
        List<BlockPos> poolSites = floors.stream().filter(this::poolFits).toList();
        for (BlockPos pos : spread(poolSites, FEATURE_SPACING * 2)) {
            place(CaveFeatures.CLAY_POOL_WITH_DRIPLEAVES, pos, pos.below());
        }
        for (BlockPos pos : spread(floors, FEATURE_SPACING)) {
            if (chunk.getBlockState(pos).isAir() && chunk.getFluidState(pos.below()).isEmpty()) {
                place(CaveFeatures.MOSS_PATCH, pos, null);
            }
        }
    }

    private void lineWetFloors(List<BlockPos> floors) {
        for (BlockPos center : spread(floors, FEATURE_SPACING * 2)) {
            for (BlockPos floor : floors) {
                if (floor.distSqr(center) <= POOL_RADIUS * POOL_RADIUS) {
                    level.setBlock(floor, Blocks.CLAY.defaultBlockState(), 2);
                }
            }
        }
    }

    private boolean poolFits(BlockPos pos) {
        if (!cave.permitsPool(pos.below()) || !cave.contains(pos.above(2))) {
            return false;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = pos.relative(direction).below();
            if (!surfaceAt(neighbor, direction.getOpposite())) {
                return false;
            }
        }
        return surfaceAt(pos.below(2), Direction.UP);
    }

    private void decorateCeilings(List<BlockPos> ceilings) {
        for (BlockPos pos : spread(ceilings, FEATURE_SPACING)) {
            place(CaveFeatures.MOSS_PATCH_CEILING, pos, null);
            if (chunk.getBlockState(pos).isAir()) {
                place(CaveFeatures.CAVE_VINE, pos, null);
            }
        }
        for (BlockPos pos : spread(ceilings, FEATURE_SPACING * 2)) {
            if (chunk.getBlockState(pos).isAir()) {
                place(CaveFeatures.SPORE_BLOSSOM, pos, null);
            }
        }
        fruitOneVine(ceilings);
    }

    private void fruitOneVine(List<BlockPos> ceilings) {
        for (BlockPos pos : ceilings) {
            BlockState state = chunk.getBlockState(pos);
            if (state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT)) {
                level.setBlock(pos, state.setValue(CaveVines.BERRIES, true), 2);
                return;
            }
        }
    }

    private List<BlockPos> spread(List<BlockPos> candidates, int spacing) {
        List<BlockPos> selected = new ArrayList<>();
        if (candidates.isEmpty()) {
            return selected;
        }
        int offset = random.nextInt(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            BlockPos pos = candidates.get((i + offset) % candidates.size());
            if (selected.stream().noneMatch(other -> pos.distSqr(other) < spacing * spacing)) {
                selected.add(pos);
            }
        }
        return selected;
    }

    private void place(ResourceKey<ConfiguredFeature<?, ?>> key, BlockPos pos, @Nullable BlockPos pool) {
        WRITES.set(new WriteScope(cave, chunk, RiverChunkStorage.currents(chunk), pool));
        try {
            features.getOrThrow(key).place(level, generator, random, pos);
        } finally {
            WRITES.remove();
        }
    }

    private void paint(Set<BlockPos> quarts) {
        Holder<Biome> lush = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.LUSH_CAVES);
        for (BlockPos quart : quarts) {
            if (!underground(quart)) {
                continue;
            }
            int section = chunk.getSectionIndex(QuartPos.toBlock(quart.getY()));
            if (chunk.getSection(section).getBiomes() instanceof PalettedContainer<Holder<Biome>> biomes) {
                biomes.set(quart.getX(), quart.getY() & 3, quart.getZ(), lush);
            }
        }
    }

    private boolean underground(BlockPos quart) {
        int top = QuartPos.toBlock(quart.getY() + 1) - 1;
        int x = QuartPos.toBlock(quart.getX());
        int z = QuartPos.toBlock(quart.getZ());
        for (int dx = 0; dx < QuartPos.SIZE; dx++) {
            for (int dz = 0; dz < QuartPos.SIZE; dz++) {
                if (chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + dx, z + dz) <= top) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean permitsWrite(BlockPos pos, BlockState state) {
        WriteScope scope = WRITES.get();
        return scope == null || scope.permits(pos, state);
    }

    private record WriteScope(LushCaveFootprint cave, ChunkAccess chunk, RiverCurrents currents, @Nullable BlockPos pool) {
        boolean permits(BlockPos pos, BlockState state) {
            if (!cave.permits(pos) || currents.at(pos) != null || currents.at(pos.above()) != null) {
                return false;
            }
            if (state.getFluidState().isEmpty()) {
                BlockState original = chunk.getBlockState(pos);
                return original.getFluidState().isEmpty()
                    && original.isCollisionShapeFullBlock(chunk, pos) == state.isCollisionShapeFullBlock(chunk, pos);
            }
            return pool != null && pos.getY() == pool.getY()
                && Math.abs(pos.getX() - pool.getX()) <= POOL_RADIUS && Math.abs(pos.getZ() - pool.getZ()) <= POOL_RADIUS
                && cave.contains(pos.above()) && !cave.contains(pos) && cave.permitsPool(pos);
        }
    }
}
