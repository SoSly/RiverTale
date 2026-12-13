package org.sosly.rivertale.world;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.level.levelgen.RandomState;
import org.mockito.MockedStatic;

import static org.mockito.Mockito.mockStatic;

public final class RiverWorldFixture implements AutoCloseable {
    private final MockedStatic<RiverWorldStorage> lookup = mockStatic(RiverWorldStorage.class);
    private final List<RandomState> bound = new ArrayList<>();

    public void bind(RandomState state) {
        lookup.when(() -> RiverWorldStorage.from(state)).thenReturn(new Storage());
        bound.add(state);
    }

    @Override
    public void close() {
        try {
            bound.forEach(RiverShaping::shutdown);
        } finally {
            lookup.close();
        }
    }

    private static final class Storage implements RiverWorldStorage {
        @Nullable
        private RiverShaping shaping;

        @Override
        @Nullable
        public RiverShaping rivertaleGetRiverShaping() {
            return shaping;
        }

        @Override
        public void rivertaleSetRiverShaping(@Nullable RiverShaping value) {
            shaping = value;
        }
    }
}
