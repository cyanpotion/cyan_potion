package com.xenoamess.cyan_potion.base.render;

import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SvgTextureTest {
    @Test
    void scalesTheWholeDrawingWhenShrinkingOrEnlarging(@TempDir Path directory) throws IOException {
        Path svg = writeSvg(directory);
        assertTexture(svg, 8, 8, "8", "8");
        assertTexture(svg, 32, 32, "32", "32");
    }

    @Test
    void readsEachDimensionIndependently(@TempDir Path directory) throws IOException {
        Path svg = writeSvg(directory);
        assertTexture(svg, 12, 256, "12");
        assertTexture(svg, 256, 14, "invalid", "14");
    }

    @Test
    void rejectsDimensionsThatCannotFitInTheUploadBuffer(@TempDir Path directory) {
        var key = ResourceInfo.of(Texture.class, Texture.STRING_SVG,
                directory.resolve("unused.svg").toUri().toString(), "40000", "40000");
        var texture = new CapturingTexture(key);
        assertFalse(Texture.loadAsSvgTexture(texture));
        assertNull(texture.pixels);
    }

    private static Path writeSvg(Path directory) throws IOException {
        return Files.writeString(directory.resolve("two-colors.svg"), """
                <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16"
                     viewBox="0 0 16 16" preserveAspectRatio="none">
                    <rect x="0" width="8" height="16" fill="red"/>
                    <rect x="8" width="8" height="16" fill="blue"/>
                </svg>
                """);
    }

    private static void assertTexture(Path svg, int width, int height, String... dimensions) {
        var key = ResourceInfo.of(Texture.class, Texture.STRING_SVG, svg.toUri().toString(), dimensions);
        var texture = new CapturingTexture(key);
        assertTrue(Texture.loadAsSvgTexture(texture));
        assertEquals(width, texture.rasterWidth);
        assertEquals(height, texture.rasterHeight);
        assertEquals(0xffff0000, texture.pixels[0], "top left");
        assertEquals(0xff0000ff, texture.pixels[width - 1], "top right");
        assertEquals(0xff0000ff, texture.pixels[width * height - 1], "bottom right");
    }

    private static final class CapturingTexture extends Texture {
        private int rasterWidth;
        private int rasterHeight;
        private int[] pixels;

        private CapturingTexture(ResourceInfo<Texture> key) {
            super(new ResourceManager(null), key);
        }

        @Override
        public synchronized void bake(int singleWidth, int singleHeight, int entireWidth, int entireHeight,
                                      int startWidth, int startHeight, int[] pixelsRaw) {
            assertEquals(singleWidth, entireWidth);
            assertEquals(singleHeight, entireHeight);
            assertEquals(0, startWidth);
            assertEquals(0, startHeight);
            rasterWidth = singleWidth;
            rasterHeight = singleHeight;
            pixels = pixelsRaw;
        }
    }
}
