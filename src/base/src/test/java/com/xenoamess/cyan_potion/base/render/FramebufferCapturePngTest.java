package com.xenoamess.cyan_potion.base.render;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class FramebufferCapturePngTest {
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
}
