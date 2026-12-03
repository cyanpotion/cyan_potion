package com.xenoamess.cyan_potion.base.render;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FramebufferCapturePngTest {
    private static final int PNG_IMAGE_DATA = 0x49444154; // IDAT

    @Test
    void sharedEncoderKeepsRgbAndArgbPixels() throws Exception {
        int[] pixels = {0x00702ABC, 0x80DE781E, 0xFFE8914D, 0xFFFFFFFF, 0xFF000000, 0x3045DAF9};
        for (int type : new int[]{BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB}) {
            var source = new BufferedImage(3, 2, type);
            source.setRGB(0, 0, 3, 2, pixels, 0, 3);

            var readBack = ImageIO.read(new ByteArrayInputStream(FramebufferCapture.encodePng(source)));

            assertNotNull(readBack);
            assertEquals(3, readBack.getWidth());
            assertEquals(2, readBack.getHeight());
            assertEquals(source.getColorModel().hasAlpha(), readBack.getColorModel().hasAlpha());
            assertArrayEquals(source.getRGB(0, 0, 3, 2, null, 0, 3),
                    readBack.getRGB(0, 0, 3, 2, null, 0, 3));
        }
    }

    @Test
    void sharedEncoderKeepsPixelsAcrossPngDataChunks() throws Exception {
        int width = 512;
        int height = 384;
        int[] pixels = new Random(129L).ints(width * height).toArray();
        var source = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, width, height, pixels, 0, width);

        byte[] png = FramebufferCapture.encodePng(source);
        var chunks = ByteBuffer.wrap(png);
        chunks.position(Long.BYTES); // PNG signature
        int imageDataChunks = 0;
        while (chunks.hasRemaining()) {
            int dataLength = chunks.getInt();
            if (chunks.getInt() == PNG_IMAGE_DATA) {
                imageDataChunks++;
            }
            chunks.position(chunks.position() + dataLength + Integer.BYTES); // Chunk data and CRC
        }
        assertTrue(imageDataChunks > 1);

        var readBack = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(readBack);
        assertEquals(width, readBack.getWidth());
        assertEquals(height, readBack.getHeight());
        assertArrayEquals(pixels, readBack.getRGB(0, 0, width, height, null, 0, width));
    }
}
