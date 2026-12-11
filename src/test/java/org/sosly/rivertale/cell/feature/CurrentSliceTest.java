package org.sosly.rivertale.cell.feature;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrentSliceTest {
    private static final Vec3 CENTER = new Vec3(0.5, 0, 0.5);
    private static final Vec3 ACROSS = new Vec3(1, 0, 0);

    @Test
    void theSameFlowIsOneThirdFasterThroughNineBlocksThanThroughTwelve() {
        ChannelSection longBank = new ChannelSection(3.5, 2.25);
        ChannelSection narrow = new ChannelSection(2, 3.5);
        ChannelSection narrowAndDeep = new ChannelSection(2.25, 4);
        assertEquals(12, CrossSection.BED.waterBlocks(longBank, 0));
        assertEquals(9, CrossSection.BED.waterBlocks(narrow, 0));
        assertEquals(12, CrossSection.BED.waterBlocks(narrowAndDeep, 0));

        double usual = average(longBank, 1.2);
        assertEquals(0.025, usual, 1e-9);
        assertEquals(usual * 4 / 3, average(narrow, 1.2), 1e-9);
        assertEquals(usual, average(narrowAndDeep, 1.2), 1e-9);
    }

    @Test
    void banksAndBedAreSlowerAndTheOutsideOfABendIsFaster() {
        ChannelSection shape = new ChannelSection(8, 6);
        CurrentSlice straight = CurrentSlice.measure(CrossSection.BED, shape, shape, CENTER, ACROSS, 0, 24);
        CurrentSlice curve = CurrentSlice.measure(CrossSection.BED, shape, shape, CENTER, ACROSS, 1, 24);
        assertTrue(straight.at(0, 1) > straight.at(5, 1));
        assertTrue(straight.at(0, 1) > straight.at(0, 0));
        assertTrue(curve.at(2, 1) > curve.at(-2, 1));
        assertTrue(curve.at(2, 1) > curve.at(0, 1));
        assertEquals(6, total(shape, curve), 1e-9);
    }

    @Test
    void rotatingAStrokeDoesNotChangeTheTotalThroughItsWetPlane() {
        ChannelSection shape = new ChannelSection(8, 6);
        double spacing = Math.sqrt(2);
        Vec3 diagonal = new Vec3(1, 0, 1).normalize();
        CurrentSlice slice = CurrentSlice.measure(CrossSection.BED, shape, shape, CENTER, diagonal, 0, 24);
        assertEquals(6, total(shape, slice, spacing), 1e-9);
    }

    private static double average(ChannelSection shape, double flow) {
        CurrentSlice slice = CurrentSlice.measure(CrossSection.BED, shape, shape, CENTER, ACROSS, 0, flow);
        return total(shape, slice) / CrossSection.BED.waterBlocks(shape, 0);
    }

    private static double total(ChannelSection shape, CurrentSlice slice) {
        return total(shape, slice, 1);
    }

    private static double total(ChannelSection shape, CurrentSlice slice, double spacing) {
        double speed = 0;
        for (int x = (int) -shape.halfWidth(); x <= shape.halfWidth(); x++) {
            double across = x * spacing;
            int depth = CrossSection.BED.wetDepth(shape, across);
            for (int y = 0; y < depth; y++) {
                speed += spacing * slice.column(across).at(y, 0, depth - 1);
            }
        }
        return speed;
    }
}
