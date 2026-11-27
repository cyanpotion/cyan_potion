package com.xenoamess.cyan_potion.base.game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Camera;
import com.xenoamess.cyan_potion.base.render.Model;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SceneProjectionTest {
    @Test
    void drawsAtAFiniteWindowPositionWhenTheWorldCoordinateDifferenceOverflowsFloat() {
        try (var manager = new GameManager()) {
            var window = new RecordingWindow(manager);
            var scene = scene(window);
            scene.setCamera(new Camera(-Float.MAX_VALUE, Float.MAX_VALUE));
            scene.setScale(0x1p-124f);
            Bindable sprite = sampler -> { };

            scene.drawBindableAbsolute(scene.getCamera(), scene.getScale(), sprite, Float.MAX_VALUE,
                    -Float.MAX_VALUE, 0x1p126f, 0x1p125f, null, null, 0f);

            assertAll(
                    () -> assertEquals(192f, scene.absolutePosToRelativeX(Float.MAX_VALUE)),
                    () -> assertEquals(88f, scene.absolutePosToRelativeY(-Float.MAX_VALUE)),
                    () -> assertEquals(new Draw(sprite, 192f, 88f, 4f, 2f), window.lastDraw)
            );
        }
    }

    @Test
    void usesTheCanvasCenterAtZeroScaleAndKeepsOrdinaryProjection() {
        try (var manager = new GameManager()) {
            var scene = scene(new GameWindow(manager));
            scene.setCamera(new Camera(3, -5));
            scene.setScale(2f);
            var distantCamera = new Camera(-Float.MAX_VALUE, Float.MAX_VALUE);

            assertAll(
                    () -> assertEquals(174f, scene.absolutePosToRelativeX(10)),
                    () -> assertEquals(156f, scene.absolutePosToRelativeY(13)),
                    () -> assertEquals(160f, scene.absolutePosToRelativeX(distantCamera, Float.MAX_VALUE, 0f)),
                    () -> assertEquals(120f, scene.absolutePosToRelativeY(distantCamera, -Float.MAX_VALUE, 0f)),
                    () -> assertEquals(Float.POSITIVE_INFINITY,
                            scene.absolutePosToRelativeX(distantCamera, Float.MAX_VALUE, 1f)),
                    () -> assertEquals(Float.NEGATIVE_INFINITY,
                            scene.absolutePosToRelativeY(distantCamera, -Float.MAX_VALUE, 1f))
            );
        }
    }

    private static AbstractScene scene(GameWindow window) {
        window.setLogicWindowSize(320, 240);
        return new AbstractScene(window) { };
    }

    private record Draw(Bindable sprite, float centerX, float centerY, float width, float height) {
    }

    private static final class RecordingWindow extends GameWindow {
        private Draw lastDraw;

        private RecordingWindow(GameManager manager) {
            super(manager);
        }

        @Override
        public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                               float width, float height, Model model, Vector4fc colorScale,
                                               float rotateRadius) {
            lastDraw = new Draw(bindable, centerPosX, centerPosY, width, height);
        }
    }
}
