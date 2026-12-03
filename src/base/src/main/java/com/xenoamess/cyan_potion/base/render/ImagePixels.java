package com.xenoamess.cyan_potion.base.render;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.DirectColorModel;
import java.awt.image.IndexColorModel;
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

        Raster alpha = null;
        Raster packed = null;
        IndexColorModel palette = null;
        Raster indexed = null;
        if (image.getClass() == BufferedImage.class) {
            var colorModel = image.getColorModel();
            switch (image.getType()) {
                case BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_INT_ARGB_PRE -> {
                    if (colorModel.getClass() == DirectColorModel.class) packed = image.getRaster();
                }
                case BufferedImage.TYPE_4BYTE_ABGR, BufferedImage.TYPE_4BYTE_ABGR_PRE -> {
                    if (colorModel.getClass() == ComponentColorModel.class) {
                        alpha = image.getAlphaRaster();
                        if (alpha != null && alpha.getTransferType() == DataBuffer.TYPE_BYTE) {
                            return byteAlphaBounds(alpha, x, y, width, height, minimumAlpha);
                        }
                    }
                }
                case BufferedImage.TYPE_BYTE_INDEXED, BufferedImage.TYPE_BYTE_BINARY -> {
                    if (colorModel.getClass() == IndexColorModel.class) {
                        palette = (IndexColorModel) colorModel;
                        indexed = image.getRaster();
                    }
                }
                default -> { }
            }
        }
        // A packed ARGB row retains alpha in the high byte.
        int alphaShift = packed == null ? 0 : 24;
        int[] samples = new int[width];
        int left = width;
        int right = -1;
        int top = height;
        int bottom = -1;
        for (int row = 0; row < height; row++) {
            if (packed != null) {
                packed.getDataElements(x, y + row, width, 1, samples);
            } else if (alpha != null) {
                alpha.getSamples(x, y + row, width, 1, 0, samples);
            } else if (palette != null) {
                indexed.getSamples(x, y + row, width, 1, 0, samples);
                for (int column = 0; column < width; column++) {
                    samples[column] = palette.getAlpha(samples[column]);
                }
            } else {
                for (int column = 0; column < width; column++) {
                    samples[column] = image.getRGB(x + column, y + row) >>> 24;
                }
            }
            int first = 0;
            while (first < width && (samples[first] >>> alphaShift) < minimumAlpha) first++;
            if (first == width) continue;

            int last = width - 1;
            while ((samples[last] >>> alphaShift) < minimumAlpha) last--;
            left = Math.min(left, first);
            right = Math.max(right, last);
            top = Math.min(top, row);
            bottom = row;
        }
        if (right < 0) return new Rectangle(x, y, 0, 0);
        return new Rectangle(x + left, y + top, right - left + 1, bottom - top + 1);
    }

    private static Rectangle byteAlphaBounds(Raster alpha, int x, int y, int width, int height, int minimumAlpha) {
        int endX = x + width;
        int endY = y + height;
        int left = endX;
        int top = y;
        for (; top < endY; top++) {
            left = leftmostAlpha(alpha, top, x, endX, minimumAlpha);
            if (left < endX) break;
        }
        if (top == endY) return new Rectangle(x, y, 0, 0);

        int right = rightmostAlpha(alpha, top, left, endX - 1, minimumAlpha);
        int bottom = endY - 1;
        for (; bottom > top; bottom--) {
            int first = leftmostAlpha(alpha, bottom, x, endX, minimumAlpha);
            if (first == endX) continue;
            left = Math.min(left, first);
            right = rightmostAlpha(alpha, bottom, Math.max(right, first), endX - 1, minimumAlpha);
            break;
        }

        // Once the vertical bounds are known, only samples outside the horizontal bounds can extend them.
        for (int row = top + 1; row < bottom && (left > x || right < endX - 1); row++) {
            left = leftmostAlpha(alpha, row, x, left, minimumAlpha);
            right = rightmostAlpha(alpha, row, right, endX - 1, minimumAlpha);
        }
        return new Rectangle(left, top, right - left + 1, bottom - top + 1);
    }

    private static int leftmostAlpha(Raster alpha, int y, int start, int limit, int minimumAlpha) {
        for (int x = start; x < limit; x++) {
            if (alpha.getSample(x, y, 0) >= minimumAlpha) return x;
        }
        return limit;
    }

    private static int rightmostAlpha(Raster alpha, int y, int limit, int start, int minimumAlpha) {
        for (int x = start; x > limit; x--) {
            if (alpha.getSample(x, y, 0) >= minimumAlpha) return x;
        }
        return limit;
    }
}
