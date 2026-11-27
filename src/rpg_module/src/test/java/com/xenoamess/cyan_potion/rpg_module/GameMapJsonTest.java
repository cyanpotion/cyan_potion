package com.xenoamess.cyan_potion.rpg_module;

import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.rpg_module.jsons.GameMapJson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameMapJsonTest {
    @TempDir
    Path temp;

    @Test
    void rejectsInvalidDimensionsAndPartialLayersAtTheReadEntry() throws Exception {
        Path file = temp.resolve("Map001.json");
        for (String invalid : List.of(
                "{\"width\":0,\"height\":2,\"data\":[1]}",
                "{\"width\":-2,\"height\":2,\"data\":[1]}",
                "{\"width\":2147483647,\"height\":2,\"data\":[1]}",
                "{\"width\":2,\"height\":2,\"data\":[1,2,3,4,5]}",
                "{\"width\":2,\"height\":2,\"data\":[]}",
                "{\"width\":2,\"height\":2}",
                "null",
                "{\"width\":1,\"height\":1,\"data\":[1]} {}")) {
            Files.writeString(file, invalid);
            var failure = assertThrows(IllegalStateException.class, () -> read(file), invalid);
            assertTrue(failure.getMessage().contains("Map001.json"));
            assertNotNull(failure.getCause());
        }

        var missing = assertThrows(IllegalStateException.class, () -> read(temp.resolve("Map002.json")));
        assertTrue(missing.getMessage().contains("Map002.json"));
        assertNotNull(missing.getCause());
    }

    @Test
    void preservesCompleteLayerOrderAndAcceptsMissingEvents() throws Exception {
        Path file = temp.resolve("Map001.json");
        Files.writeString(file, "{\"width\":2,\"height\":1,\"data\":[1,2,3,4]}\n");

        GameMapJson map = read(file);

        assertEquals(List.of(1, 2, 3, 4), map.data);
        assertTrue(map.events.isEmpty());
    }

    @Test
    void readsTheBuiltInMapAndItsEventSlots() {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        GameMapJson map = read(resources.resolve("www/data/Map001.json"));

        assertEquals(100, map.width);
        assertEquals(100, map.height);
        assertEquals(60_000, map.data.size());
        assertNull(map.events.get(0));
        assertNotNull(map.events.get(1));
    }

    private static GameMapJson read(Path path) {
        return GameMapJson.getGameMapJson(DataCenter.getObjectMapper(),
                ResourceManager.resolveFile(path.toAbsolutePath().normalize().toUri().toString()));
    }
}
