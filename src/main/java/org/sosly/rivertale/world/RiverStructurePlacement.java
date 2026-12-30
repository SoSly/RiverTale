package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.ScatteredFeaturePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pools.EmptyPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.sosly.rivertale.mixin.SinglePoolElementAccessor;

public final class RiverStructurePlacement {
    private static final ResourceLocation IGLOO_TOP = ResourceLocation.parse("igloo/top");

    private RiverStructurePlacement() {}

    public static StructureStart filter(StructureStart start, NoiseBasedChunkGenerator generator, RandomState state,
                                        RegistryAccess registries, LevelHeightAccessor height, StructureTemplateManager templates) {
        if (!start.isValid() || !RiverShaping.isActive(state)) {
            return start;
        }
        Registry<Structure> structures = registries.registryOrThrow(Registries.STRUCTURE);
        boolean village = structures.wrapAsHolder(start.getStructure()).is(StructureTags.VILLAGE);
        List<StructurePiece> checked = village ? start.getPieces().stream().filter(piece -> !isRoad(piece)).toList() : start.getPieces();
        Registry<Biome> biomes = registries.registryOrThrow(Registries.BIOME);
        Survey survey = new Survey(checked, (pos, footprint) -> SurfaceRiverChannels.sample(pos, footprint,
            RiverShaping.proposals(pos, state), () -> new ProtoChunk(pos, UpgradeData.EMPTY, height, biomes, null),
            block -> generator.getBaseColumn(block.getX(), block.getZ(), height, state), generator.generatorSettings().value().defaultBlock()));
        Predicate<StructurePiece> conflicts = piece -> survey.overlaps(piece.getBoundingBox(), placementTop(piece, templates));
        return village ? filterVillage(start, checked, conflicts, templates) : filterStandalone(start, conflicts);
    }

    public static boolean isSurfaceWaterOrBed(LevelAccessor level, BlockPos pos) {
        if (!(level instanceof WorldGenRegion region)) {
            return false;
        }
        ChunkAccess chunk = region.getChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()),
            ChunkStatus.NOISE, false);
        return isSurfaceWaterOrBed(chunk, pos);
    }

    static boolean isSurfaceWaterOrBed(@Nullable ChunkAccess chunk, BlockPos pos) {
        RiverCurrents water = RiverChunkStorage.currents(chunk);
        if (water.at(pos) == null && water.at(pos.above()) == null) {
            return false;
        }
        CaveBankTerrain terrain = CaveBankTerrain.get(chunk);
        return terrain == null || !terrain.tunnel(pos.getX(), pos.getZ());
    }

    static StructureStart filterStandalone(StructureStart start, Predicate<StructurePiece> conflicts) {
        for (StructurePiece piece : start.getPieces()) {
            if (conflicts.test(piece)) {
                return StructureStart.INVALID_START;
            }
        }
        return start;
    }

    static StructureStart filterVillage(StructureStart start, List<StructurePiece> checked, Predicate<StructurePiece> conflicts,
                                        StructureTemplateManager templates) {
        List<StructurePiece> rejected = checked.stream().filter(conflicts).toList();
        if (rejected.isEmpty()) {
            return start;
        }
        List<StructurePiece> kept = new ArrayList<>(start.getPieces());
        kept.removeAll(rejected);
        if (kept.isEmpty()) {
            // A structure start with no pieces is invalid, even when only placement was vetoed.
            BlockPos anchor = start.getPieces().get(0).getBoundingBox().getCenter();
            kept.add(new PoolElementStructurePiece(templates, EmptyPoolElement.INSTANCE, anchor, 0, Rotation.NONE,
                new BoundingBox(anchor), LiquidSettings.APPLY_WATERLOGGING));
        } else {
            unlinkRejectedPieces(kept, rejected);
        }
        return new StructureStart(start.getStructure(), start.getChunkPos(), start.getReferences(), new PiecesContainer(kept));
    }

    private static void unlinkRejectedPieces(List<StructurePiece> kept, List<StructurePiece> rejected) {
        for (StructurePiece piece : kept) {
            if (piece instanceof PoolElementStructurePiece pool) {
                pool.getJunctions().removeIf(junction -> rejected.stream().anyMatch(other -> connectsTo(junction, other.getBoundingBox())));
            }
        }
    }

    private static boolean connectsTo(JigsawJunction junction, BoundingBox box) {
        int x = junction.getSourceX();
        int z = junction.getSourceZ();
        return box.intersects(x, z, x, z);
    }

    private static boolean isRoad(StructurePiece piece) {
        if (!(piece instanceof PoolElementStructurePiece pool) || !(pool.getElement() instanceof SinglePoolElement element)) {
            return false;
        }
        return ((SinglePoolElementAccessor) element).rivertaleGetTemplate().left().map(RiverStructurePlacement::isRoadTemplate).orElse(false);
    }

    static boolean isRoadTemplate(ResourceLocation template) {
        String path = template.getPath();
        return path.startsWith("village/") && (path.contains("/streets/") || path.contains("/terminators/"));
    }

    private static int placementTop(StructurePiece piece, StructureTemplateManager templates) {
        // These pieces pick their surface-relative Y at placement; their start box cannot certify burial.
        if (piece instanceof ScatteredFeaturePiece || piece.getType() == StructurePieceType.SHIPWRECK_PIECE
            || piece.getType() == StructurePieceType.OCEAN_RUIN || piece.getType() == StructurePieceType.BURIED_TREASURE_PIECE) {
            return Integer.MAX_VALUE;
        }
        if (piece instanceof PoolElementStructurePiece pool && pool.getElement().getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING) {
            return Integer.MAX_VALUE;
        }
        if (piece.getType() == StructurePieceType.IGLOO && piece instanceof TemplateStructurePiece template
            && template.template() == templates.getOrCreate(IGLOO_TOP)) {
            return Integer.MAX_VALUE;
        }
        return piece.getBoundingBox().maxY();
    }

    static final class Survey {
        private final Map<ChunkPos, BitSet> footprints = new HashMap<>();
        private final Map<ChunkPos, SurfaceRiverChannels> channels = new HashMap<>();
        private final BiFunction<ChunkPos, BitSet, SurfaceRiverChannels> sample;

        Survey(List<StructurePiece> pieces, BiFunction<ChunkPos, BitSet, SurfaceRiverChannels> sample) {
            this.sample = sample;
            for (StructurePiece piece : pieces) {
                BoundingBox box = piece.getBoundingBox();
                ChunkPos.rangeClosed(chunkAt(box.minX(), box.minZ()), chunkAt(box.maxX(), box.maxZ()))
                    .forEach(pos -> include(pos, box));
            }
        }

        private void include(ChunkPos pos, BoundingBox box) {
            BitSet columns = footprints.computeIfAbsent(pos, ignored -> new BitSet(256));
            int minX = Math.max(0, box.minX() - pos.getMinBlockX());
            int maxX = Math.min(15, box.maxX() - pos.getMinBlockX());
            int minZ = Math.max(0, box.minZ() - pos.getMinBlockZ());
            int maxZ = Math.min(15, box.maxZ() - pos.getMinBlockZ());
            for (int x = minX; x <= maxX; x++) {
                columns.set(x * 16 + minZ, x * 16 + maxZ + 1);
            }
        }

        boolean overlaps(BoundingBox box, int top) {
            return ChunkPos.rangeClosed(chunkAt(box.minX(), box.minZ()), chunkAt(box.maxX(), box.maxZ())).anyMatch(pos -> {
                SurfaceRiverChannels near = channels.computeIfAbsent(pos, key -> sample.apply(key, footprints.get(key)));
                return near.overlaps(pos, box, top);
            });
        }

        private static ChunkPos chunkAt(int x, int z) {
            return new ChunkPos(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
        }
    }
}
