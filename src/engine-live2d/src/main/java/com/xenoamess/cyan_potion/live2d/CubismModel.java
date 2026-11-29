package com.xenoamess.cyan_potion.live2d;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** A mutable Cubism model. Use one instance per independently animated character. */
public final class CubismModel implements AutoCloseable {
    static final int ADDITIVE = 1;
    static final int MULTIPLICATIVE = 2;
    static final int DOUBLE_SIDED = 4;
    static final int INVERTED_MASK = 8;
    static final int VISIBLE = 1;

    private final CubismCore core;
    private final Thread owner = Thread.currentThread();
    private final Memory mocStorage;
    private Memory modelStorage;
    private final Pointer model;
    private final Pointer values;
    private final Pointer partValues;
    private final Map<String, Integer> parts;
    private final float[] partDefaults;
    private final Map<String, Parameter> parameters;
    private final Canvas canvas;
    private boolean dirty = true;

    final ArtMesh[] meshes;
    final int[] drawingOrder;
    final float[] opacity;
    final byte[] visibility;
    final float[] multiply;
    final float[] screen;

    public record Canvas(float width, float height, float originX, float originY, float pixelsPerUnit) {
    }

    public record Parameter(int index, float defaultValue, float minimum, float maximum) {
    }

    record ArtMesh(int texture, int flags, int[] mask, int indexCount, ByteBuffer indices,
                   ByteBuffer positions, ByteBuffer uvs) {
    }

    /** Opens a MOC3 with a separately installed Cubism Native 5 Core shared library. Requires no OpenGL context. */
    public static CubismModel load(Path library, Path moc) throws IOException {
        if (!Files.isRegularFile(library)) {
            throw new IOException("Cubism Native Core library does not exist: " + library);
        }
        try {
            var core = Native.load(library.toAbsolutePath().toString(), CubismCore.class);
            return new CubismModel(core, Files.readAllBytes(moc), moc.toString());
        } catch (UnsatisfiedLinkError failure) {
            throw new IOException("Could not use Cubism Native 5 Core library " + library, failure);
        }
    }

    private CubismModel(CubismCore core, byte[] bytes, String source) throws IOException {
        this.core = core;
        if (bytes.length < 64 || bytes[0] != 'M' || bytes[1] != 'O' || bytes[2] != 'C' || bytes[3] != '3') {
            throw new IOException("Invalid MOC3 header in " + source);
        }
        mocStorage = new Memory(bytes.length + 63L);
        try {
            Pointer mocBytes = mocStorage.align(64);
            mocBytes.write(0, bytes, 0, bytes.length);
            int version = core.csmGetMocVersion(mocBytes, bytes.length);
            if (version < 1 || version > 5 || version > core.csmGetLatestMocVersion()
                    || core.csmHasMocConsistency(mocBytes, bytes.length) == 0) {
                throw new IOException("Invalid or unsupported MOC3 format " + version + " in " + source);
            }
            Pointer moc = core.csmReviveMocInPlace(mocBytes, bytes.length);
            if (moc == null) {
                throw new IOException("Could not revive " + source);
            }
            int modelSize = core.csmGetSizeofModel(moc);
            modelStorage = new Memory(modelSize + 15L);
            model = core.csmInitializeModelInPlace(moc, modelStorage.align(16), modelSize);
            if (model == null) {
                throw new IOException("Could not initialize " + source);
            }

            float[] size = new float[2];
            float[] origin = new float[2];
            float[] scale = new float[1];
            core.csmReadCanvasInfo(model, size, origin, scale);
            canvas = new Canvas(size[0], size[1], origin[0], origin[1], scale[0]);
            if (!(canvas.width() > 0 && canvas.height() > 0 && canvas.pixelsPerUnit() > 0)) {
                throw new IOException("Invalid canvas in " + source);
            }

            values = core.csmGetParameterValues(model);
            parameters = readParameters();
            partValues = core.csmGetPartOpacities(model);
            parts = readParts();
            partDefaults = parts.isEmpty() ? new float[0] : partValues.getFloatArray(0, parts.size());
            int count = core.csmGetDrawableCount(model);
            meshes = readMeshes(count);
            drawingOrder = new int[count];
            opacity = new float[count];
            visibility = new byte[count];
            multiply = new float[count * 4];
            screen = new float[count * 4];
            update();
        } catch (IOException | RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private Map<String, Parameter> readParameters() {
        int count = core.csmGetParameterCount(model);
        Map<String, Parameter> result = new LinkedHashMap<>();
        if (count != 0) {
            String[] ids = core.csmGetParameterIds(model).getStringArray(0, count, "UTF-8");
            float[] defaults = core.csmGetParameterDefaultValues(model).getFloatArray(0, count);
            float[] min = core.csmGetParameterMinimumValues(model).getFloatArray(0, count);
            float[] max = core.csmGetParameterMaximumValues(model).getFloatArray(0, count);
            for (int i = 0; i < count; i++) {
                result.put(ids[i], new Parameter(i, defaults[i], min[i], max[i]));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private Map<String, Integer> readParts() {
        int count = core.csmGetPartCount(model);
        Map<String, Integer> result = new LinkedHashMap<>();
        if (count != 0) {
            String[] ids = core.csmGetPartIds(model).getStringArray(0, count, "UTF-8");
            for (int i = 0; i < count; i++) {
                result.put(ids[i], i);
            }
        }
        return result;
    }

    private ArtMesh[] readMeshes(int count) {
        ArtMesh[] result = new ArtMesh[count];
        if (count == 0) {
            return result;
        }
        byte[] flags = core.csmGetDrawableConstantFlags(model).getByteArray(0, count);
        int[] textures = core.csmGetDrawableTextureIndices(model).getIntArray(0, count);
        int[] vertices = core.csmGetDrawableVertexCounts(model).getIntArray(0, count);
        int[] indices = core.csmGetDrawableIndexCounts(model).getIntArray(0, count);
        int[] masks = core.csmGetDrawableMaskCounts(model).getIntArray(0, count);
        Pointer[] positionData = core.csmGetDrawableVertexPositions(model).getPointerArray(0, count);
        Pointer[] uvData = core.csmGetDrawableVertexUvs(model).getPointerArray(0, count);
        Pointer[] indexData = core.csmGetDrawableIndices(model).getPointerArray(0, count);
        Pointer[] maskData = core.csmGetDrawableMasks(model).getPointerArray(0, count);
        for (int i = 0; i < count; i++) {
            long floatBytes = vertices[i] * 2L * Float.BYTES;
            result[i] = new ArtMesh(textures[i], flags[i],
                    masks[i] == 0 ? new int[0] : maskData[i].getIntArray(0, masks[i]), indices[i],
                    view(indexData[i], indices[i] * (long) Short.BYTES), view(positionData[i], floatBytes),
                    view(uvData[i], floatBytes));
        }
        return result;
    }

    private static ByteBuffer view(Pointer pointer, long bytes) {
        return bytes == 0 ? null : pointer.getByteBuffer(0, bytes);
    }

    public Canvas canvas() {
        return canvas;
    }

    public Map<String, Parameter> parameters() {
        return parameters;
    }

    public int drawableCount() {
        return meshes.length;
    }

    public float parameter(String id) {
        requireOpen();
        return values.getFloat(parameterInfo(id).index() * (long) Float.BYTES);
    }

    public void setParameter(String id, float value) {
        requireOpen();
        Parameter entry = parameterInfo(id);
        values.setFloat(entry.index() * (long) Float.BYTES, clamp(value, entry.minimum(), entry.maximum()));
        dirty = true;
    }

    void setPartIfPresent(String id, float value) {
        requireOpen();
        Integer index = parts.get(id);
        if (index != null) {
            partValues.setFloat(index * (long) Float.BYTES, clamp(value, 0, 1));
            dirty = true;
        }
    }

    private Parameter parameterInfo(String id) {
        Parameter parameter = parameters.get(id);
        if (parameter == null) {
            throw new IllegalArgumentException("Unknown Cubism parameter " + id);
        }
        return parameter;
    }

    private static float clamp(float value, float min, float max) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("Cubism values must be finite");
        }
        return Math.max(min, Math.min(max, value));
    }

    public void reset() {
        requireOpen();
        for (var entry : parameters.values()) {
            values.setFloat(entry.index() * (long) Float.BYTES, entry.defaultValue());
        }
        if (!parts.isEmpty()) {
            partValues.write(0, partDefaults, 0, partDefaults.length);
        }
        dirty = true;
    }

    /** Evaluates pending parameters and returns whether mesh data changed. */
    boolean update() {
        requireOpen();
        if (!dirty) {
            return false;
        }
        core.csmResetDrawableDynamicFlags(model);
        core.csmUpdateModel(model);
        if (meshes.length != 0) {
            int[] orders = core.csmGetRenderOrders(model).getIntArray(0, meshes.length);
            for (int i = 0; i < orders.length; i++) {
                drawingOrder[orders[i]] = i;
            }
            core.csmGetDrawableOpacities(model).read(0, opacity, 0, opacity.length);
            core.csmGetDrawableDynamicFlags(model).read(0, visibility, 0, visibility.length);
            core.csmGetDrawableMultiplyColors(model).read(0, multiply, 0, multiply.length);
            core.csmGetDrawableScreenColors(model).read(0, screen, 0, screen.length);
        }
        dirty = false;
        return true;
    }

    void requireOpen() {
        if (Thread.currentThread() != owner || modelStorage == null) {
            throw new IllegalStateException("Use the open Cubism model on its owning thread");
        }
    }

    @Override
    public void close() {
        if (Thread.currentThread() != owner) {
            throw new IllegalStateException("Close the Cubism model on its owning thread");
        }
        if (modelStorage != null) {
            modelStorage.close();
            modelStorage = null;
        }
        mocStorage.close();
    }
}
