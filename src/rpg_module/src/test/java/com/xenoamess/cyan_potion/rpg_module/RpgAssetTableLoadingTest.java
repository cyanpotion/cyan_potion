package com.xenoamess.cyan_potion.rpg_module;

import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.rpg_module.game_map.GameMap;
import com.xenoamess.cyan_potion.rpg_module.jsons.GameMapInfoJson;
import com.xenoamess.cyan_potion.rpg_module.jsons.GameTilesetJson;
import com.xenoamess.cyan_potion.rpg_module.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RpgAssetTableLoadingTest {
    private static final List<String> TABLE_NAMES = List.of("MapInfos.json", "Tilesets.json");

    @TempDir
    Path temp;

    @Test
    void rejectsMissingOrUnreadableTablesAtTheLoader() throws Exception {
        for (String filename : TABLE_NAMES) {
            Path file = temp.resolve(filename);
            assertLoadingFailure(filename, () -> read(file));
            for (String content : List.of("[", "{}", "null", "[] []")) {
                Files.writeString(file, content);
                assertLoadingFailure(filename, () -> read(file));
            }
        }
    }

    @Test
    void preservesEmptySlotsAndOrderingInTheBuiltInTables() {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        Path tables = resources.resolve("www/data");
        List<?> mapInfos = read(tables.resolve("MapInfos.json"));
        assertNull(mapInfos.get(0));
        assertEquals(1, ((GameMapInfoJson) mapInfos.get(1)).getId());
        List<?> tilesets = read(tables.resolve("Tilesets.json"));
        assertNull(tilesets.get(0));
        assertEquals(1, ((GameTilesetJson) tilesets.get(1)).getId());
    }

    @Test
    void worldCreationReportsTheFailingTableBeforeUsingIt() throws Exception {
        Path data = Files.createDirectories(temp.resolve("www/data"));
        Files.writeString(data.resolve("System.json"), "{\"startMapId\":1}");
        for (String filename : TABLE_NAMES) {
            Files.writeString(data.resolve("Tilesets.json"), "[null]");
            Files.writeString(data.resolve("MapInfos.json"), "[null]");
            Files.writeString(data.resolve(filename), "null");
            try (GameManager manager = new GameManager()) {
                GameSettings settings = new GameSettings(null);
                settings.setDefaultResourcesFolderPath(temp.toUri().toString());
                manager.getDataCenter().setGameSettings(settings);
                assertLoadingFailure(filename, () -> new World(new GameWindow(manager)));
            }
        }
    }

    private static List<?> read(Path file) {
        var resolved = ResourceManager.resolveFile(file.toAbsolutePath().toUri().toString());
        return file.getFileName().toString().equals("MapInfos.json")
                ? GameMap.getGameMapInfoJsons(DataCenter.getObjectMapper(), resolved)
                : GameTilesetJson.getGameTileSetJsons(DataCenter.getObjectMapper(), resolved);
    }

    private static void assertLoadingFailure(String filename, Executable load) {
        var failure = assertThrows(IllegalStateException.class, load, filename);
        assertTrue(failure.getMessage().contains(filename), failure.getMessage());
        assertNotNull(failure.getCause());
    }
}
