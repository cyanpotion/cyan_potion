package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GameWindow;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.EXTFramebufferBlit.GL_READ_FRAMEBUFFER_BINDING_EXT;
import static org.lwjgl.opengl.EXTFramebufferBlit.GL_READ_FRAMEBUFFER_EXT;
import static org.lwjgl.opengl.EXTFramebufferObject.GL_FRAMEBUFFER_BINDING_EXT;
import static org.lwjgl.opengl.EXTFramebufferObject.GL_FRAMEBUFFER_EXT;
import static org.lwjgl.opengl.EXTFramebufferObject.glBindFramebufferEXT;
import static org.lwjgl.opengl.GL11.GL_BACK;
import static org.lwjgl.opengl.GL11.GL_FALSE;
import static org.lwjgl.opengl.GL11.GL_PACK_ALIGNMENT;
import static org.lwjgl.opengl.GL11.GL_PACK_ROW_LENGTH;
import static org.lwjgl.opengl.GL11.GL_PACK_SKIP_PIXELS;
import static org.lwjgl.opengl.GL11.GL_PACK_SKIP_ROWS;
import static org.lwjgl.opengl.GL11.GL_PACK_SWAP_BYTES;
import static org.lwjgl.opengl.GL11.GL_READ_BUFFER;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glPixelStorei;
import static org.lwjgl.opengl.GL11.glReadBuffer;
import static org.lwjgl.opengl.GL11.glReadPixels;
import static org.lwjgl.opengl.GL12.GL_BGRA;
import static org.lwjgl.opengl.GL12.GL_UNSIGNED_INT_8_8_8_8_REV;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER;
import static org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER_BINDING;
import static org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER;
import static org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengl.GL30.glBindFramebuffer;

/** Reads the default back buffer of an engine window. */
public final class FramebufferCapture {
    private FramebufferCapture() {
    }

    /**
     * Reads the rendered back buffer before presentation and returns a detached, top-down image.
     * Call on the game thread with the window's OpenGL context current.
     *
     * @param window the drawable game window
     * @param preserveAlpha whether to include the back buffer's alpha channel
     * @return image at the window's physical framebuffer size
     * @throws IllegalStateException if the window has no drawable framebuffer
     */
    public static BufferedImage readBackBuffer(GameWindow window, boolean preserveAlpha) {
        if (!window.isFramebufferDrawable()) {
            throw new IllegalStateException("The game window has no drawable framebuffer");
        }
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        IntBuffer pixels = MemoryUtil.memCallocInt(Math.multiplyExact(width, height));
        try {
            readDefaultFramebuffer(width, height, pixels);
            BufferedImage image = new BufferedImage(width, height,
                    preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            int[] imagePixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            for (int y = 0; y < height; y++) {
                pixels.get((height - 1 - y) * width, imagePixels, y * width, width);
            }
            return image;
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private static void readDefaultFramebuffer(int width, int height, IntBuffer pixels) {
        GLCapabilities capabilities = GL.getCapabilities();
        ReadFramebufferTarget target = ReadFramebufferTarget.forCapabilities(capabilities);
        int readFramebuffer = target.getBinding();
        if (readFramebuffer != 0) {
            target.bind(0);
        }
        try {
            readPackedPixels(width, height, pixels, capabilities);
        } finally {
            if (readFramebuffer != 0) {
                target.bind(readFramebuffer);
            }
        }
    }

    private static void readPackedPixels(int width, int height, IntBuffer pixels, GLCapabilities capabilities) {
        // The read buffer selection belongs to the bound framebuffer, so save the default's selection here.
        int readBuffer = glGetInteger(GL_READ_BUFFER);
        int alignment = glGetInteger(GL_PACK_ALIGNMENT);
        int rowLength = glGetInteger(GL_PACK_ROW_LENGTH);
        int skipRows = glGetInteger(GL_PACK_SKIP_ROWS);
        int skipPixels = glGetInteger(GL_PACK_SKIP_PIXELS);
        int swapBytes = glGetInteger(GL_PACK_SWAP_BYTES);
        boolean supportsPackBuffer = capabilities.OpenGL21 || capabilities.GL_ARB_pixel_buffer_object
                || capabilities.GL_EXT_pixel_buffer_object;
        int packBuffer = supportsPackBuffer ? glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING) : 0;
        try {
            if (packBuffer != 0) {
                glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
            }
            glReadBuffer(GL_BACK);
            glPixelStorei(GL_PACK_ALIGNMENT, 1);
            glPixelStorei(GL_PACK_ROW_LENGTH, 0);
            glPixelStorei(GL_PACK_SKIP_ROWS, 0);
            glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_PACK_SWAP_BYTES, GL_FALSE);
            glReadPixels(0, 0, width, height, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
        } finally {
            glReadBuffer(readBuffer);
            glPixelStorei(GL_PACK_ALIGNMENT, alignment);
            glPixelStorei(GL_PACK_ROW_LENGTH, rowLength);
            glPixelStorei(GL_PACK_SKIP_ROWS, skipRows);
            glPixelStorei(GL_PACK_SKIP_PIXELS, skipPixels);
            glPixelStorei(GL_PACK_SWAP_BYTES, swapBytes);
            if (packBuffer != 0) {
                glBindBuffer(GL_PIXEL_PACK_BUFFER, packBuffer);
            }
        }
    }

    private enum ReadFramebufferTarget {
        CORE(GL_READ_FRAMEBUFFER, GL_READ_FRAMEBUFFER_BINDING),
        EXT_READ(GL_READ_FRAMEBUFFER_EXT, GL_READ_FRAMEBUFFER_BINDING_EXT),
        EXT_COMBINED(GL_FRAMEBUFFER_EXT, GL_FRAMEBUFFER_BINDING_EXT),
        NONE(0, 0);

        private final int target;
        private final int binding;

        ReadFramebufferTarget(int target, int binding) {
            this.target = target;
            this.binding = binding;
        }

        static ReadFramebufferTarget forCapabilities(GLCapabilities capabilities) {
            if (capabilities.OpenGL30 || capabilities.GL_ARB_framebuffer_object) {
                return CORE;
            }
            if (capabilities.GL_EXT_framebuffer_object) {
                return capabilities.GL_EXT_framebuffer_blit ? EXT_READ : EXT_COMBINED;
            }
            return NONE;
        }

        int getBinding() {
            return this == NONE ? 0 : glGetInteger(binding);
        }

        void bind(int framebuffer) {
            if (this == CORE) {
                glBindFramebuffer(target, framebuffer);
            } else {
                glBindFramebufferEXT(target, framebuffer);
            }
        }
    }
}
