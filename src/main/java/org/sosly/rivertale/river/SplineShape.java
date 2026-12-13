package org.sosly.rivertale.river;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.sosly.rivertale.river.SplineEncoding.Stored;

public final class SplineShape {
    private SplineShape() {}

    public static RiverSpline line(Vec3 start, Vec3 end) {
        return new Bezier(start, end);
    }

    public static RiverSpline quadratic(Vec3 start, Vec3 control, Vec3 end) {
        return new Bezier(start, control, end);
    }

    public static RiverSpline cubic(Vec3 start, Vec3 first, Vec3 second, Vec3 end) {
        return new Bezier(start, first, second, end);
    }

    public static RiverSpline exitLeg(Vec3 center, Vec3 crossing) {
        double length = Math.hypot(crossing.x - center.x, crossing.z - center.z);
        return new ExitLeg(center, crossing, 1 - 1 / length);
    }

    public static RiverSpline section(RiverSpline path, double from, double to) {
        return new Section(path, from, to);
    }

    public static RiverSpline graded(RiverSpline path, double fromY, double toY) {
        return new Grade(path, fromY, toY);
    }

    public static RiverSpline join(RiverSpline first, RiverSpline second, double fraction) {
        return new Join(first, second, fraction);
    }

    static RiverSpline meander(RiverSpline path, Vec3 offset) {
        return new Meander(path, offset);
    }

    static RiverSpline rill(RiverSpline path, Vec3 offset, double from, double to) {
        return new Rill(path, offset, from, to);
    }

    static RiverSpline waterline(RiverSpline path, int seaLevel) {
        return new Waterline(path, seaLevel);
    }

    static RiverSpline decode(CompoundTag tag) {
        return switch (tag.getString("kind")) {
            case "bezier" -> new Bezier(SplineEncoding.vectors(tag, "points"));
            case "exit" -> decodeExit(tag);
            case "section" -> new Section(SplineEncoding.path(tag), tag.getDouble("from"), tag.getDouble("to"));
            case "grade" -> new Grade(SplineEncoding.path(tag), tag.getDouble("from"), tag.getDouble("to"));
            case "join" -> new Join(SplineEncoding.path(tag), SplineEncoding.decode(tag.getCompound("second")), tag.getDouble("fraction"));
            case "meander" -> new Meander(SplineEncoding.path(tag), SplineEncoding.vectors(tag, "offset")[0]);
            case "rill" -> new Rill(SplineEncoding.path(tag), SplineEncoding.vectors(tag, "offset")[0], tag.getDouble("from"), tag.getDouble("to"));
            case "waterline" -> new Waterline(SplineEncoding.path(tag), tag.getInt("seaLevel"));
            default -> throw new IllegalArgumentException("Unknown river spline: " + tag.getString("kind"));
        };
    }

    private static RiverSpline decodeExit(CompoundTag tag) {
        Vec3[] points = SplineEncoding.vectors(tag, "points");
        return new ExitLeg(points[0], points[1], tag.getDouble("levelFrom"));
    }

    private static CompoundTag range(String kind, RiverSpline path, double from, double to) {
        CompoundTag tag = SplineEncoding.tag(kind, path);
        tag.putDouble("from", from);
        tag.putDouble("to", to);
        return tag;
    }

    private record Bezier(Vec3... points) implements Stored {
        private Bezier {
            if (points.length < 2 || points.length > 4) {
                throw new IllegalArgumentException("Invalid number of river spline control points");
            }
        }

        @Override
        public Vec3 pointAt(double t) {
            if (t == 1) {
                return points[points.length - 1];
            }
            Vec3 first = points[0].lerp(points[1], t);
            if (points.length == 2) {
                return first;
            }
            Vec3 second = points[1].lerp(points[2], t);
            if (points.length == 3) {
                return first.lerp(second, t);
            }
            Vec3 third = points[2].lerp(points[3], t);
            return first.lerp(second, t).lerp(second.lerp(third, t), t);
        }

        @Override
        public CompoundTag encode() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", "bezier");
            SplineEncoding.putVectors(tag, "points", points);
            return tag;
        }
    }

    private record ExitLeg(Vec3 center, Vec3 crossing, double levelFrom) implements Stored {
        @Override
        public Vec3 pointAt(double t) {
            Vec3 position = center.lerp(crossing, t);
            double y = t >= levelFrom ? crossing.y : center.y + (crossing.y - center.y) * t / levelFrom;
            return new Vec3(position.x, y, position.z);
        }

        @Override
        public CompoundTag encode() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", "exit");
            SplineEncoding.putVectors(tag, "points", center, crossing);
            tag.putDouble("levelFrom", levelFrom);
            return tag;
        }
    }

    private record Section(RiverSpline path, double from, double to) implements Stored {
        @Override
        public Vec3 pointAt(double t) {
            return path.pointAt(t == 1 ? to : from + t * (to - from));
        }

        @Override
        public CompoundTag encode() {
            return range("section", path, from, to);
        }
    }

    private record Grade(RiverSpline path, double from, double to) implements Stored {
        @Override
        public Vec3 pointAt(double t) {
            Vec3 point = path.pointAt(t);
            return new Vec3(point.x, from + t * (to - from), point.z);
        }

        @Override
        public CompoundTag encode() {
            return range("grade", path, from, to);
        }
    }

    private record Join(RiverSpline first, RiverSpline second, double fraction) implements Stored {
        @Override
        public Vec3 pointAt(double t) {
            return t < fraction ? first.pointAt(t / fraction) : second.pointAt((t - fraction) / (1 - fraction));
        }

        @Override
        public CompoundTag encode() {
            CompoundTag tag = SplineEncoding.tag("join", first);
            tag.put("second", SplineEncoding.encode(second));
            tag.putDouble("fraction", fraction);
            return tag;
        }
    }

    private record Meander(RiverSpline path, Vec3 offset) implements Stored {
        @Override
        public Vec3 pointAt(double t) {
            double envelope = 4 * t * (1 - t);
            return path.pointAt(t).add(offset.scale(envelope * envelope));
        }

        @Override
        public CompoundTag encode() {
            CompoundTag tag = SplineEncoding.tag("meander", path);
            SplineEncoding.putVectors(tag, "offset", offset);
            return tag;
        }
    }

    private record Rill(RiverSpline path, Vec3 offset, double from, double to) implements Stored {
        @Override
        public Vec3 pointAt(double t) {
            if (t == 1) {
                return path.pointAt(to);
            }
            Vec3 point = path.pointAt(from + t * (to - from));
            double remaining = 1 - t;
            return point.add(offset.scale(remaining * remaining * (1 + 2 * t)));
        }

        @Override
        public CompoundTag encode() {
            CompoundTag tag = range("rill", path, from, to);
            SplineEncoding.putVectors(tag, "offset", offset);
            return tag;
        }
    }

    private record Waterline(RiverSpline path, int seaLevel) implements Stored {
        @Override
        public Vec3 pointAt(double t) {
            Vec3 point = path.pointAt(t);
            return new Vec3(point.x, RiverSpline.waterlineY(point.y, seaLevel), point.z);
        }

        @Override
        public CompoundTag encode() {
            CompoundTag tag = SplineEncoding.tag("waterline", path);
            tag.putInt("seaLevel", seaLevel);
            return tag;
        }
    }
}
