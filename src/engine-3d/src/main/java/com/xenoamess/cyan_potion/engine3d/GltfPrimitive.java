package com.xenoamess.cyan_potion.engine3d;

import de.javagl.jgltf.model.AccessorModel;
import de.javagl.jgltf.model.MeshPrimitiveModel;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33.*;

final class GltfPrimitive implements AutoCloseable {
    private static final int STRIDE = 32;
    private static final int[] SIZES = {3, 3, 2, 4, 4, 4, 4, 4, 4};
    private static final String[] ATTRIBUTES = {
            "POSITION", "NORMAL", "TEXCOORD_0", "TANGENT", "JOINTS_0", "WEIGHTS_0", "JOINTS_1", "WEIGHTS_1", "COLOR_0"
    };

    final GltfMaterial material;
    final Vector3f center = new Vector3f();
    final boolean skinned;
    private final int mode;
    private final int vertexCount;
    private final int indexCount;
    private final int vao;
    private final int vertices;
    private final int indices;
    private final float[] base;
    private final float[] deformed;
    private final List<Delta> deltas;
    private final float[] appliedWeights;

    GltfPrimitive(MeshPrimitiveModel mesh, GltfMaterial material, int joints) {
        this.material = material;
        mode = mesh.getMode();
        if (mode != GL_TRIANGLES && mode != GL_TRIANGLE_STRIP && mode != GL_TRIANGLE_FAN) {
            throw new IllegalArgumentException("Only triangle primitives are supported");
        }
        var attributes = mesh.getAttributes();
        if (attributes.containsKey("JOINTS_2") || attributes.containsKey("WEIGHTS_2")) {
            throw new IllegalArgumentException("At most two sets of glTF skin weights are supported");
        }
        skinned = joints != 0 && attributes.containsKey("JOINTS_0") && attributes.containsKey("WEIGHTS_0");
        vertexCount = attributes.get("POSITION").getCount();
        base = new float[vertexCount * STRIDE];
        for (int vertex = 0; vertex < vertexCount; vertex++) {
            int offset = vertex * STRIDE;
            base[offset + 11] = 1;
            Arrays.fill(base, offset + 28, offset + 32, 1);
        }
        int offset = 0;
        for (int i = 0; i < ATTRIBUTES.length; i++) {
            AccessorModel source = attributes.get(ATTRIBUTES[i]);
            if (source != null) {
                readAttribute(source, offset, SIZES[i]);
            }
            offset += SIZES[i];
        }
        if (skinned) {
            normalizeWeights(joints);
        }
        var min = new Vector3f(Float.POSITIVE_INFINITY);
        var max = new Vector3f(Float.NEGATIVE_INFINITY);
        var point = new Vector3f();
        for (int vertex = 0; vertex < vertexCount; vertex++) {
            int start = vertex * STRIDE;
            point.set(base[start], base[start + 1], base[start + 2]);
            min.min(point);
            max.max(point);
        }
        center.set(min).add(max).mul(0.5f);
        deltas = readDeltas(mesh.getTargets());
        appliedWeights = new float[mesh.getTargets().size()];
        deformed = deltas.isEmpty() ? null : new float[base.length];
        var indexAccessor = mesh.getIndices();
        indexCount = indexAccessor == null ? 0 : indexAccessor.getCount();
        vao = glGenVertexArrays();
        vertices = glGenBuffers();
        indices = indexAccessor == null ? 0 : glGenBuffers();
        try {
            glBindVertexArray(vao);
            upload(base, false);
            offset = 0;
            for (int i = 0; i < SIZES.length; i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i, SIZES[i], GL_FLOAT, false, STRIDE * Float.BYTES, (long) offset * Float.BYTES);
                offset += SIZES[i];
            }
            if (indexAccessor != null) {
                uploadIndices(indexAccessor);
            }
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private void readAttribute(AccessorModel source, int offset, int capacity) {
        int count = source.getElementType().getNumComponents();
        if (source.getCount() != vertexCount || count > capacity) {
            throw new IllegalArgumentException("Invalid glTF vertex attribute dimensions");
        }
        var reader = new GltfAccess(source);
        for (int i = 0; i < vertexCount; i++) {
            for (int j = 0; j < count; j++) {
                base[i * STRIDE + offset + j] = reader.value(i, j);
            }
        }
    }

    private void normalizeWeights(int jointCount) {
        for (int i = 0; i < vertexCount; i++) {
            int start = i * STRIDE;
            float total = 0;
            for (int component = 0; component < 4; component++) {
                total += base[start + 16 + component] + base[start + 24 + component];
            }
            for (int component = 0; component < 4; component++) {
                normalizeInfluence(start + 12 + component, total, jointCount);
                normalizeInfluence(start + 20 + component, total, jointCount);
            }
        }
    }

    private void normalizeInfluence(int index, float total, int jointCount) {
        float weight = base[index + 4];
        if (weight == 0) {
            base[index] = 0;
            return;
        }
        if (weight < 0 || !Float.isFinite(total) || base[index] < 0 || base[index] >= jointCount) {
            throw new IllegalArgumentException("Invalid glTF skin influence");
        }
        base[index + 4] = weight / total;
    }

    private static List<Delta> readDeltas(List<Map<String, AccessorModel>> targets) {
        List<Delta> result = new ArrayList<>();
        for (int i = 0; i < targets.size(); i++) {
            for (var entry : targets.get(i).entrySet()) {
                int offset = switch (entry.getKey()) {
                    case "POSITION" -> 0;
                    case "NORMAL" -> 3;
                    case "TANGENT" -> 8;
                    default -> throw new IllegalArgumentException("Unsupported glTF morph attribute " + entry.getKey());
                };
                result.add(new Delta(i, offset, GltfAccess.floats(entry.getValue())));
            }
        }
        return List.copyOf(result);
    }

    private void upload(float[] data, boolean update) {
        var buffer = MemoryUtil.memAllocFloat(data.length);
        try {
            buffer.put(data).flip();
            glBindBuffer(GL_ARRAY_BUFFER, vertices);
            if (update) {
                glBufferSubData(GL_ARRAY_BUFFER, 0, buffer);
            } else {
                glBufferData(GL_ARRAY_BUFFER, buffer, deltas.isEmpty() ? GL_STATIC_DRAW : GL_DYNAMIC_DRAW);
            }
        } finally {
            MemoryUtil.memFree(buffer);
        }
    }

    private void uploadIndices(AccessorModel source) {
        var buffer = MemoryUtil.memAllocInt(indexCount);
        try {
            var reader = new GltfAccess(source);
            for (int i = 0; i < indexCount; i++) {
                long index = reader.integer(i, 0);
                if (index < 0 || index >= vertexCount) {
                    throw new IllegalArgumentException("glTF index is outside the vertex array");
                }
                buffer.put((int) index);
            }
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices);
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, buffer.flip(), GL_STATIC_DRAW);
        } finally {
            MemoryUtil.memFree(buffer);
        }
    }

    void draw(float[] weights) {
        if (!deltas.isEmpty() && !Arrays.equals(weights, appliedWeights)) {
            System.arraycopy(base, 0, deformed, 0, base.length);
            for (var delta : deltas) {
                float value = weights[delta.target()];
                if (value != 0) {
                    for (int i = 0; i < vertexCount; i++) {
                        int start = i * STRIDE + delta.offset();
                        for (int axis = 0; axis < 3; axis++) {
                            deformed[start + axis] += value * delta.values()[i * 3 + axis];
                        }
                    }
                }
            }
            upload(deformed, true);
            System.arraycopy(weights, 0, appliedWeights, 0, weights.length);
        }
        glBindVertexArray(vao);
        if (indices == 0) {
            glDrawArrays(mode, 0, vertexCount);
        } else {
            glDrawElements(mode, indexCount, GL_UNSIGNED_INT, 0);
        }
    }

    @Override
    public void close() {
        glDeleteVertexArrays(vao);
        glDeleteBuffers(vertices);
        glDeleteBuffers(indices);
    }

    private record Delta(int target, int offset, float[] values) {
    }
}
