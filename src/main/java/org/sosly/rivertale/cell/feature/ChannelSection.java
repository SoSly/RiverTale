package org.sosly.rivertale.cell.feature;

import net.minecraft.util.Mth;
import org.sosly.rivertale.terrain.BankProfile;

record ChannelSection(double halfWidth, double depth) {
    private static final double HEADWATER_HALF_WIDTH = 1.5;
    private static final double COURSE_DEPTH = 3;
    // At depth three this leaves just over five blocks inside the rounded cut.
    private static final double COURSE_HALF_WIDTH = 2.75;
    private static final double TRUNK_START_FLOW = 8;
    private static final double FULL_TRUNK_FLOW = 64;
    private static final double MAX_TRUNK_DEPTH = 12;

    double wetRadius() {
        return halfWidth * Math.sqrt(1 - 0.5 / depth);
    }

    static ChannelSection course(double flow) {
        return at(flow, 1);
    }

    static ChannelSection at(double flow, double minimumShare) {
        double width = Math.max(HEADWATER_HALF_WIDTH, 1 + (BankProfile.MAX_CHANNEL_HALF_WIDTH - 1) * (flow / (flow + 24)));
        int depth = Mth.floor(1 + 5 * (flow / (flow + 40)));
        return new ChannelSection(Mth.lerp(minimumShare, width, Math.max(width, COURSE_HALF_WIDTH)),
            Mth.lerp(minimumShare, depth, Math.max(depth, COURSE_DEPTH)));
    }

    private ChannelSection growTrunk(double flow) {
        if (flow <= TRUNK_START_FLOW) {
            return this;
        }
        double progress = Math.min(1, (flow - TRUNK_START_FLOW) / (FULL_TRUNK_FLOW - TRUNK_START_FLOW));
        double blend = progress * progress * (3 - 2 * progress);
        return new ChannelSection(Mth.lerp(blend, halfWidth, BankProfile.MAX_OPEN_CHANNEL_HALF_WIDTH),
            Mth.lerp(blend, depth, MAX_TRUNK_DEPTH));
    }

    enum Profile {
        COURSE,
        OPEN_COURSE,
        HEADWATER,
        HEADWATER_OUTLET;

        Profile forReach(boolean last) {
            return this == HEADWATER_OUTLET && !last ? HEADWATER : this;
        }

        double minimumShare(double t) {
            return switch (this) {
                case COURSE, OPEN_COURSE -> 1;
                case HEADWATER -> 0;
                case HEADWATER_OUTLET -> {
                    double blend = Mth.clamp(4 * t - 3, 0, 1);
                    yield blend * blend * (3 - 2 * blend);
                }
            };
        }
    }

    record Range(double startFlow, double endFlow, double startShare, double endShare) {
        double flow(double t) {
            return Mth.lerp(t, startFlow, endFlow);
        }

        ChannelSection at(double t) {
            return ChannelSection.at(flow(t), Mth.lerp(t, startShare, endShare));
        }

        ChannelSection openAt(double t) {
            return at(t).growTrunk(flow(t));
        }

        ChannelSection bounds() {
            return ChannelSection.at(Math.max(startFlow, endFlow), Math.max(startShare, endShare));
        }
    }
}
