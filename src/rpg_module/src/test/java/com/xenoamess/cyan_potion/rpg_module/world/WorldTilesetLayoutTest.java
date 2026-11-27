package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.visual.Picture;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldTilesetLayoutTest {
    @TempDir
    Path root;

    @Test
    void rejectsPartialA5GridsBeforeConstructingAMap() throws IOException {
        for (int[] size : new int[][]{{7, 1}, {9, 2}, {16, 3}}) {
            String name = "partial-" + size[0] + "-" + size[1];
            Path file = writeAtlas(name, size[0], size[1]);
            try (GameManager manager = new GameManager()) {
                var failure = assertThrows(IllegalArgumentException.class, () -> loadWorld(manager, name, "", ""));
                assertTrue(failure.getMessage().contains(file.getFileName().toString()));
                assertTrue(failure.getMessage().contains(size[0] + " × " + size[1]));
                assertTrue(manager.getResourceManager().getInMemoryResources().isEmpty());
            }
        }
    }

    @Test
    void reportsTheUnreadableAtlasOnTheWorldStartupPath() throws IOException {
        Files.createDirectories(root.resolve("www/img/tilesets"));
        try (GameManager manager = new GameManager()) {
            var failure = assertThrows(IllegalStateException.class, () -> loadWorld(manager, "missing", "", ""));
            assertTrue(failure.getMessage().contains("missing.png"));
            assertNotNull(failure.getCause());
        }
    }

    @Test
    void rejectsBAndCAtlasesThatExceedTheirTileIdRanges() throws IOException {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        BufferedImage stockB = ImageIO.read(resources.resolve("www/img/tilesets/rpd_tileset_B.png").toFile());
        int width = stockB.getWidth();
        int height = stockB.getHeight();
        var oversized = new BufferedImage(width, height + width / 16, BufferedImage.TYPE_INT_ARGB);
        oversized.setRGB(0, 0, width, height, stockB.getRGB(0, 0, width, height, null, 0, width), 0, width);
        String name = "oversized-regular-atlas";
        String atlasUri = writeAtlas(name, oversized).toUri().toString();
        for (String type : List.of("B", "C")) {
            String sheetB = type.equals("B") ? name : "";
            String sheetC = type.equals("C") ? name : "";
            try (GameManager manager = new GameManager()) {
                var failure = assertThrows(IllegalArgumentException.class,
                        () -> loadWorld(manager, "", sheetB, sheetC));
                assertTrue(failure.getMessage().contains("RPG " + type + " tile atlas"));
                assertTrue(failure.getMessage().contains(width + " × " + oversized.getHeight()));
                assertTrue(failure.getMessage().contains("16-row limit"));
                assertTrue(failure.getMessage().contains(atlasUri));
                var descriptors = manager.getResourceManager().getDefaultResourcesURIMap().get(Texture.class);
                assertTrue(descriptors == null || descriptors.keySet().stream()
                        .noneMatch(info -> atlasUri.equals(info.getFileString())));
            }
        }
    }

    @Test
    void preservesTheBuiltInA5AndBGridsAndTheSmallestCGrid() throws IOException {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        Path atlasDirectory = Files.createDirectories(root.resolve("www/img/tilesets"));
        for (String name : List.of("rpd_tileset_A5", "rpd_tileset_B")) {
            Files.copy(resources.resolve("www/img/tilesets").resolve(name + ".png"),
                    atlasDirectory.resolve(name + ".png"));
        }
        writeAtlas("one-row-c", 16, 1);
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(manager, "rpd_tileset_A5", "rpd_tileset_B", "one-row-c");

            assertEquals(400, world.getGameMap().getGameTileset().getIdTextureMap().size());
            assertTile(world, 0, 0, "A5", "0", "0");
            assertTile(world, 1, 0, "A5", "0", "127");
            assertTile(world, 2, 0, "B", "0", "1");
            assertTile(world, 0, 1, "B", "1", "127");
            assertTile(world, 1, 1, "C", "0", "0");
            assertTile(world, 2, 1, "C", "1", "7");
            assertTexture(world.getGameMap().getGameTileset().getGameTilesetTextureByID(0), "B", "0", "0");
        }
    }

    @Test
    void preservesEmptyLayerIndicesAndDrawsNonemptyLayersInOrder() throws IOException {
        writeAtlas("six-layer-field", 8, 1);
        BufferedImage bAtlas = new BufferedImage(16, 1, BufferedImage.TYPE_INT_ARGB);
        bAtlas.setRGB(0, 0, 0xffff00ff);
        bAtlas.setRGB(1, 0, 0xff008040);
        writeAtlas("six-layer-b", bAtlas);
        try (GameManager manager = new GameManager()) {
            List<Bindable> draws = new ArrayList<>();
            GameWindow window = new GameWindow(manager) {
                @Override
                public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                       float width, float height, Model model, Vector4fc colorScale,
                                                       float rotateRadius) {
                    if (bindable instanceof Texture) {
                        draws.add(bindable);
                    }
                }
            };
            World world = loadWorld(window, "six-layer-field", "six-layer-b", "", """
                    1536,0,0,0,0,0,
                    0,1,0,0,0,0,
                    1538,1541,0,0,0,0,
                    0,0,0,0,0,0,
                    0,0,0,0,0,0,
                    1542,0,0,0,0,0
                    """);
            var tileset = world.getGameMap().getGameTileset();
            Texture base = tileset.getGameTilesetTextureByID(1536);
            Texture firstOverlay = tileset.getGameTilesetTextureByID(1538);
            Texture firstTop = tileset.getGameTilesetTextureByID(1542);
            Texture secondLower = tileset.getGameTilesetTextureByID(1);
            Texture secondUpper = tileset.getGameTilesetTextureByID(1541);
            var firstTile = world.getTile(0, 0).getBindables();
            var secondTile = world.getTile(1, 0).getBindables();

            assertNotSame(firstTile, secondTile);
            assertEquals(Arrays.asList(base, null, firstOverlay, null, null, firstTop), firstTile);
            assertEquals(Arrays.asList(null, secondLower, secondUpper, null, null, null), secondTile);

            world.getPlayer().setPicture(new Picture());
            world.draw();
            assertEquals(List.of(base, firstOverlay, firstTop, secondLower, secondUpper), draws);
        }
    }

    @Test
    void preservesRepeatedAndUnmappedIdsAtLayerBoundaries() throws IOException {
        writeAtlas("repeated-tiles", 8, 1);
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(new GameWindow(manager), "repeated-tiles", "", "", """
                    1536,1536,1537,0,1800,1800,
                    1800,0,1538,1538,1536,1536
                    """);
            var tileset = world.getGameMap().getGameTileset();
            Texture first = tileset.getGameTilesetTextureByID(1536);
            Texture second = tileset.getGameTilesetTextureByID(1537);
            Texture third = tileset.getGameTilesetTextureByID(1538);
            assertEquals(Arrays.asList(first, null), world.getTile(0, 0).getBindables());
            assertEquals(Arrays.asList(first, null), world.getTile(1, 0).getBindables());
            assertEquals(List.of(second, third), world.getTile(2, 0).getBindables());
            assertEquals(Arrays.asList(null, third), world.getTile(0, 1).getBindables());
            assertEquals(Arrays.asList(null, first), world.getTile(1, 1).getBindables());
            assertEquals(Arrays.asList(null, first), world.getTile(2, 1).getBindables());
        }
    }

    private static void assertTile(World world, int x, int y, String type, String group, String frame) {
        assertTexture(world.getTile(x, y).getBindables().get(0), type, group, frame);
    }

    private static void assertTexture(Bindable bindable, String type, String group, String frame) {
        Texture tile = assertInstanceOf(Texture.class, bindable);
        assertEquals(type, tile.getResourceInfo().getType());
        assertArrayEquals(new String[]{group, frame}, tile.getResourceInfo().getValues());
    }

    private Path writeAtlas(String name, int width, int height) throws IOException {
        return writeAtlas(name, new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB));
    }

    private Path writeAtlas(String name, BufferedImage image) throws IOException {
        Path file = Files.createDirectories(root.resolve("www/img/tilesets")).resolve(name + ".png");
        assertTrue(ImageIO.write(image, "png", file.toFile()));
        return file;
    }

    private World loadWorld(GameManager manager, String a5, String b, String c) throws IOException {
        return loadWorld(new GameWindow(manager), a5, b, c, "1536,1663,1,255,256,271");
    }

    private World loadWorld(GameWindow window, String a5, String b, String c, String tileIds) throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":0,"startY":0}
                """);
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","%s","%s","%s","",""]}]
                """.formatted(a5, b, c));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":3,"height":2,"tilesetId":1,"data":[%s],"events":[null]}
                """.formatted(tileIds));

        GameSettings settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        window.getGameManager().getDataCenter().setGameSettings(settings);
        window.setLogicWindowSize(320, 240);
        return new World(window);
    }
}
