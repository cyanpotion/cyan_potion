package com.xenoamess.cyan_potion.demo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated("Temporarily changes the ImageIO cache settings")
class DemoScreenshotTest {
    @Test
    void preservesPixelsWhenTheConfiguredDiskCacheDisappears(@TempDir Path directory) throws IOException {
        var frame = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = {0x553366cc, 0xff228811};
        frame.setRGB(0, 0, 2, 1, pixels, 0, 2);
        var previousDirectory = ImageIO.getCacheDirectory();
        boolean previousUseCache = ImageIO.getUseCache();
        Path cachedFiles = Files.createDirectory(directory.resolve("image-cache"));

        byte[] png;
        try {
            ImageIO.setCacheDirectory(cachedFiles.toFile());
            ImageIO.setUseCache(true);
            Files.delete(cachedFiles);
            png = DemoScreenshot.encodePng(frame);
            assertEquals(cachedFiles.toFile(), ImageIO.getCacheDirectory());
            assertTrue(ImageIO.getUseCache());
        } finally {
            ImageIO.setCacheDirectory(previousDirectory);
            ImageIO.setUseCache(previousUseCache);
        }

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(2, decoded.getWidth());
        assertEquals(1, decoded.getHeight());
        assertArrayEquals(pixels, decoded.getRGB(0, 0, 2, 1, null, 0, 2));
    }
}
