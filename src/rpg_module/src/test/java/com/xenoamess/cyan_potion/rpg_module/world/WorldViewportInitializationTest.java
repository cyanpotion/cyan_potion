package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractScene;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.FramebufferCapture;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static com.xenoamess.multi_language.MultiLanguageStructure.ENGLISH;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldViewportInitializationTest {
    @TempDir
    Path root;

    @Test
    void drawsTheMapOnTheFirstFrameWithDefaultScale() throws IOException {
        checkFirstDraw(null, DataCenter.SCALE);
    }

    @Test
    void drawsTheMapOnTheFirstFrameWithExplicitScale() throws IOException {
        checkFirstDraw("1.5", 1.5f);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
    void residentMapLayersMatchCustomBindingsAtDifferentScales() throws IOException {
        writeMap(30, 20);
        try (GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }; MemoryStack stack = MemoryStack.stackPush()) {
            GameSettings settings = configureSettings(manager, "1.5");
            Path assets = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
            settings.setTitleTextID("layered-map");
            settings.setIconFilePath(assets.resolve("www/icon/icon.png").toUri().toString());
            settings.setShaderFolderPath(assets.resolve("shaders").toUri().toString());
            var text = new MultiLanguageStructure();
            text.putText(ENGLISH, "layered-map", "Layered map fixture");
            text.setCurrentLanguage(ENGLISH);
            manager.getDataCenter().setTextStructure(text);
            var window = manager.getGameWindow();
            window.setLogicWindowSize(320, 240);
            window.setRealWindowSize(320, 240);
            window.init();
            window.showWindow();
            GLFW.glfwPollEvents();
            window.bindGlViewportToFullWindow();
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glClearColor(0, 0, 0, 1);
            var world = new World(window);
            var resources = manager.getResourceManager();
            try (Texture base = resources.fetchResource(Texture.class, Texture.STRING_PURE_COLOR, "test-map-base", "1,1,1,1");
                 Texture cover = resources.fetchResource(Texture.class, Texture.STRING_PURE_COLOR, "test-map-cover", "1,1,1,1")) {
                base.bake(1, 1, stack.bytes((byte) 40, (byte) 140, (byte) 190, (byte) 255));
                cover.bake(1, 1, stack.bytes((byte) 230, (byte) 22, (byte) 84, (byte) 105));
                world.getPlayer().setPicture(new Picture(base));
                var standard = new ArrayList<Bindable>(Arrays.asList(base, null, cover, cover));
                var custom = new ArrayList<Bindable>(Arrays.asList(base, null, (Bindable) cover::bind, cover));
                for (float scale : new float[]{1.5f, .75f}) {
                    world.setScale(scale);
                    world.getCamera().setPosX(483.5f);
                    world.getCamera().setPosY(326.25f);
                    int[] expected = renderLayers(world, window, custom);
                    assertTrue(Arrays.stream(expected).anyMatch(pixel -> pixel != 0xff000000));
                    assertArrayEquals(expected, renderLayers(world, window, standard), "map and player at scale " + scale);
                }
            }
        }
    }

    private static int[] renderLayers(World world, GameWindow window, ArrayList<Bindable> layers) {
        for (int x = 0; x < world.getGameMap().getWidth(); x++) {
            for (int y = 0; y < world.getGameMap().getHeight(); y++) {
                world.getTile(x, y).setBindables(layers);
            }
        }
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        assertTrue(world.draw());
        var frame = FramebufferCapture.readBackBuffer(window, false);
        assertEquals(GL11.GL_NO_ERROR, GL11.glGetError());
        return frame.getRGB(0, 0, frame.getWidth(), frame.getHeight(), null, 0, frame.getWidth());
    }

    @Test
    void redrawsTheTileRangeFollowingLogicalWindowSizeChanges() throws IOException {
        writeMap(30, 20);
        try (GameManager manager = new GameManager()) {
            configureSettings(manager, "2");
            RecordingWindow window = createWindow(manager);
            World world = new World(window);
            world.getPlayer().setPicture(new Picture());

            drawMap(world, window);
            assertEquals(9 * 8, window.draws.size());

            assertAll(
                    () -> {
                        window.setLogicWindowSize(896, 704);
                        drawMap(world, window);
                        assertAll(
                                () -> assertEquals(18 * 15, window.draws.size()),
                                () -> assertTrue(window.draws.stream().anyMatch(draw -> draw.covers(895, 703)),
                                        "The bottom-right pixel should be covered by a tile"));
                    },
                    () -> {
                        window.setLogicWindowSize(160, 128);
                        drawMap(world, window);
                        assertEquals(7 * 6, window.draws.size());
                    });

            world.setViewX(4);
            world.setViewY(3);
            drawMap(world, window);
            assertEquals(4 * 3, window.draws.size());
        }
    }

    @Test
    void inheritedScaleSetterRefreshesViewportAtTheSameWindowSize() throws IOException {
        writeMap(30, 20);
        try (GameManager manager = new GameManager()) {
            configureSettings(manager, "2");
            RecordingWindow window = createWindow(manager);
            World world = new World(window);
            world.getPlayer().setPicture(new Picture());
            drawMap(world, window);
            assertEquals(9 * 8, window.draws.size());

            AbstractScene scene = world;
            scene.setScale(0.5f);
            drawMap(world, window);

            assertAll(
                    () -> assertEquals(24, world.getViewX()),
                    () -> assertEquals(19, world.getViewY()),
                    () -> assertEquals(24 * 19, window.draws.size()),
                    () -> assertEquals(0.5f, world.getScaleMatrix4f().m00()),
                    () -> assertTrue(window.draws.stream().allMatch(draw -> draw.width() == 16 && draw.height() == 16)),
                    () -> assertTileCovers(window, 0.5f, 0.5f),
                    () -> assertTileCovers(window, 319.5f, 0.5f),
                    () -> assertTileCovers(window, 0.5f, 239.5f),
                    () -> assertTileCovers(window, 319.5f, 239.5f));
        }
    }

    private static void assertTileCovers(RecordingWindow window, float x, float y) {
        assertTrue(window.draws.stream().anyMatch(draw -> draw.covers(x, y)),
                () -> "No tile covers the viewport point (" + x + ", " + y + ")");
    }

    @Test
    void rejectsInvalidRuntimeScalesAndKeepsTheViewportUsable() throws IOException {
        writeMap();
        try (GameManager manager = new GameManager()) {
            configureSettings(manager, null);
            RecordingWindow window = createWindow(manager);
            World world = new World(window);
            world.correctCamera();
            float cameraX = world.getCamera().getPosX();
            float cameraY = world.getCamera().getPosY();
            int columns = world.getViewX();
            int rows = world.getViewY();
            AbstractScene scene = world;

            for (float invalidScale : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0, -1}) {
                assertAll("Scale " + invalidScale,
                        () -> assertThrows(IllegalArgumentException.class, () -> world.changeScale(invalidScale)),
                        () -> assertThrows(IllegalArgumentException.class, () -> scene.setScale(invalidScale)),
                        () -> assertEquals(columns, world.getViewX()),
                        () -> assertEquals(rows, world.getViewY()),
                        () -> {
                            world.correctCamera();
                            assertEquals(cameraX, world.getCamera().getPosX());
                            assertEquals(cameraY, world.getCamera().getPosY());
                        },
                        () -> assertMapDraws(world, window, DataCenter.SCALE));
            }

            world.changeScale(1.5f);
            assertEquals(11, world.getViewX());
            assertEquals(9, world.getViewY());
            assertMapDraws(world, window, 1.5f);
        }
    }

    @Test
    void rejectsNonFiniteConfiguredScaleBeforeRegisteringTheRuntime() throws IOException {
        checkStartupCanRetry("NaN");
    }

    @Test
    void rejectsMalformedConfiguredScaleBeforeRegisteringTheRuntime() throws IOException {
        checkStartupCanRetry("invalid");
    }

    private void checkStartupCanRetry(String configuredScale) throws IOException {
        writeMap();
        try (GameManager manager = new GameManager()) {
            GameSettings settings = configureSettings(manager, configuredScale);
            manager.getSaveManager().setCurrentSaveFilePath(root.resolve("saves").toString() + "/");
            manager.getSaveManager().init();
            RecordingWindow window = createWindow(manager);

            assertThrows(IllegalArgumentException.class, () -> new World(window));
            manager.getRuntimeManager().save();
            assertTrue(manager.getSaveManager().getCurrentSaveFileObject().load().isEmpty());

            settings.getViews().put(World.STRING_SCALE, "1.5");
            assertMapDraws(new World(window), window, 1.5f);
            manager.getRuntimeManager().save();
            assertEquals(1, manager.getSaveManager().getCurrentSaveFileObject().load().size());
        }
    }

    private GameSettings configureSettings(GameManager manager, String scaleSetting) {
        GameSettings settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        settings.setGameName("rpg-viewport-check");
        settings.setGameVersion("test");
        if (scaleSetting != null) {
            settings.getViews().put(World.STRING_SCALE, scaleSetting);
        }
        manager.getDataCenter().setGameSettings(settings);
        return settings;
    }

    private static RecordingWindow createWindow(GameManager manager) {
        RecordingWindow window = new RecordingWindow(manager);
        window.setLogicWindowSize(320, 240);
        return window;
    }

    private void checkFirstDraw(String scaleSetting, float expectedScale) throws IOException {
        writeMap();
        try (GameManager manager = new GameManager()) {
            configureSettings(manager, scaleSetting);
            RecordingWindow window = createWindow(manager);
            assertMapDraws(new World(window), window, expectedScale);
        }
    }

    private static void assertMapDraws(World world, RecordingWindow window, float expectedScale) {
        // Keep the headless fixture focused on map drawing, without uploading the player atlas.
        world.getPlayer().setPicture(new Picture());
        Texture tile = assertInstanceOf(Texture.class, world.getTile(0, 0).getBindables().get(0));
        drawMap(world, window);

        assertEquals(15, window.draws.size());
        float tileSize = 32 * expectedScale;
        for (TileDraw draw : window.draws) {
            assertSame(tile, draw.texture());
            assertEquals(tileSize, draw.width());
            assertEquals(tileSize, draw.height());
        }
        assertEquals(expectedScale, world.getScale());
        assertEquals(expectedScale, world.getScaleMatrix4f().m00());
    }

    private static void drawMap(World world, RecordingWindow window) {
        window.draws.clear();
        world.draw();
    }

    private void writeMap() throws IOException {
        writeMap(5, 3);
    }

    private void writeMap(int width, int height) throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":%d,"startY":%d}
                """.formatted(width / 2, height / 2));
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","field","","","",""]}]
                """);
        String tiles = String.join(",", Collections.nCopies(width * height, "1536"));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":%d,"height":%d,"tilesetId":1,"data":[%s],"events":[null]}
                """.formatted(width, height, tiles));
        Path atlas = Files.createDirectories(root.resolve("www/img/tilesets")).resolve("field.png");
        BufferedImage image = new BufferedImage(8, 1, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < image.getWidth(); x++) {
            image.setRGB(x, 0, 0xff008040);
        }
        assertTrue(ImageIO.write(image, "png", atlas.toFile()));
    }

    private record TileDraw(Texture texture, float centerX, float centerY, float width, float height) {
        private boolean covers(float x, float y) {
            return Math.abs(x - centerX) < width / 2 && Math.abs(y - centerY) < height / 2;
        }
    }

    private static final class RecordingWindow extends GameWindow {
        private final List<TileDraw> draws = new ArrayList<>();

        private RecordingWindow(GameManager manager) {
            super(manager);
        }

        @Override
        public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                               float width, float height, Model model, Vector4fc colorScale,
                                               float rotateRadius) {
            if (bindable instanceof Texture texture) {
                draws.add(new TileDraw(texture, centerPosX, centerPosY, width, height));
            }
        }
    }
}
