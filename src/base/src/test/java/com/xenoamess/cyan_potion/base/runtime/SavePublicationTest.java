package com.xenoamess.cyan_potion.base.runtime;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SavePublicationTest {
    @TempDir
    Path temp;

    @Test
    void invalidNextGenerationLeavesPublishedSaveReadableAndRetryable() throws Exception {
        Path directory = temp.resolve("rotating save");
        SaveFileObject slot = open(directory);
        assertFalse(slot.exist());
        slot.save(List.of(new Payload(7)));
        String status = Files.readString(directory.resolve("status"));

        assertThrows(IllegalStateException.class, () -> slot.save(List.of(new BrokenPayload())));
        assertEquals(status, Files.readString(directory.resolve("status")));
        assertEquals(7, ((Payload) slot.load().get(0)).value);
        assertFalse(Files.exists(directory.resolve("1")));

        Path blocked = Files.createDirectory(directory.resolve("1"));
        assertThrows(IllegalStateException.class, () -> slot.save(List.of(new Payload(8))));
        assertEquals(0, slot.getNowIndex());
        assertEquals(status, Files.readString(directory.resolve("status")));
        Files.delete(blocked);

        slot.save(List.of(new Payload(8)));
        SaveFileObject reopened = open(directory);
        assertEquals(1, reopened.getNowIndex());
        assertEquals(8, ((Payload) reopened.load().get(0)).value);
        try (var files = Files.list(directory)) {
            assertTrue(files.noneMatch(file -> file.getFileName().toString().endsWith(".tmp")));
        }
    }

    private static SaveFileObject open(Path directory) {
        GameManager manager = new GameManager();
        GameSettings settings = new GameSettings(null);
        settings.setGameVersion("test");
        manager.getDataCenter().setGameSettings(settings);
        return new SaveFileObject(manager.getSaveManager(), directory.toString());
    }

    public static class Payload extends RuntimeVariableStruct {
        public int value;

        public Payload() {
        }

        Payload(int value) {
            this.value = value;
        }

        @Override
        public void loadFrom(Object source) {
            value = ((Payload) source).value;
        }
    }

    public static final class BrokenPayload extends Payload {
        public int getBroken() {
            throw new IllegalStateException("Serialization failed");
        }
    }
}
