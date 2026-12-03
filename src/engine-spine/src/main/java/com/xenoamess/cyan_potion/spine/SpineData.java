package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.esotericsoftware.spine.SkeletonBinary;
import com.esotericsoftware.spine.SkeletonData;
import com.esotericsoftware.spine.SkeletonJson;

import java.util.Locale;

final class SpineData {
    private SpineData() {
    }

    static SkeletonData read(FileHandle file, TextureAtlas atlas, float scale) {
        if (!Float.isFinite(scale) || scale <= 0) {
            throw new IllegalArgumentException("Spine import scale must be positive and finite");
        }
        SkeletonData data;
        String name = file.name().toLowerCase(Locale.ROOT);
        if (name.endsWith(".json")) {
            var reader = new SkeletonJson(atlas);
            reader.setScale(scale);
            data = reader.readSkeletonData(file);
        } else if (name.endsWith(".skel") || name.endsWith(".skel.bytes")) {
            var reader = new SkeletonBinary(atlas);
            reader.setScale(scale);
            data = reader.readSkeletonData(file);
        } else {
            throw new IllegalArgumentException("Expected a Spine .skel or .json export: " + file);
        }
        String version = data.getVersion();
        if (version == null || !version.startsWith("4.2.")) {
            throw new IllegalArgumentException("Expected a Spine 4.2 export, found " + version + " in " + file);
        }
        return data;
    }
}
