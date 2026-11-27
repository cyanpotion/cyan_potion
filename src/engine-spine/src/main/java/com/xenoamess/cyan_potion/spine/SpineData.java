package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.utils.DataInput;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import com.esotericsoftware.spine.Animation;
import com.esotericsoftware.spine.ConstraintData;
import com.esotericsoftware.spine.SkeletonBinary;
import com.esotericsoftware.spine.SkeletonData;
import com.esotericsoftware.spine.SkeletonJson;
import com.esotericsoftware.spine.Skin;
import com.esotericsoftware.spine.attachments.HasTextureRegion;
import com.esotericsoftware.spine.attachments.VertexAttachment;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;

final class SpineData {
    private SpineData() {
    }

    static SkeletonData read(FileHandle file, TextureAtlas atlas, float scale) {
        if (!Float.isFinite(scale) || scale <= 0) {
            throw new IllegalArgumentException("Spine import scale must be positive and finite");
        }
        String name = file.name().toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".json")) {
                var root = readJson(file);
                var header = root.get("skeleton");
                requireVersion(header == null ? null : header.getString("spine", null), file);

                var reader = new SkeletonJson(indexAtlasRegions(atlas));
                reader.setScale(scale);
                return finishImport(reader.readSkeletonData(root), file);
            }
            if (name.endsWith(".skel") || name.endsWith(".skel.bytes")) {
                return finishImport(readBinary(file, atlas, scale), file);
            }
        } catch (SerializationException failure) {
            String source = file.path();
            String details = failure.getMessage();
            if (details == null || !details.contains(source)) {
                failure.addTrace("Spine export " + source);
            }
            throw failure;
        }
        throw new IllegalArgumentException("Expected a Spine .skel or .json export: " + file);
    }

    private static JsonValue readJson(FileHandle file) {
        Reader source;
        try {
            source = new InputStreamReader(file.read(), StandardCharsets.UTF_8.newDecoder());
        } catch (RuntimeException failure) {
            throw new SerializationException("Error reading file: " + file, failure);
        }

        JsonValue root;
        try (var reader = new PushbackReader(source)) {
            int first = reader.read();
            if (first != -1 && first != '\uFEFF') {
                reader.unread(first);
            }
            root = new JsonReader().parse(reader);
        } catch (IOException | RuntimeException failure) {
            boolean invalidUtf8 = failure instanceof CharacterCodingException
                || failure.getCause() instanceof CharacterCodingException;
            String message = invalidUtf8 ? "Invalid UTF-8 in Spine JSON export " : "Error parsing file: ";
            throw new SerializationException(message + file, failure);
        }
        if (root == null) {
            throw new SerializationException("Empty Spine JSON document in " + file);
        }
        return root;
    }

    private static SkeletonData readBinary(FileHandle file, TextureAtlas atlas, float scale) {
        try (var stream = new BufferedInputStream(file.read())) {
            stream.mark(Integer.MAX_VALUE);
            // The 4.x binary header stores the version string after an eight-byte hash.
            var header = new DataInput(stream);
            header.readLong();
            requireVersion(header.readString(), file);
            stream.reset();
            stream.mark(0); // Stream the body without retaining the decoded bytes behind the mark.

            var reader = new SkeletonBinary(indexAtlasRegions(atlas));
            reader.setScale(scale);
            SkeletonData data = reader.readSkeletonData(stream);
            requireVersion(data.getVersion(), file);
            return data;
        } catch (IOException failure) {
            throw new IllegalArgumentException("Cannot read the Spine binary header in " + file, failure);
        }
    }

    private static TextureAtlas indexAtlasRegions(TextureAtlas atlas) {
        var regions = atlas.getRegions();
        if (regions.isEmpty()) {
            return atlas;
        }
        var firstByName = new HashMap<String, TextureAtlas.AtlasRegion>(regions.size);
        for (var region : regions) {
            firstByName.putIfAbsent(region.name, region);
        }
        // The attachment loader only looks up names. The original atlas owns all textures.
        return new TextureAtlas() {
            @Override
            public AtlasRegion findRegion(String name) {
                return firstByName.get(name);
            }
        };
    }

    private static SkeletonData finishImport(SkeletonData data, FileHandle file) {
        var names = new HashSet<String>();
        String rootName = null;
        for (var bone : data.getBones()) {
            String boneName = bone.getName();
            if (!names.add(boneName)) {
                throw new IllegalArgumentException("Duplicate Spine bone name '" + boneName + "' in " + file);
            }
            requireFiniteBoneSetup(boneName, "x", bone.getX(), file);
            requireFiniteBoneSetup(boneName, "y", bone.getY(), file);
            requireFiniteBoneSetup(boneName, "rotation", bone.getRotation(), file);
            requireFiniteBoneSetup(boneName, "scaleX", bone.getScaleX(), file);
            requireFiniteBoneSetup(boneName, "scaleY", bone.getScaleY(), file);
            requireFiniteBoneSetup(boneName, "shearX", bone.getShearX(), file);
            requireFiniteBoneSetup(boneName, "shearY", bone.getShearY(), file);
            if (bone.getParent() == null) {
                if (rootName != null) {
                    throw new IllegalArgumentException("Multiple Spine root bones '" + rootName
                        + "' and '" + boneName + "' in " + file);
                }
                rootName = boneName;
            }
        }
        if (rootName == null) {
            throw new IllegalArgumentException("Spine export has no root bone in " + file);
        }
        names.clear();
        for (var slot : data.getSlots()) {
            String slotName = slot.getName();
            if (!names.add(slotName)) {
                throw new IllegalArgumentException("Duplicate Spine slot name '" + slotName + "' in " + file);
            }
        }
        names.clear();
        var weightedVertexCounts = new IdentityHashMap<int[], Integer>();
        for (var skin : data.getSkins()) {
            String skinName = skin.getName();
            if (!names.add(skinName)) {
                throw new IllegalArgumentException("Duplicate Spine skin name '" + skinName + "' in " + file);
            }
            requireValidAttachments(skin, data.getBones().size, weightedVertexCounts, file);
        }
        names.clear();
        for (var animation : data.getAnimations()) {
            if (!names.add(animation.getName())) {
                throw new IllegalArgumentException("Duplicate Spine animation name '" + animation.getName() + "' in " + file);
            }
            float duration = animation.getDuration();
            if (!Float.isFinite(duration)) {
                throw new IllegalArgumentException("Spine animation '" + animation.getName()
                    + "' has a nonfinite duration " + duration + " in " + file);
            }
            requireValidKeyframeTimes(animation, file);
        }
        requireConstraintOrders(data, file);
        data.setName(file.nameWithoutExtension());
        return data;
    }

    private static void requireConstraintOrders(SkeletonData data, FileHandle file) {
        var ik = data.getIkConstraints();
        var transforms = data.getTransformConstraints();
        var paths = data.getPathConstraints();
        var physics = data.getPhysicsConstraints();
        var byOrder = new ConstraintData[ik.size + transforms.size + paths.size + physics.size];
        recordConstraintOrders(ik, byOrder, file);
        recordConstraintOrders(transforms, byOrder, file);
        recordConstraintOrders(paths, byOrder, file);
        recordConstraintOrders(physics, byOrder, file);
    }

    private static void recordConstraintOrders(Iterable<? extends ConstraintData> constraints, ConstraintData[] byOrder,
                                               FileHandle file) {
        for (var constraint : constraints) {
            int order = constraint.getOrder();
            if (order < 0 || order >= byOrder.length) {
                throw new IllegalArgumentException("Spine constraint '" + constraint.getName() + "' has execution order "
                    + order + " outside 0.." + (byOrder.length - 1) + " in " + file);
            }
            var previous = byOrder[order];
            if (previous != null) {
                throw new IllegalArgumentException("Spine constraints '" + previous.getName() + "' and '"
                    + constraint.getName() + "' share execution order " + order + " in " + file);
            }
            byOrder[order] = constraint;
        }
    }

    private static void requireValidKeyframeTimes(Animation animation, FileHandle file) {
        for (var timeline : animation.getTimelines()) {
            float[] frames = timeline.getFrames();
            int frameEntries = timeline.getFrameEntries();
            float previousTime = Float.NEGATIVE_INFINITY;
            for (int offset = 0; offset < frames.length; offset += frameEntries) {
                float time = frames[offset];
                if (!Float.isFinite(time)) {
                    throw new IllegalArgumentException("Spine animation '" + animation.getName()
                        + "' has nonfinite " + timeline.getClass().getSimpleName() + " keyframe "
                        + (offset / frameEntries + 1) + " time " + time + " in " + file);
                }
                if (time < previousTime) {
                    int previousFrame = offset / frameEntries;
                    throw new IllegalArgumentException("Spine animation '" + animation.getName()
                        + "' has out-of-order " + timeline.getClass().getSimpleName() + " keyframes "
                        + previousFrame + " and " + (previousFrame + 1)
                        + " (" + previousTime + " > " + time + ") in " + file);
                }
                previousTime = time;
            }
        }
    }

    private static void requireVersion(String version, FileHandle file) {
        if (version == null || !version.startsWith("4.2.")) {
            throw new IllegalArgumentException("Expected a Spine 4.2 export, found " + version + " in " + file);
        }
    }

    private static void requireFiniteBoneSetup(String boneName, String property, float value, FileHandle file) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("Spine bone '" + boneName + "' has nonfinite setup "
                + property + " " + value + " in " + file);
        }
    }

    private static void requireValidAttachments(Skin skin, int boneCount, Map<int[], Integer> weightedVertexCounts,
                                                FileHandle file) {
        for (var entry : skin.getAttachments()) {
            var attachment = entry.getAttachment();
            if (attachment instanceof HasTextureRegion textured) {
                var sequence = textured.getSequence();
                if (sequence != null && (sequence.getRegions().length == 0 || sequence.getSetupIndex() < 0)) {
                    throw new IllegalArgumentException("Spine attachment '" + entry.getName() + "' in skin '"
                        + skin.getName() + "' has invalid sequence setup index " + sequence.getSetupIndex()
                        + " with " + sequence.getRegions().length + " frames at slot " + entry.getSlotIndex()
                        + " in " + file);
                }
            }
            if (!(attachment instanceof VertexAttachment vertex)) {
                continue;
            }
            int[] references = vertex.getBones();
            if (references == null) {
                continue;
            }
            Integer vertexCount = weightedVertexCounts.get(references);
            if (vertexCount == null) {
                vertexCount = countWeightedVertices(references, boneCount, skin, entry, file);
                weightedVertexCounts.put(references, vertexCount);
            }
            int worldCoordinates = vertex.getWorldVerticesLength();
            if (vertexCount * 2L != worldCoordinates) {
                throw new IllegalArgumentException("Spine attachment '" + entry.getName() + "' in skin '"
                    + skin.getName() + "' has " + vertexCount + " weighted vertices for " + worldCoordinates
                    + " declared world coordinates at slot " + entry.getSlotIndex() + " in " + file);
            }
        }
    }

    private static int countWeightedVertices(int[] references, int boneCount, Skin skin, Skin.SkinEntry entry,
                                             FileHandle file) {
        int vertexCount = 0;
        for (int offset = 0; offset < references.length;) {
            int influenceCount = references[offset++];
            if (influenceCount < 0 || influenceCount > references.length - offset) {
                throw new IllegalArgumentException("Spine attachment '" + entry.getName() + "' in skin '"
                    + skin.getName() + "' has invalid weighted vertex influence count " + influenceCount
                    + " at slot " + entry.getSlotIndex() + " in " + file);
            }
            int end = offset + influenceCount;
            while (offset < end) {
                int boneIndex = references[offset++];
                if (boneIndex < 0 || boneIndex >= boneCount) {
                    throw new IllegalArgumentException("Spine attachment '" + entry.getName() + "' in skin '"
                        + skin.getName() + "' references bone index " + boneIndex + " outside 0.." + (boneCount - 1)
                        + " at slot " + entry.getSlotIndex() + " in " + file);
                }
            }
            vertexCount++;
        }
        return vertexCount;
    }
}
