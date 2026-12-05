package org.sosly.rivertale.mixin;

import net.minecraft.world.level.chunk.ChunkStatus;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(ChunkStatus.class)
public abstract class ChunkStatusMixin {
    @Redirect(method = "<clinit>", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/chunk/ChunkStatus;BIOMES:Lnet/minecraft/world/level/chunk/ChunkStatus;",
        opcode = Opcodes.GETSTATIC), slice = @Slice(from = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/chunk/ChunkStatus;FULL:Lnet/minecraft/world/level/chunk/ChunkStatus;",
        opcode = Opcodes.PUTSTATIC)))
    private static ChunkStatus rivertaleRequireAdjacentRiverShape() {
        // Vanilla derives both the SURFACE/CARVERS dependencies and the neighbor's ticket allowance from this table.
        return ChunkStatus.NOISE;
    }
}
