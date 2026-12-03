package com.xenoamess.cyan_potion.rpg_module.render;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.FileSystemOptions;
import org.apache.commons.vfs2.provider.ram.RamFileProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.system.Configuration;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RpgAtlasLayoutTest {
    static final long A2_RGBA_CHECKSUM = 0x2B5622F8L;

    @Test
    void registersTallA5AtlasInOrderAcrossTheCommonTileKeyRange(@TempDir Path directory) throws IOException {
        Path atlas = directory.resolve("tall-a5.png");
        var image = new BufferedImage(32, 68, BufferedImage.TYPE_INT_ARGB);
        assertTrue(ImageIO.write(image, "png", atlas.toFile()));
        String path = atlas.toUri().toString();
        try (var resources = new ResourceManager(null)) {
            var tiles = TextureUtils.getTilesetTexturesA5(resources, path);
            assertEquals(136, tiles.size());
            for (int index = 0; index < tiles.size(); index++) {
                var descriptor = tiles.get(index).getResourceInfo();
                assertEquals("0", descriptor.getValue(0));
                assertEquals(Integer.toString(index), descriptor.getValue(1));
            }
            var again = TextureUtils.getTilesetTexturesA5(resources, path);
            assertSame(tiles.get(127), again.get(127));
            assertSame(tiles.get(128), again.get(128));
            assertSame(tiles.get(135), again.get(135));
        }
    }

    @Test
    void rejectsA5WithATruncatedPixelBodyBeforeRegisteringAndRetriesAfterRepair(@TempDir Path directory)
            throws IOException {
        int width = 64;
        int height = 136;
        Path atlas = directory.resolve("damaged-a5.png");
        var image = new BufferedImage(width, height, BufferedImage.TYPE_4BYTE_ABGR);
        image.setRGB(0, 0, width, height, new Random(104).ints(width * height).toArray(), 0, width);
        assertTrue(ImageIO.write(image, "png", atlas.toFile()));
        byte[] complete = Files.readAllBytes(atlas);
        Files.write(atlas, Arrays.copyOf(complete, complete.length * 9 / 10));
        String path = atlas.toUri().toString();
        try (var resources = new ResourceManager(null)) {
            assertThrows(IllegalStateException.class, () -> TextureUtils.getTilesetTexturesA5(resources, path));
            assertEquals(0, resources.usage().registeredResourceKeys());
            Files.write(atlas, complete);
            assertEquals(136, TextureUtils.getTilesetTexturesA5(resources, path).size());
        }
    }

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

    @Test
    void unresolvedAtlasesKeepTheirLoadAndRegistrationRetryable() throws FileSystemException {
        String scheme = "cyan-potion-rpg-asset-recovery";
        var available = new AtomicBoolean();
        ResourceManager.getFILE_SYSTEM_MANAGER().addProvider(scheme, new RamFileProvider() {
            @Override
            public FileObject findFile(FileObject base, String uri, FileSystemOptions options)
                    throws FileSystemException {
                if (!available.get()) {
                    throw new FileSystemException("Transient RPG atlas test failure");
                }
                return super.findFile(base, uri, options);
            }
        });
        String root = scheme + ":///";
        String singleCharacter = root + "$enumerated.png";
        try (var resources = new ResourceManager(null)) {
            resources.putResourceLoader(Texture.class, TextureUtils.STRING_CHARACTER, TextureUtils::loadAsWalkingTexture);
            resources.putResourceLoader(Texture.class, TextureUtils.STRING_A2, TextureUtils::loadAsTilesetTexturesA2);
            resources.putResourceLoader(Texture.class, TextureUtils.STRING_A5, TextureUtils::loadAsTilesetTextures8);
            var walking = resources.fetchResource(Texture.class, TextureUtils.STRING_CHARACTER, root + "$actor.png",
                    "0", "0");
            var a2 = resources.fetchResource(Texture.class, TextureUtils.STRING_A2, root + "a2.png", "0", "0");
            var a5 = resources.fetchResource(Texture.class, TextureUtils.STRING_A5, root + "a5.png", "0", "0");
            assertAll(
                    () -> assertFalse(walking.load()),
                    () -> assertFalse(a2.load()),
                    () -> assertFalse(a5.load()),
                    () -> {
                        var failure = assertThrows(IllegalArgumentException.class,
                                () -> TextureUtils.getWalkingTextures(resources, singleCharacter));
                        assertTrue(failure.getMessage().contains(singleCharacter));
                    },
                    () -> assertEquals(3, resources.usage().registeredResourceKeys()),
                    () -> assertTrue(resources.getInMemoryResources().isEmpty()));

            available.set(true);
            var groups = TextureUtils.getWalkingTextures(resources, singleCharacter);
            assertEquals(1, groups.size());
            assertEquals(12, groups.get(0).size());
            assertEquals(15, resources.usage().registeredResourceKeys());
        }
    }

    @Test
    void usesSingleCharacterLayoutOnlyForLeadingDollarMarkers(@TempDir Path directory) {
        assertAll(
                () -> assertWalkingAtlas(directory.resolve("$actor.png"), true),
                () -> assertWalkingAtlas(directory.resolve("!$object.png"), true),
                () -> assertWalkingAtlas(directory.resolve("regular$actor.png"), false));
    }

    @Test
    void enumeratesOnlyTheCharactersInTheWalkingAtlas(@TempDir Path directory) throws IOException {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        Path stock = resources.resolve("www/img/characters/r2c_male_test.png");
        BufferedImage image = ImageIO.read(stock.toFile());
        BufferedImage singleCharacter = image.getSubimage(0, 0, image.getWidth() / 4, image.getHeight() / 2);
        Path actor = directory.resolve("$actor.png");
        Path object = directory.resolve("!$object.png");
        Path regular = Files.copy(stock, directory.resolve("regular$actor.png"));
        assertTrue(ImageIO.write(singleCharacter, "png", actor.toFile()));
        assertTrue(ImageIO.write(singleCharacter, "png", object.toFile()));

        assertWalkingGroups(actor.toUri().toString(), 1);
        assertWalkingGroups(object.toUri().toString().replace("!", "%21").replace("$", "%24"), 1);
        assertWalkingGroups(regular.toUri().toString(), 8);
        assertWalkingGroups(directory.resolve("$deferred.png").toUri().toString(), 1);
    }

    private static void assertWalkingGroups(String atlasPath, int groupCount) {
        try (var manager = new GameManager()) {
            ResourceManager resources = manager.getResourceManager();
            var groups = TextureUtils.getWalkingTextures(resources, atlasPath);
            assertEquals(groupCount, groups.size(), atlasPath);
            assertEquals(groupCount * 12, resources.getDefaultResourcesURIMap().get(Texture.class).size());
            for (int group = 0; group < groupCount; group++) {
                var frames = groups.get(group);
                assertEquals(12, frames.size());
                for (int frame = 0; frame < frames.size(); frame++) {
                    var values = frames.get(frame).getResourceInfo().getValues();
                    assertEquals(Integer.toString(group), values[0]);
                    assertEquals(Integer.toString(frame), values[1]);
                }
            }
        }
    }

    private static void assertWalkingAtlas(Path atlas, boolean singleCharacter) throws IOException {
        int frameSize = 8;
        int characterCount = singleCharacter ? 1 : 8;
        BufferedImage image = new BufferedImage((singleCharacter ? 3 : 12) * frameSize,
                (singleCharacter ? 4 : 8) * frameSize, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                image.setRGB(x, y, ((0x40 + y) << 24) | ((x + 1) << 16) | ((y + 1) << 8) | ((x ^ y) + 1));
            }
        }
        assertTrue(ImageIO.write(image, "png", atlas.toFile()));

        try (var manager = new GameManager()) {
            ResourceManager resources = manager.getResourceManager();
            Set<String> uploadedGroups = new HashSet<>();
            Set<Integer> byteCounts = new HashSet<>();
            CRC32 checksum = new CRC32();
            String atlasPath = atlas.toUri().toString();
            for (int character = 0; character < 8; character++) {
                String group = Integer.toString(character);
                for (int frame = 0; frame < 12; frame++) {
                    var info = ResourceInfo.of(Texture.class, TextureUtils.STRING_CHARACTER, atlasPath,
                            group, Integer.toString(frame));
                    resources.putResource(info, new CapturingTexture(resources, info, pixels -> {
                        uploadedGroups.add(group);
                        byteCounts.add(pixels.remaining());
                        updateChecksum(checksum, pixels);
                    }));
                }
            }
            var requestedInfo = ResourceInfo.of(Texture.class, TextureUtils.STRING_CHARACTER, atlasPath, "6", "7");
            Texture requested = resources.fetchResource(Texture.class, requestedInfo);
            assertTrue(TextureUtils.loadAsWalkingTexture(requested));
            Set<String> expectedGroups = singleCharacter ? Set.of("6") : Set.of("0", "1", "2", "3", "4", "5", "6", "7");
            long expectedChecksum = walkingAtlasChecksum(image, frameSize, characterCount);
            assertAll(atlas.getFileName().toString(),
                    () -> assertTrue(requested.isInMemory()),
                    () -> assertEquals(characterCount * 12, resources.getInMemoryResources().size()),
                    () -> assertEquals(Set.of(frameSize * frameSize * 4), byteCounts),
                    () -> assertEquals(expectedGroups, uploadedGroups),
                    () -> assertEquals(expectedChecksum, checksum.getValue()));
        }
    }

    private static long walkingAtlasChecksum(BufferedImage image, int frameSize, int characterCount) {
        CRC32 checksum = new CRC32();
        for (int character = 0; character < characterCount; character++) {
            for (int frame = 0; frame < 12; frame++) {
                int xOrigin = ((character % 4) * 3 + frame % 3) * frameSize;
                int yOrigin = ((character / 4) * 4 + frame / 3) * frameSize;
                for (int y = 0; y < frameSize; y++) {
                    for (int x = 0; x < frameSize; x++) {
                        updateArgbChecksum(checksum, image.getRGB(xOrigin + x, yOrigin + y));
                    }
                }
            }
        }
        return checksum.getValue();
    }

    @Test
    void reusesOneStagingBufferForEachRegularAtlas(@TempDir Path directory) throws IOException {
        Path cAtlas = writeRegularCAtlas(directory);
        assertAll(
                () -> assertRegularAtlasStaging(stockAtlas("rpd_tileset_A5"), TextureUtils.STRING_A5, 1),
                () -> assertRegularAtlasStaging(stockAtlas("rpd_tileset_B"), TextureUtils.STRING_B, 2),
                () -> assertRegularAtlasStaging(cAtlas, TextureUtils.STRING_C, 2));
    }

    private static void assertRegularAtlasStaging(Path atlas, String type, int groups) throws IOException {
        try (var manager = new GameManager()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            ResourceManager resources = manager.getResourceManager();
            var tiles = TextureUtils.getTilesetTextures8(resources, type, atlas.toUri().toString(), groups);
            Set<ByteBuffer> staging = Collections.newSetFromMap(new IdentityHashMap<>());
            CRC32 checksum = new CRC32();
            Consumer<ByteBuffer> observe = pixels -> {
                staging.add(pixels);
                assertEquals(ByteOrder.nativeOrder(), pixels.order());
                updateChecksum(checksum, pixels);
                pixels.position(pixels.limit());
            };
            for (Texture tile : tiles) {
                var info = tile.getResourceInfo();
                resources.putResource(info, new CapturingTexture(resources, info, observe));
            }
            Texture first = resources.fetchResource(Texture.class, tiles.get(0).getResourceInfo());
            assertTrue(TextureUtils.loadAsTilesetTextures8(first));
            assertTrue(TextureUtils.loadAsTilesetTextures8(first));
            assertEquals(tiles.size(), resources.getInMemoryResources().size());
            assertEquals(regularAtlasChecksum(ImageIO.read(atlas.toFile()), groups), checksum.getValue());
            assertEquals(1, staging.size(), () -> type + " uploads " + tiles.size() + " tiles with RGBA CRC32 "
                    + Long.toHexString(checksum.getValue()));
        }
    }

    @Test
    void releasesRegularAtlasStagingWhenAnUploadThrows(@TempDir Path directory) throws IOException {
        Path atlas = writeRegularCAtlas(directory);
        try (var manager = new GameManager()) {
            manager.getDataCenter().setGameSettings(new GameSettings(null));
            var resources = manager.getResourceManager();
            var info = ResourceInfo.of(Texture.class, TextureUtils.STRING_C, atlas.toUri().toString(), "0", "0");
            var failure = new IllegalStateException("deliberate upload failure");
            AtomicLong staging = new AtomicLong();
            Texture first = new CapturingTexture(resources, info, pixels -> {
                staging.set(MemoryUtil.memAddress(pixels));
                throw failure;
            });
            resources.putResource(info, first);

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> TextureUtils.loadAsTilesetTextures8(first)));
            assertTrue(resources.getInMemoryResources().isEmpty());
            assertStagingReleased(staging.get(), "Regular atlas staging allocation after upload failure");
        }
    }

    @Test
    void rejectsShortA2AtlasBeforeUploadingAnyGroup(@TempDir Path directory) throws IOException {
        Path atlas = writeA2Atlas(directory);
        try (var manager = new GameManager()) {
            var resources = manager.getResourceManager();
            for (Texture descriptor : TextureUtils.getTilesetTexturesA2(resources, atlas.toUri().toString())) {
                var info = descriptor.getResourceInfo();
                resources.putResource(info, new CapturingTexture(resources, info, pixels -> {}));
            }
            assertTrue(ImageIO.write(new BufferedImage(64, 47, BufferedImage.TYPE_INT_ARGB), "png", atlas.toFile()));
            Texture first = new Texture(resources, a2Info(atlas, 0, 0));

            assertAll(
                    () -> {
                        var failure = assertThrows(IllegalArgumentException.class,
                                () -> TextureUtils.loadAsTilesetTexturesA2(first));
                        assertTrue(failure.getMessage().contains(atlas.getFileName().toString()));
                        assertTrue(failure.getMessage().contains("64 × 47"));
                    },
                    () -> assertEquals(0, resources.usage().residentResources()));
        }
    }

    @Test
    void reusesOneStagingBufferForTheA2Atlas(@TempDir Path directory) throws IOException {
        Path atlas = writeA2Atlas(directory);
        try (var manager = new GameManager()) {
            var resources = manager.getResourceManager();
            Set<ByteBuffer> staging = Collections.newSetFromMap(new IdentityHashMap<>());
            CRC32 checksum = new CRC32();
            Consumer<ByteBuffer> observe = pixels -> {
                staging.add(pixels);
                assertEquals(ByteOrder.nativeOrder(), pixels.order());
                updateChecksum(checksum, pixels);
                pixels.position(pixels.limit());
            };
            for (int group = 0; group < 32; group++) {
                for (int variant = 0; variant < 48; variant++) {
                    var info = a2Info(atlas, group, variant);
                    resources.putResource(info, new CapturingTexture(resources, info, observe));
                }
            }

            assertTrue(TextureUtils.loadAsTilesetTexturesA2(resources.fetchResource(a2Info(atlas, 0, 0))));
            assertEquals(1536, resources.getInMemoryResources().size());
            assertEquals(A2_RGBA_CHECKSUM, checksum.getValue());
            assertEquals(1, staging.size());
        }
    }

    @Test
    void releasesA2StagingWhenAnUploadThrows(@TempDir Path directory) throws IOException {
        Path atlas = writeA2Atlas(directory);
        try (var manager = new GameManager()) {
            var resources = manager.getResourceManager();
            var info = a2Info(atlas, 0, 0);
            var failure = new IllegalStateException("deliberate upload failure");
            AtomicLong staging = new AtomicLong();
            resources.putResource(info, new CapturingTexture(resources, info, pixels -> {
                staging.set(MemoryUtil.memAddress(pixels));
                throw failure;
            }));

            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> TextureUtils.loadAsTilesetTexturesA2(resources.fetchResource(info))));
            assertTrue(resources.getInMemoryResources().isEmpty());
            assertStagingReleased(staging.get(), "A2 staging allocation after upload failure");
        }
    }

    private static void assertStagingReleased(long stagingAddress, String message) {
        if (Configuration.DEBUG_MEMORY_ALLOCATOR.get(false)) {
            AtomicBoolean live = new AtomicBoolean();
            MemoryUtil.memReport((address, size, threadId, threadName, stack) -> {
                if (address == stagingAddress) {
                    live.set(true);
                }
            });
            assertFalse(live.get(), message);
        }
    }

    static Path stockAtlas(String name) {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        return resources.resolve("www/img/tilesets").resolve(name + ".png").toAbsolutePath().normalize();
    }

    static Path writeRegularCAtlas(Path directory) throws IOException {
        BufferedImage image = new BufferedImage(32, 4, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int color = ((0x40 + y) << 24) | ((x + 1) << 16) | ((y + 1) << 8) | ((x ^ y) + 1);
                image.setRGB(x, y, color);
            }
        }
        Path atlas = directory.resolve("c.png");
        assertTrue(ImageIO.write(image, "png", atlas.toFile()));
        return atlas;
    }

    static long regularAtlasChecksum(BufferedImage image, int groups) {
        int tileSize = image.getWidth() / (8 * groups);
        int tilesPerGroup = 8 * (image.getHeight() / tileSize);
        CRC32 checksum = new CRC32();
        for (int tile = 0; tile < tilesPerGroup * groups; tile++) {
            int tileX = (tile / tilesPerGroup * 8 + tile % 8) * tileSize;
            int tileY = (tile % tilesPerGroup / 8) * tileSize;
            for (int y = 0; y < tileSize; y++) {
                for (int x = 0; x < tileSize; x++) {
                    updateArgbChecksum(checksum, image.getRGB(tileX + x, tileY + y));
                }
            }
        }
        return checksum.getValue();
    }

    private static void updateArgbChecksum(CRC32 checksum, int argb) {
        checksum.update(argb >>> 16);
        checksum.update(argb >>> 8);
        checksum.update(argb);
        checksum.update(argb >>> 24);
    }

    static Path writeA2Atlas(Path directory) throws IOException {
        return writeA2Atlas(directory.resolve("a2.png"), 4);
    }

    static Path writeA2Atlas(Path atlas, int nominalTileSize) throws IOException {
        BufferedImage image = new BufferedImage(nominalTileSize * 16, nominalTileSize * 12,
                BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int color = ((0x40 + y) << 24) | ((x + 1) << 16) | ((y + 1) << 8) | ((x ^ y) + 1);
                image.setRGB(x, y, color);
            }
        }
        assertTrue(ImageIO.write(image, "png", atlas.toFile()));
        return atlas;
    }

    static ResourceInfo<Texture> a2Info(Path atlas, int group, int variant) {
        return ResourceInfo.of(Texture.class, TextureUtils.STRING_A2, atlas.toUri().toString(),
                Integer.toString(group), Integer.toString(variant));
    }

    static void updateChecksum(CRC32 checksum, ByteBuffer pixels) {
        for (int index = pixels.position(); index < pixels.limit(); index++) {
            checksum.update(pixels.get(index));
        }
    }

    private static final class CapturingTexture extends Texture {
        private final Consumer<ByteBuffer> upload;

        CapturingTexture(ResourceManager resources, ResourceInfo<Texture> info, Consumer<ByteBuffer> upload) {
            super(resources, info);
            this.upload = upload;
        }

        @Override
        public synchronized void bake(int width, int height, ByteBuffer pixels) {
            upload.accept(pixels);
            setGlTexture2DInt(1);
            setMemorySize((long) width * height * 4);
            getResourceManager().load(this);
        }

        @Override
        public void forceClose() {
            setGlTexture2DInt(-1);
            setMemorySize(0);
        }
    }

    private static Texture tile(GameManager manager, Path path) {
        return manager.getResourceManager().fetchResource(Texture.class, TextureUtils.STRING_B,
                path.toUri().toString(), "0", "0");
    }
}
