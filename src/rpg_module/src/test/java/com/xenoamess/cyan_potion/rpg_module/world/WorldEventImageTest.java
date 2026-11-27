package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldEventImageTest {
    @TempDir
    Path root;

    @Test
    void anEventWithoutAnImageStillLoadsAndBlocksItsTile() throws IOException {
        writeMap("""
                {"id":1,"x":2,"y":0,"pages":[{"priorityType":1,
                 "list":[{"code":108,"indent":0,"parameters":["Invisible event"]}]}]}
                """);
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(manager);
            EventUnit event = world.getGameMap().getEventUnits().get(0);

            assertNull(picture(event).getBindable());
            assertEquals(108, event.getEventPages().get(0).getPageJson().list.get(0).code);
            assertTrue(event.getShape().isRegistered());
            assertFalse(world.getPlayer().canMove(64, 0));
            assertDoesNotThrow(() -> event.draw(world));
        }
    }

    @Test
    void absentAndEmptyCharacterNamesUseNoTextureWhileNamedImagesStillSelectTheirFrame() throws IOException {
        writeMap("""
                {"id":1,"x":2,"y":0,"pages":[{"image":{"tileId":0}}]},
                {"id":2,"x":3,"y":0,"pages":[{"image":{"characterName":""}}]},
                {"id":3,"x":4,"y":0,"pages":[{"image":{"characterName":"r2c_male_test",
                 "characterIndex":0,"direction":6,"pattern":1}}]}
                """);
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        Path characters = Files.createDirectories(root.resolve("www/img/characters"));
        Files.copy(resources.resolve("www/img/characters/r2c_male_test.png"), characters.resolve("r2c_male_test.png"));
        try (GameManager manager = new GameManager()) {
            World world = loadWorld(manager);
            var events = world.getGameMap().getEventUnits();

            assertEquals(3, events.size());
            assertNull(picture(events.get(0)).getBindable());
            assertNull(picture(events.get(1)).getBindable());
            Texture tile = assertInstanceOf(Texture.class, picture(events.get(2)).getBindable());
            assertTrue(tile.getResourceInfo().getFileObject().exists());
            assertEquals("0", tile.getResourceInfo().getValues()[0]);
            assertEquals("7", tile.getResourceInfo().getValues()[1]);
        }
    }

    private static Picture picture(EventUnit event) {
        return assertInstanceOf(Picture.class, event.getPicture());
    }

    private World loadWorld(GameManager manager) {
        GameSettings settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        settings.getViews().put(World.STRING_SCALE, "2");
        manager.getDataCenter().setGameSettings(settings);
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(320, 240);
        return new World(window);
    }

    private void writeMap(String events) throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":0,"startY":0}
                """);
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","","","",""]}]
                """);
        String tiles = String.join(",", Collections.nCopies(24, "0"));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":6,"height":4,"tilesetId":1,"data":[%s],"events":[null,%s]}
                """.formatted(tiles, events));
    }
}
