package com.xenoamess.cyan_potion.base.game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseScrollEvent;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.SettingFileParsers;
import com.xenoamess.x8l.X8lTree;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class TitleExampleTest {
    @Test
    void scrollNavigatesTheDefaultTitleAndLeavesItClosable(@TempDir Path directory) throws IOException {
        Path settingsPath = Files.writeString(directory.resolve("title.x8l"), """
                <settingFile settingFormatVersion=0.3.0>
                    <commonSettings gameName=TitleScrollFixture>>
                >
                """);
        try (var manager = new HeadlessManager()) {
            var settings = SettingFileParsers.parse(X8lTree.load(settingsPath));
            manager.getDataCenter().setGameSettings(settings);
            manager.getKeymap().put("GLFW_KEY_ENTER", "XENOAMESS_KEY_ENTER");
            manager.getKeymap().put("GLFW_KEY_ESCAPE", "XENOAMESS_KEY_ESCAPE");
            Texture.PUT_TEXTURE_LOADERS.apply(manager);
            var tree = manager.getGameWindowComponentTree();
            tree.init();
            var title = assertInstanceOf(TitleExample.class, AbstractGameWindowComponent
                    .createGameWindowComponentFromClassName(manager.getGameWindow(), settings.getTitleClassName()));
            title.addToGameWindowComponentTree(tree.getRoot());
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

    private static void scroll(GameManager manager, double verticalOffset) {
        new MouseScrollEvent(0, 0, verticalOffset).apply(manager);
    }

    private static void tapKey(GameManager manager, int key) {
        new KeyboardEvent(0, key, 0, GLFW_PRESS, 0).apply(manager);
        new KeyboardEvent(0, key, 0, GLFW_RELEASE, 0).apply(manager);
    }

    private static final class HeadlessManager extends GameManager {
        private final GameWindow window = new GameWindow(this);

        @Override
        public GameWindow getGameWindow() {
            return window;
        }
    }
}
