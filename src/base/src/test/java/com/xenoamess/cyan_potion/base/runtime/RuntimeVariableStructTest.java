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

    public static final class RuntimeData extends RuntimeVariableStruct {
        public int value;

        @Override
        public void loadFrom(Object object) {
            value = object == null ? 0 : ((RuntimeData) object).value;
        }
    }
}
