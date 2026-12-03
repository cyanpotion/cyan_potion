/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.base.render;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.commons.main_thread_only.MainThreadOnly;
import com.xenoamess.commonx.java.lang.IllegalArgumentExceptionUtilsx;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.exceptions.TextureStateDisorderException;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;
import com.xenoamess.cyan_potion.base.memory.NormalResource;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.visual.Colors;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.ImageTranscoder;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.opengl.GL11.GL_NEAREST;
import static org.lwjgl.opengl.GL11.GL_RGBA;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH;
import static org.lwjgl.opengl.GL11.GL_UNPACK_ALIGNMENT;
import static org.lwjgl.opengl.GL11.GL_UNPACK_ROW_LENGTH;
import static org.lwjgl.opengl.GL11.GL_UNPACK_SKIP_PIXELS;
import static org.lwjgl.opengl.GL11.GL_UNPACK_SKIP_ROWS;
import static org.lwjgl.opengl.GL11.GL_UNPACK_SWAP_BYTES;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11.glBindTexture;
import static org.lwjgl.opengl.GL11.glDeleteTextures;
import static org.lwjgl.opengl.GL11.glGenTextures;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glGetTexLevelParameteri;
import static org.lwjgl.opengl.GL11.glPixelStorei;
import static org.lwjgl.opengl.GL11.glTexImage2D;
import static org.lwjgl.opengl.GL11.glTexParameterf;
import static org.lwjgl.opengl.GL11.glTexSubImage2D;
import static org.lwjgl.opengl.GL12.GL_BGRA;
import static org.lwjgl.opengl.GL12.GL_UNSIGNED_INT_8_8_8_8_REV;
import static org.lwjgl.opengl.GL13.glActiveTexture;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING;


/**
 * <p>Texture class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class Texture extends NormalResource implements Bindable {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(Texture.class);

    /**
     * Constant <code>MIN_SAMPLER=0</code>
     */
    public static final int MIN_SAMPLER = 0;
    /**
     * Constant <code>MAX_SAMPLER=31</code>
     */
    public static final int MAX_SAMPLER = 31;

    @Getter
    private int glTexture2DInt = -1;

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private TextureContext textureContext;

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private long pixelRevision;

    /**
     * the width of the raw texture pic.
     * notice that this value is irrelevant to the display height.
     */
    @Getter
    @Setter(AccessLevel.PRIVATE)
    private int width;

    /**
     * the height of the raw texture pic.
     * notice that this value is irrelevant to the display height.
     */
    @Getter
    @Setter(AccessLevel.PRIVATE)
    private int height;


    /**
     * Constant <code>STRING_PICTURE="picture"</code>
     */
    public static final String STRING_PICTURE = "picture";

    /**
     * Constant <code>STRING_PURE_COLOR="pure_color"</code>
     */
    public static final String STRING_PURE_COLOR = "pure_color";

    /**
     * Constant <code>STRING_SVG="svg"</code>
     */
    public static final String STRING_SVG = "svg";
    private static final int DEFAULT_SVG_SIZE = 256;

    /**
     * !!!NOTICE!!!
     * This function is used by reflection and don't delete it if you don't know about the plugin mechanism here.
     */
    @SuppressWarnings("unused")
    public static final Function<GameManager, Void> PUT_TEXTURE_LOADERS = (GameManager gameManager) -> {
        ResourceManager resourceManager = gameManager.getResourceManager();
        resourceManager.putResourceLoader(
                Texture.class,
                STRING_PICTURE,
                Texture::loadAsPictureTexture
        );
        resourceManager.putResourceLoader(
                Texture.class,
                STRING_PURE_COLOR,
                Texture::loadAsPureColorTexture
        );
        resourceManager.putResourceLoader(
                Texture.class,
                STRING_SVG,
                Texture::loadAsSvgTexture
        );
        return null;
    };

    /**
     * !!!NOTICE!!!
     * <p>
     * This class shall never build from this constructor directly.
     * You shall always use ResourceManager.fetchResource functions to get this instance.
     *
     * @param resourceManager resource Manager
     * @param resourceInfo    resource info
     * @see ResourceManager#fetchResource(Class, ResourceInfo)
     */
    public Texture(ResourceManager resourceManager, ResourceInfo<Texture> resourceInfo) {
        super(resourceManager, resourceInfo);
    }

    /**
     * Sets an external texture name. When the name changes, the caller is responsible for its context.
     *
     * @param glTexture2DInt the external texture name, or -1 to clear it
     */
    public synchronized void setGlTexture2DInt(int glTexture2DInt) {
        if (this.glTexture2DInt != glTexture2DInt) {
            textureContext = null;
            pixelRevision++;
        }
        this.glTexture2DInt = glTexture2DInt;
    }

    /**
     * {@inheritDoc}
     * @throws IllegalStateException if the owning OpenGL context is not current for a valid sampler
     */
    @Override
    public synchronized void bind(int sampler) {
        boolean validSampler = sampler >= MIN_SAMPLER && sampler <= MAX_SAMPLER;
        TextureContext previousContext = textureContext;
        if (validSampler) {
            requireTextureContext();
        }
        super.bind(sampler);
        if ((this.getGlTexture2DInt() == -1) == (this.isInMemory())) {
            throw new TextureStateDisorderException(this);
        }
        if (this.getGlTexture2DInt() == -1) {
            throw new TextureStateDisorderException(this);
        }
        if (validSampler) {
            if (previousContext != textureContext) {
                requireTextureContext();
            }
            glActiveTexture(GL13.GL_TEXTURE0 + sampler);
            glBindTexture(GL_TEXTURE_2D, this.getGlTexture2DInt());
        }
    }

    /**
     * <p>bake.</p>
     *
     * @param width      a int.
     * @param height     a int.
     * @param byteBuffer direct buffer containing tightly packed RGBA pixels starting at its current position,
     *                   or null to allocate texture storage
     * @throws IllegalArgumentException if dimensions are invalid or the buffer is on the heap or has too few bytes
     * @throws IllegalStateException if the existing texture belongs to a different OpenGL context
     */
    @MainThreadOnly
    public synchronized void bake(int width, int height, ByteBuffer byteBuffer) {
        generate(width, height, byteBuffer, null);
    }

    /**
     * Reuses compatibility-context pixel unpack and color transfer state across consecutive same-size RGBA uploads.
     * Open and use the batch on the context thread, with no external changes to pixel transfer state
     * between uploads. Each upload restores that state before returning and leaves its texture bound.
     * A custom texture or resource manager uses the ordinary bake method and ends the current reuse.
     */
    public static final class RgbaUploadBatch implements AutoCloseable {
        private final Thread owner = Thread.currentThread();
        private final int width;
        private final int height;
        private final boolean reuseBinding;
        private GLCapabilities capabilities;
        private long context;
        private PixelUnpackState unpack;
        private LegacyColorTransfer transfer;
        private int lastBinding = -1;
        private boolean closed;

        public RgbaUploadBatch(int width, int height) {
            this(width, height, false);
        }

        private RgbaUploadBatch(int width, int height, boolean reuseBinding) {
            this.width = width;
            this.height = height;
            this.reuseBinding = reuseBinding;
        }

        /**
         * Opens a batch that also reuses the last successful binding in the current context.
         * Keep the active texture unit and its 2D binding unchanged by other operations between uploads.
         */
        public static RgbaUploadBatch consecutive(int width, int height) {
            return new RgbaUploadBatch(width, height, true);
        }

        /** Uploads tightly packed RGBA bytes from the current position of a direct buffer. */
        @MainThreadOnly
        public void bake(Texture texture, ByteBuffer pixels) {
            if (closed || Thread.currentThread() != owner) {
                throw new IllegalStateException("Use an open RGBA upload batch on its owning thread");
            }
            Objects.requireNonNull(pixels);
            if (texture.getClass() != Texture.class || texture.getResourceManager().getClass() != ResourceManager.class) {
                clearSnapshot();
                try {
                    texture.bake(width, height, pixels);
                } finally {
                    clearSnapshot();
                }
                return;
            }
            synchronized (texture) {
                texture.generate(width, height, pixels, this);
            }
        }

        private PixelUnpackState unpack(GLCapabilities currentCapabilities, long currentContext) {
            if (unpack == null || capabilities != currentCapabilities || context != currentContext) {
                lastBinding = -1;
                PixelUnpackState currentUnpack = PixelUnpackState.capture(currentCapabilities, width, false);
                transfer = LegacyColorTransfer.capture(currentCapabilities);
                unpack = currentUnpack;
                capabilities = currentCapabilities;
                context = currentContext;
            }
            return unpack;
        }

        private void rememberBinding(GLCapabilities currentCapabilities, long currentContext, int texture) {
            if (capabilities != currentCapabilities || context != currentContext) {
                clearSnapshot();
                capabilities = currentCapabilities;
                context = currentContext;
            }
            lastBinding = texture;
        }

        private void clearSnapshot() {
            unpack = null;
            transfer = null;
            capabilities = null;
            lastBinding = -1;
        }

        @Override
        public void close() {
            closed = true;
            clearSnapshot();
        }
    }

    /**
     * Replaces the pixels of the allocated texture from the buffer's current position.
     *
     * @param pixels direct buffer containing tightly packed RGBA bytes
     * @throws IllegalArgumentException if the buffer is on the heap or has too few remaining bytes
     * @throws IllegalStateException if the texture has no storage or its OpenGL context is not current
     */
    @MainThreadOnly
    public synchronized void updateRgbaPixels(ByteBuffer pixels) {
        validateDirectPixels(Objects.requireNonNull(pixels), getWidth(), getHeight(), 4);
        updatePixels(getWidth(), false, () -> glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, getWidth(), getHeight(),
                GL_RGBA, GL_UNSIGNED_BYTE, pixels));
    }

    /**
     * Replaces the pixels of the allocated texture from the buffer's current position.
     *
     * @param pixels direct buffer containing packed ARGB integers in the buffer's byte order
     * @throws IllegalArgumentException if the buffer is on the heap or has too few remaining integers
     * @throws IllegalStateException if the texture has no storage or its OpenGL context is not current
     */
    @MainThreadOnly
    public synchronized void updateArgbPixels(IntBuffer pixels) {
        validateDirectPixels(Objects.requireNonNull(pixels), getWidth(), getHeight(), 1);
        uploadArgbPixels(0, 0, getWidth(), getHeight(), pixels);
    }

    /**
     * Replaces a region of the allocated texture. Row zero has the same meaning as in the whole-texture upload.
     * Pixels are packed without padding and start at the buffer's current position.
     *
     * @param x horizontal destination offset
     * @param y vertical destination offset
     * @param width number of pixels per row
     * @param height number of rows
     * @param pixels direct buffer of ARGB integers in its declared byte order
     * @throws IllegalArgumentException if the region is invalid or the buffer has invalid storage or length
     * @throws IllegalStateException if the texture has no storage or its OpenGL context is not current
     */
    @MainThreadOnly
    public synchronized void updateArgbPixels(int x, int y, int width, int height, IntBuffer pixels) {
        if (width <= 0 || height <= 0 || x < 0 || y < 0) {
            throw new IllegalArgumentException("Texture region must have positive dimensions and nonnegative offsets");
        }
        validateDirectPixels(Objects.requireNonNull(pixels), width, height, 1);
        if (glTexture2DInt == -1 || !isInMemory()) {
            throw new IllegalStateException("Texture storage must be allocated before updating pixels");
        }
        if (x > getWidth() - width || y > getHeight() - height) {
            throw new IllegalArgumentException("Texture region must fit inside the allocated texture");
        }
        uploadArgbPixels(x, y, width, height, pixels);
    }

    synchronized long pixelRevision() {
        return pixelRevision;
    }

    /** Uploads packed regions from a canvas whose source stride is the full texture width. */
    synchronized long updateCanvasPixels(int[] pixels, List<Rectangle> regions) {
        int width = getWidth();
        int height = getHeight();
        if ((long) width * height != pixels.length) {
            throw new IllegalArgumentException("Canvas dimensions must match the allocated texture");
        }
        long bytes = 0;
        int maxPixels = 0;
        for (Rectangle region : regions) {
            int area = region.width * region.height;
            bytes += (long) area * Integer.BYTES;
            maxPixels = Math.max(maxPixels, area);
        }
        IntBuffer staging = MemoryUtil.memAllocInt(maxPixels);
        try {
            // Four-byte alignment works for every region in the batch, including odd widths.
            updatePixels(1, false, () -> {
                for (Rectangle region : regions) {
                    staging.clear();
                    int first = region.y * width + region.x;
                    if (region.width == width) {
                        staging.put(pixels, first, region.width * region.height);
                    } else {
                        for (int y = 0; y < region.height; y++) {
                            staging.put(pixels, first + y * width, region.width);
                        }
                    }
                    staging.flip();
                    glTexSubImage2D(GL_TEXTURE_2D, 0, region.x, region.y, region.width, region.height,
                            GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, staging);
                }
            });
        } finally {
            MemoryUtil.memFree(staging);
        }
        return bytes;
    }

    private void uploadArgbPixels(int x, int y, int width, int height, IntBuffer pixels) {
        boolean swapBytes = pixels.order() != ByteOrder.nativeOrder();
        updatePixels(width, swapBytes, () -> glTexSubImage2D(GL_TEXTURE_2D, 0, x, y, width, height,
                GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, pixels));
    }

    private void updatePixels(int uploadWidth, boolean swapBytes, Runnable upload) {
        int texture = getGlTexture2DInt();
        if (texture == -1 || !isInMemory()) {
            throw new IllegalStateException("Texture storage must be allocated before updating pixels");
        }
        GLCapabilities capabilities = requireTextureContext();
        int previousBinding = glGetInteger(GL_TEXTURE_BINDING_2D);
        try (PixelUnpackState unpack = PixelUnpackState.capture(capabilities, uploadWidth, swapBytes);
             LegacyColorTransfer transfer = LegacyColorTransfer.capture(capabilities)) {
            unpack.usePackedPixels();
            if (transfer != null) transfer.useIdentity();
            glBindTexture(GL_TEXTURE_2D, texture);
            upload.run();
            pixelRevision++;
        } finally {
            glBindTexture(GL_TEXTURE_2D, previousBinding);
        }
    }

    /**
     * Uploads a rectangular region of a row-major ARGB image.
     *
     * @param singleWidth  region width
     * @param singleHeight region height
     * @param entireWidth  source width and row stride in pixels
     * @param entireHeight source height
     * @param startWidth   region x offset
     * @param startHeight  region y offset
     * @param pixelsRaw    source ARGB pixels
     * @throws IllegalArgumentException if the source dimensions, region or upload size are invalid
     */
    @SuppressWarnings("unused")
    @MainThreadOnly
    public synchronized void bake(int singleWidth, int singleHeight, int entireWidth,
                                  int entireHeight, int startWidth, int startHeight, int[] pixelsRaw) {
        Objects.requireNonNull(pixelsRaw, "pixelsRaw");
        if (entireWidth <= 0 || entireHeight <= 0 || (long) entireWidth * entireHeight > pixelsRaw.length) {
            throw new IllegalArgumentException("Source dimensions do not fit the ARGB pixel array");
        }
        if (singleWidth <= 0 || singleHeight <= 0 || startWidth < 0 || startHeight < 0
                || startWidth > entireWidth - singleWidth || startHeight > entireHeight - singleHeight) {
            throw new IllegalArgumentException("Texture region must fit inside the source image");
        }
        ByteBuffer byteBuffer = MemoryUtil.memAlloc(rgbaByteCount(singleWidth, singleHeight));
        ByteOrder originalOrder = byteBuffer.order();
        try {
            byteBuffer.order(ByteOrder.BIG_ENDIAN);
            for (int y = 0; y < singleHeight; y++) {
                int rowStart = (startHeight + y) * entireWidth + startWidth;
                for (int x = 0; x < singleWidth; x++) {
                    // Move alpha to the last byte of the big-endian RGBA word.
                    byteBuffer.putInt(Integer.rotateLeft(pixelsRaw[rowStart + x], Byte.SIZE));
                }
            }
            bake(singleWidth, singleHeight, byteBuffer.order(originalOrder).flip());
        } finally {
            MemoryUtil.memFree(byteBuffer);
        }
    }

    private static int rgbaByteCount(int width, int height) {
        long pixelCount = (long) width * height;
        if (pixelCount > Integer.MAX_VALUE / 4) {
            throw new IllegalArgumentException("Texture region exceeds the RGBA buffer limit");
        }
        return (int) pixelCount * 4;
    }

    @MainThreadOnly
    private void generate(int width, int height, ByteBuffer byteBuffer, RgbaUploadBatch batch) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Texture dimensions must be positive");
        }
        if (byteBuffer != null) {
            validateDirectPixels(byteBuffer, width, height, 4);
        }

        GLCapabilities capabilities = GL.getCapabilities();
        long context = glfwGetCurrentContext();
        requireTextureContext(context, capabilities);
        boolean reuseTransferState = batch != null && LegacyColorTransfer.isSupported(capabilities);
        boolean reuseBinding = batch != null && batch.reuseBinding;
        int previousBinding = reuseBinding && batch.lastBinding != -1 && batch.capabilities == capabilities
                && batch.context == context ? batch.lastBinding : glGetInteger(GL_TEXTURE_BINDING_2D);
        int texture = glGenTextures();
        if (texture == 0) {
            throw new IllegalStateException("Cannot create an OpenGL texture");
        }
        try (PixelUnpackState unpack = reuseTransferState ? batch.unpack(capabilities, context)
                : PixelUnpackState.capture(capabilities, width, false);
             LegacyColorTransfer transfer = reuseTransferState ? batch.transfer
                     : byteBuffer == null ? null : LegacyColorTransfer.capture(capabilities)) {
            unpack.usePackedPixels();
            if (transfer != null) transfer.useIdentity();
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexParameterf(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameterf(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0,
                    GL_RGBA, GL_UNSIGNED_BYTE, byteBuffer);
            // A fresh level has width zero. TexImage2D defines both dimensions in one operation.
            if (glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) != width) {
                throw new IllegalStateException("Cannot upload OpenGL texture " + width + "x" + height);
            }
        } catch (RuntimeException | Error failure) {
            glBindTexture(GL_TEXTURE_2D, previousBinding);
            glDeleteTextures(texture);
            throw failure;
        }
        if (reuseBinding) {
            if (reuseTransferState) {
                batch.lastBinding = texture;
            } else {
                batch.rememberBinding(capabilities, context, texture);
            }
        }
        int previous = getGlTexture2DInt();
        setGlTexture2DInt(texture);
        textureContext = new TextureContext(context, context == 0L ? capabilities : null);
        setWidth(width);
        setHeight(height);
        if (previous != -1) {
            glDeleteTextures(previous);
        }
        setMemorySize(1L * width * height * 4);
        getResourceManager().load(this);
    }

    private GLCapabilities requireTextureContext() {
        GLCapabilities capabilities = GL.getCapabilities();
        if (textureContext != null) {
            requireTextureContext(glfwGetCurrentContext(), capabilities);
        }
        return capabilities;
    }

    private void requireTextureContext(long context, GLCapabilities capabilities) {
        if (textureContext != null && (textureContext.glfwContext() != context
                || (context == 0L && textureContext.capabilities() != capabilities))) {
            throw new IllegalStateException("The texture's owning OpenGL context must be current");
        }
    }

    private record TextureContext(long glfwContext, GLCapabilities capabilities) {
    }

    private static void validateDirectPixels(Buffer pixels, int width, int height, int elementsPerPixel) {
        if (!pixels.isDirect()) {
            throw new IllegalArgumentException("Texture pixels must be in a direct buffer");
        }
        if ((long) width * height > pixels.remaining() / elementsPerPixel) {
            throw new IllegalArgumentException("Not enough pixels for the texture");
        }
    }

    private record PixelUnpackState(int buffer, int alignment, int rowLength, int skipRows, int skipPixels,
                                    int swapBytes, int packedAlignment, int packedSwapBytes)
            implements AutoCloseable {
        static PixelUnpackState capture(GLCapabilities capabilities, int width, boolean swapBytes) {
            boolean pixelBufferSupported = capabilities.OpenGL21
                    || (capabilities.OpenGL15 && capabilities.GL_ARB_pixel_buffer_object);
            int buffer = pixelBufferSupported ? glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING) : 0;
            int alignment = glGetInteger(GL_UNPACK_ALIGNMENT);
            // RGBA bytes and packed ARGB integers both use four bytes per pixel.
            int packedAlignment = alignment == 8 && (width & 1) != 0 ? 4 : alignment;
            return new PixelUnpackState(buffer, alignment, glGetInteger(GL_UNPACK_ROW_LENGTH),
                    glGetInteger(GL_UNPACK_SKIP_ROWS), glGetInteger(GL_UNPACK_SKIP_PIXELS),
                    glGetInteger(GL_UNPACK_SWAP_BYTES), packedAlignment, swapBytes ? 1 : 0);
        }

        void usePackedPixels() {
            if (buffer != 0) {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            }
            setIfDifferent(GL_UNPACK_ALIGNMENT, alignment, packedAlignment);
            setIfDifferent(GL_UNPACK_ROW_LENGTH, rowLength, 0);
            setIfDifferent(GL_UNPACK_SKIP_ROWS, skipRows, 0);
            setIfDifferent(GL_UNPACK_SKIP_PIXELS, skipPixels, 0);
            setIfDifferent(GL_UNPACK_SWAP_BYTES, swapBytes, packedSwapBytes);
        }

        @Override
        public void close() {
            setIfDifferent(GL_UNPACK_ALIGNMENT, packedAlignment, alignment);
            setIfDifferent(GL_UNPACK_ROW_LENGTH, 0, rowLength);
            setIfDifferent(GL_UNPACK_SKIP_ROWS, 0, skipRows);
            setIfDifferent(GL_UNPACK_SKIP_PIXELS, 0, skipPixels);
            setIfDifferent(GL_UNPACK_SWAP_BYTES, packedSwapBytes, swapBytes);
            if (buffer != 0) {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, buffer);
            }
        }

        private static void setIfDifferent(int parameter, int current, int desired) {
            if (current != desired) {
                glPixelStorei(parameter, desired);
            }
        }
    }

    /**
     * <p>loadAsPictureTexture.</p>
     *
     * @param texture texture
     * @return if load succeeded
     */
    @MainThreadOnly
    public static boolean loadAsPictureTexture(Texture texture) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(texture);
        if (!texture.getResourceManager().isGameThread()) {
            return false;
        }

        ResourceInfo<Texture> resourceInfo = texture.getResourceInfo();
        assert (resourceInfo.getType().equals(STRING_PICTURE));

        var file = resourceInfo.getFileObject();
        if (file == null) {
            return false;
        }
        BufferedImage bufferedImage;
        try {
            bufferedImage = ImageDecoding.read(file.getContent());
        } catch (IOException e) {
            LOGGER.error("Cannot read picture texture: {}", resourceInfo, e);
            return false;
        }
        if (bufferedImage == null) {
            LOGGER.error("Unsupported picture texture format: {}", resourceInfo);
            return false;
        }
        final int entireWidth = bufferedImage.getWidth();
        final int entireHeight = bufferedImage.getHeight();
        // Subclasses may override the public ARGB crop upload.
        int imageType = bufferedImage.getType();
        if (texture.getClass() == Texture.class
                && (imageType == BufferedImage.TYPE_4BYTE_ABGR || imageType == BufferedImage.TYPE_3BYTE_BGR)
                && bufferedImage.getColorModel().getColorSpace().isCS_sRGB()) {
            ByteBuffer pixels = MemoryUtil.memAlloc(rgbaByteCount(entireWidth, entireHeight));
            try {
                if (imageType == BufferedImage.TYPE_3BYTE_BGR) {
                    copyBgrImageAsRgba(bufferedImage, pixels);
                } else {
                    copyAbgrImageAsRgba(bufferedImage, pixels);
                }
                texture.bake(entireWidth, entireHeight, pixels.flip());
            } finally {
                MemoryUtil.memFree(pixels);
            }
            return true;
        }
        final int[] pixelsRaw = bufferedImage.getRGB(0, 0, entireWidth,
                entireHeight, null, 0, entireWidth);
        texture.bake(entireWidth, entireHeight, entireWidth, entireHeight, 0, 0,
                pixelsRaw);

        return true;
    }

    private static void copyBgrImageAsRgba(BufferedImage image, ByteBuffer pixels) {
        var raster = image.getRaster();
        int width = image.getWidth();
        byte[] row = new byte[width * 3];
        ByteOrder originalOrder = pixels.order();
        pixels.order(ByteOrder.BIG_ENDIAN);
        for (int y = 0; y < image.getHeight(); y++) {
            // The raster returns RGB triples in band order.
            row = (byte[]) raster.getDataElements(0, y, width, 1, row);
            for (int i = 0; i < row.length; i += 3) {
                int red = Byte.toUnsignedInt(row[i]);
                int green = Byte.toUnsignedInt(row[i + 1]);
                int blue = Byte.toUnsignedInt(row[i + 2]);
                pixels.putInt((red << 24) | (green << 16) | (blue << 8) | 255);
            }
        }
        pixels.order(originalOrder);
    }

    static void copyAbgrImageAsRgba(BufferedImage image, ByteBuffer pixels) {
        var raster = image.getRaster();
        int width = image.getWidth();
        byte[] row = new byte[width * 4];
        for (int y = 0; y < image.getHeight(); y++) {
            // The raster returns components in RGBA order, independently of the backing offsets.
            row = (byte[]) raster.getDataElements(0, y, width, 1, row);
            pixels.put(row);
        }
    }

    /**
     * <p>loadAsPureColorTexture.</p>
     *
     * @param texture texture
     * @return if load succeeded
     */
    @MainThreadOnly
    public static boolean loadAsPureColorTexture(Texture texture) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(texture);
        if (!texture.getResourceManager().isGameThread()) {
            return false;
        }
        ResourceInfo<Texture> resourceInfo = texture.getResourceInfo();
        assert (resourceInfo.getType().equals(STRING_PURE_COLOR));
        String[] values = resourceInfo.getValues();
        assert (values.length >= 1);
        Color colorAwt = Colors.colorStringToColorAwt(values[0]);

        try (MemoryStack stack = MemoryStack.stackPush()) {
            texture.bake(1, 1, stack.bytes((byte) colorAwt.getRed(), (byte) colorAwt.getGreen(),
                    (byte) colorAwt.getBlue(), (byte) colorAwt.getAlpha()));
        }
        return true;
    }

    /**
     * <p>loadAsSvgTexture.</p>
     *
     * <p>Loads an SVG file and rasterizes it to an OpenGL texture.</p>
     *
     * <p>The resource info values can optionally specify the target width and height:
     * <ul>
     *   <li>values[0] = target width (optional, defaults to 256)</li>
     *   <li>values[1] = target height (optional, defaults to 256)</li>
     * </ul>
     *
     * @param texture texture
     * @return if load succeeded
     */
    @MainThreadOnly
    public static boolean loadAsSvgTexture(Texture texture) {
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(texture);
        if (!texture.getResourceManager().isGameThread()) {
            return false;
        }

        ResourceInfo<Texture> resourceInfo = texture.getResourceInfo();
        assert (resourceInfo.getType().equals(STRING_SVG));

        String[] values = resourceInfo.getValues();
        int targetWidth = svgDimension(values, 0);
        int targetHeight = svgDimension(values, 1);
        if ((long) targetWidth * targetHeight > Integer.MAX_VALUE / 4) {
            LOGGER.error("SVG dimensions exceed the texture buffer range: {}x{}", targetWidth, targetHeight);
            return false;
        }

        var file = resourceInfo.getFileObject();
        if (file == null) {
            return false;
        }
        try (InputStream inputStream = VfsInputStreams.open(file)) {
            BufferedImageTranscoder transcoder = new BufferedImageTranscoder(targetWidth, targetHeight);
            TranscoderInput input = new TranscoderInput(inputStream);
            transcoder.transcode(input, null);

            BufferedImage bufferedImage = transcoder.getBufferedImage();
            if (bufferedImage == null) {
                LOGGER.error("Failed to transcode SVG to BufferedImage: {}", resourceInfo);
                return false;
            }

            final int entireWidth = bufferedImage.getWidth();
            final int entireHeight = bufferedImage.getHeight();
            final int[] pixelsRaw = bufferedImage.getRGB(0, 0, entireWidth,
                    entireHeight, null, 0, entireWidth);
            texture.bake(entireWidth, entireHeight, entireWidth, entireHeight, 0, 0,
                    pixelsRaw);

            return true;
        } catch (IOException | TranscoderException e) {
            LOGGER.error("Texture.loadAsSvgTexture fails: {}", resourceInfo, e);
            return false;
        }
    }

    private static int svgDimension(String[] values, int index) {
        if (values != null && index < values.length) {
            try {
                int dimension = Integer.parseInt(values[index]);
                if (dimension > 0) {
                    return dimension;
                }
            } catch (NumberFormatException ignored) {
                // A malformed size uses the same default as a missing one.
            }
            LOGGER.warn("Invalid SVG texture dimension: {}", values[index]);
        }
        return DEFAULT_SVG_SIZE;
    }

    /**
     * Custom Batik transcoder that outputs a BufferedImage with specified dimensions.
     */
    private static class BufferedImageTranscoder extends ImageTranscoder {
        private BufferedImage bufferedImage;

        BufferedImageTranscoder(int targetWidth, int targetHeight) {
            addTranscodingHint(KEY_WIDTH, (float) targetWidth);
            addTranscodingHint(KEY_HEIGHT, (float) targetHeight);
        }

        @Override
        public BufferedImage createImage(int width, int height) {
            return new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        }

        @Override
        public void writeImage(BufferedImage img, TranscoderOutput output) {
            this.bufferedImage = img;
        }

        BufferedImage getBufferedImage() {
            return bufferedImage;
        }
    }

    /**
     * {@inheritDoc}
     * @throws IllegalStateException if the owning OpenGL context is not current
     */
    @Override
    public synchronized void forceClose() {
        if (this.getGlTexture2DInt() != -1) {
            requireTextureContext();
            glDeleteTextures(this.getGlTexture2DInt());
            this.setGlTexture2DInt(-1);
        }
        this.setMemorySize(0);
    }

}
