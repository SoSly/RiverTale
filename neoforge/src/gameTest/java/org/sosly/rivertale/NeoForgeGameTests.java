package org.sosly.rivertale;

import java.io.IOException;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.sosly.rivertale.density.RtfGameTest;
import org.sosly.rivertale.density.VanillaGameTest;
import org.sosly.rivertale.lithosphere.LithosphereGameTest;
import org.sosly.rivertale.world.RiverMovementGameTest;
import org.sosly.rivertale.world.RiverStructurePlacementGameTest;

@EventBusSubscriber(modid = RiverTale.MOD_ID)
public final class NeoForgeGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(switch (System.getProperty("rivertale.terrain", "vanilla")) {
            case "rtf" -> ReTerraForged.class;
            case "lithosphere" -> Lithosphere.class;
            default -> Vanilla.class;
        });
    }

    @PrefixGameTestTemplate(false)
    public static class ReTerraForged {
        @GameTest(template = "igloo/top")
        public static void sample(GameTestHelper test) {
            RtfGameTest.samplesNativeTerrainWithoutNativeRivers(test);
        }
    }

    @PrefixGameTestTemplate(false)
    public static class Vanilla {
        @GameTest(template = "igloo/top")
        public static void activate(GameTestHelper test) {
            VanillaGameTest.standardOverworldActivatesWithoutTerrainMods(test);
        }

        @GameTest(template = "igloo/top")
        public static void grid(GameTestHelper test) {
            VanillaGameTest.worldGridRoundTripsThroughLevelData(test);
        }

        @GameTest(template = "igloo/top", timeoutTicks = 6000)
        public static void nativeChannels(GameTestHelper test) {
            VanillaGameTest.replacesNativeChannelsWithoutChangingOffChannelTerrain(test);
        }

        @GameTest(template = "igloo/top", timeoutTicks = 6000)
        public static void channels(GameTestHelper test) {
            VanillaGameTest.generatesRiverTaleWater(test);
        }

        @GameTest(template = "igloo/top")
        public static void drift(GameTestHelper test) {
            RiverMovementGameTest.itemsPlayersAndBoatsAreCarriedAtLocalWaterSpeed(test);
        }

        @GameTest(template = "igloo/top", timeoutTicks = 6000)
        public static void structures(GameTestHelper test) {
            RiverStructurePlacementGameTest.keepsStructuresClearOfTheSeed116River(test);
        }
    }

    @PrefixGameTestTemplate(false)
    public static class Lithosphere {
        @GameTest(template = "igloo/top")
        public static void activate(GameTestHelper test) throws IOException {
            LithosphereGameTest.lithosphereWithoutRtf(test);
        }

        @GameTest(template = "igloo/top")
        public static void nativeChannels(GameTestHelper test) throws IOException {
            LithosphereGameTest.fillsNativeCutsAndPreservesControlTerrain(test);
        }

        @GameTest(template = "igloo/top", timeoutTicks = 6000)
        public static void standingWater(GameTestHelper test) {
            LithosphereGameTest.joinsNativeStandingWater(test);
        }

        @GameTest(template = "igloo/top")
        public static void channels(GameTestHelper test) {
            LithosphereGameTest.generatesRiverWater(test);
        }
    }
}
