package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.utils.DataOutput;
import com.esotericsoftware.spine.SkeletonData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpineDataTest {
    @TempDir
    Path directory;

    @Test
    void reportsAnIncompatibleJsonVersionBeforeResolvingAttachments() throws IOException {
        Path export = directory.resolve("unsupported.json");
        Files.writeString(export, """
            {
              "skeleton": {"spine": "4.3.26"},
              "bones": [{"name": "root"}],
              "slots": [{"name": "face", "bone": "root", "attachment": "head"}],
              "skins": [{"name": "default", "attachments": {"face": {"head": {
                "path": "head", "width": 8, "height": 8
              }}}}]
            }
            """);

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
    void preservesTheNamesAndScaledBonesForSupportedExports() throws IOException {
        Path json = Files.writeString(directory.resolve("example.JSON"), """
            {"skeleton": {"spine": "4.2.43"}, "bones": [{"name": "root", "x": 4}]}
            """);
        Path binary = directory.resolve("example.skel.bytes");
        try (var output = new DataOutput(Files.newOutputStream(binary))) {
            writeBinaryHeader(output, "4.2.43");
            for (float value : new float[]{0, 0, 0, 0, 100}) {
                output.writeFloat(value);
            }
            output.writeBoolean(false); // No editor-only fields.
            output.writeInt(0, true); // String table size.
            output.writeInt(1, true); // Bone count.
            output.writeString("root");
            for (float value : new float[]{0, 4, 0, 1, 1, 0, 0, 0}) {
                output.writeFloat(value);
            }
            output.writeByte(0); // Normal inheritance.
            output.writeBoolean(false); // The root does not require a skin.
            // Empty slots, IK/transform/path/physics constraints, skins, events and animations.
            for (int section = 0; section < 9; section++) {
                output.writeInt(0, true);
            }
        }

        assertSupportedExport(json, "example");
        assertSupportedExport(binary, "example.skel");
    }

    private static void writeBinaryHeader(DataOutput output, String version) throws IOException {
        output.writeLong(0); // No hash.
        output.writeString(version);
    }

    private static void assertVersionFailure(Path export, String version) {
        var failure = assertThrows(IllegalArgumentException.class, () -> read(export));
        assertTrue(failure.getMessage().contains("Expected a Spine 4.2 export"), failure::getMessage);
        assertTrue(failure.getMessage().contains(version), failure::getMessage);
        assertTrue(failure.getMessage().contains(export.getFileName().toString()), failure::getMessage);
    }

    private static void assertSupportedExport(Path export, String name) {
        SkeletonData data = read(export);
        assertEquals("4.2.43", data.getVersion());
        assertEquals(name, data.getName());
        assertEquals(8, data.findBone("root").getX());
    }

    private static SkeletonData read(Path export) {
        return SpineData.read(new FileHandle(export.toFile()), new TextureAtlas(), 2);
    }
}
