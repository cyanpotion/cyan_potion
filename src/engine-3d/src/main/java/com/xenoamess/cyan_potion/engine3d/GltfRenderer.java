package com.xenoamess.cyan_potion.engine3d;

import com.xenoamess.cyan_potion.base.render.ModelRenderContext;
import de.javagl.jgltf.model.GltfModels;
import de.javagl.jgltf.model.MaterialModel;
import de.javagl.jgltf.model.NodeModel;
import de.javagl.jgltf.model.PbrMaterialModel;
import de.javagl.jgltf.model.SkinModel;
import de.javagl.jgltf.model.TextureModel;
import de.javagl.jgltf.model.impl.DefaultPbrMaterialModel;
import de.javagl.jgltf.model.io.GltfAssetReader;
import de.javagl.jgltf.model.io.v2.GltfAssetV2;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.xenoamess.cyan_potion.base.render.ModelRenderContext.blend;
import static com.xenoamess.cyan_potion.base.render.ModelRenderContext.blendEnabled;
import static com.xenoamess.cyan_potion.base.render.ModelRenderContext.enable;
import static org.lwjgl.opengl.GL33.*;

/** Owns one glTF 2.0 scene and pose in the current engine OpenGL context. */
public final class GltfRenderer implements AutoCloseable {
    private static final int JOINT_UNIT = 5;
    private static final Set<String> REQUIRED_EXTENSIONS = Set.of("KHR_materials_unlit");
    private static final Comparator<Draw> TRANSPARENT_ORDER = Comparator
            .comparingDouble((Draw draw) -> draw.depth).reversed().thenComparingInt(draw -> draw.sourceOrder);

    private final ModelRenderContext context = new ModelRenderContext();
    private final Map<NodeModel, GltfPose> poses = new IdentityHashMap<>();
    private final Map<Integer, GltfPose> meshNodes = new LinkedHashMap<>();
    private final Map<SkinModel, JointPalette> skins = new IdentityHashMap<>();
    private final Map<TextureKey, Integer> textures = new HashMap<>();
    private final Map<String, GltfPose.Clip> clips = new LinkedHashMap<>();
    private final List<Draw> solid = new ArrayList<>();
    private final List<Draw> transparent = new ArrayList<>();
    private final Matrix4f meshTransform = new Matrix4f();
    private final Matrix4f transparentTransform = new Matrix4f();
    private final Vector3f projectedCenter = new Vector3f();
    private GltfMaterial.Uniforms materialUniforms;
    private int program;
    private int white;
    private int revision = 1;
    private int worldLocation;
    private int meshLocation;
    private int projectionLocation;
    private int cameraLocation;
    private int skinnedLocation;
    private boolean closed;

    /** Loads the default scene of a GLB or glTF file. Load again to render with an independent pose. */
    public GltfRenderer(Path path) throws IOException {
        var asset = new GltfAssetReader().read(path);
        if (!(asset instanceof GltfAssetV2 v2)) {
            throw new IOException("Expected glTF 2.0: " + path);
        }
        var required = v2.getGltf().getExtensionsRequired();
        if (required != null && !REQUIRED_EXTENSIONS.containsAll(required)) {
            throw new IOException("Unsupported required glTF extensions in " + path + ": " + required);
        }
        var model = GltfModels.create(v2);
        int defaultScene = Objects.requireNonNullElse(v2.getGltf().getScene(), 0);
        try (var state = context.preserve(JOINT_UNIT + 1)) {
            initProgram();
            for (var node : model.getNodeModels()) {
                pose(node);
            }
            Map<MaterialModel, GltfMaterial> materials = new IdentityHashMap<>();
            for (var node : model.getSceneModels().get(defaultScene).getNodeModels()) {
                loadNode(node, materials, model.getNodeModels());
            }
            int index = 0;
            for (var animation : model.getAnimationModels()) {
                String name = clipName(animation.getName(), index++);
                clips.put(name, GltfPose.Clip.read(animation, poses));
            }
        } catch (IOException | RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private String clipName(String name, int index) {
        if (name != null && !name.isBlank() && !clips.containsKey(name)) {
            return name;
        }
        String generated = "animation-" + index;
        while (clips.containsKey(generated)) {
            generated += "-";
        }
        return generated;
    }

    private void initProgram() {
        program = ModelRenderContext.program(GltfRenderer.class, "gltf.vert", "gltf.frag");
        glUseProgram(program);
        String[] samplers = {"baseTexture", "surfaceTexture", "normalTexture", "aoTexture", "emissiveTexture", "joints"};
        for (int i = 0; i < samplers.length; i++) {
            glUniform1i(glGetUniformLocation(program, samplers[i]), i);
        }
        worldLocation = glGetUniformLocation(program, "worldTransform");
        meshLocation = glGetUniformLocation(program, "meshTransform");
        projectionLocation = glGetUniformLocation(program, "viewProjection");
        cameraLocation = glGetUniformLocation(program, "camera");
        skinnedLocation = glGetUniformLocation(program, "skinned");
        materialUniforms = GltfMaterial.Uniforms.find(program);
        white = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, white);
        try (var stack = MemoryStack.stackPush()) {
            ModelRenderContext.imageStorage(GL_RGBA8, 1, 1, GL_RGBA, stack.bytes((byte) -1, (byte) -1, (byte) -1, (byte) -1));
        }
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    }

    private GltfPose pose(NodeModel source) {
        var cached = poses.get(source);
        if (cached != null) {
            return cached;
        }
        var parent = source.getParent();
        var result = new GltfPose(source, parent == null ? null : pose(parent));
        poses.put(source, result);
        return result;
    }

    private void loadNode(NodeModel node, Map<MaterialModel, GltfMaterial> materials, List<NodeModel> nodes)
            throws IOException {
        if (!node.getMeshModels().isEmpty()) {
            var pose = poses.get(node);
            var skin = node.getSkinModel();
            JointPalette palette = skin == null ? null : skins.computeIfAbsent(skin, value -> new JointPalette(value, poses));
            int jointCount = palette == null ? 0 : palette.joints.size();
            meshNodes.put(nodes.indexOf(node), pose);
            for (var mesh : node.getMeshModels()) {
                for (var primitive : mesh.getMeshPrimitiveModels()) {
                    var source = primitive.getMaterialModel();
                    var material = materials.get(source);
                    if (material == null) {
                        var pbr = source == null ? new DefaultPbrMaterialModel() : (PbrMaterialModel) source;
                        material = new GltfMaterial(pbr, this::uploadTexture);
                        materials.put(source, material);
                    }
                    var geometry = new GltfPrimitive(primitive, material, jointCount);
                    var entry = new Draw(geometry, pose, palette, transparent.size());
                    (material.alphaMode == 2 ? transparent : solid).add(entry);
                }
            }
        }
        for (var child : node.getChildren()) {
            loadNode(child, materials, nodes);
        }
    }

    private int uploadTexture(TextureModel source, boolean srgb) throws IOException {
        if (source == null) {
            return white;
        }
        var key = new TextureKey(source, srgb);
        Integer cached = textures.get(key);
        if (cached != null) {
            return cached;
        }
        var image = source.getImageModel();
        int texture = ModelRenderContext.image(image.getImageData(), srgb,
                Objects.toString(image.getName(), Objects.toString(image.getUri(), "embedded glTF image")));
        textures.put(key, texture);
        int minFilter = Objects.requireNonNullElse(source.getMinFilter(), GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, minFilter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, Objects.requireNonNullElse(source.getMagFilter(), GL_LINEAR));
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, Objects.requireNonNullElse(source.getWrapS(), GL_REPEAT));
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, Objects.requireNonNullElse(source.getWrapT(), GL_REPEAT));
        if (minFilter != GL_NEAREST && minFilter != GL_LINEAR) {
            glGenerateMipmap(GL_TEXTURE_2D);
        }
        return texture;
    }

    public Map<String, Float> animations() {
        Map<String, Float> result = new LinkedHashMap<>();
        clips.forEach((name, clip) -> result.put(name, clip.duration()));
        return result;
    }

    public int primitiveCount() {
        return solid.size() + transparent.size();
    }

    public int jointCount() {
        return skins.values().stream().mapToInt(skin -> skin.joints.size()).sum();
    }

    /** Maps each glTF mesh node index to its number of morph weights. */
    public Map<Integer, Integer> morphTargets() {
        Map<Integer, Integer> result = new LinkedHashMap<>();
        meshNodes.forEach((node, pose) -> result.put(node, pose.weights().length));
        return result;
    }

    public void setMorphWeight(int node, int target, float weight) {
        requireOpen();
        var pose = meshNodes.get(node);
        if (!Float.isFinite(weight) || pose == null || target < 0 || target >= pose.weights().length) {
            throw new IllegalArgumentException("Invalid glTF morph weight or target");
        }
        pose.weights()[target] = weight;
    }

    public void reset() {
        requireOpen();
        poses.values().forEach(GltfPose::reset);
        revision++;
    }

    /** Restores the bind pose, then samples the named clip once at the requested time. */
    public void seek(String name, float seconds) {
        var clip = clips.get(name);
        if (clip == null || !Float.isFinite(seconds)) {
            throw new IllegalArgumentException("Unknown glTF animation or invalid time: " + name);
        }
        reset();
        clip.sample(Math.max(0, Math.min(clip.duration(), seconds)));
    }

    /** Draws to the current viewport and framebuffer. The caller clears and owns depth. */
    public void draw(Matrix4fc viewProjection, Matrix4fc world, Vector3fc camera) {
        requireOpen();
        try (var state = context.preserve(JOINT_UNIT + 1); var stack = MemoryStack.stackPush()) {
            var matrix = stack.mallocFloat(16);
            glUseProgram(program);
            glUniformMatrix4fv(projectionLocation, false, viewProjection.get(matrix));
            glUniformMatrix4fv(worldLocation, false, world.get(matrix));
            glUniform3f(cameraLocation, camera.x(), camera.y(), camera.z());
            glDisable(GL_FRAMEBUFFER_SRGB);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(true);
            glCullFace(GL_BACK);
            blendEnabled(false);
            for (var draw : solid) {
                draw(draw, world, matrix);
            }
            if (!transparent.isEmpty()) {
                if (transparent.size() > 1) {
                    viewProjection.mul(world, transparentTransform);
                    for (var draw : transparent) {
                        draw.depth = depth(draw, transparentTransform);
                    }
                    // Sorting in place keeps storage across frames. Depth ties keep the scene's load order.
                    transparent.sort(TRANSPARENT_ORDER);
                }
                glDepthMask(false);
                blendEnabled(true);
                blend(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
                for (var draw : transparent) {
                    draw(draw, world, matrix);
                }
            }
        }
    }

    private float depth(Draw draw, Matrix4fc transform) {
        draw.pose.evaluate(revision);
        draw.pose.global.transformPosition(draw.primitive.center, projectedCenter);
        return transform.transformProject(projectedCenter).z;
    }

    private void draw(Draw draw, Matrix4fc world, java.nio.FloatBuffer matrix) {
        var primitive = draw.primitive;
        draw.pose.evaluate(revision);
        meshTransform.set(draw.pose.global);
        glUniformMatrix4fv(meshLocation, false, meshTransform.get(matrix));
        glUniform1i(skinnedLocation, primitive.skinned ? 1 : 0);
        if (primitive.skinned) {
            draw.palette.bind(revision);
        }
        float handedness = world.determinant3x3() * (primitive.skinned ? 1 : meshTransform.determinant3x3());
        glFrontFace(handedness < 0 ? GL_CW : GL_CCW);
        enable(GL_CULL_FACE, !primitive.material.doubleSided);
        primitive.material.bind(materialUniforms);
        primitive.draw(draw.pose.weights());
    }

    private void requireOpen() {
        context.requireCurrent();
        if (closed) {
            throw new IllegalStateException("The glTF renderer is closed");
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        context.requireCurrent();
        closed = true;
        solid.forEach(draw -> draw.primitive.close());
        transparent.forEach(draw -> draw.primitive.close());
        skins.values().forEach(JointPalette::close);
        textures.values().forEach(texture -> glDeleteTextures(texture));
        glDeleteTextures(white);
        glDeleteProgram(program);
    }

    private record TextureKey(TextureModel source, boolean srgb) {
    }

    private static final class Draw {
        private final GltfPrimitive primitive;
        private final GltfPose pose;
        private final JointPalette palette;
        private final int sourceOrder;
        private float depth;

        private Draw(GltfPrimitive primitive, GltfPose pose, JointPalette palette, int sourceOrder) {
            this.primitive = primitive;
            this.pose = pose;
            this.palette = palette;
            this.sourceOrder = sourceOrder;
        }
    }

    private static final class JointPalette implements AutoCloseable {
        private final List<GltfPose> joints;
        private final Matrix4f[] inverseBind;
        private final Matrix4f matrix = new Matrix4f();
        private final int texture;
        private final int buffer;
        private int uploaded;

        JointPalette(SkinModel source, Map<NodeModel, GltfPose> poses) {
            joints = source.getJoints().stream().map(poses::get).toList();
            if (joints.size() * 4L > glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE)) {
                throw new IllegalArgumentException("The GPU texture buffer cannot hold the glTF skin palette");
            }
            inverseBind = new Matrix4f[joints.size()];
            var accessor = source.getInverseBindMatrices();
            float[] matrices = accessor == null ? null : GltfAccess.floats(accessor);
            for (int i = 0; i < inverseBind.length; i++) {
                inverseBind[i] = matrices == null ? new Matrix4f() : new Matrix4f().set(matrices, i * 16);
            }
            texture = glGenTextures();
            buffer = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, joints.size() * 16L * Float.BYTES, GL_DYNAMIC_DRAW);
            glBindTexture(GL_TEXTURE_BUFFER, texture);
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, buffer);
        }

        void bind(int revision) {
            glActiveTexture(GL_TEXTURE0 + JOINT_UNIT);
            glBindTexture(GL_TEXTURE_BUFFER, texture);
            if (revision != uploaded) {
                var values = MemoryUtil.memAllocFloat(joints.size() * 16);
                try {
                    for (int i = 0; i < joints.size(); i++) {
                        var joint = joints.get(i);
                        joint.evaluate(revision);
                        joint.global.mul(inverseBind[i], matrix).get(i * 16, values);
                    }
                    glBindBuffer(GL_ARRAY_BUFFER, buffer);
                    glBufferSubData(GL_ARRAY_BUFFER, 0, values);
                    uploaded = revision;
                } finally {
                    MemoryUtil.memFree(values);
                }
            }
        }

        @Override
        public void close() {
            glDeleteTextures(texture);
            glDeleteBuffers(buffer);
        }
    }
}
