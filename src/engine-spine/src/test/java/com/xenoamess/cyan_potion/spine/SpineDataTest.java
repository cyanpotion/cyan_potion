package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.DataOutput;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.SerializationException;
import com.esotericsoftware.spine.AnimationState;
import com.esotericsoftware.spine.Event;
import com.esotericsoftware.spine.SkeletonData;
import com.esotericsoftware.spine.attachments.BoundingBoxAttachment;
import com.esotericsoftware.spine.attachments.RegionAttachment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpineDataTest {
    @TempDir
    Path directory;

    @Test
    void reportsAnIncompatibleJsonVersionBeforeResolvingAttachments() throws IOException {
        Path export = directory.resolve("unsupported.json");
        writeJsonWithMissingRegion(export, "4.3.26");

        assertVersionFailure(export, "4.3.26");
    }

    @Test
    void reportsAnIncompatibleBinaryVersionBeforeDecodingItsBody() throws IOException {
        Path export = directory.resolve("older.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinaryHeader(output, "4.1.24");
        }

        assertVersionFailure(export, "4.1.24");
    }

    @Test
    void reportsTheJsonPathAlongsideTheMissingAtlasRegion() throws IOException {
        Path export = directory.resolve("character-with-no-atlas-region.json");
        writeJsonWithMissingRegion(export, "4.2.43");

        var failure = assertThrows(SerializationException.class, () -> read(export));
        var cause = assertInstanceOf(RuntimeException.class, failure.getCause());
        assertTrue(cause.getMessage().contains("Region not found in atlas"), cause::getMessage);
        assertSourcePath(failure, export);
    }

    @Test
    void importsTheFirstMatchingAtlasRegionForAttachmentsAndSequenceFrames() throws IOException {
        Path export = Files.writeString(directory.resolve("region-sequence.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "slots": [{"name": "body", "bone": "root"}, {"name": "effect", "bone": "root", "attachment": "pulse"}],
              "skins": [{"name": "default", "attachments": {
                "body": {"body": {"width": 8, "height": 8}},
                "effect": {"pulse": {"width": 8, "height": 8,
                  "sequence": {"count": 2, "start": 1, "digits": 2, "setup": 5}}}
              }}]
            }
            """);
        var texture = headlessAtlasTexture();
        var atlas = new TextureAtlas();
        var body = atlas.addRegion("body", texture, 0, 0, 8, 8);
        atlas.addRegion("body", texture, 8, 0, 8, 8);
        var firstFrame = atlas.addRegion("pulse01", texture, 0, 8, 8, 8);
        atlas.addRegion("pulse01", texture, 8, 8, 8, 8);
        var secondFrame = atlas.addRegion("pulse02", texture, 0, 16, 8, 8);

        var data = SpineData.read(new FileHandle(export.toFile()), atlas, 1);
        var skin = data.getDefaultSkin();
        var bodyAttachment = assertInstanceOf(RegionAttachment.class, skin.getAttachment(0, "body"));
        var sequenceAttachment = assertInstanceOf(RegionAttachment.class, skin.getAttachment(1, "pulse"));
        assertSame(body, bodyAttachment.getRegion());
        assertArrayEquals(new Object[]{firstFrame, secondFrame}, sequenceAttachment.getSequence().getRegions());
        new SpinePlayback(data).skeleton().getBounds(new Vector2(), new Vector2(), new FloatArray());
        assertSame(secondFrame, sequenceAttachment.getRegion());
    }

    @Test
    void rejectsJsonSequencesWithNegativeSetupIndices() throws IOException {
        Path export = Files.writeString(directory.resolve("negative-sequence-setup.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "slots": [{"name": "effect", "bone": "root", "attachment": "pulse"}],
              "skins": [{"name": "default", "attachments": {
                "effect": {"pulse": {"width": 8, "height": 8, "sequence": {"count": 1, "setup": -1}}}
              }}]
            }
            """);
        var atlas = new TextureAtlas();
        atlas.addRegion("pulse1", headlessAtlasTexture(), 0, 0, 8, 8);

        assertInvalidSequenceSetup(export, atlas, -1, 1);
    }

    @Test
    void rejectsBinarySequencesWithNoFrames() throws IOException {
        Path export = directory.resolve("empty-sequence.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output, "pulse");
            output.writeInt(1, true); // Bone count.
            writeBinaryBone(output, "root", -1, 0);
            output.writeInt(1, true); // Slot count.
            writeBinarySlot(output, "effect", 0);
            for (int section = 0; section < 4; section++) {
                output.writeInt(0, true); // No IK, transform, path or physics constraints.
            }
            output.writeInt(1, true); // One default-skin slot.
            output.writeInt(0, true); // Slot index.
            output.writeInt(1, true); // One attachment.
            output.writeInt(1, true); // Shared name index plus one.
            output.writeByte(0x40); // Region attachment with a sequence.
            output.writeInt(0, true); // Frame count.
            output.writeInt(1, true); // First atlas frame number.
            output.writeInt(0, true); // Number of padded digits.
            output.writeInt(0, true); // Setup index.
            for (float value : new float[]{0, 0, 1, 1, 8, 8}) {
                output.writeFloat(value); // X, Y, X scale, Y scale, width, height.
            }
            output.writeInt(0, true); // No other skins.
            output.writeInt(0, true); // No events.
            output.writeInt(0, true); // No animations.
        }

        assertInvalidSequenceSetup(export, new TextureAtlas(), 0, 0);
    }

    private static Texture headlessAtlasTexture() {
        return new Texture(GL20.GL_TEXTURE_2D, 0, new PixmapTextureData(null, Pixmap.Format.RGBA8888, false, false)) {
            @Override public void load(TextureData data) { }
            @Override public int getWidth() { return 32; }
            @Override public int getHeight() { return 32; }
        };
    }

    private static void assertInvalidSequenceSetup(Path export, TextureAtlas atlas, int setup, int count) {
        var failure = assertThrows(IllegalArgumentException.class,
            () -> SpineData.read(new FileHandle(export.toFile()), atlas, 1));
        assertTrue(failure.getMessage().contains("Spine attachment 'pulse' in skin 'default' has invalid sequence setup index "
            + setup + " with " + count + " frames at slot 0"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    @Test
    void reportsTheBinaryPathAlongsideATruncatedBody() throws IOException {
        Path export = directory.resolve("incomplete-character.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinaryHeader(output, "4.2.43");
        }

        var failure = assertThrows(SerializationException.class, () -> read(export));
        assertInstanceOf(EOFException.class, failure.getCause());
        assertSourcePath(failure, export);
    }

    @Test
    void importsUtf8JsonWithAByteOrderMark() throws IOException {
        String boneName = "root-\uFEFF\uD83C\uDF1F";
        Path export = Files.writeString(directory.resolve("marked.json"), "\uFEFF" + """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "%s", "x": 4}]
            }
            """.formatted(boneName));
        var file = new CountingFileHandle(export);

        SkeletonData data = SpineData.read(file, new TextureAtlas(), 2);

        assertEquals("marked", data.getName());
        assertEquals(8, data.findBone(boneName).getX());
        assertEquals(1, file.opens);
    }

    @Test
    void reportsTheSourceOfAnEmptyJsonDocument() throws IOException {
        Path export = Files.writeString(directory.resolve("empty.json"), "\uFEFF");

        var failure = assertThrows(SerializationException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Empty Spine JSON document"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    @Test
    void reportsTheSourceOfMalformedJsonWithAByteOrderMark() throws IOException {
        Path export = Files.writeString(directory.resolve("bad.json"), "\uFEFF{]");

        var failure = assertThrows(SerializationException.class, () -> read(export));
        assertInstanceOf(SerializationException.class, failure.getCause());
        assertSourcePath(failure, export);
    }

    @Test
    void reportsInvalidUtf8InsteadOfReplacingCharactersInAnimationNames() throws IOException {
        Path export = Files.writeString(directory.resolve("invalid-utf8.json"),
            jsonWithNamedAnimation("caf\u00e9"), StandardCharsets.ISO_8859_1);

        var failure = assertThrows(SerializationException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Invalid UTF-8 in Spine JSON export"), failure::getMessage);
        assertSourcePath(failure, export);
        Throwable decodingFailure = failure.getCause();
        if (decodingFailure instanceof SerializationException) {
            decodingFailure = decodingFailure.getCause();
        }
        assertInstanceOf(MalformedInputException.class, decodingFailure);
    }

    @Test
    void playsAnAnimationWithValidUtf8IncludingTheReplacementCharacter() throws IOException {
        String animationName = "caf\u00e9\uFFFD";
        Path export = Files.writeString(directory.resolve("utf8.json"),
            jsonWithNamedAnimation(animationName), StandardCharsets.UTF_8);

        var playback = new SpinePlayback(read(export));
        playback.play(animationName, false);

        assertEquals(10, playback.skeleton().getRootBone().getWorldX(), 0.001f);
    }

    @Test
    void rejectsDuplicateJsonBoneNames() throws IOException {
        Path export = Files.writeString(directory.resolve("duplicate-bones.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}, {"name": "hand", "parent": "root", "x": 10},
                        {"name": "hand", "parent": "root", "x": 20}],
              "slots": [{"name": "weapon", "bone": "hand"}]
            }
            """);

        assertDuplicateBoneFailure(export);
    }

    @Test
    void rejectsDuplicateBinaryBoneNames() throws IOException {
        Path export = directory.resolve("duplicate-bones.skel");
        writeBinarySkeleton(export, "hand");

        assertDuplicateBoneFailure(export);
    }

    @Test
    void rejectsDuplicateJsonSlotNames() throws IOException {
        Path export = Files.writeString(directory.resolve("duplicate-slots.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}, {"name": "left", "parent": "root"}, {"name": "right", "parent": "root"}],
              "slots": [{"name": "weapon", "bone": "left", "attachment": "marker"},
                        {"name": "weapon", "bone": "right", "attachment": "marker"}],
              "skins": [{"name": "default", "attachments": {"weapon": {"marker": {
                "type": "boundingbox", "vertexCount": 3, "vertices": [0, 0, 1, 0, 0, 1]
              }}}}]
            }
            """);

        assertDuplicateSlotFailure(export);
    }

    @Test
    void rejectsDuplicateBinarySlotNames() throws IOException {
        Path export = directory.resolve("duplicate-slots.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output);
            output.writeInt(3, true); // Bone count.
            writeBinaryBone(output, "root", -1, 0);
            writeBinaryBone(output, "left", 0, 0);
            writeBinaryBone(output, "right", 0, 0);
            output.writeInt(2, true); // Slot count.
            writeBinarySlot(output, "weapon", 1);
            writeBinarySlot(output, "weapon", 2);
            // Empty IK/transform/path/physics constraints, skins, events and animations.
            for (int section = 0; section < 8; section++) {
                output.writeInt(0, true);
            }
        }

        assertDuplicateSlotFailure(export);
    }

    @Test
    void resolvesSlotsByExactNameWhenTheirAttachmentsShareAName() throws IOException {
        Path export = Files.writeString(directory.resolve("unique-slots.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "weapon"}, {"name": "right", "parent": "weapon"}],
              "slots": [{"name": "weapon", "bone": "weapon", "attachment": "marker"},
                        {"name": "Weapon", "bone": "right", "attachment": "marker"}],
              "skins": [{"name": "default", "attachments": {
                "weapon": {"marker": {"type": "boundingbox", "vertexCount": 3, "vertices": [0, 0, 1, 0, 0, 1]}},
                "Weapon": {"marker": {"type": "boundingbox", "vertexCount": 3, "vertices": [0, 0, 2, 0, 0, 2]}}
              }}]
            }
            """);
        var skeleton = new SpinePlayback(read(export)).skeleton();
        var left = skeleton.findSlot("weapon");
        var right = skeleton.findSlot("Weapon");
        var leftAttachment = assertInstanceOf(BoundingBoxAttachment.class, left.getAttachment());
        var rightAttachment = assertInstanceOf(BoundingBoxAttachment.class, right.getAttachment());
        assertNotSame(leftAttachment, rightAttachment);

        skeleton.setAttachment("Weapon", null);

        assertSame(leftAttachment, left.getAttachment());
        assertNull(right.getAttachment());
    }

    @Test
    void rejectsDuplicateJsonAnimationNames() throws IOException {
        Path export = directory.resolve("duplicate-animations.json");
        writeJsonAnimationPair(export, "walk");

        assertDuplicateAnimationFailure(export);
    }

    @Test
    void rejectsDuplicateBinaryAnimationNames() throws IOException {
        Path export = directory.resolve("duplicate-animations.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output);
            output.writeInt(1, true); // Bone count.
            writeBinaryBone(output, "root", -1, 0);
            // Empty slots, constraints, default and named skins, and event definitions.
            for (int section = 0; section < 8; section++) {
                output.writeInt(0, true);
            }
            output.writeInt(2, true); // Animations.
            for (int animation = 0; animation < 2; animation++) {
                output.writeString("walk");
                // Empty timeline capacity and each of the nine timeline sections.
                for (int section = 0; section < 10; section++) {
                    output.writeInt(0, true);
                }
            }
        }

        assertDuplicateAnimationFailure(export);
    }

    @Test
    void playsAnimationsWithDifferentCaseIndependently() throws IOException {
        Path export = directory.resolve("case-distinct-animations.json");
        writeJsonAnimationPair(export, "Walk");
        var playback = new SpinePlayback(read(export));

        playback.play("walk", false);
        assertEquals(10, playback.skeleton().getRootBone().getWorldX(), 0.001f);
        playback.play("Walk", false);
        assertEquals(20, playback.skeleton().getRootBone().getWorldX(), 0.001f);
    }

    private static void writeJsonAnimationPair(Path export, String secondName) throws IOException {
        Files.writeString(export, """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "animations": {
                "walk": {"bones": {"root": {"translate": [{"x": 5}]}}},
                "%s": {"bones": {"root": {"translate": [{"x": 10}]}}}
              }
            }
            """.formatted(secondName));
    }

    private static void assertDuplicateAnimationFailure(Path export) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Duplicate Spine animation name 'walk'"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    @Test
    void rejectsDuplicateDefaultSkinsInJson() throws IOException {
        Path export = directory.resolve("duplicate-default.json");
        writeJsonSkins(export, "default");

        assertDuplicateSkinFailure(export, "default");
    }

    @Test
    void rejectsDuplicateNamedSkinsInBinary() throws IOException {
        Path export = directory.resolve("duplicate-named-skins.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output);
            output.writeInt(1, true); // Bone count.
            writeBinaryBone(output, "root", -1, 0);
            // Empty slots, IK/transform/path/physics constraints and default skin.
            for (int section = 0; section < 6; section++) {
                output.writeInt(0, true);
            }
            output.writeInt(2, true); // Named skin count.
            writeEmptyBinarySkin(output, "alternate");
            writeEmptyBinarySkin(output, "alternate");
            output.writeInt(0, true); // No event definitions.
            output.writeInt(0, true); // No animations.
        }

        assertDuplicateSkinFailure(export, "alternate");
    }

    @Test
    void keepsImplicitAndExplicitDefaultSkinAttachmentsConsistent() throws IOException {
        Path export = directory.resolve("unique-skins.json");
        writeJsonSkins(export, "Default");
        var data = read(export);
        var skeleton = new SpinePlayback(data).skeleton();
        var slot = skeleton.findSlot("hitbox");
        var implicit = assertInstanceOf(BoundingBoxAttachment.class, slot.getAttachment());
        assertEquals(2, implicit.getVertices()[2]);
        assertSame(data.getDefaultSkin(), data.findSkin("default"));

        skeleton.setSkin("default");
        skeleton.setSlotsToSetupPose();
        assertSame(implicit, slot.getAttachment());

        skeleton.setSkin("Default");
        skeleton.setSlotsToSetupPose();
        var alternate = assertInstanceOf(BoundingBoxAttachment.class, slot.getAttachment());
        assertEquals(4, alternate.getVertices()[2]);
    }

    @Test
    void rejectsMissingBoneReferencesInWeightedJsonAttachments() {
        assertAll(
            () -> assertInvalidJsonWeightBone(-1),
            () -> assertInvalidJsonWeightBone(1));
    }

    @Test
    void rejectsMissingBoneReferencesInWeightedBinaryAttachments() throws IOException {
        Path export = directory.resolve("invalid-weighted-box.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output, "marker");
            output.writeInt(1, true); // Bone count.
            writeBinaryBone(output, "root", -1, 0);
            output.writeInt(1, true); // Slot count.
            writeBinarySlot(output, "collision", 0);
            // Empty IK/transform/path/physics constraints.
            for (int section = 0; section < 4; section++) {
                output.writeInt(0, true);
            }
            output.writeInt(1, true); // One default-skin slot.
            output.writeInt(0, true); // Slot index.
            output.writeInt(1, true); // One attachment.
            output.writeInt(1, true); // Shared name index plus one.
            output.writeByte(0x11); // Weighted bounding box.
            output.writeInt(3, true); // Three vertices.
            for (int vertex = 0; vertex < 3; vertex++) {
                output.writeInt(1, true); // One bone per vertex.
                output.writeInt(vertex == 0 ? 1 : 0, true);
                output.writeFloat(vertex == 1 ? 1 : 0);
                output.writeFloat(vertex == 2 ? 1 : 0);
                output.writeFloat(1); // Weight.
            }
            output.writeInt(0, true); // No named skins.
            output.writeInt(0, true); // No events.
            output.writeInt(0, true); // No animations.
        }

        assertInvalidWeightBone(export, 1);
    }

    @Test
    void computesWorldVerticesForAnAttachmentWithMultipleBoneWeights() throws IOException {
        Path export = Files.writeString(directory.resolve("weighted-box.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root", "x": 2}, {"name": "child", "parent": "root", "x": 4}],
              "slots": [{"name": "collision", "bone": "root", "attachment": "marker"}],
              "skins": [{"name": "default", "attachments": {"collision": {"marker": {
                "type": "boundingbox", "vertexCount": 3,
                "vertices": [2, 0, 0, 0, 0.25, 1, 0, 0, 0.75, 1, 0, 1, 0, 1, 1, 1, 0, 1, 1]
              }}}}]
            }
            """);
        var slot = new SpinePlayback(read(export)).skeleton().findSlot("collision");
        var box = assertInstanceOf(BoundingBoxAttachment.class, slot.getAttachment());
        float[] vertices = new float[box.getWorldVerticesLength()];

        box.computeWorldVertices(slot, 0, vertices.length, vertices, 0, 2);

        assertArrayEquals(new float[]{10, 0, 6, 0, 12, 2}, vertices, 0.001f);
    }

    @Test
    void rejectsJsonMeshesWithTheWrongNumberOfWeightedVertices() throws IOException {
        var atlas = new TextureAtlas();
        atlas.addRegion("face", headlessAtlasTexture(), 0, 0, 8, 4);
        var weights = List.of("1, 0, 0, 0, 1", "1, 0, 8, 0, 1", "1, 0, 8, 4, 1", "1, 0, 0, 4, 1", "1, 0, 4, 2, 1");
        for (int count : new int[]{3, 5}) {
            Path export = Files.writeString(directory.resolve("mesh-" + count + "-vertices.json"), """
                {
                  "skeleton": {"spine": "4.2.43"},
                  "bones": [{"name": "root"}],
                  "slots": [{"name": "head", "bone": "root", "attachment": "face"}],
                  "skins": [{"name": "default", "attachments": {
                    "head": {"face": {"type": "mesh", "uvs": [0, 0, 1, 0, 1, 1, 0, 1], "hull": 4,
                      "triangles": [0, 1, 2, 2, 3, 0], "vertices": [%s]}}
                  }}]
                }
                """.formatted(String.join(", ", weights.subList(0, count))));

            var failure = assertThrows(IllegalArgumentException.class,
                () -> SpineData.read(new FileHandle(export.toFile()), atlas, 1));
            assertTrue(failure.getMessage().contains("Spine attachment 'face' in skin 'default' has " + count
                + " weighted vertices for 8 declared world coordinates at slot 0"), failure::getMessage);
            assertSourcePath(failure, export);
        }
    }

    @Test
    void rejectsJsonWithoutARootBone() throws IOException {
        Path export = Files.writeString(directory.resolve("missing-root.json"), """
            {"skeleton": {"spine": "4.2.43"}, "bones": []}
            """);

        assertMissingRootFailure(export);
    }

    @Test
    void rejectsBinaryWithoutARootBone() throws IOException {
        Path export = directory.resolve("missing-root.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output);
            output.writeInt(0, true); // Bone count.
            writeEmptyBinarySections(output);
        }

        assertMissingRootFailure(export);
    }

    @Test
    void rejectsJsonWithMultipleRootBones() throws IOException {
        Path export = Files.writeString(directory.resolve("two-roots.json"), """
            {"skeleton": {"spine": "4.2.43"}, "bones": [{"name": "hips"}, {"name": "hand"}]}
            """);

        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Multiple Spine root bones 'hips' and 'hand'"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    @Test
    void rejectsJsonAnimationDurationThatOverflowsFloat() throws IOException {
        Path export = directory.resolve("overflowing-animation.json");
        writeJsonWithAnimation(export, "1e40");

        assertDurationFailure(export, Float.POSITIVE_INFINITY);
    }

    @Test
    void rejectsJsonAnimationDurationThatIsNaN() throws IOException {
        Path export = directory.resolve("nan-animation.json");
        writeJsonWithAnimation(export, "NaN");

        assertDurationFailure(export, Float.NaN);
    }

    @Test
    void rejectsNonfiniteBinaryAnimationDuration() throws IOException {
        Path export = directory.resolve("overflowing-animation.skel");
        writeBinaryTranslation(export, 0, Float.POSITIVE_INFINITY);

        assertDurationFailure(export, Float.POSITIVE_INFINITY);
    }

    @Test
    void rejectsJsonNaNKeyframeBeforeAFiniteEndTime() throws IOException {
        Path export = directory.resolve("nan-keyframe.json");
        writeJsonWithKeyframeTimes(export, "0", "NaN");

        assertNonfiniteKeyframeTime(export, 2, Float.NaN);
    }

    @Test
    void rejectsJsonFirstKeyframeThatOverflowsToNegativeInfinity() throws IOException {
        Path export = directory.resolve("infinite-first-keyframe.json");
        writeJsonWithKeyframeTimes(export, "-1e40", "0.5");

        assertNonfiniteKeyframeTime(export, 1, Float.NEGATIVE_INFINITY);
    }

    @Test
    void rejectsBinaryNaNKeyframeBeforeAFiniteEndTime() throws IOException {
        Path export = directory.resolve("nan-keyframe.skel");
        writeBinaryTranslation(export, 0, Float.NaN, 1);

        assertNonfiniteKeyframeTime(export, 2, Float.NaN);
    }

    @Test
    void rejectsOutOfOrderJsonAnimationKeyframes() throws IOException {
        Path export = Files.writeString(directory.resolve("out-of-order.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "animations": {"slide": {"bones": {"root": {"translate": [
                {"x": 0}, {"time": 0.75, "x": 50}, {"time": 0.25, "x": 100}, {"time": 1, "x": 10}
              ]}}}}
            }
            """);

        assertFrameOrderFailure(export);
    }

    @Test
    void rejectsOutOfOrderBinaryAnimationKeyframes() throws IOException {
        Path export = directory.resolve("out-of-order.skel");
        writeBinaryTranslation(export, 0, 0.75f, 0.25f, 1);

        assertFrameOrderFailure(export);
    }

    @Test
    void preservesOrderedPosesAndEventsAtTheSameTime() throws IOException {
        Path export = Files.writeString(directory.resolve("ordered.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "events": {"one": {}, "two": {}},
              "animations": {"slide": {
                "bones": {"root": {"translate": [
                  {"x": 0}, {"time": 0.25, "x": 100}, {"time": 0.75, "x": 50}, {"time": 1, "x": 10}
                ]}},
                "events": [{"time": 0.25, "name": "one"}, {"time": 0.25, "name": "two"}]
              }}
            }
            """);
        var playback = new SpinePlayback(SpineData.read(new FileHandle(export.toFile()), new TextureAtlas(), 1));
        var events = new ArrayList<String>();
        playback.animationState().addListener(new AnimationState.AnimationStateAdapter() {
            @Override
            public void event(AnimationState.TrackEntry entry, Event event) {
                events.add(event.getData().getName());
            }
        });

        playback.play("slide", false);
        playback.update(0.25f);
        assertEquals(100, playback.skeleton().getRootBone().getWorldX(), 0.001f);
        assertEquals(List.of("one", "two"), events);
    }

    private static void writeBinaryTranslation(Path export, float... frameTimes) throws IOException {
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output);
            output.writeInt(1, true); // Bone count.
            writeBinaryBone(output, "root", -1, 0);
            // Empty slots, IK/transform/path/physics constraints, skins and event definitions.
            for (int section = 0; section < 8; section++) {
                output.writeInt(0, true);
            }
            output.writeInt(1, true); // One animation.
            output.writeString("slide");
            output.writeInt(1, true); // One timeline.
            output.writeInt(0, true); // No slot timelines.
            output.writeInt(1, true); // One bone with a timeline.
            output.writeInt(0, true); // Root index.
            output.writeInt(1, true); // One timeline on the root.
            output.writeByte(1); // Translate timeline.
            output.writeInt(frameTimes.length, true);
            output.writeInt(0, true); // No Bezier control points.
            for (int frame = 0; frame < frameTimes.length; frame++) {
                output.writeFloat(frameTimes[frame]);
                output.writeFloat(5 + 5 * frame); // X.
                output.writeFloat(0); // Y.
                if (frame > 0) {
                    output.writeByte(0); // Linear interpolation from the previous keyframe.
                }
            }
            // Empty constraint, attachment, draw order and event timelines.
            for (int section = 0; section < 7; section++) {
                output.writeInt(0, true);
            }
        }
    }

    @Test
    void rejectsJsonBoneTranslationOverflowAfterApplyingImportScale() throws IOException {
        Path export = Files.writeString(directory.resolve("overflowing-translation.json"), """
            {"skeleton": {"spine": "4.2.43"}, "bones": [{"name": "root", "x": 4}]}
            """);

        assertNonfiniteBoneSetupFailure(export, Float.MAX_VALUE, "x");
    }

    @Test
    void rejectsJsonBoneRotationOutsideTheFloatRange() throws IOException {
        Path export = Files.writeString(directory.resolve("overflowing-rotation.json"), """
            {"skeleton": {"spine": "4.2.43"}, "bones": [{"name": "root", "rotation": 1e40}]}
            """);

        assertNonfiniteBoneSetupFailure(export, 1, "rotation");
    }

    @Test
    void rejectsNonfiniteBinaryBoneTranslation() throws IOException {
        Path export = directory.resolve("nonfinite-translation.skel");
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output);
            output.writeInt(1, true); // Bone count.
            writeBinaryBone(output, "root", -1, Float.POSITIVE_INFINITY);
            writeEmptyBinarySections(output);
        }

        assertNonfiniteBoneSetupFailure(export, 1, "x");
    }

    @Test
    void preservesFiniteMirroringInTheSetupPose() throws IOException {
        Path export = Files.writeString(directory.resolve("mirrored-setup.json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root", "x": 4, "scaleX": -1},
                        {"name": "child", "parent": "root", "x": 1}]
            }
            """);
        var skeleton = new SpinePlayback(read(export)).skeleton();

        assertEquals(8, skeleton.getRootBone().getWorldX(), 0.001f);
        assertEquals(6, skeleton.findBone("child").getWorldX(), 0.001f);
    }

    @Test
    void preservesTheNamesAndScaledBonesForSupportedExports() throws IOException {
        Path json = Files.writeString(directory.resolve("example.JSON"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "hips", "x": 4}, {"name": "hand", "parent": "hips", "x": 10},
                        {"name": "Hand", "parent": "hips", "x": 20}]
            }
            """);
        Path binary = directory.resolve("example.skel.bytes");
        writeBinarySkeleton(binary, "Hand");

        assertSupportedExport(read(json), "example");
        var binaryFile = new CountingFileHandle(binary);
        assertSupportedExport(SpineData.read(binaryFile, new TextureAtlas(), 2), "example.skel");
        assertEquals(1, binaryFile.opens);
    }

    @Test
    void rejectsConstraintOrderCollisionsAcrossTypes() throws IOException {
        Path export = directory.resolve("duplicate-constraint-order.json");
        writeJsonWithConstraintOrders(export, 0, 0);

        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Spine constraints 'aim' and 'sway' share execution order 0"),
            failure::getMessage);
        assertSourcePath(failure, export);
    }

    @Test
    void rejectsOutOfRangeConstraintOrders() {
        assertAll(
            () -> assertInvalidConstraintOrder(-1),
            () -> assertInvalidConstraintOrder(2));
    }

    @Test
    void preservesValidExecutionOrdersAcrossConstraintTypes() throws IOException {
        Path export = directory.resolve("mixed-constraint-order.json");
        writeJsonWithConstraintOrders(export, 1, 0);
        var data = read(export);
        assertEquals(1, data.getIkConstraints().first().getOrder());
        assertEquals(0, data.getPhysicsConstraints().first().getOrder());
        var playback = new SpinePlayback(data);
        var skeleton = playback.skeleton();

        playback.update(1f / 30);

        assertTrue(skeleton.getIkConstraints().first().isActive());
        assertTrue(skeleton.getPhysicsConstraints().first().isActive());
        assertNotEquals(0f, skeleton.findBone("left").getWorldRotationX());
        assertNotEquals(0f, skeleton.findBone("right").getWorldRotationX());
    }

    private static void writeBinarySkeleton(Path export, String secondHandName) throws IOException {
        try (var output = new DataOutput(Files.newOutputStream(export))) {
            writeBinarySkeletonHeader(output);
            output.writeInt(3, true); // Bone count.
            writeBinaryBone(output, "hips", -1, 4);
            writeBinaryBone(output, "hand", 0, 10);
            writeBinaryBone(output, secondHandName, 0, 20);
            writeEmptyBinarySections(output);
        }
    }

    private static void writeBinarySkeletonHeader(DataOutput output, String... sharedStrings) throws IOException {
        writeBinaryHeader(output, "4.2.43");
        for (float value : new float[]{0, 0, 0, 0, 100}) {
            output.writeFloat(value);
        }
        output.writeBoolean(false); // No editor-only fields.
        output.writeInt(sharedStrings.length, true);
        for (String sharedString : sharedStrings) {
            output.writeString(sharedString);
        }
    }

    private static void writeEmptyBinarySections(DataOutput output) throws IOException {
        // Empty slots, IK/transform/path/physics constraints, skins, events and animations.
        for (int section = 0; section < 9; section++) {
            output.writeInt(0, true);
        }
    }

    private static void writeBinaryBone(DataOutput output, String name, int parent, float x) throws IOException {
        output.writeString(name);
        if (parent >= 0) {
            output.writeInt(parent, true);
        }
        for (float value : new float[]{0, x, 0, 1, 1, 0, 0, 0}) {
            output.writeFloat(value);
        }
        output.writeByte(0); // Normal inheritance.
        output.writeBoolean(false); // The bone does not require a skin.
    }

    private static void writeBinarySlot(DataOutput output, String name, int boneIndex) throws IOException {
        output.writeString(name);
        output.writeInt(boneIndex, true);
        output.writeInt(0xffffffff); // White setup color.
        output.writeInt(-1); // No dark tint.
        output.writeInt(0, true); // No setup attachment.
        output.writeInt(0, true); // Normal blending.
    }

    private static void writeEmptyBinarySkin(DataOutput output, String name) throws IOException {
        output.writeString(name);
        // Empty bones, IK/transform/path/physics constraints and slots in this skin.
        for (int section = 0; section < 6; section++) {
            output.writeInt(0, true);
        }
    }

    private static void writeBinaryHeader(DataOutput output, String version) throws IOException {
        output.writeLong(0); // No hash.
        output.writeString(version);
    }

    private static void writeJsonWithMissingRegion(Path export, String version) throws IOException {
        Files.writeString(export, """
            {
              "skeleton": {"spine": "%s"},
              "bones": [{"name": "root"}],
              "slots": [{"name": "face", "bone": "root", "attachment": "head"}],
              "skins": [{"name": "default", "attachments": {"face": {"head": {
                "path": "head", "width": 8, "height": 8
              }}}}]
            }
            """.formatted(version));
    }

    private static String jsonWithNamedAnimation(String animationName) {
        return """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "animations": {"%s": {"bones": {"root": {"translate": [{"x": 5}]}}}}
            }
            """.formatted(animationName);
    }

    private static void writeJsonSkins(Path export, String secondSkinName) throws IOException {
        Files.writeString(export, """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "slots": [{"name": "hitbox", "bone": "root", "attachment": "bounds"}],
              "skins": [
                {"name": "default", "attachments": {"hitbox": {"bounds": {
                  "type": "boundingbox", "vertexCount": 3, "vertices": [0, 0, 1, 0, 0, 1]
                }}}},
                {"name": "%s", "attachments": {"hitbox": {"bounds": {
                  "type": "boundingbox", "vertexCount": 3, "vertices": [0, 0, 2, 0, 0, 2]
                }}}}
              ]
            }
            """.formatted(secondSkinName));
    }

    private static void writeJsonWithAnimation(Path export, String endTime) throws IOException {
        Files.writeString(export, """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "animations": {"slide": {"bones": {"root": {
                "translate": [{"x": 5}, {"time": %s, "x": 10}]
              }}}}
            }
            """.formatted(endTime));
    }

    private static void writeJsonWithKeyframeTimes(Path export, String firstTime, String middleTime) throws IOException {
        Files.writeString(export, """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "animations": {"slide": {"bones": {"root": {"translate": [
                {"time": %s, "x": 5}, {"time": %s, "x": 10}, {"time": 1, "x": 15}
              ]}}}}
            }
            """.formatted(firstTime, middleTime));
    }

    private static void writeJsonWithConstraintOrders(Path export, int ikOrder, int physicsOrder) throws IOException {
        Files.writeString(export, """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}, {"name": "left", "parent": "root", "length": 10},
                        {"name": "right", "parent": "root", "length": 10},
                        {"name": "target", "parent": "root", "x": 4, "y": 3}],
              "ik": [{"name": "aim", "bones": ["left"], "target": "target", "order": %d}],
              "physics": [{"name": "sway", "bone": "right", "rotate": 1, "gravity": 1, "fps": 60, "order": %d}]
            }
            """.formatted(ikOrder, physicsOrder));
    }

    private static void assertSourcePath(RuntimeException failure, Path export) {
        String source = new FileHandle(export.toFile()).path();
        assertTrue(failure.getMessage().contains(source), failure::getMessage);
    }

    private static void assertVersionFailure(Path export, String version) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Expected a Spine 4.2 export"), failure::getMessage);
        assertTrue(failure.getMessage().contains(version), failure::getMessage);
        assertTrue(failure.getMessage().contains(export.getFileName().toString()), failure::getMessage);
    }

    private static void assertDuplicateBoneFailure(Path export) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Duplicate Spine bone name 'hand'"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    private static void assertDuplicateSlotFailure(Path export) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Duplicate Spine slot name 'weapon'"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    private static void assertDuplicateSkinFailure(Path export, String skinName) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Duplicate Spine skin name '" + skinName + "'"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    private void assertInvalidJsonWeightBone(int index) throws IOException {
        Path export = Files.writeString(directory.resolve("invalid-weight-" + index + ".json"), """
            {
              "skeleton": {"spine": "4.2.43"},
              "bones": [{"name": "root"}],
              "slots": [{"name": "collision", "bone": "root", "attachment": "marker"}],
              "skins": [{"name": "default", "attachments": {"collision": {"marker": {
                "type": "boundingbox", "vertexCount": 3,
                "vertices": [1, %d, 0, 0, 1, 1, 0, 1, 0, 1, 1, 0, 0, 1, 1]
              }}}}]
            }
            """.formatted(index));
        assertInvalidWeightBone(export, index);
    }

    private static void assertInvalidWeightBone(Path export, int index) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Spine attachment 'marker' in skin 'default' references bone index "
            + index + " outside 0..0"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    private static void assertMissingRootFailure(Path export) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Spine export has no root bone"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    private static void assertNonfiniteBoneSetupFailure(Path export, float scale, String property) {
        var failure = assertThrows(IllegalArgumentException.class,
            () -> SpineData.read(new FileHandle(export.toFile()), new TextureAtlas(), scale));
        assertTrue(failure.getMessage().contains("Spine bone 'root' has nonfinite setup " + property + " Infinity"),
            failure::getMessage);
        assertSourcePath(failure, export);
    }

    private static void assertDurationFailure(Path export, float duration) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Spine animation 'slide' has a nonfinite duration " + duration),
            failure::getMessage);
        assertSourcePath(failure, export);
    }

    private static void assertNonfiniteKeyframeTime(Path export, int frame, float time) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Spine animation 'slide' has nonfinite TranslateTimeline keyframe "
            + frame + " time " + time), failure::getMessage);
        assertSourcePath(failure, export);
    }

    private static void assertFrameOrderFailure(Path export) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Spine animation 'slide' has out-of-order TranslateTimeline keyframes"),
            failure::getMessage);
        assertTrue(failure.getMessage().contains("2 and 3 (0.75 > 0.25)"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    private void assertInvalidConstraintOrder(int order) throws IOException {
        Path export = directory.resolve("constraint-order-" + order + ".json");
        writeJsonWithConstraintOrders(export, 0, order);

        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Spine constraint 'sway' has execution order " + order
            + " outside 0..1"), failure::getMessage);
        assertSourcePath(failure, export);
    }

    private static void assertSupportedExport(SkeletonData data, String name) {
        assertEquals("4.2.43", data.getVersion());
        assertEquals(name, data.getName());
        var root = data.findBone("hips");
        assertEquals(8, root.getX());
        assertEquals(20, data.findBone("hand").getX());
        assertEquals(40, data.findBone("Hand").getX());
        assertEquals(root, data.findBone("hand").getParent());
        assertEquals(root, data.findBone("Hand").getParent());

        var playback = new SpinePlayback(data);
        playback.skeleton().getRootBone().setX(50);
        playback.update(0);
        assertEquals(70, playback.skeleton().findBone("hand").getWorldX(), 0.001f);
    }

    private static SkeletonData read(Path export) {
        return SpineData.read(new FileHandle(export.toFile()), new TextureAtlas(), 2);
    }

    private static final class CountingFileHandle extends FileHandle {
        private int opens;

        private CountingFileHandle(Path file) {
            super(file.toFile());
        }

        @Override
        public InputStream read() {
            opens++;
            return super.read();
        }
    }
}
