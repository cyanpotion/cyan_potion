package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.GamePerformanceProbe;
import com.xenoamess.cyan_potion.base.GameWindow;
import org.apache.commons.io.output.UnsynchronizedByteArrayOutputStream;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.EXTFramebufferBlit.GL_READ_FRAMEBUFFER_BINDING_EXT;
import static org.lwjgl.opengl.EXTFramebufferBlit.GL_READ_FRAMEBUFFER_EXT;
import static org.lwjgl.opengl.EXTFramebufferObject.GL_FRAMEBUFFER_BINDING_EXT;
import static org.lwjgl.opengl.EXTFramebufferObject.GL_FRAMEBUFFER_EXT;
import static org.lwjgl.opengl.EXTFramebufferObject.glBindFramebufferEXT;
import static org.lwjgl.opengl.GL11.GL_ALPHA_BIAS;
import static org.lwjgl.opengl.GL11.GL_ALPHA_SCALE;
import static org.lwjgl.opengl.GL11.GL_BACK;
import static org.lwjgl.opengl.GL11.GL_BLUE_BIAS;
import static org.lwjgl.opengl.GL11.GL_BLUE_SCALE;
import static org.lwjgl.opengl.GL11.GL_FALSE;
import static org.lwjgl.opengl.GL11.GL_GREEN_BIAS;
import static org.lwjgl.opengl.GL11.GL_GREEN_SCALE;
import static org.lwjgl.opengl.GL11.GL_MAP_COLOR;
import static org.lwjgl.opengl.GL11.GL_PACK_ALIGNMENT;
import static org.lwjgl.opengl.GL11.GL_PACK_ROW_LENGTH;
import static org.lwjgl.opengl.GL11.GL_PACK_SKIP_PIXELS;
import static org.lwjgl.opengl.GL11.GL_PACK_SKIP_ROWS;
import static org.lwjgl.opengl.GL11.GL_PACK_SWAP_BYTES;
import static org.lwjgl.opengl.GL11.GL_READ_BUFFER;
import static org.lwjgl.opengl.GL11.GL_RED_BIAS;
import static org.lwjgl.opengl.GL11.GL_RED_SCALE;
import static org.lwjgl.opengl.GL11.GL_TRUE;
import static org.lwjgl.opengl.GL11.glGetBoolean;
import static org.lwjgl.opengl.GL11.glGetFloat;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glPixelStorei;
import static org.lwjgl.opengl.GL11.glPixelTransferf;
import static org.lwjgl.opengl.GL11.glPixelTransferi;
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

/** Captures the default back buffer and encodes detached frames. */
public final class FramebufferCapture implements AutoCloseable {
    private static final float PNG_COMPRESSION_QUALITY = .75f;
    private IntBuffer scratch;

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
        return window.captureBackBuffer(preserveAlpha);
    }

    /** Encodes a detached image as lossless PNG. May be called off the render thread. */
    public static byte[] encodePng(BufferedImage image) throws IOException {
        var bytes = UnsynchronizedByteArrayOutputStream.builder().get();
        var writers = ImageIO.getImageWriters(ImageTypeSpecifier.createFromRenderedImage(image), "png");
        if (!writers.hasNext()) {
            throw new IOException("No PNG encoder available");
        }
        var writer = writers.next();
        try (var output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            var parameters = writer.getDefaultWriteParam();
            if (parameters.canWriteCompressed()) {
                parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                String[] types = parameters.getCompressionTypes();
                if (types != null && types.length > 0) {
                    parameters.setCompressionType(types[0]);
                }
                parameters.setCompressionQuality(PNG_COMPRESSION_QUALITY);
            }
            writer.write(null, new IIOImage(image, null, null), parameters);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /** Reads a detached image using this window's reusable scratch storage. */
    public BufferedImage capture(GameWindow window, boolean preserveAlpha) {
        if (!window.isFramebufferDrawable()) {
            throw new IllegalStateException("The game window has no drawable framebuffer");
        }
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        long started = GamePerformanceProbe.beginWork();
        try {
            IntBuffer pixels;
            try {
                pixels = prepareScratch(Math.multiplyExact(width, height));
                readDefaultFramebuffer(width, height, pixels, 0);
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SCREENSHOT_PIXELS, started);
            }
            long copyStarted = GamePerformanceProbe.beginWork();
            try {
                return copyTopDown(width, height, pixels, preserveAlpha);
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SCREENSHOT_IMAGE_COPY, copyStarted);
            }
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SCREENSHOT_READBACK, started);
        }
    }

    private IntBuffer prepareScratch(int size) {
        if (scratch == null || scratch.capacity() != size) {
            IntBuffer replacement = MemoryUtil.memAllocInt(size);
            MemoryUtil.memFree(scratch);
            scratch = replacement;
        }
        // Preserve the previous zero-filled behavior if OpenGL declines to write into the buffer.
        MemoryUtil.memSet(scratch, 0);
        return scratch;
    }

    static BufferedImage copyTopDown(int width, int height, IntBuffer pixels, boolean preserveAlpha) {
        BufferedImage image = new BufferedImage(width, height,
                preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        int[] imagePixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        for (int y = 0; y < height; y++) {
            pixels.get((height - 1 - y) * width, imagePixels, y * width, width);
        }
        return image;
    }

    /** Releases scratch storage. A later capture starts with a fresh buffer. */
    @Override
    public void close() {
        MemoryUtil.memFree(scratch);
        scratch = null;
    }

    static void readPackedBackBuffer(GameWindow window, IntBuffer pixels) {
        if (!window.isFramebufferDrawable()) {
            throw new IllegalStateException("The game window has no drawable framebuffer");
        }
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        if (pixels.remaining() < Math.multiplyExact(width, height)) {
            throw new IllegalArgumentException("Pixel buffer is too small for the framebuffer");
        }
        readDefaultFramebuffer(width, height, pixels, 0);
    }

    static void queuePackedBackBuffer(GameWindow window, int packBuffer) {
        if (!window.isFramebufferDrawable()) {
            throw new IllegalStateException("The game window has no drawable framebuffer");
        }
        readDefaultFramebuffer(window.getFramebufferWidth(), window.getFramebufferHeight(), null, packBuffer);
    }

    private static void readDefaultFramebuffer(int width, int height, IntBuffer pixels, int destinationBuffer) {
        GLCapabilities capabilities = GL.getCapabilities();
        ReadFramebufferTarget target = ReadFramebufferTarget.forCapabilities(capabilities);
        int readFramebuffer = target.getBinding();
        if (readFramebuffer != 0) {
            target.bind(0);
        }
        try {
            readPackedPixels(width, height, pixels, destinationBuffer, capabilities);
        } finally {
            if (readFramebuffer != 0) {
                target.bind(readFramebuffer);
            }
        }
    }

    private static void readPackedPixels(int width, int height, IntBuffer pixels, int destinationBuffer,
                                         GLCapabilities capabilities) {
        // The read buffer selection belongs to the bound framebuffer, so save the default's selection here.
        int readBuffer = glGetInteger(GL_READ_BUFFER);
        int alignment = glGetInteger(GL_PACK_ALIGNMENT);
        // Packed BGRA uses one four-byte element per pixel. Only odd rows at alignment 8 need padding removed.
        int packedAlignment = alignment == 8 && (width & 1) != 0 ? 4 : alignment;
        int rowLength = glGetInteger(GL_PACK_ROW_LENGTH);
        int skipRows = glGetInteger(GL_PACK_SKIP_ROWS);
        int skipPixels = glGetInteger(GL_PACK_SKIP_PIXELS);
        int swapBytes = glGetInteger(GL_PACK_SWAP_BYTES);
        boolean supportsPackBuffer = capabilities.OpenGL21 || capabilities.GL_ARB_pixel_buffer_object
                || capabilities.GL_EXT_pixel_buffer_object;
        int packBuffer = supportsPackBuffer ? glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING) : 0;
        LegacyColorTransfer colorTransfer = LegacyColorTransfer.capture(capabilities);
        try {
            if (packBuffer != destinationBuffer) {
                glBindBuffer(GL_PIXEL_PACK_BUFFER, destinationBuffer);
            }
            if (readBuffer != GL_BACK) {
                glReadBuffer(GL_BACK);
            }
            setPixelStoreIfDifferent(GL_PACK_ALIGNMENT, alignment, packedAlignment);
            setPixelStoreIfDifferent(GL_PACK_ROW_LENGTH, rowLength, 0);
            setPixelStoreIfDifferent(GL_PACK_SKIP_ROWS, skipRows, 0);
            setPixelStoreIfDifferent(GL_PACK_SKIP_PIXELS, skipPixels, 0);
            setPixelStoreIfDifferent(GL_PACK_SWAP_BYTES, swapBytes, GL_FALSE);
            if (colorTransfer != null) {
                colorTransfer.useIdentity();
            }
            if (destinationBuffer == 0) {
                glReadPixels(0, 0, width, height, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
            } else {
                glReadPixels(0, 0, width, height, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, 0L);
            }
        } finally {
            if (colorTransfer != null) {
                colorTransfer.restore();
            }
            if (readBuffer != GL_BACK) {
                glReadBuffer(readBuffer);
            }
            setPixelStoreIfDifferent(GL_PACK_ALIGNMENT, packedAlignment, alignment);
            setPixelStoreIfDifferent(GL_PACK_ROW_LENGTH, 0, rowLength);
            setPixelStoreIfDifferent(GL_PACK_SKIP_ROWS, 0, skipRows);
            setPixelStoreIfDifferent(GL_PACK_SKIP_PIXELS, 0, skipPixels);
            setPixelStoreIfDifferent(GL_PACK_SWAP_BYTES, GL_FALSE, swapBytes);
            if (packBuffer != destinationBuffer) {
                glBindBuffer(GL_PIXEL_PACK_BUFFER, packBuffer);
            }
        }
    }

    private static void setPixelStoreIfDifferent(int parameter, int current, int desired) {
        if (current != desired) {
            glPixelStorei(parameter, desired);
        }
    }

    private record LegacyColorTransfer(float[] values, boolean mapColor) {
        private static final int[] PARAMETERS = {
                GL_RED_SCALE, GL_GREEN_SCALE, GL_BLUE_SCALE, GL_ALPHA_SCALE,
                GL_RED_BIAS, GL_GREEN_BIAS, GL_BLUE_BIAS, GL_ALPHA_BIAS
        };
        private static final float[] IDENTITY = {1, 1, 1, 1, 0, 0, 0, 0};

        static LegacyColorTransfer capture(GLCapabilities capabilities) {
            if (capabilities.glPixelTransferf == 0 || capabilities.glPixelTransferi == 0) {
                return null;
            }
            float[] values = new float[PARAMETERS.length];
            for (int i = 0; i < PARAMETERS.length; i++) {
                values[i] = glGetFloat(PARAMETERS[i]);
            }
            return new LegacyColorTransfer(values, glGetBoolean(GL_MAP_COLOR));
        }

        void useIdentity() {
            for (int i = 0; i < PARAMETERS.length; i++) {
                if (values[i] != IDENTITY[i]) {
                    glPixelTransferf(PARAMETERS[i], IDENTITY[i]);
                }
            }
            if (mapColor) {
                glPixelTransferi(GL_MAP_COLOR, GL_FALSE);
            }
        }

        void restore() {
            for (int i = 0; i < PARAMETERS.length; i++) {
                if (values[i] != IDENTITY[i]) {
                    glPixelTransferf(PARAMETERS[i], values[i]);
                }
            }
            if (mapColor) {
                glPixelTransferi(GL_MAP_COLOR, GL_TRUE);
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
