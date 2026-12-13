package org.sosly.rivertale.mixin;

import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.sosly.rivertale.world.RiverChunkData;
import org.sosly.rivertale.world.RiverChunkStorage;
import org.sosly.rivertale.world.RiverChunkView;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(RenderChunkRegion.class)
public abstract class RenderChunkRiverDataMixin implements RiverChunkView {
    @Shadow
    @Final
    protected Level level;

    @Override
    public RiverChunkData rivertaleWaterAt(BlockPos pos) {
        return RiverChunkStorage.waterAt(level, pos);
    }
}
