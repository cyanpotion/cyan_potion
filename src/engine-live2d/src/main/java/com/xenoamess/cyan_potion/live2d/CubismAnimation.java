package com.xenoamess.cyan_potion.live2d;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Samples a motion3 clip or applies an exp3 expression to a Cubism model. */
public final class CubismAnimation {
    static final ObjectMapper JSON = new ObjectMapper();

    private CubismAnimation() {
    }

    @FunctionalInterface
    public interface Expression {
        void apply(CubismModel model);
    }

    public static Expression loadExpression(Path path) throws IOException {
        List<Expression> values = new ArrayList<>();
        for (JsonNode node : read(path).required("Parameters")) {
            String id = node.required("Id").asText();
            float value = node.required("Value").floatValue();
            String blend = node.path("Blend").asText("Add");
            values.add(model -> {
                if (model.parameters().containsKey(id)) {
                    float previous = model.parameter(id);
                    model.setParameter(id, switch (blend) {
                        case "Add" -> previous + value;
                        case "Multiply" -> previous * value;
                        case "Overwrite" -> value;
                        default -> throw new IllegalArgumentException("Unknown expression blend " + blend);
                    });
                }
            });
        }
        return model -> values.forEach(value -> value.apply(model));
    }

    public static Motion loadMotion(Path path) throws IOException {
        JsonNode root = read(path);
        float duration = root.required("Meta").required("Duration").floatValue();
        if (!Float.isFinite(duration) || duration <= 0) {
            throw new IOException("Invalid Cubism motion duration in " + path);
        }
        List<Curve> curves = new ArrayList<>();
        for (JsonNode curve : root.required("Curves")) {
            String target = curve.required("Target").asText();
            if (!target.equals("Parameter") && !target.equals("PartOpacity")) {
                continue;
            }
            JsonNode source = curve.required("Segments");
            float[] data = new float[source.size()];
            for (int i = 0; i < data.length; i++) {
                data[i] = source.get(i).floatValue();
            }
            curves.add(new Curve(curve.required("Id").asText(), target.equals("PartOpacity"), segments(data, path)));
        }
        return new Motion(duration, List.copyOf(curves));
    }

    static JsonNode read(Path path) throws IOException {
        try (var input = Files.newInputStream(path)) {
            return JSON.readTree(input);
        }
    }

    private static List<Segment> segments(float[] values, Path path) throws IOException {
        if (values.length < 2) {
            throw new IOException("Missing curve start in " + path);
        }
        Point start = new Point(values[0], values[1]);
        List<Segment> segments = new ArrayList<>();
        for (int i = 2; i < values.length; ) {
            int type = (int) values[i++];
            int length = type == 1 ? 6 : 2;
            if (type < 0 || type > 3 || i + length > values.length) {
                throw new IOException("Invalid curve segment in " + path);
            }
            Point end = new Point(values[i + length - 2], values[i + length - 1]);
            Point first = type == 1 ? new Point(values[i], values[i + 1]) : start;
            Point second = type == 1 ? new Point(values[i + 2], values[i + 3]) : end;
            segments.add(new Segment(type, start, first, second, end));
            start = end;
            i += length;
        }
        if (segments.isEmpty()) {
            segments.add(new Segment(2, start, start, start, start));
        }
        return List.copyOf(segments);
    }

    public static final class Motion {
        private final float duration;
        private final List<Curve> curves;

        private Motion(float duration, List<Curve> curves) {
            this.duration = duration;
            this.curves = curves;
        }

        public float duration() {
            return duration;
        }

        /** Samples once, clamping time to the clip. Callers own looping and playback clocks. */
        public void sample(CubismModel model, float seconds) {
            if (!Float.isFinite(seconds)) {
                throw new IllegalArgumentException("Motion time must be finite");
            }
            float time = Math.max(0, Math.min(duration, seconds));
            for (Curve curve : curves) {
                if (curve.part()) {
                    model.setPartIfPresent(curve.id(), curve.sample(time));
                } else if (model.parameters().containsKey(curve.id())) {
                    model.setParameter(curve.id(), curve.sample(time));
                }
            }
        }
    }

    private record Curve(String id, boolean part, List<Segment> segments) {
        float sample(float seconds) {
            for (Segment segment : segments) {
                if (seconds < segment.end().time()) {
                    return segment.sample(seconds);
                }
            }
            return segments.get(segments.size() - 1).end().value();
        }
    }

    private record Point(float time, float value) {
    }

    private record Segment(int type, Point start, Point first, Point second, Point end) {
        float sample(float seconds) {
            if (seconds < start.time()) {
                return start.value();
            }
            return switch (type) {
                case 0 -> start.value() + (end.value() - start.value())
                        * (seconds - start.time()) / (end.time() - start.time());
                case 1 -> bezier(seconds);
                case 2 -> start.value();
                case 3 -> end.value();
                default -> throw new IllegalStateException("Invalid motion curve");
            };
        }

        private float bezier(float seconds) {
            float low = 0;
            float high = 1;
            for (int i = 0; i < 20; i++) {
                float middle = (low + high) * 0.5f;
                if (cubic(start.time(), first.time(), second.time(), end.time(), middle) < seconds) {
                    low = middle;
                } else {
                    high = middle;
                }
            }
            return cubic(start.value(), first.value(), second.value(), end.value(), (low + high) * 0.5f);
        }

        private static float cubic(float a, float b, float c, float d, float t) {
            float s = 1 - t;
            return s * s * s * a + 3 * s * s * t * b + 3 * s * t * t * c + t * t * t * d;
        }
    }
}
