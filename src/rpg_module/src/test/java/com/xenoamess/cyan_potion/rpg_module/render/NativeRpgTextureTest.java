package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeRpgTextureTest {
    @Test
    void uploadsTheWalkingAtlasOnTheContextOwner(@TempDir Path directory) throws IOException {
        Path atlasPath = directory.resolve("walking.png");
        assertTrue(ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_ARGB), "png", atlasPath.toFile()));
        withContext(() -> {
            try (GameManager manager = new GameManager()) {
                ResourceManager resources = manager.getResourceManager();
                Texture firstFrame = resources.fetchResource(Texture.class, TextureUtils.STRING_CHARACTER,
                        atlasPath.toUri().toString(), "0", "0");
                assertTrue(TextureUtils.loadAsWalkingTexture(firstFrame));
                assertEquals(96, resources.getInMemoryResources().size());
                assertEquals(1, firstFrame.getWidth());
                assertEquals(1, firstFrame.getHeight());
                assertTrue(GL11.glIsTexture(firstFrame.getGlTexture2DInt()));
                assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            }
        });
    }

    @Test
    void readsBackEveryA2Variant(@TempDir Path directory) throws IOException {
        Path atlas = RpgAtlasLayoutTest.writeA2Atlas(directory);
        withContext(() -> {
            try (GameManager manager = new GameManager(); MemoryStack stack = MemoryStack.stackPush()) {
                ResourceManager resources = manager.getResourceManager();
                Texture firstTile = resources.fetchResource(Texture.class, RpgAtlasLayoutTest.a2Info(atlas, 0, 0));
                assertTrue(TextureUtils.loadAsTilesetTexturesA2(firstTile));
                assertEquals(1536, resources.getInMemoryResources().size());
                assertEquals(98_304L, resources.getTotalMemorySize());
                CRC32 checksum = new CRC32();
                var pixels = stack.malloc(64);
                for (int group = 0; group < 32; group++) {
                    for (int variant = 0; variant < 48; variant++) {
                        Texture tile = resources.fetchResource(Texture.class,
                                RpgAtlasLayoutTest.a2Info(atlas, group, variant));
                        assertEquals(4, tile.getWidth());
                        assertEquals(4, tile.getHeight());
                        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tile.getGlTexture2DInt());
                        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                        RpgAtlasLayoutTest.updateChecksum(checksum, pixels);
                    }
                }
                assertEquals(RpgAtlasLayoutTest.A2_RGBA_CHECKSUM, checksum.getValue());
                assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            }
        });
    }

    @Test
    void readsBackEveryRegularAtlasTile(@TempDir Path directory) throws IOException {
        Path cAtlas = RpgAtlasLayoutTest.writeRegularCAtlas(directory);
        withContext(() -> {
            assertRegularAtlasReadback(RpgAtlasLayoutTest.stockAtlas("rpd_tileset_A5"), TextureUtils.STRING_A5, 1);
            assertRegularAtlasReadback(RpgAtlasLayoutTest.stockAtlas("rpd_tileset_B"), TextureUtils.STRING_B, 2);
            assertRegularAtlasReadback(cAtlas, TextureUtils.STRING_C, 2);
        });
    }

    private static void assertRegularAtlasReadback(Path atlas, String type, int groups) {
        BufferedImage source = assertDoesNotThrow(() -> ImageIO.read(atlas.toFile()));
        int tileSize = source.getWidth() / (8 * groups);
        try (GameManager manager = new GameManager(); MemoryStack stack = MemoryStack.stackPush()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            ResourceManager resources = manager.getResourceManager();
            var tiles = TextureUtils.getTilesetTextures8(resources, type, atlas.toUri().toString(), groups);
            assertTrue(TextureUtils.loadAsTilesetTextures8(tiles.get(0)));
            assertEquals(tiles.size(), resources.getInMemoryResources().size());
            CRC32 checksum = new CRC32();
            var pixels = stack.malloc(tileSize * tileSize * 4);
            for (Texture tile : tiles) {
                assertEquals(tileSize, tile.getWidth());
                assertEquals(tileSize, tile.getHeight());
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, tile.getGlTexture2DInt());
                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                RpgAtlasLayoutTest.updateChecksum(checksum, pixels);
            }
            assertEquals(RpgAtlasLayoutTest.regularAtlasChecksum(source, groups), checksum.getValue());
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        }
    }

    private static void withContext(Runnable operation) {
        assertTrue(GLFW.glfwInit());
        long window = 0;
        try {
            GLFW.glfwDefaultWindowHints();
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            window = GLFW.glfwCreateWindow(64, 64, "RPG texture test", 0, 0);
            assertNotEquals(0L, window);
            GLFW.glfwMakeContextCurrent(window);
            GL.createCapabilities();

            operation.run();
        } finally {
            if (window != 0) {
                GLFW.glfwMakeContextCurrent(0);
                GL.setCapabilities(null);
                GLFW.glfwDestroyWindow(window);
            }
            GLFW.glfwTerminate();
        }
    }
}
