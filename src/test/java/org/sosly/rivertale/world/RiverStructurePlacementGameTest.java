package org.sosly.rivertale.world;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool.Projection;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraftforge.event.RegisterGameTestsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.sosly.rivertale.RiverTale;

@Mod.EventBusSubscriber(modid = RiverTale.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public class RiverStructurePlacementGameTest {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (Boolean.getBoolean("rivertale.testVanilla")) {
            event.register(RiverStructurePlacementGameTest.class);
        }
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top", timeoutTicks = 6000)
    public static void keepsStructuresClearOfTheSeed116River(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos water = new BlockPos(-224, 65, -210);
        test.assertTrue(level.getBlockState(water).is(Blocks.WATER), "Seed-116 channel fixture moved");
        BlockPos bank = findBank(level, water);
        int bed = level.getHeight(Heightmap.Types.OCEAN_FLOOR, water.getX(), water.getZ()) - 1;
        StructureTemplateManager templates = level.getStructureManager();
        StructurePiece bankPiece = piece(templates, "village/plains/houses/plains_small_house_1", bank, Projection.RIGID);
        StructurePiece buried = piece(templates, "village/plains/houses/plains_small_house_1", water.atY(bed - 1), Projection.RIGID);
        StructurePiece crossing = piece(templates, "village/plains/houses/plains_small_house_1", water, Projection.RIGID);
        StructurePiece road = piece(templates, "village/plains/streets/straight_01", water, Projection.TERRAIN_MATCHING);

        StructureStart clear = start(level, "pillager_outpost", bank, bankPiece, buried);
        StructureStart overlaps = start(level, "pillager_outpost", bank, bankPiece, crossing);
        StructureStart village = start(level, "village_plains", bank, bankPiece, crossing, road);

        test.assertTrue(filter(level, clear) == clear, "Rejected a bank-side or underground piece");
        test.assertTrue(!filter(level, overlaps).isValid(), "Accepted a channel crossing from a dry start");
        StructureStart filtered = filter(level, village);
        test.assertTrue(filtered.isValid() && filtered.getPieces().equals(List.of(bankPiece, road)), "Didn't preserve the rest of the village");
        test.assertTrue(RiverStructurePlacement.isSurfaceWaterOrBed(level.getChunkAt(water), water), "Portal spread can replace the channel");
        test.assertTrue(RiverStructurePlacement.isSurfaceWaterOrBed(level.getChunkAt(water), water.atY(bed)), "Portal spread can replace the bed");
        test.assertTrue(!RiverStructurePlacement.isSurfaceWaterOrBed(level.getChunkAt(bank), bank), "Portal spread is blocked on the bank");
        test.assertTrue(level.getBlockState(water).is(Blocks.WATER), "Structure checking wrote to the river");
        test.succeed();
    }

    private static BlockPos findBank(ServerLevel level, BlockPos water) {
        for (int distance = 1; distance <= 16; distance++) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos column = water.relative(direction, distance);
                BlockPos top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column).below();
                if (level.getFluidState(top).isEmpty() && level.getBlockState(top).isSolid()) {
                    return top;
                }
            }
        }
        throw new IllegalStateException("No dry bank near " + water);
    }

    private static StructureStart filter(ServerLevel level, StructureStart start) {
        var source = level.getChunkSource();
        return RiverStructurePlacement.filter(start, (NoiseBasedChunkGenerator) source.getGenerator(), source.randomState(),
            level.registryAccess(), level, level.getStructureManager());
    }

    private static StructureStart start(ServerLevel level, String id, BlockPos anchor, StructurePiece... pieces) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Structure structure = registry.getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, new ResourceLocation(id))).value();
        return new StructureStart(structure, new ChunkPos(anchor), 0, new PiecesContainer(List.of(pieces)));
    }

    private static StructurePiece piece(StructureTemplateManager templates, String id, BlockPos pos, Projection projection) {
        return new PoolElementStructurePiece(templates, StructurePoolElement.legacy(id).apply(projection), pos, 0,
            Rotation.NONE, new BoundingBox(pos));
    }
}
