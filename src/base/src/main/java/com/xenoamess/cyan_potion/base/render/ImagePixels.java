package com.xenoamess.cyan_potion.base.render;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DirectColorModel;
import java.awt.image.Raster;
import java.util.Objects;

/** Pixel operations on Java2D images. */
public final class ImagePixels {
    private ImagePixels() {
    }

    /**
     * Returns the smallest rectangle covering pixels in the region whose ARGB alpha is at least
     * the specified value. The result uses image coordinates. If no pixel qualifies, it is a
     * zero-sized rectangle at the region's origin.
     *
     * @param image the source image
     * @param region the rectangle to scan within the image
     * @param minimumAlpha the inclusive alpha threshold from 0 to 255
     * @return the bounds of the qualifying pixels
     */
    public static Rectangle alphaBounds(BufferedImage image, Rectangle region, int minimumAlpha) {
        int x = region.x;
        int y = region.y;
        int width = region.width;
        int height = region.height;
        Objects.checkFromIndexSize(x, width, image.getWidth());
        Objects.checkFromIndexSize(y, height, image.getHeight());
        if (minimumAlpha < 0 || minimumAlpha > 255) {
            throw new IllegalArgumentException("Alpha threshold outside the range 0 to 255");
        }
        if (width == 0 || height == 0) return new Rectangle(x, y, 0, 0);
        if (minimumAlpha == 0 || (image.getClass() == BufferedImage.class && !image.getColorModel().hasAlpha())) {
            return new Rectangle(x, y, width, height);
        }

        Raster alpha = alphaRaster8Bit(image);
        int[] samples = new int[width];
        int left = width;
        int right = -1;
        int top = height;
        int bottom = -1;
        for (int row = 0; row < height; row++) {
            if (alpha != null) {
                alpha.getSamples(x, y + row, width, 1, 0, samples);
            } else {
                for (int column = 0; column < width; column++) {
                    samples[column] = image.getRGB(x + column, y + row) >>> 24;
                }
            }
            int first = 0;
            while (first < width && samples[first] < minimumAlpha) first++;
            if (first == width) continue;

            int last = width - 1;
            while (samples[last] < minimumAlpha) last--;
            left = Math.min(left, first);
            right = Math.max(right, last);
            top = Math.min(top, row);
            bottom = row;
        }
        if (right < 0) return new Rectangle(x, y, 0, 0);
        return new Rectangle(x + left, y + top, right - left + 1, bottom - top + 1);
    }

    private static Raster alphaRaster8Bit(BufferedImage image) {
        if (image.getClass() != BufferedImage.class) return null;
        // These built-in formats store the same eight-bit alpha that getRGB returns.
        return switch (image.getType()) {
            case BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_INT_ARGB_PRE ->
                    image.getColorModel().getClass() == DirectColorModel.class ? image.getAlphaRaster() : null;
            case BufferedImage.TYPE_4BYTE_ABGR, BufferedImage.TYPE_4BYTE_ABGR_PRE ->
                    image.getColorModel().getClass() == ComponentColorModel.class ? image.getAlphaRaster() : null;
            default -> null;
        };
    }
}
