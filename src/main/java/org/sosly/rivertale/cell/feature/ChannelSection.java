package org.sosly.rivertale.cell.feature;

import net.minecraft.util.Mth;
import org.sosly.rivertale.terrain.BankProfile;

record ChannelSection(double halfWidth, double depth) {
    private static final double HEADWATER_HALF_WIDTH = 1.5;
    private static final double COURSE_DEPTH = 3;
    // At depth three this leaves just over five blocks inside the rounded cut.
    private static final double COURSE_HALF_WIDTH = 2.75;

    double wetRadius() {
        return halfWidth * Math.sqrt(1 - 0.5 / depth);
    }

    static ChannelSection course(double flow) {
        return at(flow, 1);
    }

    private static ChannelSection at(double flow, double minimumShare) {
        double width = Math.max(HEADWATER_HALF_WIDTH, 1 + (BankProfile.MAX_CHANNEL_HALF_WIDTH - 1) * (flow / (flow + 24)));
        int depth = Mth.floor(1 + 5 * (flow / (flow + 40)));
        return new ChannelSection(Mth.lerp(minimumShare, width, Math.max(width, COURSE_HALF_WIDTH)),
            Mth.lerp(minimumShare, depth, Math.max(depth, COURSE_DEPTH)));
    }

    enum Profile {
        COURSE,
        HEADWATER,
        HEADWATER_OUTLET;

        Profile forReach(boolean last) {
            return this == HEADWATER_OUTLET && !last ? HEADWATER : this;
        }

        double minimumShare(double t) {
            return switch (this) {
                case COURSE -> 1;
                case HEADWATER -> 0;
                case HEADWATER_OUTLET -> {
                    double blend = Mth.clamp(4 * t - 3, 0, 1);
                    yield blend * blend * (3 - 2 * blend);
                }
            };
        }
    }

    record Range(double startFlow, double endFlow, double startShare, double endShare) {
        ChannelSection at(double t) {
            return ChannelSection.at(Mth.lerp(t, startFlow, endFlow), Mth.lerp(t, startShare, endShare));
        }

        ChannelSection bounds() {
            return ChannelSection.at(Math.max(startFlow, endFlow), Math.max(startShare, endShare));
        }
    }
}
