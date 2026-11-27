package com.xenoamess.cyan_potion.rpg_module.world;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldEventCollisionTest {
    @TempDir
    Path root;

    @Test
    void honorsTheInitialEventPageThroughSetting() throws IOException {
        writeMap();
        try (GameManager manager = new GameManager()) {
            GameSettings settings = new GameSettings(null);
            settings.setDefaultResourcesFolderPath(root.toUri().toString());
            manager.getDataCenter().setGameSettings(settings);
            GameWindow window = new GameWindow(manager);
            window.setLogicWindowSize(320, 240);
            World world = new World(window);
            var player = world.getPlayer();
            EventUnit throughEvent = world.getGameMap().getEventUnits().get(0);

            assertTrue(world.getDynamicEntityList().contains(throughEvent));
            assertTrue(player.tryMove(64, 0), "The player should enter the through event's tile");
            assertEquals(128, player.getCenterPosX());
            assertFalse(player.tryMove(64, 0), "An event with through disabled should block the player");
            assertFalse(player.tryMove(128, 0), "An event without a through setting should block the player");
            assertEquals(128, player.getCenterPosX());
            assertTrue(throughEvent.tryMove(64, 0), "A through event should enter a blocking event's tile");
            assertEquals(192, throughEvent.getCenterPosX());
        }
    }

    private void writeMap() throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":1,"startX":2,"startY":2}
                """);
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"}]
                """);
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","","","",""]}]
                """);
        String tiles = String.join(",", Collections.nCopies(60, "0"));
        Files.writeString(data.resolve("Map001.json"), """
                {"width":10,"height":6,"tilesetId":1,"data":[%s],
                 "events":[null,
                   {"id":1,"x":4,"y":2,"pages":[{"priorityType":1,"through":true}]},
                   {"id":2,"x":6,"y":2,"pages":[{"priorityType":1,"through":false}]},
                   {"id":3,"x":8,"y":2,"pages":[{"priorityType":1}]}
                 ]}
                """.formatted(tiles));
    }
}
