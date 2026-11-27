package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import com.xenoamess.cyan_potion.rpg_module.game_map.GameMap;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldMapSwitchTest {
    @TempDir
    Path root;

    @Test
    void unloadsAnAttachedEventEvenIfItsMapListWasEdited() throws IOException {
        checkUnloadingAfterListEdit(false);
    }

    @Test
    void unloadsTheReplacementShapeOfAnAttachedEvent() throws IOException {
        checkUnloadingAfterListEdit(true);
    }

    @Test
    void rejectsForeignMapsAndEventsBeforeChangingEitherWorld() throws IOException {
        writeMaps();
        try (GameManager sourceManager = new GameManager(); GameManager targetManager = new GameManager()) {
            World source = openWorld(sourceManager);
            World target = openWorld(targetManager);
            GameMap sourceMap = source.getRpgModuleDataCenter().getGameMaps().get(2);
            source.loadGameMap(sourceMap);
            GameMap targetMap = target.getGameMap();
            GameMap targetNext = target.getRpgModuleDataCenter().getGameMaps().get(2);
            EventUnit sourceEvent = sourceMap.getEventUnits().get(0);
            EventUnit targetEvent = targetMap.getEventUnits().get(0);

            assertThrows(IllegalArgumentException.class, () -> target.loadGameMap(sourceMap));
            targetNext.getEventUnits().add(sourceEvent);
            assertThrows(IllegalArgumentException.class, () -> target.loadGameMap(targetNext));
            targetNext.getEventUnits().remove(1);

            assertSame(sourceMap, source.getGameMap());
            assertSame(targetMap, target.getGameMap());
            assertEquals(2, source.getDynamicEntityList().size());
            assertSame(sourceEvent, source.getDynamicEntityList().get(1));
            assertEquals(2, target.getDynamicEntityList().size());
            assertSame(targetEvent, target.getDynamicEntityList().get(0));
            assertTrue(isIndexed(source, sourceEvent.getShape()));
            assertTrue(isIndexed(target, targetEvent.getShape()));
            assertFalse(source.getPlayer().canMove(160, 0));
            assertFalse(target.getPlayer().canMove(64, 0));

            target.loadGameMap(targetNext);

            assertSame(targetNext, target.getGameMap());
            assertTrue(target.getPlayer().canMove(64, 0));
            assertFalse(target.getPlayer().canMove(160, 0));
            assertFalse(source.getPlayer().canMove(160, 0));
            assertTrue(isIndexed(source, sourceEvent.getShape()));
            assertFalse(isIndexed(target, sourceEvent.getShape()));
        }
    }

    private void checkUnloadingAfterListEdit(boolean replaceShape) throws IOException {
        writeMaps();
        try (GameManager manager = new GameManager()) {
            World world = openWorld(manager);
            GameMap previous = world.getGameMap();
            GameMap next = world.getRpgModuleDataCenter().getGameMaps().get(2);
            EventUnit previousEvent = previous.getEventUnits().get(0);
            EventUnit nextEvent = next.getEventUnits().get(0);
            var player = world.getPlayer();
            AbstractShape originalShape = previousEvent.getShape();
            if (replaceShape) {
                previousEvent.setShape(new HorizontalRectangle(null, new Vector3f(originalShape.getCenterPos()),
                        new Vector3f(originalShape.getSize())));
                assertFalse(isIndexed(world, originalShape));
            }
            AbstractShape activeShape = previousEvent.getShape();
            assertFalse(player.canMove(64, 0));
            assertTrue(isIndexed(world, activeShape));

            previous.getEventUnits().clear();
            world.loadGameMap(next);

            assertSame(next, world.getGameMap());
            assertTrue(player.tryMove(64, 0), "The previous event should no longer block its tile");
            assertEquals(128, player.getCenterPosX());
            assertFalse(isIndexed(world, activeShape));
            assertTrue(isIndexed(world, nextEvent.getShape()));
            assertEquals(List.of(player, nextEvent), world.getDynamicEntityList());
            assertFalse(player.canMove(96, 0), "The active map event should still block its tile");

            world.loadGameMap(next);
            assertEquals(List.of(player, nextEvent), world.getDynamicEntityList());
            world.loadGameMap(previous);
            assertEquals(List.of(player), world.getDynamicEntityList());
            assertFalse(isIndexed(world, nextEvent.getShape()));
            assertTrue(player.canMove(96, 0));
        }
    }

    private World openWorld(GameManager manager) {
        GameSettings settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        settings.getViews().put(World.STRING_SCALE, "2");
        manager.getDataCenter().setGameSettings(settings);
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(320, 240);
        return new World(window);
    }

    private static boolean isIndexed(World world, AbstractShape shape) {
        return world.getBoxToShapeMap().values().stream()
                .anyMatch(shapes -> shapes.stream().anyMatch(candidate -> candidate == shape));
    }

    private void writeMaps() throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":2,"startY":2}
                """);
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"First"},{"id":2,"name":"Second"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","","","",""]}]
                """);
        String tiles = String.join(",", Collections.nCopies(60, "0"));
        writeMap(data.resolve("Map001.json"), tiles, 4);
        writeMap(data.resolve("Map002.json"), tiles, 7);
    }

    private static void writeMap(Path path, String tiles, int eventX) throws IOException {
        Files.writeString(path, """
                {"width":10,"height":6,"tilesetId":1,"data":[%s],
                 "events":[null,{"id":1,"x":%d,"y":2,"pages":[{"image":{"characterName":""},"priorityType":1}]}]}
                """.formatted(tiles, eventX));
    }
}
