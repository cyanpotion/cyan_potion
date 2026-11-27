package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractScene;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwDefaultWindowHints;
import static org.lwjgl.glfw.GLFW.glfwDestroyWindow;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_DITHER;
import static org.lwjgl.opengl.GL11.GL_MODELVIEW;
import static org.lwjgl.opengl.GL11.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11.GL_PROJECTION;
import static org.lwjgl.opengl.GL11.GL_RGBA;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;
import static org.lwjgl.opengl.GL11.glDisable;
import static org.lwjgl.opengl.GL11.glGetError;
import static org.lwjgl.opengl.GL11.glLoadIdentity;
import static org.lwjgl.opengl.GL11.glMatrixMode;
import static org.lwjgl.opengl.GL11.glOrtho;
import static org.lwjgl.opengl.GL11.glReadPixels;
import static org.lwjgl.opengl.GL11.glViewport;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
@SuppressWarnings("deprecation")
class NativeGlRectfRectanglePictureTest {
    private static final int SIZE = 64;

    @Test
    void drawsTheRequestedScreenBoundsAndScaledSceneBounds() {
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 2);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 1);
            window = glfwCreateWindow(SIZE, SIZE, "Legacy rectangle readback", 0, 0);
            assertNotEquals(0L, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();

            glViewport(0, 0, SIZE, SIZE);
            glMatrixMode(GL_PROJECTION);
            glLoadIdentity();
            glOrtho(0, SIZE, SIZE, 0, -1, 1);
            glMatrixMode(GL_MODELVIEW);
            glLoadIdentity();
            glDisable(GL_DITHER);
            glClearColor(0, 0, 0, 1);

            assertAll(this::checkScreenRectangle, this::checkSceneRectangle);
        } finally {
            GL.setCapabilities(null);
            glfwMakeContextCurrent(0);
            if (window != 0) {
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
    }

    private void checkScreenRectangle() {
        glClear(GL_COLOR_BUFFER_BIT);
        GlRectfRectanglePicture.drawRectangleLeftTop(5, 20, 8, 10, new Vector4f(1, 0, 0, 1));

        assertAll(
                () -> expectRed(7, 25, 255),
                () -> expectRed(7, 17, 0),
                () -> expectRed(13, 25, 0),
                () -> assertEquals(GL_NO_ERROR, glGetError())
        );
    }

    private void checkSceneRectangle() {
        try (var manager = new GameManager()) {
            var gameWindow = new GameWindow(manager);
            gameWindow.setLogicWindowSize(SIZE, SIZE);
            var scene = new AbstractScene(gameWindow) { };
            scene.setScale(2);
            var rectangle = new GlRectfRectanglePicture();
            rectangle.setColor(new Vector4f(1, 0, 0, 1));
            rectangle.setLeftTopPos(-10, -10);
            rectangle.setSize(5, 4);

            glClear(GL_COLOR_BUFFER_BIT);
            rectangle.draw(scene);

            assertAll(
                    () -> expectRed(14, 14, 255),
                    () -> expectRed(20, 14, 255),
                    () -> expectRed(14, 18, 255),
                    () -> expectRed(22, 18, 0),
                    () -> expectRed(14, 20, 0),
                    () -> assertEquals(GL_NO_ERROR, glGetError())
            );
        }
    }

    private static void expectRed(int x, int y, int expected) {
        try (var stack = MemoryStack.stackPush()) {
            var pixel = stack.malloc(4);
            glReadPixels(x, SIZE - 1 - y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
            assertEquals(expected, Byte.toUnsignedInt(pixel.get(0)), "red channel at (%d,%d)".formatted(x, y));
        }
    }
}
