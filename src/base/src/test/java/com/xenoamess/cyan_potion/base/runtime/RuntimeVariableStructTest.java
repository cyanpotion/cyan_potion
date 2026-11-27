package com.xenoamess.cyan_potion.base.runtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RuntimeVariableStructTest {
    @Test
    void rejectsNullDocumentBeforeRestoring(@TempDir Path directory) throws IOException {
        Path file = Files.writeString(directory.resolve("runtime.json"), "null");
        RuntimeData runtime = new RuntimeData();
        runtime.value = 7;

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> runtime.loadFrom(Files.readString(file))),
                () -> assertEquals(7, runtime.value),
                () -> assertNull(RuntimeVariableStruct.loadFromString(Files.readString(file), RuntimeData.class))
        );
    }

    @Test
    void rejectsTrailingDataBeforeRestoring(@TempDir Path directory) throws IOException {
        Path file = Files.writeString(directory.resolve("runtime.json"), "{\"value\":8} {}");
        RuntimeData runtime = new RuntimeData();
        runtime.value = 7;

        assertAll(
                () -> assertInstanceOf(JsonProcessingException.class, assertThrows(IllegalArgumentException.class,
                        () -> runtime.loadFrom(Files.readString(file))).getCause()),
                () -> assertEquals(7, runtime.value),
                () -> assertNull(RuntimeVariableStruct.loadFromString(Files.readString(file), RuntimeData.class))
        );
    }

    @Test
    void restoresCompleteDocumentWithTrailingWhitespace(@TempDir Path directory) throws IOException {
        Path file = Files.writeString(directory.resolve("runtime.json"), "{\"value\":8}\n\t");
        String document = Files.readString(file);
        RuntimeData runtime = new RuntimeData();

        runtime.loadFrom(document);

        assertEquals(8, runtime.value);
        assertEquals(8, RuntimeVariableStruct.loadFromString(document, RuntimeData.class).value);
    }

    @Test
    void restoresUtf8FileWithALeadingByteOrderMark(@TempDir Path directory) throws IOException {
        RuntimeData saved = new RuntimeData();
        saved.value = 8;
        saved.label = "winter\uFEFFtown";
        Path file = Files.writeString(directory.resolve("runtime.json"), "\uFEFF" + saved.saveToString());
        String document = Files.readString(file);
        String trailing = document + " {}";
        RuntimeData current = new RuntimeData();

        assertAll(
                () -> {
                    current.loadFrom(document);
                    assertEquals(8, current.value);
                    assertEquals(saved.label, current.label);
                },
                () -> {
                    RuntimeData imported = RuntimeVariableStruct.loadFromString(document, RuntimeData.class);
                    assertNotNull(imported);
                    assertEquals(8, imported.value);
                    assertEquals(saved.label, imported.label);
                },
                () -> assertThrows(IllegalArgumentException.class, () -> current.loadFrom(trailing)),
                () -> assertNull(RuntimeVariableStruct.loadFromString(trailing, RuntimeData.class))
        );
    }

    public static final class RuntimeData extends RuntimeVariableStruct {
        public int value;
        public String label;

        @Override
        public void loadFrom(Object object) {
            if (object == null) {
                value = 0;
                label = null;
            } else {
                RuntimeData runtime = (RuntimeData) object;
                value = runtime.value;
                label = runtime.label;
            }
        }
    }
}
