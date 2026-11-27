package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.script.Bindings;
import javax.script.ScriptException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GroovyFileExecutionTest {
    @Test
    void invalidFileReportsScriptExceptionAndCanBeRetried(@TempDir Path directory) throws Exception {
        Path source = Files.writeString(directory.resolve("Expression.groovy"), "if (");
        try (GroovyScriptEngine engine = new GroovyScriptEngine()) {
            Bindings bindings = engine.createSecureBindings();
            bindings.put("value", 21);

            ScriptException failure = assertThrows(ScriptException.class,
                    () -> engine.executeScript(source.toFile(), bindings));
            assertNotNull(failure.getCause());

            Files.writeString(source, "return value * 2");
            assertEquals(42, engine.executeScript(source.toFile(), bindings));
        }
    }

    @Test
    void missingFileKeepsItsIoException(@TempDir Path directory) {
        try (GroovyScriptEngine engine = new GroovyScriptEngine()) {
            Path file = directory.resolve("Missing.groovy");
            assertThrows(IOException.class, () -> engine.executeScript(file.toFile(), engine.createSecureBindings()));
        }
    }
}
