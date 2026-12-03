package com.xenoamess.cyan_potion.base.render;

import org.junit.jupiter.api.Test;

import java.awt.Rectangle;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.IndexColorModel;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImagePixelsTest {
    @Test
    void matchesArgbAlphaForStandardIndexedAndHighPrecisionImages() {
        var indexed = new IndexColorModel(2, 4, new byte[4], new byte[4], new byte[4],
                new byte[]{0, 39, 80, (byte) 255});
        var wide = new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_sRGB), new int[]{16, 16, 16, 16},
                true, false, Transparency.TRANSLUCENT, DataBuffer.TYPE_USHORT);
        var images = List.of(
                new BufferedImage(17, 11, BufferedImage.TYPE_4BYTE_ABGR),
                new BufferedImage(17, 11, BufferedImage.TYPE_4BYTE_ABGR_PRE),
                new BufferedImage(17, 11, BufferedImage.TYPE_INT_ARGB),
                new BufferedImage(17, 11, BufferedImage.TYPE_INT_ARGB_PRE),
                new BufferedImage(17, 11, BufferedImage.TYPE_3BYTE_BGR),
                new BufferedImage(17, 11, BufferedImage.TYPE_BYTE_INDEXED, indexed),
                new BufferedImage(17, 11, BufferedImage.TYPE_BYTE_BINARY, indexed),
                new BufferedImage(wide, wide.createCompatibleWritableRaster(17, 11), false, null));

        for (BufferedImage image : images) {
            int[] alphas = {1, 39, 40, 79, 80, 127, 128, 129, 254, 255};
            for (int y = 1; y < 9; y++) {
                for (int x = 2; x < 15; x++) {
                    int alpha = alphas[(x + y) % alphas.length];
                    image.setRGB(x, y, alpha << 24 | 0x4a73c9);
                }
            }
            checkAgainstArgb(image, new Rectangle(0, 0, image.getWidth(), image.getHeight()));
            checkAgainstArgb(image.getSubimage(4, 2, 11, 7), new Rectangle(1, 1, 9, 5));
        }
    }

    @Test
    void respectsInclusiveThresholdAndEmptyRegionOrigin() {
        var image = new BufferedImage(7, 5, BufferedImage.TYPE_4BYTE_ABGR);
        image.setRGB(2, 1, 0x4fffffff);
        image.setRGB(4, 3, 0x50000000);
        var region = new Rectangle(1, 1, 5, 3);
        assertEquals(new Rectangle(2, 1, 3, 3), ImagePixels.alphaBounds(image, region, 79));
        assertEquals(new Rectangle(4, 3, 1, 1), ImagePixels.alphaBounds(image, region, 80));
        assertEquals(new Rectangle(1, 1, 0, 0), ImagePixels.alphaBounds(image, region, 81));
        assertEquals(new Rectangle(3, 5, 0, 0), ImagePixels.alphaBounds(image, new Rectangle(3, 5, 4, 0), 0));
        assertThrows(IllegalArgumentException.class, () -> ImagePixels.alphaBounds(image, region, 256));
        assertThrows(IndexOutOfBoundsException.class,
                () -> ImagePixels.alphaBounds(image, new Rectangle(5, 1, 3, 2), 80));
    }

    @Test
    void findsHorizontalExtremesBetweenTheFirstAndLastOccupiedRows() {
        for (int type : new int[]{BufferedImage.TYPE_4BYTE_ABGR_PRE, BufferedImage.TYPE_INT_ARGB}) {
            var image = new BufferedImage(12, 10, type).getSubimage(2, 2, 8, 7);
            image.setRGB(4, 1, 0x50ffffff);
            image.setRGB(1, 2, 0x50ffffff);
            image.setRGB(6, 3, 0x51ffffff);
            image.setRGB(5, 5, 0x50ffffff);
            var region = new Rectangle(1, 0, 6, 7);
            assertEquals(new Rectangle(1, 1, 6, 5), ImagePixels.alphaBounds(image, region, 80));
            assertEquals(new Rectangle(6, 3, 1, 1), ImagePixels.alphaBounds(image, region, 81));
        }
    }

    @Test
    void honorsAnImageWithCustomArgbReads() {
        var image = new BufferedImage(6, 4, BufferedImage.TYPE_INT_RGB) {
            @Override public int getRGB(int x, int y) {
                return x == 4 && y == 2 ? 0x40000000 : 0;
            }
        };
        assertEquals(new Rectangle(4, 2, 1, 1), ImagePixels.alphaBounds(image, new Rectangle(1, 1, 5, 3), 64));
    }

    private static void checkAgainstArgb(BufferedImage image, Rectangle region) {
        for (int threshold : new int[]{0, 1, 40, 80, 127, 128, 129, 255}) {
            int left = region.x + region.width;
            int right = -1;
            int top = region.y + region.height;
            int bottom = -1;
            for (int y = region.y; y < region.y + region.height; y++) {
                for (int x = region.x; x < region.x + region.width; x++) {
                    if ((image.getRGB(x, y) >>> 24) >= threshold) {
                        left = Math.min(left, x);
                        right = Math.max(right, x);
                        top = Math.min(top, y);
                        bottom = Math.max(bottom, y);
                    }
                }
            }
            var expected = right < 0 ? new Rectangle(region.x, region.y, 0, 0)
                    : new Rectangle(left, top, right - left + 1, bottom - top + 1);
            assertEquals(expected, ImagePixels.alphaBounds(image, region, threshold),
                    () -> "Image type " + image.getType() + " with alpha threshold " + threshold);
        }
    }
}
