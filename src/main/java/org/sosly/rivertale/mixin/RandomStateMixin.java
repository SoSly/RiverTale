package org.sosly.rivertale.mixin;

import javax.annotation.Nullable;
import net.minecraft.world.level.levelgen.RandomState;
import org.sosly.rivertale.world.RiverShaping;
import org.sosly.rivertale.world.RiverWorldStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(RandomState.class)
public abstract class RandomStateMixin implements RiverWorldStorage {
    @Unique
    @Nullable
    private volatile RiverShaping rivertaleShaping;

    @Override
    @Nullable
    public RiverShaping rivertaleGetRiverShaping() {
        return rivertaleShaping;
    }

    @Override
    public void rivertaleSetRiverShaping(@Nullable RiverShaping shaping) {
        rivertaleShaping = shaping;
    }
}
