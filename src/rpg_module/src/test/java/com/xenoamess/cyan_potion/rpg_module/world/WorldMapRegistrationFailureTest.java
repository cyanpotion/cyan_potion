package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldMapRegistrationFailureTest {
    @TempDir
    Path root;

    @Test
    void invalidLaterEventPreservesTheCurrentMapAndAllowsRetry() throws IOException {
        try (var manager = new GameManager()) {
            World world = createWorld(manager);
            var previousMap = world.getGameMap();
            var previousShape = previousMap.getEventUnits().get(0).getShape();
            var nextMap = world.getRpgModuleDataCenter().getGameMaps().get(2);
            var firstEvent = nextMap.getEventUnits().get(0);
            var laterEvent = nextMap.getEventUnits().get(1);
            var laterShape = laterEvent.getShape();
            laterEvent.setShape(new HorizontalRectangle(null, laterShape.getCenterPos(),
                    new Vector3f(400_000, 400_000, 0)));
            var player = world.getPlayer();
            var previousEntities = List.copyOf(world.getDynamicEntityList());
            var previousCells = Set.copyOf(world.getBoxToShapeMap().keySet());
            assertFalse(player.canMove(-64, 0));
            assertTrue(player.canMove(160, 0));

            assertThrows(IllegalArgumentException.class, () -> world.loadGameMap(nextMap));

            assertSame(previousMap, world.getGameMap());
            assertEquals(previousEntities, world.getDynamicEntityList());
            assertEquals(previousCells, world.getBoxToShapeMap().keySet());
            assertTrue(previousShape.isRegistered());
            assertFalse(firstEvent.getShape().isRegistered());
            assertFalse(player.canMove(-64, 0));
            assertTrue(player.canMove(160, 0));

            laterEvent.setShape(laterShape);
            world.loadGameMap(nextMap);

            assertSame(nextMap, world.getGameMap());
            assertEquals(List.of(player, firstEvent, laterEvent), world.getDynamicEntityList());
            assertFalse(previousShape.isRegistered());
            assertTrue(laterShape.isRegistered());
            assertTrue(player.canMove(-64, 0));
            assertFalse(player.canMove(160, 0));
        }
    }

    @Test
    void anInvalidCurrentShapeKeepsItsCellsWhenReloadingTheActiveMapFails() throws IOException {
        try (var manager = new GameManager()) {
            World world = createWorld(manager);
            var activeMap = world.getGameMap();
            var activeEvent = activeMap.getEventUnits().get(0);
            var activeShape = activeEvent.getShape();
            var oldCells = Set.copyOf(world.getBoxToShapeMap().keySet());
            var originalSize = new Vector3f(activeShape.getSize());
            activeShape.getSize().set(400_000, 400_000, 0);
            try {
                assertThrows(IllegalArgumentException.class, () -> world.loadGameMap(activeMap));
            } finally {
                activeShape.getSize().set(originalSize);
            }

            assertSame(activeMap, world.getGameMap());
            assertEquals(oldCells, world.getBoxToShapeMap().keySet());
            assertTrue(activeShape.isRegistered());
            assertTrue(world.getDynamicEntityList().contains(activeEvent));
            assertFalse(world.getPlayer().canMove(-64, 0));
        }
    }

    private World createWorld(GameManager manager) throws IOException {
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
        writeMap(data.resolve("Map001.json"), event(1, 0));
        writeMap(data.resolve("Map002.json"), event(1, 7) + "," + event(2, 9));
        var settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        manager.getDataCenter().setGameSettings(settings);
        var window = new GameWindow(manager);
        window.setLogicWindowSize(320, 240);
        return new World(window);
    }

    private static void writeMap(Path path, String events) throws IOException {
        String tiles = String.join(",", Collections.nCopies(60, "0"));
        Files.writeString(path, """
                {"width":10,"height":6,"tilesetId":1,"data":[%s],"events":[null,%s]}
                """.formatted(tiles, events));
    }

    private static String event(int id, int x) {
        return """
                {"id":%d,"x":%d,"y":2,"pages":[{"image":{"characterName":""},"priorityType":1}]}
                """.formatted(id, x);
    }
}
