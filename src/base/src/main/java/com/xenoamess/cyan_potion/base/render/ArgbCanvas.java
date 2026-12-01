package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.commons.main_thread_only.MainThreadOnly;
import com.xenoamess.cyan_potion.base.GamePerformanceProbe;
import org.lwjgl.BufferUtils;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Objects;
import java.util.function.Consumer;

/** A retained Java2D canvas with clipped drawing and rectangular uploads to a level-zero texture. */
public final class ArgbCanvas {
    private final Rectangle extent;
    private final BufferedImage image;
    private final int[] pixels;
    private final IntBuffer staging;
    private Rectangle dirty;
    private Texture uploadedTexture;
    private long uploadedRevision;

    public ArgbCanvas(int width, int height) {
        if (width <= 0 || height <= 0 || (long) width * height > Integer.MAX_VALUE / Integer.BYTES) {
            throw new IllegalArgumentException("Canvas dimensions must fit a packed ARGB buffer");
        }
        extent = new Rectangle(width, height);
        image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        staging = BufferUtils.createIntBuffer(width * height);
    }

    /** Draws using canvas coordinates and marks the full canvas for upload. */
    public void draw(Consumer<Graphics2D> painter) {
        draw(extent, painter);
    }

    /**
     * Draws inside the intersection of the requested rectangle and the canvas, using canvas coordinates.
     * Include the previous footprint when moving or erasing content.
     */
    public void draw(Rectangle bounds, Consumer<Graphics2D> painter) {
        Objects.requireNonNull(painter, "painter");
        Rectangle region = extent.intersection(bounds);
        if (region.isEmpty()) {
            return;
        }
        dirty = dirty == null ? region : dirty.union(region);
        long started = GamePerformanceProbe.beginWork();
        var surface = extent.equals(region) ? image : image.getSubimage(region.x, region.y, region.width, region.height);
        Graphics2D graphics = surface.createGraphics();
        try {
            graphics.translate(-region.x, -region.y);
            painter.accept(graphics);
        } finally {
            graphics.dispose();
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.CANVAS_RENDER, started);
        }
    }

    /**
     * Uploads pending pixels on the render thread. Use the canvas and its destination on the same thread.
     * Initial upload, replacement storage and changes by other texture upload methods republish the entire canvas.
     *
     * @return the number of bytes submitted for upload, or zero when the canvas was already current
     */
    @MainThreadOnly
    public long uploadTo(Texture texture) {
        Objects.requireNonNull(texture, "texture");
        boolean allocate = !texture.isInMemory() || texture.getGlTexture2DInt() == -1
                || texture.getWidth() != extent.width || texture.getHeight() != extent.height;
        long revision = texture.pixelRevision();
        Rectangle region = allocate || texture != uploadedTexture || revision != uploadedRevision ? extent : dirty;
        if (region == null) {
            return 0;
        }
        long started = GamePerformanceProbe.beginWork();
        try {
            if (allocate) {
                texture.bake(extent.width, extent.height, (ByteBuffer) null);
            }
            copyPixels(region);
            texture.updateArgbPixels(region.x, region.y, region.width, region.height, staging);
            uploadedTexture = texture;
            uploadedRevision = texture.pixelRevision();
            dirty = null;
            return (long) region.width * region.height * Integer.BYTES;
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.TEXTURE_UPLOAD, started);
        }
    }

    private void copyPixels(Rectangle region) {
        staging.clear();
        int firstPixel = region.y * extent.width + region.x;
        if (region.width == extent.width) {
            staging.put(pixels, firstPixel, region.width * region.height);
        } else {
            for (int y = 0; y < region.height; y++) {
                staging.put(pixels, firstPixel + y * extent.width, region.width);
            }
        }
        staging.flip();
    }
}
