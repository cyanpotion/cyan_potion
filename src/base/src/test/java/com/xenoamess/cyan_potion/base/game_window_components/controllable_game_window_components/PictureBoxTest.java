package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractScene;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Camera;
import com.xenoamess.cyan_potion.base.render.Model;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PictureBoxTest {
    @Test
    void firstDirectDrawAndChangedSceneDrawUseCurrentLayout() {
        try (var manager = new GameManager()) {
            var window = new RecordingWindow(manager);
            Bindable image = sampler -> { };
            try (var box = new PictureBox(window, image)) {
                box.init(12, 18, 20, 30);
                box.draw(window);
                var firstFrame = window.lastDraw;

                var scene = new AbstractScene(window) { };
                scene.setCamera(new Camera(10, 15));
                scene.setScale(2);
                box.init(30, 40, 20, 30);
                box.draw(scene);

                assertAll(
                        () -> assertEquals(new Draw(image, 22, 33, 20, 30), firstFrame),
                        () -> assertEquals(new Draw(image, 220, 200, 40, 60), window.lastDraw));
            }
        }
    }

    @Test
    void componentTreeDrawUsesParentLayoutEvenWhenTheBoxIsInactive() {
        try (var manager = new GameManager()) {
            var window = new RecordingWindow(manager);
            Bindable image = sampler -> { };
            var box = new PictureBox(window, image);
            box.init(10, 20, 20, 40);
            var parent = new AbstractGameWindowComponent(window) {
                @Override
                protected void initProcessors() {
                }

                @Override
                public boolean update() {
                    box.init(30, 40, 50, 60);
                    return true;
                }
            };
            try (var tree = new GameWindowComponentTree(manager, parent)) {
                tree.getRoot().newNode(box);
                tree.update();
                tree.draw();
                var activeFrame = window.lastDraw;

                box.setActive(false);
                box.init(80, 90, 40, 20);
                tree.draw();

                assertAll(
                        () -> assertEquals(new Draw(image, 55, 70, 50, 60), activeFrame),
                        () -> assertEquals(new Draw(image, 100, 100, 40, 20), window.lastDraw));
            }
        }
    }

    private record Draw(Bindable image, float centerX, float centerY, float width, float height) {
    }

    private static final class RecordingWindow extends GameWindow {
        private Draw lastDraw;

        private RecordingWindow(GameManager manager) {
            super(manager);
            setLogicWindowSize(320, 240);
        }

        @Override
        public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                               float width, float height, Model model, Vector4fc colorScale,
                                               float rotateRadius) {
            lastDraw = new Draw(bindable, centerPosX, centerPosY, width, height);
        }
    }
}
