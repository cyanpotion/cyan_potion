package com.xenoamess.cyan_potion.base.game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.AbstractControllableGameWindowComponent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseScrollEvent;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.SettingFileParsers;
import com.xenoamess.cyan_potion.base.visual.DrawTextStruct;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.x8l.X8lTree;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class TitleExampleTest {
    @Test
    void scrollNavigatesTheDefaultTitleAndLeavesItClosable(@TempDir Path directory) throws IOException {
        try (var manager = new HeadlessManager()) {
            var title = openDefaultTitle(manager, directory);
            manager.getKeymap().put("GLFW_KEY_ENTER", "XENOAMESS_KEY_ENTER");
            manager.getKeymap().put("GLFW_KEY_ESCAPE", "XENOAMESS_KEY_ESCAPE");
            var tree = manager.getGameWindowComponentTree();
            var node = title.getGameWindowComponentTreeNode();

            for (double offset : new double[]{0, -0.0, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
                new MouseScrollEvent(0, 2, offset).apply(manager);
                assertEquals(0, title.getState());
            }
            assertTrue(title.isAlive());

            scroll(manager, -1);
            assertEquals(1, title.getState());
            scroll(manager, -0.5);
            assertEquals(2, title.getState());
            scroll(manager, 1);
            assertEquals(1, title.getState());
            scroll(manager, 1);
            assertEquals(4, title.getState());
            scroll(manager, -1);
            assertEquals(1, title.getState());

            tapKey(manager, GLFW_KEY_ENTER);
            tree.update();
            assertEquals(-101, title.getState());
            scroll(manager, -1);
            assertEquals(-101, title.getState());
            tapKey(manager, GLFW_KEY_ESCAPE);
            assertEquals(1, title.getState());
            assertTrue(title.isAlive());

            title.close();
            assertFalse(node.isAlive());
            assertTrue(tree.getRoot().getChildren().isEmpty());
        }
    }

    @Test
    void keepsTheNewHighlightWhenLeavingTheOldTitleChoice(@TempDir Path directory) throws IOException {
        try (var manager = new HeadlessManager()) {
            var title = openDefaultTitle(manager, directory);
            manager.getKeymap().put("GLFW_KEY_RIGHT", "XENOAMESS_KEY_RIGHT");
            var choices = title.getControllableGameWindowComponents().subList(0, 4);
            manager.drawChoiceOpacities(choices);

            moveCursor(manager, choices.get(2));
            assertEquals(3, title.getState());
            assertEquals(List.of(0.3f, 0.3f, 1f, 0.3f), manager.drawChoiceOpacities(choices));
            moveCursor(manager, choices.get(1));
            assertEquals(2, title.getState());
            manager.getGameWindowComponentTree().update();
            assertEquals(List.of(0.3f, 1f, 0.3f, 0.3f), manager.drawChoiceOpacities(choices));

            moveCursor(manager, choices.get(2));
            assertEquals(3, title.getState());
            moveCursor(manager, 0, 0);
            assertEquals(0, title.getState());
            assertEquals(List.of(0.3f, 0.3f, 0.3f, 0.3f), manager.drawChoiceOpacities(choices));

            moveCursor(manager, choices.get(0));
            assertEquals(1, title.getState());
            tapKey(manager, GLFW_KEY_RIGHT);
            moveCursor(manager, 0, 0);
            assertEquals(2, title.getState());

            moveCursor(manager, choices.get(0));
            scroll(manager, -1);
            moveCursor(manager, 0, 0);
            assertEquals(2, title.getState());
            assertEquals(List.of(0.3f, 1f, 0.3f, 0.3f), manager.drawChoiceOpacities(choices));
        }
    }

    private static TitleExample openDefaultTitle(GameManager manager, Path directory) throws IOException {
        Path settingsPath = Files.writeString(directory.resolve("title.x8l"), """
                <settingFile settingFormatVersion=0.3.0>
                    <commonSettings gameName=TitleScrollFixture>>
                >
                """);
        var settings = SettingFileParsers.parse(X8lTree.load(settingsPath));
        manager.getDataCenter().setGameSettings(settings);
        Texture.PUT_TEXTURE_LOADERS.apply(manager);
        var tree = manager.getGameWindowComponentTree();
        tree.init();
        var title = assertInstanceOf(TitleExample.class, AbstractGameWindowComponent
                .createGameWindowComponentFromClassName(manager.getGameWindow(), settings.getTitleClassName()));
        title.addToGameWindowComponentTree(tree.getRoot());
        return title;
    }

    private static void moveCursor(GameManager manager, AbstractControllableGameWindowComponent choice) {
        moveCursor(manager, choice.getCenterPosX(), choice.getCenterPosY());
    }

    private static void moveCursor(GameManager manager, float x, float y) {
        var window = manager.getGameWindow();
        window.setMousePosX(x);
        window.setMousePosY(y);
        manager.getGameWindowComponentTree().update();
    }

    private static void scroll(GameManager manager, double verticalOffset) {
        new MouseScrollEvent(0, 0, verticalOffset).apply(manager);
    }

    private static void tapKey(GameManager manager, int key) {
        new KeyboardEvent(0, key, 0, GLFW_PRESS, 0).apply(manager);
        new KeyboardEvent(0, key, 0, GLFW_RELEASE, 0).apply(manager);
    }

    private static final class HeadlessManager extends GameManager {
        private final List<Float> opacities = new ArrayList<>();
        private final GameWindow window = new GameWindow(this) {
            @Override
            public DrawTextStruct drawTextFillAreaLeftTop(Font font, float x, float y, float width, float height,
                                                         float characterSpace, Vector4fc color, String text) {
                opacities.add(color.w());
                return null;
            }
        };

        private List<Float> drawChoiceOpacities(List<AbstractControllableGameWindowComponent> choices) {
            opacities.clear();
            choices.forEach(AbstractControllableGameWindowComponent::draw);
            return List.copyOf(opacities);
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
