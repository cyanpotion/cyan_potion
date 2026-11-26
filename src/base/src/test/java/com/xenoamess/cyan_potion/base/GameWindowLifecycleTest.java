package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.system.MemoryStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static com.xenoamess.multi_language.MultiLanguageStructure.ENGLISH;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwWaitEventsTimeout;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11.GL_RGBA;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11.GL_VIEWPORT;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;
import static org.lwjgl.opengl.GL11.glGetError;
import static org.lwjgl.opengl.GL11.glGetIntegerv;
import static org.lwjgl.opengl.GL11.glReadPixels;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class GameWindowLifecycleTest {
    @Test
    void resizesDrawsAndClosesWithARealContext() {
        GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        };
        GameWindow window = manager.getGameWindow();
        Path assets = Path.of("resources");
        if (!Files.isDirectory(assets)) {
            assets = Path.of("../../resources").normalize();
        }
        GameSettings settings = new GameSettings(null);
        settings.setTitleTextID("window-test");
        settings.setIconFilePath(assets.resolve("www/icon/icon.png").toUri().toString());
        settings.setShaderFolderPath(assets.resolve("shaders").toUri().toString());
        settings.getViews().put(GameManagerConfig.STRING_GAME_WINDOW_RESIZABLE, "true");
        manager.getDataCenter().setGameSettings(settings);
        MultiLanguageStructure text = new MultiLanguageStructure();
        text.putText(ENGLISH, "window-test", "Cyan Potion window test");
        text.setCurrentLanguage(ENGLISH);
        manager.getDataCenter().setTextStructure(text);
        window.setLogicWindowSize(320, 180);
        window.setRealWindowSize(320, 180);

        try {
            window.init();
            window.showWindow();
            glfwSetWindowSize(window.getWindow(), 431, 257);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while ((window.getRealWindowWidth() != 431 || window.getRealWindowHeight() != 257)
                    && System.nanoTime() < deadline) {
                glfwWaitEventsTimeout(0.01);
            }
            window.pollEvents();
            assertEquals(431, window.getRealWindowWidth());
            assertEquals(257, window.getRealWindowHeight());
            int width = window.getFramebufferWidth();
            int height = window.getFramebufferHeight();
            assertTrue(width > 0 && height > 0);
            window.bindGlViewportToFullWindow();
            int[] viewport = new int[4];
            glGetIntegerv(GL_VIEWPORT, viewport);
            assertArrayEquals(new int[]{0, 0, width, height}, viewport);

            Texture texture = manager.getResourceManager().fetchResource(Texture.class,
                    Texture.STRING_PURE_COLOR, "window-test", "1,0,0,1");
            try (MemoryStack stack = MemoryStack.stackPush()) {
                texture.bake(1, 1, stack.bytes((byte) 255, (byte) 0, (byte) 0, (byte) 255));
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                window.drawBindableRelativeCenter(texture, 160, 90, 100, 36, null, null, 0.4f);
                var pixel = stack.malloc(4);
                glReadPixels(width / 2, height / 2, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertEquals(255, Byte.toUnsignedInt(pixel.get(0)));
                assertEquals(0, Byte.toUnsignedInt(pixel.get(1)));
                assertEquals(0, Byte.toUnsignedInt(pixel.get(2)));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                texture.close();
            }
        } finally {
            window.close();
        }
        assertEquals(0L, window.getWindow());
        window.close();

        try {
            window.setRealWindowSize(320, 180);
            window.init();
            assertEquals(6, Model.COMMON_MODEL.getDrawCount());
            assertEquals(GL_NO_ERROR, glGetError());
        } finally {
            window.close();
        }
    }
}
