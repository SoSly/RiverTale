package org.sosly.rivertale.world;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterGameTestsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.sosly.rivertale.RiverTale;

@Mod.EventBusSubscriber(modid = RiverTale.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public class RiverMovementGameTest {
    private static final double SLOW = 0.04;
    private static final double FAST = 0.08;
    private static final double EPSILON = 1e-6;

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (Boolean.getBoolean("rivertale.testVanilla")) {
            event.register(RiverMovementGameTest.class);
        }
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void itemsPlayersAndBoatsAreCarriedAtLocalWaterSpeed(GameTestHelper test) {
        Map<ChunkPos, RiverCurrents.Builder> entries = new HashMap<>();
        var level = test.getLevel();
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 5; z++) {
                test.setBlock(x, 0, z, Blocks.STONE);
                for (int y = 1; y <= 2; y++) {
                    test.setBlock(x, y, z, Blocks.WATER);
                    BlockPos point = test.absolutePos(new BlockPos(x, y, z));
                    int east = RiverCurrents.heading(new Vec3(1, 0, 0));
                    entries.computeIfAbsent(new ChunkPos(point), ignored -> new RiverCurrents.Builder())
                        .add(point.getX(), point.getY(), point.getZ(), east, z >= 3 ? FAST : SLOW);
                }
                test.setBlock(x, 3, z, Blocks.AIR);
            }
        }
        entries.forEach((pos, builder) -> RiverChunkStorage.set(level.getChunk(pos.x, pos.z),
            new RiverChunkData(builder.build(), SurfaceTapers.EMPTY, RiverAudioData.EMPTY)));
        Vec3 slow = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 1, 1))).add(0, 0.35, 0);
        Vec3 fast = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 1, 4))).add(0, 0.35, 0);
        ItemEntity item = new ItemEntity(level, slow.x, slow.y, slow.z, new ItemStack(Items.STICK));
        var player = test.makeMockSurvivalPlayer();
        player.setPos(fast.x, fast.y, fast.z);
        Boat boat = new Boat(level, fast.x, fast.y, fast.z);
        assertDrift(test, item, SLOW, Vec3.ZERO);
        assertDrift(test, player, FAST, new Vec3(0.1, 0, 0));
        assertDrift(test, boat, FAST, Vec3.ZERO);
        test.succeed();
    }

    private static void assertDrift(GameTestHelper test, Entity entity, double speed, Vec3 input) {
        entity.setDeltaMovement(Vec3.ZERO);
        entity.updateFluidHeightAndDoFluidPushing();
        test.assertTrue(entity.getDeltaMovement().lengthSqr() == 0, "Vanilla push added a second current: " + entity);
        double x = entity.getX();
        entity.move(MoverType.SELF, input);
        test.assertTrue(Math.abs(entity.getX() - x - input.x - speed) < EPSILON, "Wrong drift at speed " + speed + " for " + entity);
        double next = entity.getX();
        entity.move(MoverType.SELF, Vec3.ZERO);
        test.assertTrue(Math.abs(entity.getX() - next) < EPSILON, "Current contributed twice in one tick for " + entity);
    }
}
