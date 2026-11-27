package com.xenoamess.cyan_potion.rpg_module;

import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.rpg_module.jsons.GameSystemJson;
import com.xenoamess.cyan_potion.rpg_module.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RpgStartupMapTest {
    @TempDir
    Path root;

    @Test
    void systemLoadingReportsTheActualResourceAndParserFailure() throws Exception {
        Path system = root.resolve("System.json");
        assertInvalidSystem(system);
        for (String content : List.of("[", "null", "{} []")) {
            Files.writeString(system, content);
            assertInvalidSystem(system);
        }
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        GameSystemJson builtIn = read(resources.resolve("www/data/System.json"));
        assertEquals(1, builtIn.startMapId);
        assertEquals(17, builtIn.startX);
        assertEquals(13, builtIn.startY);
    }

    @Test
    void missingStartupMapDoesNotRegisterRuntimeVariables() throws Exception {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("MapInfos.json"), "[null]");
        Files.writeString(data.resolve("Tilesets.json"), "[null]");
        try (GameManager manager = new GameManager()) {
            GameSettings settings = new GameSettings(null);
            settings.setDefaultResourcesFolderPath(root.toUri().toString());
            settings.setGameName("rpg-startup-check");
            settings.setGameVersion("test");
            manager.getDataCenter().setGameSettings(settings);
            manager.getSaveManager().setCurrentSaveFilePath(root.resolve("saves").toString() + "/");
            manager.getSaveManager().init();
            for (int mapId : new int[]{0, 2, -1}) {
                Files.writeString(data.resolve("System.json"), "{\"startMapId\":" + mapId + "}");
                var failure = assertThrows(IllegalStateException.class, () -> new World(new GameWindow(manager)));
                assertTrue(failure.getMessage().contains("System.json"));
                assertTrue(failure.getMessage().contains("startMapId " + mapId));
            }
            manager.getRuntimeManager().save();
            assertTrue(manager.getSaveManager().getCurrentSaveFileObject().load().isEmpty());
        }
    }

    private static void assertInvalidSystem(Path system) {
        var failure = assertThrows(IllegalStateException.class, () -> read(system));
        assertTrue(failure.getMessage().contains("System.json"));
        assertNotNull(failure.getCause());
    }

    private static GameSystemJson read(Path system) {
        return GameSystemJson.getGameSystemJson(DataCenter.getObjectMapper(),
                ResourceManager.resolveFile(system.toAbsolutePath().toUri().toString()));
    }
}
