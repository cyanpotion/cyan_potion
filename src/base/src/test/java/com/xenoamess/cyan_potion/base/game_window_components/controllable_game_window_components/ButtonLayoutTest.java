package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.visual.DrawTextStruct;
import com.xenoamess.cyan_potion.base.visual.Font;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class ButtonLayoutTest {
    @Test
    void backgroundAndLabelUseTheSameLayoutAsClickDispatch() {
        try (var manager = new GameManager()) {
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var window = new RecordingWindow(manager);
            Bindable image = sampler -> {};
            var button = new Button(window, image, "Move");
            button.init(10, 20, 30, 30);
            button.getButtonPicture().rotateTo(0.25f);

            var clicks = new ArrayList<Float>();
            button.registerOnMouseButtonLeftDownCallback(event -> {
                clicks.add(event.getMousePosX());
                return null;
            });
            button.draw();
            var firstDraw = window.background;

            var parent = new AbstractGameWindowComponent(window) {
                @Override
                protected void initProcessors() {
                }

                @Override
                public boolean update() {
                    button.init(80, 60, 60, 30);
                    return true;
                }
            };

            try (var tree = new GameWindowComponentTree(manager, parent)) {
                tree.getRoot().newNode(button);
                tree.update();
                tree.draw();
                click(tree, 25, 35);
                click(tree, 110, 75);

                assertAll(
                        () -> assertEquals(new Background(image, 25, 35, 30, 30, 0.25f), firstDraw),
                        () -> assertEquals(new Background(image, 110, 75, 60, 30, 0.25f), window.background),
                        () -> assertEquals(new Label("Move", 110, 75, 40, 20), window.label),
                        () -> assertEquals(List.of(110f), clicks));
            }
        }
    }

    private static void click(GameWindowComponentTree tree, float x, float y) {
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, x, y));
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, x, y));
    }

    private record Background(Bindable image, float centerX, float centerY, float width, float height, float rotation) {
    }

    private record Label(String text, float centerX, float centerY, float width, float height) {
    }

    private static final class RecordingWindow extends GameWindow {
        private Background background;
        private Label label;

        private RecordingWindow(GameManager manager) {
            super(manager);
        }

        @Override
        public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                               float width, float height, Model model, Vector4fc colorScale,
                                               float rotateRadius) {
            background = new Background(bindable, centerPosX, centerPosY, width, height, rotateRadius);
        }

        @Override
        public DrawTextStruct drawTextFillAreaCenter(Font font, float centerPosX, float centerPosY, float width,
                                                     float height, float characterSpace, Vector4fc color, String text) {
            label = new Label(text, centerPosX, centerPosY, width, height);
            return null;
        }
    }
}
