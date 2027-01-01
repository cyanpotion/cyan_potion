package com.xenoamess.cyan_potion.engine3d;

import de.javagl.jgltf.model.AccessorByteData;
import de.javagl.jgltf.model.AccessorData;
import de.javagl.jgltf.model.AccessorDatas;
import de.javagl.jgltf.model.AccessorFloatData;
import de.javagl.jgltf.model.AccessorIntData;
import de.javagl.jgltf.model.AccessorModel;
import de.javagl.jgltf.model.AccessorShortData;

final class GltfAccess {
    private final AccessorData data;
    private final float scale;
    private final boolean normalized;

    GltfAccess(AccessorModel model) {
        // JglTF materializes the substituted buffer view on first access for sparse data.
        var existing = model.getAccessorData();
        data = existing == null ? AccessorDatas.create(model) : existing;
        normalized = model.isNormalized();
        scale = normalized ? switch (model.getComponentType()) {
            case 5120 -> 127;
            case 5121 -> 255;
            case 5122 -> 32767;
            case 5123 -> 65535;
            default -> throw new IllegalArgumentException("Unsupported normalized glTF component");
        } : 1;
    }

    float value(int element, int component) {
        if (data instanceof AccessorFloatData floats) {
            return floats.get(element, component);
        }
        long value = integer(element, component);
        return normalized ? Math.max(-1, value / scale) : value;
    }

    long integer(int element, int component) {
        if (data instanceof AccessorByteData bytes) {
            return bytes.getInt(element, component);
        }
        if (data instanceof AccessorShortData shorts) {
            return shorts.getInt(element, component);
        }
        if (data instanceof AccessorIntData ints) {
            return ints.getLong(element, component);
        }
        throw new IllegalArgumentException("Expected an integer glTF accessor");
    }

    // JglTF 3 exposes JSON properties as doubles. Convert once when loading the model.
    static float[] floats(double[] values, float... fallback) {
        if (values == null) {
            return fallback;
        }
        float[] result = new float[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (float) values[i];
        }
        return result;
    }

    static float[] floats(AccessorModel model) {
        var reader = new GltfAccess(model);
        int components = model.getElementType().getNumComponents();
        float[] result = new float[model.getCount() * components];
        for (int i = 0; i < model.getCount(); i++) {
            for (int j = 0; j < components; j++) {
                result[i * components + j] = reader.value(i, j);
            }
        }
        return result;
    }
}
