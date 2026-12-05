package org.sosly.rivertale.mixin;

import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.sosly.rivertale.world.RiverCurrentStorage;
import org.sosly.rivertale.world.RiverCurrentView;
import org.sosly.rivertale.world.RiverCurrents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(RenderChunkRegion.class)
public abstract class RenderChunkCurrentMixin implements RiverCurrentView {
    @Shadow
    @Final
    protected Level level;

    @Override
    public RiverCurrents rivertaleWaterAt(BlockPos pos) {
        return RiverCurrentStorage.waterAt(level, pos);
    }
}
