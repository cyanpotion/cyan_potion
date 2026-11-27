package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class RadioButtonAppearanceTest {
    @Test
    void singleTextureKeepsTheSameBrightnessAcrossFrames() {
        try (var manager = new GameManager()) {
            var texture = texture(manager, "single");
            var button = new RadioButton(new GameWindow(manager), new RadioButtonGroup(), texture);
            var picture = button.getButtonPicture();
            var colors = new ArrayList<Vector4fc>();

            for (int frame = 0; frame < 3; frame++) {
                assertTrue(button.update());
                assertSame(texture, picture.getCurrentBindable());
                colors.add(picture.getColorScale());
            }

            assertTrue(button.select());
            assertTrue(button.update());
            colors.add(picture.getColorScale());

            assertTrue(button.deselect());
            for (int frame = 0; frame < 2; frame++) {
                assertTrue(button.update());
                colors.add(picture.getColorScale());
            }

            var dimmed = new Vector4f(0.5F, 0.5F, 0.5F, 1F);
            var full = new Vector4f(1F, 1F, 1F, 1F);
            assertEquals(List.of(dimmed, dimmed, dimmed, full, dimmed, dimmed), colors);
        }
    }

    @Test
    void distinctTexturesSwitchWithoutOverwritingThePictureTint() {
        try (var manager = new GameManager()) {
            var selected = texture(manager, "selected");
            var deselected = texture(manager, "deselected");
            var button = new RadioButton(new GameWindow(manager), new RadioButtonGroup(), selected, deselected);
            var picture = button.getButtonPicture();
            var tint = new Vector4f(0.8F, 0.6F, 0.4F, 0.75F);
            picture.setColorScale(tint);

            assertTrue(button.update());
            assertSame(deselected, picture.getCurrentBindable());
            assertEquals(tint, picture.getColorScale());

            assertTrue(button.select());
            assertTrue(button.update());
            assertSame(selected, picture.getCurrentBindable());
            assertEquals(tint, picture.getColorScale());
        }
    }

    @Test
    void returningToSeparateTexturesRestoresTheConfiguredTintInTheScene() {
        try (var manager = new GameManager()) {
            var window = new RecordingWindow(manager);
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var selected = texture(manager, "switch-selected");
            var deselected = texture(manager, "switch-deselected");
            var configuredTint = new Vector4f(0.8f, 0.6f, 0.4f, 0.75f);
            var newTint = new Vector4f(0.3f, 0.7f, 0.9f, 0.5f);
            var panel = new Panel(window);
            try (var tree = new GameWindowComponentTree(manager, panel)) {
                var button = new RadioButton(window, new RadioButtonGroup(), selected);
                button.init(0, 0, 40, 20);
                button.getButtonPicture().setColorScale(configuredTint);
                assertTrue(panel.addContent(button));

                drawFrame(tree);
                button.setBindableDeselected(deselected);
                drawFrame(tree);
                click(tree, 10);
                drawFrame(tree);

                button.setBindableDeselected(null);
                drawFrame(tree);
                button.setBindableDeselected(deselected);
                button.getButtonPicture().setColorScale(newTint);
                drawFrame(tree);
                click(tree, 10);
                drawFrame(tree);

                assertEquals(List.of(
                        new Draw(selected, new Vector4f(0.5f, 0.5f, 0.5f, 1)),
                        new Draw(deselected, configuredTint),
                        new Draw(selected, configuredTint),
                        new Draw(selected, new Vector4f(1, 1, 1, 1)),
                        new Draw(selected, newTint),
                        new Draw(deselected, newTint)), window.draws);
            }
        }
    }

    @Test
    void loweringTheActiveSelectionLimitDimsTheOldestButtonOnTheNextFrame() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
            var panel = new Panel(window);
            try (var tree = new GameWindowComponentTree(manager, panel)) {
                var group = new RadioButtonGroup(2);
                var texture = texture(manager, "limit-change");
                var first = new RadioButton(window, group, texture);
                var second = new RadioButton(window, group, texture);
                first.init(0, 0, 20, 20);
                second.init(40, 0, 20, 20);
                panel.addContent(first);
                panel.addContent(second);
                click(tree, 10);
                click(tree, 50);
                tree.update();
                assertEquals(List.of(first, second), group.getSelectedRadioButtons());
                assertEquals(1f, first.getButtonPicture().getColorScale().x());

                group.setSelectLimit(1);
                tree.update();
                assertAll(
                        () -> assertEquals(List.of(second), group.getSelectedRadioButtons()),
                        () -> assertFalse(first.isSelected()),
                        () -> assertTrue(second.isSelected()),
                        () -> assertEquals(0.5f, first.getButtonPicture().getColorScale().x()),
                        () -> assertEquals(1f, second.getButtonPicture().getColorScale().x()));

                group.setSelectLimit(2);
                assertEquals(List.of(second), group.getSelectedRadioButtons());
                click(tree, 10);
                assertEquals(List.of(second, first), group.getSelectedRadioButtons());
            }
        }
    }

    @Test
    void rejectsInvalidSelectionLimitsBeforeChangingExistingSelection() {
        try (var manager = new GameManager(); var group = new RadioButtonGroup(2)) {
            var window = new GameWindow(manager);
            var selected = new RadioButton(window, group);
            assertTrue(selected.select());

            for (int invalid : new int[]{0, -1}) {
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class, () -> new RadioButtonGroup(invalid)),
                        () -> assertThrows(IllegalArgumentException.class, () -> group.setSelectLimit(invalid)),
                        () -> assertEquals(2, group.getSelectLimit()),
                        () -> assertEquals(List.of(selected), group.getSelectedRadioButtons()),
                        () -> assertTrue(selected.isSelected()));
            }

            var other = new RadioButton(window, group);
            assertTrue(other.select());
            assertEquals(List.of(selected, other), group.getSelectedRadioButtons());
        }
    }

    private static void drawFrame(GameWindowComponentTree tree) {
        tree.update();
        tree.draw();
    }

    private record Draw(Bindable bindable, Vector4fc color) {
    }

    private static final class RecordingWindow extends GameWindow {
        private final List<Draw> draws = new ArrayList<>();

        private RecordingWindow(GameManager manager) {
            super(manager);
        }

        @Override
        public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                               float width, float height, Model model, Vector4fc colorScale,
                                               float rotateRadius) {
            draws.add(new Draw(bindable, new Vector4f(colorScale)));
        }
    }

    private static void click(GameWindowComponentTree tree, int x) {
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, x, 10));
        tree.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, x, 10));
    }

    private static Texture texture(GameManager manager, String name) {
        return ResourceInfo.of(Texture.class, "appearance-test", "radio-button-" + name + ".png")
                .fetchResource(manager.getResourceManager());
    }
}
