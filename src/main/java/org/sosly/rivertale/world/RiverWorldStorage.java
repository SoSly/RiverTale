package org.sosly.rivertale.world;

import javax.annotation.Nullable;
import net.minecraft.world.level.levelgen.RandomState;

public interface RiverWorldStorage {
    @Nullable
    RiverShaping rivertaleGetRiverShaping();

    void rivertaleSetRiverShaping(@Nullable RiverShaping shaping);

    @Nullable
    static RiverWorldStorage from(@Nullable RandomState state) {
        return (Object) state instanceof RiverWorldStorage storage ? storage : null;
    }
}
