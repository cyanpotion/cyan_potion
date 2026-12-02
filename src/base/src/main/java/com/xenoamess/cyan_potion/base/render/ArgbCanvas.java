package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.commons.main_thread_only.MainThreadOnly;
import com.xenoamess.cyan_potion.base.GamePerformanceProbe;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** A retained Java2D canvas with clipped drawing and rectangular uploads to a level-zero texture. */
public final class ArgbCanvas {
    private static final int MAX_DIRTY_REGIONS = 8;
    private final Rectangle extent;
    private final BufferedImage image;
    private final int[] pixels;
    private final List<Rectangle> dirty = new ArrayList<>();
    private Texture uploadedTexture;
    private long uploadedRevision;

    public ArgbCanvas(int width, int height) {
        if (width <= 0 || height <= 0 || (long) width * height > Integer.MAX_VALUE / Integer.BYTES) {
            throw new IllegalArgumentException("Canvas dimensions must fit a packed ARGB buffer");
        }
        extent = new Rectangle(width, height);
        image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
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
        markDirty(region);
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
        List<Rectangle> regions = allocate || texture != uploadedTexture || revision != uploadedRevision
                ? List.of(extent) : dirty;
        if (regions.isEmpty()) {
            return 0;
        }
        long started = GamePerformanceProbe.beginWork();
        try {
            if (allocate) {
                texture.bake(extent.width, extent.height, (ByteBuffer) null);
            }
            long bytes = texture.updateCanvasPixels(pixels, regions);
            uploadedTexture = texture;
            uploadedRevision = texture.pixelRevision();
            dirty.clear();
            return bytes;
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.TEXTURE_UPLOAD, started);
        }
    }

    private void markDirty(Rectangle region) {
        for (int index = 0; index < dirty.size(); ) {
            Rectangle other = dirty.get(index);
            if (canMergeWithoutExtraPixels(region, other)) {
                region = region.union(other);
                dirty.remove(index);
                // Recheck earlier regions because the merge can change their upload cost.
                index = 0;
            } else {
                index++;
            }
        }
        if (dirty.size() == MAX_DIRTY_REGIONS) {
            for (Rectangle other : dirty) {
                region = region.union(other);
            }
            dirty.clear();
        }
        dirty.add(region);
    }

    private static boolean canMergeWithoutExtraPixels(Rectangle a, Rectangle b) {
        int width = Math.max(a.x + a.width, b.x + b.width) - Math.min(a.x, b.x);
        int height = Math.max(a.y + a.height, b.y + b.height) - Math.min(a.y, b.y);
        return (long) width * height <= (long) a.width * a.height + (long) b.width * b.height;
    }
}
