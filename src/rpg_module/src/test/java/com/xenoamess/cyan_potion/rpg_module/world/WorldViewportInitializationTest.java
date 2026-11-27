package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.DataCenter;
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
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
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

            for (float invalidScale : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0, -1}) {
                assertAll("Scale " + invalidScale,
                        () -> assertThrows(IllegalArgumentException.class, () -> world.changeScale(invalidScale)),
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
        window.draws.clear();

        world.draw();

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

    private void writeMap() throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":2,"startY":1}
                """);
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","field","","","",""]}]
                """);
        String tiles = String.join(",", Collections.nCopies(15, "1536"));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":5,"height":3,"tilesetId":1,"data":[%s],"events":[null]}
                """.formatted(tiles));
        Path atlas = Files.createDirectories(root.resolve("www/img/tilesets")).resolve("field.png");
        BufferedImage image = new BufferedImage(8, 1, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < image.getWidth(); x++) {
            image.setRGB(x, 0, 0xff008040);
        }
        assertTrue(ImageIO.write(image, "png", atlas.toFile()));
    }

    private record TileDraw(Texture texture, float width, float height) {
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
                draws.add(new TileDraw(texture, width, height));
            }
        }
    }
}
