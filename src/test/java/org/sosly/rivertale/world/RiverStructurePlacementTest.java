package org.sosly.rivertale.world;

import com.mojang.serialization.Lifecycle;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.EmptyPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.sosly.rivertale.terrain.CarveProposal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RiverStructurePlacementTest {
    private static Registry<Biome> biomes;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Blocks.STONE.defaultBlockState().initCache();
        Blocks.WATER.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        MappedRegistry<Biome> registry = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        Registry.register(registry, Biomes.PLAINS, mock(Biome.class));
        biomes = registry.freeze();
    }

    @Test
    void checksAllPiecesAcrossChunkBordersButNotTheSpaceBetweenThem() {
        ChunkPos wet = new ChunkPos(0, -1);
        StructurePiece bank = piece(new BoundingBox(-4, 85, -10, -1, 89, -7));
        StructurePiece oppositeBank = piece(new BoundingBox(1, 85, -10, 4, 89, -7));
        StructurePiece crosses = piece(new BoundingBox(-4, 85, -10, 4, 89, -7));
        StructurePiece below = piece(new BoundingBox(-4, 70, -10, 4, 79, -7));
        RiverStructurePlacement.Survey survey = new RiverStructurePlacement.Survey(List.of(bank, oppositeBank, crosses, below), (pos, footprint) -> {
            SurfaceRiverChannels result = new SurfaceRiverChannels();
            if (pos.equals(wet)) {
                assertTrue(footprint.get(8));
                result.add(0, 8, 80);
            }
            return result;
        });
        StructureStart clear = start(bank, oppositeBank, below);
        StructureStart blocked = start(bank, crosses);

        assertSame(clear, RiverStructurePlacement.filterStandalone(clear,
            p -> survey.overlaps(p.getBoundingBox(), p.getBoundingBox().maxY())));
        assertSame(StructureStart.INVALID_START, RiverStructurePlacement.filterStandalone(blocked,
            p -> survey.overlaps(p.getBoundingBox(), p.getBoundingBox().maxY())));
    }

    @Test
    void previewsOnlyOpenChannelAndUsesTheResolvedBed() {
        ChunkPos pos = new ChunkPos(0, 0);
        List<CarveProposal> cuts = List.of(
            CarveProposal.wetBed(0, 0, 78, 1, 86, RiverCurrents.STILL), new CarveProposal(0, 0, 82, 1),
            CarveProposal.tunnelBed(1, 0, 76, 1, 83, RiverCurrents.STILL, 0, 87),
            CarveProposal.tunnelBed(2, 0, 76, 1, 83, RiverCurrents.STILL, 0, 87), CarveProposal.bank(2, 0, 87, 0, 4),
            CarveProposal.wetFace(3, 0, 82, 90, RiverCurrents.STILL),
            CarveProposal.lakeBed(4, 0, 70, 1, 89, RiverCurrents.STILL), CarveProposal.flood(5, 0, 95, RiverCurrents.STILL),
            CarveProposal.bank(6, 0, 82, 0, 4), CarveProposal.wetBed(7, 0, 80, 1, 85, RiverCurrents.STILL),
            CarveProposal.wetBed(8, 0, 80, 1, 85, RiverCurrents.STILL), CarveProposal.wetBed(9, 0, 92, 1, 91, RiverCurrents.STILL)
        );
        BitSet footprint = new BitSet();
        footprint.set(0, 128);
        footprint.set(144);
        Set<Integer> sampled = Set.of(0, 1, 2, 3, 7, 9);
        SurfaceRiverChannels result = SurfaceRiverChannels.sample(pos, footprint, cuts, () -> scratch(pos), column -> {
            assertTrue(sampled.contains(column.getX()), "Preview sampled an unrelated column: " + column);
            return ground(column.getX() == 7 ? 75 : 93);
        }, Blocks.STONE.defaultBlockState());

        assertFalse(overlaps(result, pos, 0, 79));
        assertTrue(overlaps(result, pos, 0, 80));
        assertTrue(overlaps(result, pos, 0, 100));
        assertFalse(overlaps(result, pos, 1, 100));
        assertTrue(overlaps(result, pos, 2, 76));
        assertFalse(overlaps(result, pos, 3, 80));
        assertTrue(overlaps(result, pos, 3, 81));
        assertFalse(overlaps(result, pos, 4, 100));
        assertFalse(overlaps(result, pos, 5, 100));
        assertFalse(overlaps(result, pos, 6, 100));
        assertFalse(overlaps(result, pos, 7, 74));
        assertTrue(overlaps(result, pos, 7, 75));
        assertFalse(overlaps(result, pos, 8, 100));
        assertFalse(overlaps(result, pos, 9, 100));
    }

    @Test
    void trimsConflictingVillageBuildingsButKeepsRoadAndBankBuilding() {
        StructureTemplateManager templates = mock(StructureTemplateManager.class);
        StructurePiece house = piece(new BoundingBox(8, 75, 8, 12, 89, 12));
        StructurePiece bankHouse = piece(new BoundingBox(0, 80, 0, 4, 92, 4));
        PoolElementStructurePiece road = new PoolElementStructurePiece(templates, EmptyPoolElement.INSTANCE, BlockPos.ZERO, 0,
            Rotation.NONE, new BoundingBox(0, 80, 5, 15, 80, 7), LiquidSettings.APPLY_WATERLOGGING);
        road.addJunction(new JigsawJunction(9, 80, 8, 0, StructureTemplatePool.Projection.RIGID));
        JigsawJunction bankJunction = new JigsawJunction(1, 80, 4, 0, StructureTemplatePool.Projection.RIGID);
        road.addJunction(bankJunction);
        StructureStart original = start(road, house, bankHouse);

        StructureStart start = RiverStructurePlacement.filterVillage(original, List.of(house, bankHouse), p -> p != bankHouse, templates);

        assertTrue(start.isValid());
        assertSame(original.getStructure(), start.getStructure());
        assertEquals(original.getChunkPos(), start.getChunkPos());
        assertEquals(original.getReferences(), start.getReferences());
        assertEquals(List.of(road, bankHouse), start.getPieces());
        assertEquals(List.of(bankJunction), road.getJunctions());
    }

    @Test
    void keepsVillageStartEvenIfNoPieceCanBePlaced() {
        StructurePiece house = piece(new BoundingBox(8, 75, 8, 12, 89, 12));
        StructureStart original = start(house);

        StructureStart start = RiverStructurePlacement.filterVillage(original, List.of(house), p -> true, mock(StructureTemplateManager.class));

        assertTrue(start.isValid());
        assertSame(EmptyPoolElement.INSTANCE, ((PoolElementStructurePiece) start.getPieces().get(0)).getElement());
    }

    @Test
    void recognizesVillageStreetsAndTerminatorsButNotOtherStructurePaths() {
        assertTrue(RiverStructurePlacement.isRoadTemplate(ResourceLocation.parse("village/plains/streets/straight_01")));
        assertTrue(RiverStructurePlacement.isRoadTemplate(ResourceLocation.parse("village/taiga/zombie/streets/straight_01")));
        assertTrue(RiverStructurePlacement.isRoadTemplate(ResourceLocation.parse("village/plains/terminators/terminator_01")));
        assertFalse(RiverStructurePlacement.isRoadTemplate(ResourceLocation.parse("village/plains/houses/plains_small_house_1")));
        assertFalse(RiverStructurePlacement.isRoadTemplate(ResourceLocation.parse("ancient_city/streets/straight_01")));
    }

    private static boolean overlaps(SurfaceRiverChannels channels, ChunkPos pos, int x, int y) {
        return channels.overlaps(pos, new BoundingBox(new BlockPos(x, y, 0)), y);
    }

    private static StructurePiece piece(BoundingBox box) {
        StructurePiece piece = mock(StructurePiece.class);
        when(piece.getBoundingBox()).thenReturn(box);
        return piece;
    }

    private static StructureStart start(StructurePiece... pieces) {
        return new StructureStart(mock(Structure.class), new ChunkPos(-1, -1), 2, new PiecesContainer(List.of(pieces)));
    }

    private static ProtoChunk scratch(ChunkPos pos) {
        return new ProtoChunk(pos, UpgradeData.EMPTY, LevelHeightAccessor.create(0, 128), biomes, null);
    }

    private static NoiseColumn ground(int top) {
        BlockState[] states = new BlockState[128];
        Arrays.fill(states, 0, top + 1, Blocks.STONE.defaultBlockState());
        Arrays.fill(states, top + 1, 128, Blocks.AIR.defaultBlockState());
        return new NoiseColumn(0, states);
    }
}
