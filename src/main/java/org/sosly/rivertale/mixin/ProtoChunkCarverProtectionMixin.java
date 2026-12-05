package org.sosly.rivertale.mixin;

import javax.annotation.Nullable;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.sosly.rivertale.world.RiverCarverProtection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ProtoChunk.class)
public abstract class ProtoChunkCarverProtectionMixin implements RiverCarverProtection.Storage {
    @Unique
    @Nullable
    private volatile RiverCarverProtection rivertaleCarverProtection;

    @Override
    @Nullable
    public RiverCarverProtection rivertaleGetCarverProtection() {
        return rivertaleCarverProtection;
    }

    @Override
    public void rivertaleSetCarverProtection(RiverCarverProtection protection) {
        rivertaleCarverProtection = protection;
    }
}
