package com.xenoamess.cyan_potion.demo;

import com.xenoamess.cyan_potion.mcp.AutomationBridge;

import java.io.IOException;
import java.nio.file.Path;

/** Handles the session file argument shared by the native demos. */
public final class DemoSessionFile {
    private DemoSessionFile() {
    }

    public static Path parse(String value) {
        if (value.isBlank()) {
            throw new IllegalArgumentException("SessionFile must contain a path");
        }
        return Path.of(value);
    }

    public static void validate(Path path) {
        try {
            AutomationBridge.validateSessionFile(path);
        } catch (IOException failure) {
            throw new IllegalArgumentException("Invalid SessionFile: " + failure.getMessage(), failure);
        }
    }
}
