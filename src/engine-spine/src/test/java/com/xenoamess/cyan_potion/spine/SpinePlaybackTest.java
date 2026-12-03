package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.esotericsoftware.spine.SkeletonData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SpinePlaybackTest {
    @TempDir
    Path directory;

    @Test
    void should_advance_named_animation_without_a_window() throws IOException {
        SpinePlayback playback = new SpinePlayback(read("4.2.43", 2));
        playback.play("slide", false);
        playback.update(0.5f);
        assertEquals(10, playback.skeleton().findBone("root").getWorldX(), 0.01f);
        assertEquals(0.5, playback.animationState().getCurrent(0).getTrackTime(), 0.001);
    }

    @Test
    void should_keep_instances_and_rejected_updates_independent() throws IOException {
        var data = read("4.2.43", 1);
        SpinePlayback first = new SpinePlayback(data);
        SpinePlayback second = new SpinePlayback(data);
        first.play("slide", true);
        first.update(0.5f);
        assertThrows(IllegalArgumentException.class, () -> first.play("absent", false));
        assertThrows(IllegalArgumentException.class, () -> first.update(Float.NaN));
        assertEquals(0.5, first.animationState().getCurrent(0).getTrackTime(), 0.001);
        assertEquals(0, second.skeleton().findBone("root").getWorldX(), 0.01f);
    }

    @Test
    void should_reject_other_spine_versions() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> read("4.3.26", 1));
    }

    private SkeletonData read(String version, float scale) throws IOException {
        Path file = Files.writeString(directory.resolve("move.json"), """
            {
              "skeleton": {"spine": "%s"},
              "bones": [{"name": "root"}],
              "animations": {"slide": {"bones": {"root": {"translate": [
                {"x": 0, "y": 0}, {"time": 1, "x": 10, "y": 0}
              ]}}}}
            }
            """.formatted(version));
        return SpineData.read(new FileHandle(file.toFile()), new TextureAtlas(), scale);
    }
}
