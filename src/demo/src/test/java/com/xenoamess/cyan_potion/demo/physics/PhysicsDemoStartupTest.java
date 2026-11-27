package com.xenoamess.cyan_potion.demo.physics;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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

    private String missingSettings() {
        return "SettingFilePath=" + directory.resolve("missing settings.x8l").toUri();
    }
}
