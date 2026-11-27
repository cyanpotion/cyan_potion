package com.xenoamess.cyan_potion.demo;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Encodes a detached demo framebuffer without an ImageIO disk cache. */
public final class DemoScreenshot {
    private DemoScreenshot() {
    }

    public static byte[] encodePng(BufferedImage image) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var stream = new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(image, "png", stream)) {
                throw new IOException("No PNG encoder available");
            }
        }
        return bytes.toByteArray();
    }
}
