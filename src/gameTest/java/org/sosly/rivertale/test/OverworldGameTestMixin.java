package org.sosly.rivertale.test;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/** GameTestServer hardcodes a flat world with seed zero, ignoring server.properties. */
@Mixin(GameTestServer.class)
public abstract class OverworldGameTestMixin {
    @Redirect(method = "*", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/levelgen/presets/WorldPresets;FLAT:Lnet/minecraft/resources/ResourceKey;"))
    private static ResourceKey<WorldPreset> rivertaleUseOverworld() {
        return WorldPresets.NORMAL;
    }

    @ModifyArg(method = "<clinit>", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/levelgen/WorldOptions;<init>(JZZ)V"), index = 0)
    private static long rivertaleFixtureSeed(long seed) {
        return 116L;
    }
}
