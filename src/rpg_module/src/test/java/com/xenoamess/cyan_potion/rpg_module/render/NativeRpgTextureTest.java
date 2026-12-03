package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.rpg_module.plugins.CodePlugins;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeRpgTextureTest {
    @Test
    void reloadsTheRequestedAtlasInstanceAfterReplacingItsRegistration(@TempDir Path directory) throws IOException {
        Path walking = directory.resolve("walking.png");
        Path a2 = RpgAtlasLayoutTest.writeA2Atlas(directory);
        Path tiles = directory.resolve("tiles.png");
        var walkingImage = new BufferedImage(24, 16, BufferedImage.TYPE_INT_ARGB);
        var tilesImage = new BufferedImage(32, 4, BufferedImage.TYPE_INT_ARGB);
        walkingImage.setRGB(8, 4, 0x8042A575);
        tilesImage.setRGB(18, 2, 0x705290CB);
        assertTrue(ImageIO.write(walkingImage, "png", walking.toFile()));
        assertTrue(ImageIO.write(tilesImage, "png", tiles.toFile()));

        withContext(() -> assertAll(
                () -> assertAtlasInstanceReload(walking, TextureUtils.STRING_CHARACTER, "1", "7"),
                () -> assertAtlasInstanceReload(a2, TextureUtils.STRING_A2, "0", "5"),
                () -> assertAtlasInstanceReload(tiles, TextureUtils.STRING_B, "1", "9")));
    }

    private static void assertAtlasInstanceReload(Path atlas, String type, String group, String variant) {
        try (var manager = new GameManager()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            CodePlugins.PLUGIN_RPG_MODULE_TEXTURE_LOADERS.apply(manager);
            var resources = manager.getResourceManager();
            var descriptor = ResourceInfo.of(Texture.class, type, atlas.toUri().toString(), group, variant);
            var original = resources.fetchResource(descriptor);
            var replacement = new Texture(resources, descriptor) { };
            resources.putResource(descriptor, replacement);

            assertAll(type,
                    () -> {
                        assertTrue(original.load());
                        assertAll(
                                () -> assertTrue(GL11.glIsTexture(original.getGlTexture2DInt()), "Original GPU texture"),
                                () -> assertFalse(replacement.isInMemory(), "Replacement remains unloaded"),
                                () -> assertSame(replacement, resources.getResource(descriptor)));
                    },
                    () -> {
                        replacement.close();
                        assertTrue(replacement.load(), "The registered subclass can load its own texture");
                        assertTrue(GL11.glIsTexture(replacement.getGlTexture2DInt()), "Replacement GPU texture");
                        assertNotEquals(original.getGlTexture2DInt(), replacement.getGlTexture2DInt());
                        assertEquals(textureChecksum(original), textureChecksum(replacement));
                        assertSame(replacement, resources.getResource(descriptor));
                    });
        }
    }

    private static long textureChecksum(Texture texture) {
        try (var stack = MemoryStack.stackPush()) {
            int handle = texture.getGlTexture2DInt();
            assertTrue(GL11.glIsTexture(handle));
            ByteBuffer pixels = stack.malloc(texture.getWidth() * texture.getHeight() * Integer.BYTES);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, handle);
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            var checksum = new CRC32();
            RpgAtlasLayoutTest.updateChecksum(checksum, pixels);
            return checksum.getValue();
        }
    }

    @Test
    void rejectsInvalidAtlasRequestsBeforeUploadingOrRegisteringSiblings(@TempDir Path directory) throws IOException {
        Path walking = directory.resolve("walking.png");
        Path single = directory.resolve("$single.png");
        Path a2 = RpgAtlasLayoutTest.writeA2Atlas(directory);
        Path a5 = directory.resolve("a5.png");
        Path bc = directory.resolve("tiles.png");
        assertTrue(ImageIO.write(new BufferedImage(12, 8, BufferedImage.TYPE_INT_ARGB), "png", walking.toFile()));
        assertTrue(ImageIO.write(new BufferedImage(3, 4, BufferedImage.TYPE_INT_ARGB), "png", single.toFile()));
        assertTrue(ImageIO.write(new BufferedImage(16, 2, BufferedImage.TYPE_INT_ARGB), "png", a5.toFile()));
        assertTrue(ImageIO.write(new BufferedImage(32, 2, BufferedImage.TYPE_INT_ARGB), "png", bc.toFile()));

        withContext(() -> assertAll(
                () -> assertInvalidAtlasRequest(walking, TextureUtils.STRING_CHARACTER, "8", "0"),
                () -> assertInvalidAtlasRequest(walking, TextureUtils.STRING_CHARACTER, "0", "12"),
                () -> assertInvalidAtlasRequest(walking, TextureUtils.STRING_CHARACTER, "0"),
                () -> assertInvalidAtlasRequest(single, TextureUtils.STRING_CHARACTER, "05", "0"),
                () -> assertInvalidAtlasRequest(a2, TextureUtils.STRING_A2, "32", "0"),
                () -> assertInvalidAtlasRequest(a2, TextureUtils.STRING_A2, "0", "48"),
                () -> assertInvalidAtlasRequest(a2, TextureUtils.STRING_A2, "00", "0"),
                () -> assertInvalidAtlasRequest(a5, TextureUtils.STRING_A5, "1", "0"),
                () -> assertUnavailableAtlasRequest(bc, TextureUtils.STRING_B,
                        texture -> assertFalse(texture.load()), "0", "8"),
                () -> assertInvalidAtlasRequest(bc, TextureUtils.STRING_C, "0", "invalid")));
    }

    private static void assertInvalidAtlasRequest(Path atlas, String type, String... selection) {
        assertUnavailableAtlasRequest(atlas, type, texture -> {
            var invalid = assertThrows(IllegalArgumentException.class, texture::load);
            assertTrue(invalid.getMessage().contains(atlas.getFileName().toString()));
        }, selection);
    }

    private static void assertUnavailableAtlasRequest(Path atlas, String type, Consumer<Texture> attempt,
                                                      String... selection) {
        try (var manager = new GameManager()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            CodePlugins.PLUGIN_RPG_MODULE_TEXTURE_LOADERS.apply(manager);
            var resources = manager.getResourceManager();
            var descriptor = ResourceInfo.of(Texture.class, type, atlas.toUri().toString(), selection);
            var texture = resources.fetchResource(descriptor);
            var expectedUsage = resources.usage();
            assertAll(descriptor.toString(),
                    () -> attempt.accept(texture),
                    () -> assertFalse(texture.isInMemory()),
                    () -> assertEquals(-1, texture.getGlTexture2DInt()),
                    () -> assertEquals(expectedUsage, resources.usage()));
        }
    }

    @Test
    void uploadsTheWalkingAtlasOnTheContextOwner(@TempDir Path directory) throws IOException {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        Path stockAtlas = resources.resolve("www/img/characters/r2c_male_test.png");
        Path singleAtlas = directory.resolve("!$actor.png");
        Path opaqueAtlas = directory.resolve("!$opaque-actor.png");
        BufferedImage single = new BufferedImage(15, 28, BufferedImage.TYPE_INT_ARGB);
        BufferedImage opaque = new BufferedImage(single.getWidth(), single.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < single.getHeight(); y++) {
            for (int x = 0; x < single.getWidth(); x++) {
                int argb = ((17 + 7 * x + 13 * y) & 0xFF) << 24 | (3 + 11 * x) << 16
                        | (7 + 9 * y) << 8 | (x ^ y);
                single.setRGB(x, y, argb);
                opaque.setRGB(x, y, argb);
            }
        }
        assertTrue(ImageIO.write(single, "png", singleAtlas.toFile()));
        assertTrue(ImageIO.write(opaque, "png", opaqueAtlas.toFile()));
        withContext(() -> {
            assertWalkingAtlasReadback(stockAtlas, 8, 0, false);
            assertWalkingAtlasReadback(singleAtlas, 1, 5, false);
            assertWalkingAtlasReadback(singleAtlas, 1, 5, true);
            assertWalkingAtlasReadback(opaqueAtlas, 1, 5, false);
        });
    }

    private static void assertWalkingAtlasReadback(Path atlas, int characterCount, int requestedCharacter,
                                                   boolean customCrop) {
        BufferedImage source = assertDoesNotThrow(() -> ImageIO.read(atlas.toFile()));
        int width = source.getWidth() / (characterCount == 1 ? 3 : 12);
        int height = source.getHeight() / (characterCount == 1 ? 4 : 8);
        String path = atlas.toUri().toString();
        try (GameManager manager = new GameManager(); MemoryStack stack = MemoryStack.stackPush()) {
            ResourceManager resources = manager.getResourceManager();
            int replacement = 0x8042a575;
            if (customCrop) {
                var info = ResourceInfo.of(Texture.class, TextureUtils.STRING_CHARACTER, path,
                        Integer.toString(requestedCharacter), "1");
                resources.putResource(info, new Texture(resources, info) {
                    @Override
                    public synchronized void bake(int frameWidth, int frameHeight, int sourceWidth, int sourceHeight,
                                                  int startX, int startY, int[] pixels) {
                        assertEquals(width, frameWidth);
                        assertEquals(height, frameHeight);
                        assertEquals(source.getWidth(), sourceWidth);
                        assertEquals(source.getHeight(), sourceHeight);
                        assertEquals(width, startX);
                        assertEquals(0, startY);
                        assertEquals(sourceWidth * sourceHeight, pixels.length);
                        assertEquals(source.getRGB(0, 0), pixels[0]);
                        pixels[2 * width] = replacement;
                        super.bake(frameWidth, frameHeight, sourceWidth, sourceHeight, startX, startY, pixels);
                    }
                });
            }
            Texture firstFrame = resources.fetchResource(Texture.class, TextureUtils.STRING_CHARACTER,
                    path, Integer.toString(requestedCharacter), "0");
            assertTrue(TextureUtils.loadAsWalkingTexture(firstFrame));
            if (customCrop) {
                source.setRGB(2 * width, 0, replacement);
            }
            int firstHandle = firstFrame.getGlTexture2DInt();
            int lastCharacter = characterCount == 1 ? requestedCharacter : characterCount - 1;
            Texture reloaded = resources.fetchResource(Texture.class, TextureUtils.STRING_CHARACTER,
                    path, Integer.toString(lastCharacter), "11");
            Texture neighbor = resources.fetchResource(Texture.class, TextureUtils.STRING_CHARACTER,
                    path, Integer.toString(lastCharacter), "10");
            reloaded.close();
            neighbor.close();
            assertTrue(TextureUtils.loadAsWalkingTexture(reloaded));
            assertTrue(neighbor.isInMemory());
            reloaded.close();
            assertTrue(TextureUtils.loadAsWalkingTexture(reloaded));
            assertEquals(firstHandle, firstFrame.getGlTexture2DInt());
            assertEquals(characterCount * 12, resources.getInMemoryResources().size());
            assertEquals(characterCount * 12L * width * height * 4, resources.getTotalMemorySize());
            var pixels = stack.malloc(width * height * Integer.BYTES);
            CRC32 expected = new CRC32();
            CRC32 actual = new CRC32();
            for (int character = 0; character < characterCount; character++) {
                int characterX = character % 4 * 3;
                int characterY = character / 4 * 4;
                String group = Integer.toString(characterCount == 1 ? requestedCharacter : character);
                for (int frame = 0; frame < 12; frame++) {
                    Texture texture = resources.fetchResource(Texture.class, TextureUtils.STRING_CHARACTER,
                            path, group, Integer.toString(frame));
                    assertEquals(width, texture.getWidth());
                    assertEquals(height, texture.getHeight());
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTexture2DInt());
                    GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                    RpgAtlasLayoutTest.updateChecksum(actual, pixels);
                    int frameX = (characterX + frame % 3) * width;
                    int frameY = (characterY + frame / 3) * height;
                    for (int y = 0; y < height; y++) {
                        for (int x = 0; x < width; x++) {
                            int argb = source.getRGB(frameX + x, frameY + y);
                            expected.update(argb >>> 16);
                            expected.update(argb >>> 8);
                            expected.update(argb);
                            expected.update(argb >>> 24);
                        }
                    }
                }
            }
            assertEquals(expected.getValue(), actual.getValue(), atlas::toString);
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        }
    }

    @Test
    void readsBackEveryA2Variant(@TempDir Path directory) throws IOException {
        Path atlas = RpgAtlasLayoutTest.writeA2Atlas(directory);
        Path oddAtlas = RpgAtlasLayoutTest.writeA2Atlas(directory.resolve("a2-odd.png"), 5);
        BufferedImage oddImage = ImageIO.read(oddAtlas.toFile());
        // The last group starts at 45 and occupies 12 rows, so the final 3 rows are padding.
        assertTrue(ImageIO.write(oddImage.getSubimage(0, 0, oddImage.getWidth(), 57), "png", oddAtlas.toFile()));
        withContext(() -> {
            assertA2Reload(atlas, RpgAtlasLayoutTest.A2_RGBA_CHECKSUM);
            assertA2Reload(oddAtlas, 0xEA599B07L);
        });
    }

    @Test
    void rejectsShortA2ReplacementBeforeReloadingAnyGroup(@TempDir Path directory) throws IOException {
        Path atlas = RpgAtlasLayoutTest.writeA2Atlas(directory);
        BufferedImage original = ImageIO.read(atlas.toFile());
        BufferedImage shortImage = original.getSubimage(0, 0, original.getWidth(), original.getHeight() - 1);
        withContext(() -> {
            try (var manager = new GameManager(); var stack = MemoryStack.stackPush()) {
                var resources = manager.getResourceManager();
                var tiles = TextureUtils.getTilesetTexturesA2(resources, atlas.toUri().toString());
                Texture target = tiles.get(0);
                Texture adjacent = tiles.get(48);
                Texture resident = tiles.get(tiles.size() - 1);
                assertTrue(TextureUtils.loadAsTilesetTexturesA2(target));
                int residentHandle = resident.getGlTexture2DInt();
                var pixels = stack.malloc(64);

                for (int missing = 1; missing <= 2; missing++) {
                    target.close();
                    if (missing == 2) adjacent.close();
                    int expectedResidents = tiles.size() - missing;
                    assertTrue(assertDoesNotThrow(() -> ImageIO.write(shortImage, "png", atlas.toFile())));
                    assertAll(
                            () -> assertThrows(IllegalArgumentException.class,
                                    () -> TextureUtils.loadAsTilesetTexturesA2(target)),
                            () -> assertEquals(expectedResidents, resources.usage().residentResources()),
                            () -> assertEquals(residentHandle, resident.getGlTexture2DInt()));

                    assertTrue(assertDoesNotThrow(() -> ImageIO.write(original, "png", atlas.toFile())));
                    assertTrue(TextureUtils.loadAsTilesetTexturesA2(target));
                    assertEquals(RpgAtlasLayoutTest.A2_RGBA_CHECKSUM, a2Readback(tiles, pixels));
                }
            }
        });
    }

    @Test
    void readsBackA2VariantsAfterInspectingACustomResidentTexture(@TempDir Path directory) throws IOException {
        Path atlas = RpgAtlasLayoutTest.writeA2Atlas(directory);
        withContext(() -> {
            assumeTrue(GL.getCapabilities().glPixelTransferf != 0);
            try (var manager = new GameManager(); var stack = MemoryStack.stackPush()) {
                var resources = manager.getResourceManager();
                var tiles = TextureUtils.getTilesetTexturesA2(resources, atlas.toUri().toString());
                assertTrue(TextureUtils.loadAsTilesetTexturesA2(tiles.get(0)));

                var group = tiles.subList(21 * 48, 22 * 48);
                Texture old = group.get(3);
                var pixels = stack.malloc(64);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, old.getGlTexture2DInt());
                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                var info = old.getResourceInfo();
                var custom = new Texture(resources, info) {
                    private boolean changeTransfer;

                    @Override
                    public int getGlTexture2DInt() {
                        if (changeTransfer) GL11.glPixelTransferf(GL11.GL_RED_SCALE, .5f);
                        return super.getGlTexture2DInt();
                    }
                };
                custom.bake(4, 4, pixels);
                old.close();
                resources.putResource(info, custom);
                group.set(3, custom);

                group.get(0).close();
                group.get(1).close();
                group.get(2).close();
                group.get(4).close();
                custom.changeTransfer = true;
                try {
                    assertTrue(TextureUtils.loadAsTilesetTexturesA2(group.get(0)));
                    assertEquals(.5f, GL11.glGetFloat(GL11.GL_RED_SCALE));
                } finally {
                    custom.changeTransfer = false;
                    GL11.glPixelTransferf(GL11.GL_RED_SCALE, 1f);
                }
                assertEquals(RpgAtlasLayoutTest.A2_RGBA_CHECKSUM, a2Readback(tiles, pixels));
                assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
            }
        });
    }

    private static void assertA2Reload(Path atlas, long expected) {
        try (GameManager manager = new GameManager(); MemoryStack stack = MemoryStack.stackPush()) {
            ResourceManager resources = manager.getResourceManager();
            var tiles = TextureUtils.getTilesetTexturesA2(resources, atlas.toUri().toString());
            Texture first = tiles.get(0);
            assertTrue(TextureUtils.loadAsTilesetTexturesA2(first));
            int firstHandle = first.getGlTexture2DInt();
            var pixels = stack.malloc(64);
            assertEquals(expected, a2Readback(tiles, pixels));

            var group = tiles.subList(21 * 48, 22 * 48);
            Texture target = group.get(17);
            group.forEach(Texture::close);
            assertTrue(TextureUtils.loadAsTilesetTexturesA2(target));
            assertEquals(expected, a2Readback(tiles, pixels));

            Texture oppositeCorner = tiles.get(17);
            Texture distant = tiles.get(31 * 48 + 47);
            oppositeCorner.close();
            distant.close();
            assertTrue(TextureUtils.loadAsTilesetTexturesA2(distant));
            assertTrue(oppositeCorner.isInMemory());
            assertEquals(expected, a2Readback(tiles, pixels));

            Texture adjacent = tiles.get(30 * 48 + 1);
            adjacent.close();
            distant.close();
            assertTrue(TextureUtils.loadAsTilesetTexturesA2(adjacent));
            assertEquals(expected, a2Readback(tiles, pixels));

            Texture middle = tiles.get(26 * 48 + 29);
            target.close();
            middle.close();
            distant.close();
            assertTrue(TextureUtils.loadAsTilesetTexturesA2(target));
            assertEquals(expected, a2Readback(tiles, pixels));

            for (int groupIndex = 0; groupIndex < 16; groupIndex++) {
                tiles.get(groupIndex * 48 + 17).close();
            }
            assertTrue(TextureUtils.loadAsTilesetTexturesA2(tiles.get(17)));
            assertEquals(expected, a2Readback(tiles, pixels));

            target.close();
            assertTrue(TextureUtils.loadAsTilesetTexturesA2(target));
            assertA2ReplacementReload(resources, atlas, tiles, target, pixels);
            assertEquals(expected, a2Readback(tiles, pixels));
            assertEquals(firstHandle, first.getGlTexture2DInt());
            assertEquals(1536, resources.getInMemoryResources().size());
            assertEquals(98_304L, resources.getTotalMemorySize());
            assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        }
    }

    private static void assertA2ReplacementReload(ResourceManager resources, Path atlas, List<Texture> tiles,
                                                  Texture target, ByteBuffer pixels) {
        int index = 31 * 48 + 47;
        Texture previous = tiles.get(index);
        var info = RpgAtlasLayoutTest.a2Info(atlas, 31, 47);
        Texture replacement = new Texture(resources, info) {
            @Override
            public synchronized void bake(int width, int height, ByteBuffer data) {
                assertTrue(target.isInMemory(), "Earlier groups upload before the replacement");
                super.bake(width, height, data);
            }
        };
        resources.putResource(info, replacement);

        var aliasInfo = ResourceInfo.of(Texture.class, TextureUtils.STRING_A2, atlas.toUri().toString(), "031", "47");
        Texture alias = resources.fetchResource(aliasInfo);
        alias.bake(4, 4, pixels.clear());
        target.close();
        assertTrue(previous.isInMemory());
        assertTrue(TextureUtils.loadAsTilesetTexturesA2(target));
        assertTrue(replacement.isInMemory());
        tiles.set(index, replacement);
        previous.close();
        alias.close();
    }

    private static long a2Readback(List<Texture> tiles, ByteBuffer pixels) {
        CRC32 checksum = new CRC32();
        for (Texture tile : tiles) {
            assertEquals(4, tile.getWidth());
            assertEquals(4, tile.getHeight());
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, tile.getGlTexture2DInt());
            GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            RpgAtlasLayoutTest.updateChecksum(checksum, pixels);
        }
        return checksum.getValue();
    }

    @Test
    void readsBackEveryRegularAtlasTile(@TempDir Path directory) throws IOException {
        Path cAtlas = RpgAtlasLayoutTest.writeRegularCAtlas(directory);
        withContext(() -> {
            assertRegularAtlasReadback(RpgAtlasLayoutTest.stockAtlas("rpd_tileset_A5"), TextureUtils.STRING_A5, 1);
            assertRegularAtlasReadback(RpgAtlasLayoutTest.stockAtlas("rpd_tileset_B"), TextureUtils.STRING_B, 2);
            assertRegularAtlasReadback(cAtlas, TextureUtils.STRING_C, 2);
            assertDoesNotThrow(() -> assertRegularAtlasResize(directory.resolve("resized atlas.png")));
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
            int firstHandle = tiles.get(0).getGlTexture2DInt();
            Texture reloaded = tiles.get(tiles.size() - 1);
            Texture another = tiles.get(tiles.size() / 2);
            reloaded.close();
            another.close();
            assertTrue(TextureUtils.loadAsTilesetTextures8(reloaded));
            assertTrue(another.isInMemory());
            reloaded.close();
            assertTrue(TextureUtils.loadAsTilesetTextures8(reloaded));
            assertEquals(firstHandle, tiles.get(0).getGlTexture2DInt());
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

    private static void assertRegularAtlasResize(Path atlas) throws IOException {
        int width = 64;
        int tileSize = width / 16;
        String type = TextureUtils.STRING_B;
        String path = atlas.toUri().toString();
        var original = new BufferedImage(width, tileSize * 2, BufferedImage.TYPE_INT_ARGB);
        assertTrue(ImageIO.write(original, "png", atlas.toFile()));
        try (GameManager manager = new GameManager()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            CodePlugins.PLUGIN_RPG_MODULE_TEXTURE_LOADERS.apply(manager);
            var resources = manager.getResourceManager();
            var tiles = TextureUtils.getTilesetTextures8(resources, type, path, 2);
            var requested = resources.getResource(ResourceInfo.of(Texture.class, type, path, "1", "15"));
            assertNotNull(requested);
            assertTrue(TextureUtils.loadAsTilesetTextures8(requested));
            int firstHandle = tiles.get(0).getGlTexture2DInt();

            requested.close();
            assertTrue(ImageIO.write(original.getSubimage(0, 0, width, tileSize), "png", atlas.toFile()));
            var remaining = resources.usage();
            assertFalse(requested.load());
            assertFalse(requested.isInMemory());
            assertEquals(remaining, resources.usage());

            var expanded = new BufferedImage(width, tileSize * 3, BufferedImage.TYPE_INT_ARGB);
            assertTrue(ImageIO.write(expanded, "png", atlas.toFile()));
            assertTrue(requested.load());
            assertTrue(requested.isInMemory());
            var newTile = resources.getResource(ResourceInfo.of(Texture.class, type, path, "1", "23"));
            assertNotNull(newTile);
            assertTrue(newTile.isInMemory());
            assertEquals(firstHandle, tiles.get(0).getGlTexture2DInt());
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
