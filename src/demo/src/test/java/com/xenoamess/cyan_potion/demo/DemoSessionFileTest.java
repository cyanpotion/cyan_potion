package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.demo.physics.PhysicsDemo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoSessionFileTest {
    @TempDir
    Path directory;

    @Test
    void bothLaunchersRejectInvalidDestinationsBeforeLoadingSettings() throws IOException {
        Path blocker = Files.writeString(directory.resolve("ordinary file"), "keep");
        Path reserved = directory.resolve("missing parent/.cyan-potion-sessions.lock");
        for (Consumer<String[]> launch : List.<Consumer<String[]>>of(PhysicsDemo::main, ZAxisExample::main)) {
            assertRejected(launch, directory.getRoot(), "Session must name a file");
            assertRejected(launch, directory, "Session path must name a file");
            assertRejected(launch, blocker.resolve("nested/session.json"), "Session parent must be a directory");
            assertRejected(launch, reserved, "Session filename is reserved");
        }
        assertEquals("keep", Files.readString(blocker));
        assertFalse(Files.exists(reserved.getParent()));
    }

    @Test
    void acceptsExistingFilesAndNewParentsWithNoFilesystemWrites() throws IOException {
        Path existing = Files.writeString(directory.resolve("existing.json"), "old session");
        DemoSessionFile.validate(existing);
        assertEquals("old session", Files.readString(existing));

        Path destination = directory.resolve("new directory/deeper/a=session file.json");
        DemoSessionFile.validate(DemoSessionFile.parse(destination.toString()));
        assertFalse(Files.exists(destination.getParent()));
    }

    private void assertRejected(Consumer<String[]> launch, Path target, String message) {
        var error = assertThrows(IllegalArgumentException.class, () -> launch.accept(new String[]{
                "SettingFilePath=" + directory.resolve("missing settings.x8l").toUri(), "SessionFile=" + target}));
        assertTrue(error.getMessage().startsWith("Invalid SessionFile: " + message), error::getMessage);
    }
}
