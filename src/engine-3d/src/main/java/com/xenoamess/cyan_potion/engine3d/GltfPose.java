package com.xenoamess.cyan_potion.engine3d;

import de.javagl.jgltf.model.AnimationModel;
import de.javagl.jgltf.model.NodeModel;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class GltfPose {
    final Matrix4f global = new Matrix4f();
    private final Matrix4f local = new Matrix4f();
    private final float[] matrix;
    private final float[][] rest;
    private final float[][] values;
    private final GltfPose parent;
    private int revision;

    GltfPose(NodeModel node, GltfPose parent) {
        this.parent = parent;
        matrix = node.getMatrix();
        float[] weights = node.getWeights();
        if (weights == null && !node.getMeshModels().isEmpty()) {
            var mesh = node.getMeshModels().get(0);
            weights = mesh.getWeights();
            if (weights == null) {
                weights = new float[mesh.getMeshPrimitiveModels().get(0).getTargets().size()];
            }
        }
        rest = new float[][] {
                orDefault(node.getTranslation(), 0, 0, 0), orDefault(node.getRotation(), 0, 0, 0, 1),
                orDefault(node.getScale(), 1, 1, 1), orDefault(weights)
        };
        values = Arrays.stream(rest).map(float[]::clone).toArray(float[][]::new);
    }

    private static float[] orDefault(float[] value, float... fallback) {
        return value == null ? fallback : value;
    }

    float[] weights() {
        return values[3];
    }

    void reset() {
        for (int i = 0; i < values.length; i++) {
            System.arraycopy(rest[i], 0, values[i], 0, rest[i].length);
        }
    }

    void evaluate(int requestedRevision) {
        if (revision == requestedRevision) {
            return;
        }
        if (matrix != null) {
            local.set(matrix);
        } else {
            float[] t = values[0];
            float[] q = values[1];
            float[] s = values[2];
            local.translationRotateScale(t[0], t[1], t[2], q[0], q[1], q[2], q[3], s[0], s[1], s[2]);
        }
        if (parent == null) {
            global.set(local);
        } else {
            parent.evaluate(requestedRevision);
            parent.global.mul(local, global);
        }
        revision = requestedRevision;
    }

    record Clip(float duration, List<Channel> channels) {
        static Clip read(AnimationModel animation, Map<NodeModel, GltfPose> nodes) {
            List<Channel> channels = animation.getChannels().stream()
                    .map(channel -> Channel.read(channel, nodes.get(channel.getNodeModel()))).toList();
            float duration = 0;
            for (var channel : channels) {
                duration = Math.max(duration, channel.times()[channel.times().length - 1]);
            }
            return new Clip(duration, channels);
        }

        void sample(float seconds) {
            for (var channel : channels) {
                channel.sample(seconds);
            }
        }
    }

    record Channel(float[] output, float[] times, float[] target, boolean rotation,
                   AnimationModel.Interpolation interpolation) {
        static Channel read(AnimationModel.Channel channel, GltfPose pose) {
            int path = switch (channel.getPath()) {
                case "translation" -> 0;
                case "rotation" -> 1;
                case "scale" -> 2;
                case "weights" -> 3;
                default -> throw new IllegalArgumentException("Unsupported glTF animation path " + channel.getPath());
            };
            var sampler = channel.getSampler();
            return new Channel(GltfAccess.floats(sampler.getOutput()), GltfAccess.floats(sampler.getInput()),
                    pose.values[path], path == 1, sampler.getInterpolation());
        }

        void sample(float seconds) {
            int found = Arrays.binarySearch(times, seconds);
            int right = found >= 0 ? found : -found - 1;
            int left = Math.max(0, right - 1);
            boolean cubic = interpolation == AnimationModel.Interpolation.CUBICSPLINE;
            int width = target.length;
            int stride = width * (cubic ? 3 : 1);
            if (found >= 0 || right == 0 || right == times.length
                    || interpolation == AnimationModel.Interpolation.STEP) {
                int key = found >= 0 ? found : left;
                System.arraycopy(output, key * stride + (cubic ? width : 0), target, 0, width);
                return;
            }
            float duration = times[right] - times[left];
            float t = (seconds - times[left]) / duration;
            int a = left * stride;
            int b = right * stride;
            if (cubic) {
                float t2 = t * t;
                float t3 = t2 * t;
                for (int i = 0; i < width; i++) {
                    target[i] = (2 * t3 - 3 * t2 + 1) * output[a + width + i]
                            + (t3 - 2 * t2 + t) * duration * output[a + 2 * width + i]
                            + (-2 * t3 + 3 * t2) * output[b + width + i]
                            + (t3 - t2) * duration * output[b + i];
                }
                if (rotation) {
                    copyQuaternion(new Quaternionf(target[0], target[1], target[2], target[3]).normalize());
                }
            } else if (rotation) {
                var from = new Quaternionf(output[a], output[a + 1], output[a + 2], output[a + 3]);
                var to = new Quaternionf(output[b], output[b + 1], output[b + 2], output[b + 3]);
                copyQuaternion(from.slerp(to, t).normalize());
            } else {
                for (int i = 0; i < width; i++) {
                    target[i] = output[a + i] + (output[b + i] - output[a + i]) * t;
                }
            }
        }

        private void copyQuaternion(Quaternionf quaternion) {
            target[0] = quaternion.x;
            target[1] = quaternion.y;
            target[2] = quaternion.z;
            target[3] = quaternion.w;
        }
    }
}
