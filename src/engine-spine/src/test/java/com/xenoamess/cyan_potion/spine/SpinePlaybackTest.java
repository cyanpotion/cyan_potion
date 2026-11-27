package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.esotericsoftware.spine.AnimationState;
import com.esotericsoftware.spine.SkeletonData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void completesAStaticPoseOnceAndStillLoopsTimedAnimations() throws IOException {
        var data = read("4.2.43", 1);
        assertEquals(0f, data.findAnimation("hold").getDuration());
        var playback = new SpinePlayback(data);
        List<String> completions = new ArrayList<>();
        playback.animationState().addListener(new AnimationState.AnimationStateAdapter() {
            @Override
            public void complete(AnimationState.TrackEntry entry) {
                completions.add(entry.getAnimation().getName());
            }
        });

        playback.play("hold", true);
        assertEquals(List.of("hold"), completions);
        playback.update(0);
        playback.update(0.5f);
        assertEquals(7f, playback.skeleton().findBone("root").getWorldX(), 0.001f);
        assertEquals(List.of("hold"), completions);

        playback.play("slide", true);
        playback.update(1);
        assertTrue(playback.animationState().getCurrent(0).getLoop());
        assertEquals(List.of("hold", "slide"), completions);

        playback.play("hold", true);
        assertEquals(List.of("hold", "slide", "hold"), completions);
    }

    @Test
    void should_reject_other_spine_versions() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> read("4.3.26", 1));
    }

    @Test
    void rejectsExportsWithInvalidPhysicsFrameRates() {
        assertAll(
            () -> assertInvalidPhysicsStep(0, Float.POSITIVE_INFINITY),
            () -> assertInvalidPhysicsStep(-60, -1 / 60f));
    }

    @Test
    void advancesAPhysicsPoseWithTheExportedStep() throws IOException {
        var playback = new SpinePlayback(readPhysics(60));
        var unconstrained = new SpinePlayback(read("4.2.43", 1));
        playback.play("slide", false);
        unconstrained.play("slide", false);
        playback.update(0.125f);
        unconstrained.update(0.125f);

        var constraint = playback.skeleton().getPhysicsConstraints().first();
        assertTrue(constraint.isActive());
        assertEquals(1 / 60f, constraint.getData().getStep());
        assertEquals(0.125f, playback.skeleton().getTime());
        float worldX = playback.skeleton().findBone("root").getWorldX();
        assertTrue(Float.isFinite(worldX));
        assertNotEquals(unconstrained.skeleton().findBone("root").getWorldX(), worldX);
    }

    private void assertInvalidPhysicsStep(int fps, float step) throws IOException {
        var data = readPhysics(fps);
        assertEquals(step, data.getPhysicsConstraints().first().getStep());
        var failure = assertThrows(IllegalArgumentException.class, () -> new SpinePlayback(data));
        assertTrue(failure.getMessage().contains("sway"), failure::getMessage);
        assertTrue(failure.getMessage().contains(Float.toString(step)), failure::getMessage);
    }

    private SkeletonData readPhysics(int fps) throws IOException {
        return read("4.2.43", 1, """
            "physics": [{"name": "sway", "bone": "root", "x": 1, "fps": %d}],
            """.formatted(fps));
    }

    private SkeletonData read(String version, float scale) throws IOException {
        return read(version, scale, "");
    }

    private SkeletonData read(String version, float scale, String constraints) throws IOException {
        Path file = Files.writeString(directory.resolve("move.json"), """
            {
              "skeleton": {"spine": "%s"},
              "bones": [{"name": "root"}],
              %s
              "animations": {
                "slide": {"bones": {"root": {"translate": [
                  {"x": 0, "y": 0}, {"time": 1, "x": 10, "y": 0}
                ]}}},
                "hold": {"bones": {"root": {"translate": [{"x": 7}]}}}
              }
            }
            """.formatted(version, constraints));
        return SpineData.read(new FileHandle(file.toFile()), new TextureAtlas(), scale);
    }
}
