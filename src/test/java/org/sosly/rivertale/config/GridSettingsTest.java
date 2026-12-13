package org.sosly.rivertale.config;

import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GridSettingsTest {
    @Test
    void warnsOnlyForSettingsThatDiffer() {
        GridSettings saved = new GridSettings(4, 24);
        String explanation = ". This world will use its saved values.";
        assertEquals(Optional.empty(), saved.mismatchWarning(new GridSettings(4, 24)));
        assertEquals(Optional.of("RiverTale grid settings differ: cellSize (configured 2, saved 4)" + explanation),
            saved.mismatchWarning(new GridSettings(2, 24)));
        assertEquals(Optional.of("RiverTale grid settings differ: regionSize (configured 8, saved 24)" + explanation),
            saved.mismatchWarning(new GridSettings(4, 8)));
        assertEquals(Optional.of("RiverTale grid settings differ: cellSize (configured 2, saved 4), regionSize (configured 8, saved 24)"
            + explanation), saved.mismatchWarning(new GridSettings(2, 8)));
    }
}
