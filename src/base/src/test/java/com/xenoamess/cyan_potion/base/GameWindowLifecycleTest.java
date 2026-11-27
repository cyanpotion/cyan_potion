package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.exceptions.FailToCreateGLFWWindowException;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.xenoamess.multi_language.MultiLanguageStructure.ENGLISH;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_INVALID_VALUE;
import static org.lwjgl.glfw.GLFW.GLFW_NOT_INITIALIZED;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDefaultWindowHints;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.glfw.GLFW.glfwGetError;
import static org.lwjgl.glfw.GLFW.glfwGetPlatform;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwSetErrorCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWaitEventsTimeout;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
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
        GameWindow window = createWindow();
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
            assertDrawsRedPixel(window);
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

    @Test
    void invalidSizeReleasesOwnedGlfwAndAllowsSameWindowToDrawAfterRetry() {
        GameWindow window = createWindow();
        List<Integer> errors = new ArrayList<>();
        try (GLFWErrorCallback external = GLFWErrorCallback.create((code, description) -> errors.add(code))) {
            GLFWErrorCallback previous = glfwSetErrorCallback(external);
            try {
                assertInvalidSize(window);
                assertEquals(List.of(GLFW_INVALID_VALUE), errors);
                assertCurrentErrorCallback(external);
                assertEquals(0, glfwGetPlatform());
                assertEquals(GLFW_NOT_INITIALIZED, glfwGetError(null));
                assertEquals(List.of(GLFW_INVALID_VALUE, GLFW_NOT_INITIALIZED), errors);

                window.close();
                window.setRealWindowSize(320, 180);
                window.init();
                assertDrawsRedPixel(window);
                window.close();
                assertCurrentErrorCallback(external);
            } finally {
                try {
                    window.close();
                } finally {
                    glfwTerminate();
                    glfwSetErrorCallback(previous);
                }
            }
        }
    }

    @Test
    void failedAndSuccessfulWindowsPreserveAnExistingGlfwContext() {
        var iconFailure = new AtomicReference<RuntimeException>();
        GameWindow window = createWindow(new GameSettings(null) {
            @Override
            public String getIconFilePath() {
                RuntimeException failure = iconFailure.get();
                if (failure != null) {
                    throw failure;
                }
                return super.getIconFilePath();
            }
        });
        try (GLFWErrorCallback external = GLFWErrorCallback.create((code, description) -> { })) {
            GLFWErrorCallback previous = glfwSetErrorCallback(external);
            long foreignWindow = 0L;
            try {
                assertTrue(glfwInit());
                glfwDefaultWindowHints();
                glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
                foreignWindow = glfwCreateWindow(64, 64, "Existing GLFW context", 0L, 0L);
                assertNotEquals(0L, foreignWindow);
                glfwMakeContextCurrent(foreignWindow);
                var foreignCapabilities = GL.createCapabilities();
                int platform = glfwGetPlatform();
                assertNotEquals(0, platform);

                assertInvalidSize(window);
                assertEquals(platform, glfwGetPlatform());
                assertEquals(foreignWindow, glfwGetCurrentContext());
                assertSame(foreignCapabilities, GL.getCapabilities());
                assertCurrentErrorCallback(external);

                window.setRealWindowSize(320, 180);
                var interruptedInit = new IllegalArgumentException("icon setup interrupted after claiming the context");
                iconFailure.set(interruptedInit);
                assertSame(interruptedInit, assertThrows(IllegalArgumentException.class, window::init));
                iconFailure.set(null);
                assertEquals(0L, window.getWindow());
                assertEquals(platform, glfwGetPlatform());
                assertEquals(foreignWindow, glfwGetCurrentContext());
                assertSame(foreignCapabilities, GL.getCapabilities());
                assertCurrentErrorCallback(external);

                window.init();
                assertDrawsRedPixel(window);
                window.close();
                assertEquals(platform, glfwGetPlatform());
                assertEquals(foreignWindow, glfwGetCurrentContext());
                assertSame(foreignCapabilities, GL.getCapabilities());
                assertCurrentErrorCallback(external);
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                try {
                    window.close();
                    if (foreignWindow != 0L) {
                        glfwMakeContextCurrent(0L);
                        GL.setCapabilities(null);
                        glfwDestroyWindow(foreignWindow);
                    }
                } finally {
                    glfwTerminate();
                    glfwSetErrorCallback(previous);
                }
            }
        }
    }

    private static void assertInvalidSize(GameWindow window) {
        window.setRealWindowSize(0, 180);
        var failure = assertThrows(FailToCreateGLFWWindowException.class, window::init);
        assertNotNull(failure.getCause());
        String reason = failure.getCause().getMessage();
        assertTrue(reason.contains("0x180"));
        assertTrue(reason.contains(Integer.toHexString(GLFW_INVALID_VALUE)));
        assertEquals(0L, window.getWindow());
    }

    private static void assertCurrentErrorCallback(GLFWErrorCallback external) {
        GLFWErrorCallback current = glfwSetErrorCallback(external);
        assertNotNull(current);
        assertEquals(external.address(), current.address());
    }

    private static GameWindow createWindow() {
        return createWindow(new GameSettings(null));
    }

    private static GameWindow createWindow(GameSettings settings) {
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
        return window;
    }

    private static void assertDrawsRedPixel(GameWindow window) {
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        assertTrue(width > 0 && height > 0);
        window.bindGlViewportToFullWindow();
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        assertArrayEquals(new int[]{0, 0, width, height}, viewport);

        Texture texture = window.getGameManager().getResourceManager().fetchResource(Texture.class,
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
    }
}
