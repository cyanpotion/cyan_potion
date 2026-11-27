package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RpgAtlasLayoutTest {
    @Test
    void rejectsIncompleteTileGridsBeforeAnyUpload(@TempDir Path directory) throws IOException {
        try (var manager = new GameManager()) {
            int[][] dimensions = {{8, 8}, {33, 60}, {32, 7}};
            for (int[] size : dimensions) {
                Path file = directory.resolve("tiles-" + size[0] + "-" + size[1] + ".png");
                assertTrue(ImageIO.write(new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_ARGB),
                        "png", file.toFile()));
                Texture texture = tile(manager, file);

                var failure = assertThrows(IllegalArgumentException.class,
                        () -> TextureUtils.loadAsTilesetTextures8(texture));
                assertTrue(failure.getMessage().contains(file.getFileName().toString()));
                assertTrue(manager.getResourceManager().getInMemoryResources().isEmpty());
            }
        }
    }

    @Test
    void reportsTheSourceOfAnUnreadableAtlas(@TempDir Path directory) {
        try (var manager = new GameManager()) {
            Texture texture = tile(manager, directory.resolve("missing.png"));

            var failure = assertThrows(IllegalStateException.class, () -> TextureUtils.loadAsTilesetTextures8(texture));
            assertTrue(failure.getMessage().contains("missing.png"));
            assertNotNull(failure.getCause());
            assertTrue(manager.getResourceManager().getInMemoryResources().isEmpty());
        }
    }

    private static Texture tile(GameManager manager, Path path) {
        return manager.getResourceManager().fetchResource(Texture.class, TextureUtils.STRING_B,
                path.toUri().toString(), "0", "0");
    }
}
