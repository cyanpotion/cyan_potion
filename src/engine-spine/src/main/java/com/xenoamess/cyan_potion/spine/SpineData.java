package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.utils.DataInput;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.SerializationException;
import com.esotericsoftware.spine.SkeletonBinary;
import com.esotericsoftware.spine.SkeletonData;
import com.esotericsoftware.spine.SkeletonJson;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;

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
                var root = new JsonReader().parse(file);
                var header = root.get("skeleton");
                requireVersion(header == null ? null : header.getString("spine", null), file);

                var reader = new SkeletonJson(atlas);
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

    private static SkeletonData readBinary(FileHandle file, TextureAtlas atlas, float scale) {
        try (var stream = new BufferedInputStream(file.read())) {
            stream.mark(Integer.MAX_VALUE);
            // The 4.x binary header stores the version string after an eight-byte hash.
            var header = new DataInput(stream);
            header.readLong();
            requireVersion(header.readString(), file);
            stream.reset();
            stream.mark(0); // Stream the body without retaining the decoded bytes behind the mark.

            var reader = new SkeletonBinary(atlas);
            reader.setScale(scale);
            SkeletonData data = reader.readSkeletonData(stream);
            requireVersion(data.getVersion(), file);
            return data;
        } catch (IOException failure) {
            throw new IllegalArgumentException("Cannot read the Spine binary header in " + file, failure);
        }
    }

    private static SkeletonData finishImport(SkeletonData data, FileHandle file) {
        var boneNames = new HashSet<String>();
        for (var bone : data.getBones()) {
            String boneName = bone.getName();
            if (!boneNames.add(boneName)) {
                throw new IllegalArgumentException("Duplicate Spine bone name '" + boneName + "' in " + file);
            }
        }
        data.setName(file.nameWithoutExtension());
        return data;
    }

    private static void requireVersion(String version, FileHandle file) {
        if (version == null || !version.startsWith("4.2.")) {
            throw new IllegalArgumentException("Expected a Spine 4.2 export, found " + version + " in " + file);
        }
    }
}
