package com.xenoamess.cyan_potion.base.memory;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.audio.WaveData;
import com.xenoamess.cyan_potion.base.render.Texture;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.FileSystemOptions;
import org.apache.commons.vfs2.provider.ram.RamFileProvider;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.Buffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileAssetRecoveryTest {
    @Test
    void fileBackedTexturesAndAudioCanLoadAfterTheirProviderRecovers() throws Exception {
        String scheme = "cyan-potion-asset-recovery";
        var available = new AtomicBoolean();
        ResourceManager.getFILE_SYSTEM_MANAGER().addProvider(scheme, new RamFileProvider() {
            @Override
            public FileObject findFile(FileObject base, String uri, FileSystemOptions options)
                    throws FileSystemException {
                if (!available.get()) {
                    throw new FileSystemException("Transient asset test failure");
                }
                return super.findFile(base, uri, options);
            }
        });
        String root = scheme + ":///";
        try (var game = new GameManager()) {
            Texture.PUT_TEXTURE_LOADERS.apply(game);
            WaveData.PUT_WAVEDATA_LOADER_MUSIC.apply(game);
            var resources = game.getResourceManager();
            var raster = new CapturingTexture(resources, Texture.STRING_PICTURE, root + "sprite.png");
            var svg = new CapturingTexture(resources, Texture.STRING_SVG, root + "icon.svg", "2", "1");
            var wave = new CapturingWave(resources, root + "cue.wav");
            resources.putResource(raster.getResourceInfo(), raster);
            resources.putResource(svg.getResourceInfo(), svg);
            resources.putResource(wave.getResourceInfo(), wave);

            assertAll(() -> assertFalse(raster.load()), () -> assertFalse(svg.load()), () -> assertFalse(wave.load()));
            assertTrue(resources.getInMemoryResources().isEmpty());

            available.set(true);
            int[] colors = {0xffff0000, 0xff0000ff};
            var image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, 2, 1, colors, 0, 2);
            try (var pngFile = ResourceManager.resolveFile(root + "sprite.png");
                 var output = pngFile.getContent().getOutputStream()) {
                assertTrue(ImageIO.write(image, "png", output));
            }
            try (var svgFile = ResourceManager.resolveFile(root + "icon.svg");
                 var output = svgFile.getContent().getOutputStream()) {
                output.write("""
                        <svg xmlns="http://www.w3.org/2000/svg" width="2" height="1">
                          <rect width="1" height="1" fill="red"/>
                          <rect x="1" width="1" height="1" fill="blue"/>
                        </svg>
                        """.getBytes(StandardCharsets.UTF_8));
            }
            try (var waveFile = ResourceManager.resolveFile(root + "cue.wav");
                 var output = waveFile.getContent().getOutputStream();
                 var input = new AudioInputStream(new ByteArrayInputStream(new byte[]{1, 2, 3, 4}),
                         new AudioFormat(8000, 16, 1, true, false), 2)) {
                assertTrue(AudioSystem.write(input, AudioFileFormat.Type.WAVE, output) > 0);
            }

            assertAll(() -> assertTrue(raster.load()), () -> assertTrue(svg.load()), () -> assertTrue(wave.load()));
            assertArrayEquals(colors, raster.pixels);
            assertArrayEquals(colors, svg.pixels);
            assertEquals(8000, wave.sampleRate);
            assertEquals(3, resources.usage().residentResources());
        }
    }

    private static final class CapturingTexture extends Texture {
        private int[] pixels;

        private CapturingTexture(ResourceManager manager, String type, String uri, String... dimensions) {
            super(manager, ResourceInfo.of(Texture.class, type, uri, dimensions));
        }

        @Override
        public synchronized void bake(int width, int height, int sourceWidth, int sourceHeight, int x, int y,
                                      int[] argb) {
            pixels = argb.clone();
            setMemorySize((long) pixels.length * Integer.BYTES);
        }
    }

    private static final class CapturingWave extends WaveData {
        private int sampleRate;

        private CapturingWave(ResourceManager manager, String uri) {
            super(manager, ResourceInfo.of(WaveData.class, STRING_MUSIC, uri));
        }

        @Override
        public synchronized void bake(Buffer data, int format, int rate) {
            assertTrue(data.hasRemaining());
            sampleRate = rate;
            setMemorySize(data.remaining());
        }
    }
}
