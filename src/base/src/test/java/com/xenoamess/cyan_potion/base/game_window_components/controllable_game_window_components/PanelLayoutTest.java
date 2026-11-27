package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Model;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class PanelLayoutTest {
    @Test
    void backgroundUsesTheCurrentPanelBoundsBeforeDrawingTheContents() {
        try (var manager = new GameManager()) {
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var window = new RecordingWindow(manager);
            Bindable background = sampler -> {};
            Bindable icon = sampler -> {};
            var panel = new Panel(window, background);
            panel.init(10, 20, 30, 40);
            panel.getBackgroundPicture().rotateTo(0.25f);
            var image = new PictureBox(window, icon);
            image.init(5, 8, 12, 16);
            assertTrue(panel.addContent(image));

            var hits = new ArrayList<Float>();
            panel.registerOnMouseButtonLeftDownCallback(event -> {
                hits.add(event.getMousePosX());
                return null;
            });
            panel.draw();
            var firstFrame = window.takeDraws();

            var parent = new AbstractGameWindowComponent(window) {
                @Override
                protected void initProcessors() {
                }

                @Override
                public boolean draw() {
                    panel.init(80, 90, 60, 30);
                    return true;
                }
            };
            try (var tree = new GameWindowComponentTree(manager, parent)) {
                panel.addToGameWindowComponentTree(tree.getRoot());
                tree.update();
                tree.draw();
                var resizedFrame = window.takeDraws();
                click(tree, 25, 40);
                click(tree, 110, 105);

                panel.setActive(false);
                panel.init(150, 120, 50, 20);
                panel.draw();
                var inactiveFrame = window.takeDraws();

                var contentDraw = new Draw(icon, 11, 16, 12, 16, 0);
                assertAll(
                        () -> assertEquals(List.of(new Draw(background, 25, 40, 30, 40, 0.25f), contentDraw), firstFrame),
                        () -> assertEquals(List.of(new Draw(background, 110, 105, 60, 30, 0.25f), contentDraw),
                                resizedFrame),
                        () -> assertEquals(List.of(new Draw(background, 175, 130, 50, 20, 0.25f), contentDraw),
                                inactiveFrame),
                        () -> assertEquals(List.of(110f), hits));
            }
        }
    }

    private static void click(GameWindowComponentTree tree, float x, float y) {
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, x, y));
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, x, y));
    }

    private record Draw(Bindable bindable, float centerX, float centerY, float width, float height, float rotation) {
    }

    private static final class RecordingWindow extends GameWindow {
        private final List<Draw> draws = new ArrayList<>();

        private RecordingWindow(GameManager manager) {
            super(manager);
        }

        private List<Draw> takeDraws() {
            var snapshot = List.copyOf(draws);
            draws.clear();
            return snapshot;
        }

        @Override
        public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                               float width, float height, Model model, Vector4fc colorScale,
                                               float rotateRadius) {
            draws.add(new Draw(bindable, centerPosX, centerPosY, width, height, rotateRadius));
        }
    }
}
