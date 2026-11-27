package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL30.*;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeTextureUploadTest {
    @Test
    void uploadsPackedPixelsAndRestoresTheCallersUnpackState() {
        withContext(() -> {
            int unpackBuffer = glGenBuffers();
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                setUnpackState(unpackBuffer);
                ByteBuffer pixels = stack.bytes((byte) 13, (byte) 255, (byte) 0, (byte) 0, (byte) 255,
                        (byte) 0, (byte) 255, (byte) 0, (byte) 255,
                        (byte) 0, (byte) 0, (byte) 255, (byte) 255,
                        (byte) 255, (byte) 255, (byte) 255, (byte) 255).position(1);

                texture.bake(2, 2, pixels);

                assertEquals(GL_NO_ERROR, glGetError());
                assertUnpackState(unpackBuffer);
                assertEquals(texture.getGlTexture2DInt(), glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(1, pixels.position());
                assertTexturePixels(2, 2, pixels, stack);
                assertTrue(texture.isInMemory());
                assertEquals(16L, texture.getResourceManager().getTotalMemorySize());
            } finally {
                glDeleteBuffers(unpackBuffer);
            }
        });
    }

    @Test
    void allocatesTextureStorageWithoutPixelsWhileAnUnpackBufferIsBound() {
        withContext(() -> {
            int unpackBuffer = glGenBuffers();
            try (Texture texture = texture()) {
                setUnpackState(unpackBuffer);

                texture.bake(2, 3, null);

                assertEquals(GL_NO_ERROR, glGetError());
                assertUnpackState(unpackBuffer);
                assertEquals(texture.getGlTexture2DInt(), glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(2, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH));
                assertEquals(3, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT));
                assertTrue(texture.isInMemory());
                assertEquals(24L, texture.getResourceManager().getTotalMemorySize());
            } finally {
                glDeleteBuffers(unpackBuffer);
            }
        });
    }

    @Test
    void rejectedReplacementKeepsThePublishedTextureAndItsAccounting() {
        withContext(() -> {
            int callerTexture = glGenTextures();
            int unpackBuffer = glGenBuffers();
            try (Texture texture = texture(); MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer pixels = stack.bytes((byte) 17, (byte) 34, (byte) 51, (byte) 255);
                texture.bake(1, 1, pixels);
                int previousTexture = texture.getGlTexture2DInt();
                assertEquals(GL_NO_ERROR, glGetError());
                glBindTexture(GL_TEXTURE_2D, callerTexture);
                setUnpackState(unpackBuffer);

                int rejectedWidth = glGetInteger(GL_MAX_TEXTURE_SIZE) + 1;
                ByteBuffer oversized = MemoryUtil.memAlloc(rejectedWidth * 4);
                try {
                    assertThrows(IllegalStateException.class, () -> texture.bake(rejectedWidth, 1, oversized));
                } finally {
                    MemoryUtil.memFree(oversized);
                }

                assertEquals(GL_INVALID_VALUE, glGetError());
                assertUnpackState(unpackBuffer);
                assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                assertEquals(previousTexture, texture.getGlTexture2DInt());
                assertTrue(glIsTexture(previousTexture));
                assertTrue(texture.isInMemory());
                assertEquals(1, texture.getWidth());
                assertEquals(1, texture.getHeight());
                assertEquals(4L, texture.getResourceManager().getTotalMemorySize());
                glBindTexture(GL_TEXTURE_2D, previousTexture);
                assertTexturePixels(1, 1, pixels, stack);
            } finally {
                glDeleteBuffers(unpackBuffer);
                glDeleteTextures(callerTexture);
            }
        });
    }

    private static Texture texture() {
        return new GameManager().getResourceManager().fetchResource(Texture.class,
                Texture.STRING_PURE_COLOR, "texture-upload-test", "1,0,0,1");
    }

    private static void setUnpackState(int unpackBuffer) {
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        glBufferData(GL_PIXEL_UNPACK_BUFFER, 256L, GL_STATIC_DRAW);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 8);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 13);
        glPixelStorei(GL_UNPACK_SKIP_ROWS, 1);
        glPixelStorei(GL_UNPACK_SKIP_PIXELS, 2);
    }

    private static void assertUnpackState(int unpackBuffer) {
        assertEquals(unpackBuffer, glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING));
        assertEquals(8, glGetInteger(GL_UNPACK_ALIGNMENT));
        assertEquals(13, glGetInteger(GL_UNPACK_ROW_LENGTH));
        assertEquals(1, glGetInteger(GL_UNPACK_SKIP_ROWS));
        assertEquals(2, glGetInteger(GL_UNPACK_SKIP_PIXELS));
    }

    private static void assertTexturePixels(int width, int height, ByteBuffer expected, MemoryStack stack) {
        assertEquals(width, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH));
        assertEquals(height, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT));
        ByteBuffer actual = stack.malloc(expected.remaining());
        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, actual);
        assertEquals(GL_NO_ERROR, glGetError());
        assertEquals(expected, actual);
    }

    private static void withContext(Runnable test) {
        assertTrue(glfwInit());
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
            window = glfwCreateWindow(64, 64, "2D texture upload test", 0, 0);
            assertNotEquals(0, window);
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            test.run();
        } finally {
            if (window != 0) {
                glfwMakeContextCurrent(0);
                GL.setCapabilities(null);
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
    }
}
