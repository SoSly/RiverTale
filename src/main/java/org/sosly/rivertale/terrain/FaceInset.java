package org.sosly.rivertale.terrain;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.river.RiverSpline;
import org.sosly.rivertale.river.SplineEncoding;

/** A reach sampled with the same flow and width profile as its carver. */
record FaceInset(RiverSpline path, int steps, double startFlow, double endFlow, ChannelSection.Profile profile) implements RiverSpline {
    FaceInset {
        steps = Math.max(2, Math.max(steps, Mth.ceil(path.pointAt(0).y - path.pointAt(1).y)));
    }

    ChannelSection section(double t) {
        return ChannelSection.at(Mth.lerp(t, startFlow, endFlow), profile.minimumShare(t));
    }

    @Override
    public Vec3 pointAt(double t) {
        return path.pointAt(t);
    }

    record Fitted(RiverSpline path, Vec3[] shifts, boolean endsAtFall) implements SplineEncoding.Stored {
        @Override
        public CompoundTag encode() {
            CompoundTag tag = SplineEncoding.tag("fitted", path);
            SplineEncoding.putVectors(tag, "shifts", shifts);
            tag.putBoolean("endsAtFall", endsAtFall);
            return tag;
        }

        @Override
        public Vec3 pointAt(double t) {
            double u = Mth.clamp(t, 0, 1) * (shifts.length - 1);
            int i = Math.min((int) u, shifts.length - 2);
            return path.pointAt(t).add(shifts[i].lerp(shifts[i + 1], u - i));
        }

        @Override
        public List<Vec3> previewPoints() {
            List<Vec3> points = new ArrayList<>(shifts.length);
            for (int i = 0; i < shifts.length; i++) {
                points.add(pointAt((double) i / (shifts.length - 1)));
            }
            return points;
        }

        @Override
        public int tunnelClearanceAt(double t) {
            return path.tunnelClearanceAt(t);
        }

        @Override
        public double mouthProgressAt(double t) {
            return path.mouthProgressAt(t);
        }

        @Override
        public int surfaceLoweringAt(double t, int waterY) {
            return path.surfaceLoweringAt(t, waterY);
        }
    }
}
