package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractScene;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Camera;
import com.xenoamess.cyan_potion.base.render.Model;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BindablePictureDrawTest {
    @Test
    void submitsTheSelectedBindableForWindowDrawing() {
        try (var manager = new GameManager()) {
            var window = new RecordingWindow(manager);
            verifyDrawSelections(window, picture -> picture.draw(window));
        }
    }

    @Test
    void submitsTheSelectedBindableForSceneDrawing() {
        try (var manager = new GameManager()) {
            var window = new RecordingWindow(manager);
            var scene = new AbstractScene(window) { };
            scene.setCamera(new Camera(0, 0));
            scene.setScale(1f);
            verifyDrawSelections(window, picture -> picture.draw(scene));
        }
    }

    private static void verifyDrawSelections(RecordingWindow window, Consumer<Picture> draw) {
        Bindable first = sampler -> { };
        Bindable second = sampler -> { };
        var available = List.of(first, second).iterator();
        var picture = new Picture() {
            @Override
            public Bindable getCurrentBindable() {
                return available.hasNext() ? available.next() : null;
            }
        };
        picture.setLeftTopPos(10f, 20f);
        picture.setSize(40f, 30f);

        draw.accept(picture);
        assertEquals(List.of(first), window.submitted);
        draw.accept(picture);
        assertEquals(List.of(first, second), window.submitted);
        draw.accept(picture);
        assertEquals(2, window.submitted.size());
    }

    private static final class RecordingWindow extends GameWindow {
        private final List<Bindable> submitted = new ArrayList<>();

        private RecordingWindow(GameManager manager) {
            super(manager);
            setLogicWindowSize(320, 240);
        }

        @Override
        public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                               float width, float height, Model model, Vector4fc colorScale,
                                               float rotateRadius) {
            submitted.add(bindable);
        }
    }
}
