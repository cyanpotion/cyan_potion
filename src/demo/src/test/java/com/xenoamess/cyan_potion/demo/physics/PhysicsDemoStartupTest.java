package com.xenoamess.cyan_potion.demo.physics;

import com.xenoamess.cyan_potion.demo.DemoSessionFile;
import com.xenoamess.cyan_potion.mcp.AutomationBridge;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhysicsDemoStartupTest {
    @TempDir
    Path directory;

    @Test
    void rejectsBlankSessionFileBeforeReadingSettings() {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> PhysicsDemo.main(new String[]{missingSettings(), "SessionFile=  "}));
        assertEquals("SessionFile must contain a path", failure.getMessage());
    }

    @Test
    void rejectsInvalidSessionPathBeforeReadingSettings() {
        String path = "invalid\0session.json";
        InvalidPathException failure = assertThrows(InvalidPathException.class,
                () -> PhysicsDemo.main(new String[]{missingSettings(), "SessionFile=" + path}));
        assertEquals(path, failure.getInput());
    }

    @Test
    void allowsTheBridgeToPublishUnderAMissingParent() throws IOException {
        Path destination = directory.resolve("new nested directory/inner/physics=session file.json");
        DemoSessionFile.validate(destination);
        assertFalse(Files.exists(destination.getParent()));

        var session = sessionWithoutWindow();
        try (var bridge = new AutomationBridge(session, destination, 0)) {
            assertTrue(Files.isRegularFile(destination));
        }
        assertFalse(Files.exists(destination));
    }

    @Test
    void bridgeRejectsTheLockNameBeforeCreatingItsParent() {
        Path destination = directory.resolve("missing parent/.cyan-potion-sessions.lock");
        IOException failure = assertThrows(IOException.class, () -> {
            try (var bridge = new AutomationBridge(sessionWithoutWindow(), destination, 0)) {
                assertTrue(Files.exists(destination));
            }
        });
        assertTrue(failure.getMessage().contains("Session filename is reserved"));
        assertFalse(Files.exists(destination.getParent()));
    }

    private static PhysicsDemoSession sessionWithoutWindow() {
        return new PhysicsDemoSession(() -> { throw new IOException("No framebuffer in this rule test"); });
    }

    private String missingSettings() {
        return "SettingFilePath=" + directory.resolve("missing settings.x8l").toUri();
    }
}
