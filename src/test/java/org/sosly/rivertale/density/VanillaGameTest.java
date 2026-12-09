package org.sosly.rivertale.density;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.RegisterGameTestsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.world.RiverShaping;

@Mod.EventBusSubscriber(modid = RiverTale.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
@PrefixGameTestTemplate(false)
public class VanillaGameTest {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (Boolean.getBoolean("rivertale.testVanilla")) {
            event.register(VanillaGameTest.class);
        }
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void unsupportedOverworldStaysInactive(GameTestHelper test) {
        var level = test.getLevel();
        test.assertTrue(!ModList.get().isLoaded("reterraforged") && !ModList.get().isLoaded("mr_lithosphere"), "Unexpected terrain mod");
        test.assertTrue(!RiverShaping.isActive(level.getChunkSource().randomState()) && !SampleCache.isInitialized(), "Unexpected terrain activation");
        test.assertTrue(!level.registryAccess().registryOrThrow(Registries.DENSITY_FUNCTION)
            .containsKey(new ResourceLocation("lithosphere", "river_mask")), "Lithosphere functions leaked into vanilla");
        test.succeed();
    }
}
