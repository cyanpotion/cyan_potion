/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.base.runtime;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.io.SegmentedStringWriter;
import com.fasterxml.jackson.core.util.BufferRecycler;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.xenoamess.cyan_potion.base.DataCenter;
import lombok.Data;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;


class SaveFileContentSerializer extends JsonSerializer<SaveFileContent> {
    /**
     * {@inheritDoc}
     */
    @Override
    public void serialize(SaveFileContent value, JsonGenerator jsonGenerator, SerializerProvider provider)
            throws IOException {
        var runtimeWriter = new RuntimeDocumentWriteBatch();
        var factory = runtimeWriter.factory();
        jsonGenerator.writeStartObject();
        jsonGenerator.writeNumberField(SaveFileContent.STRING_SAVE_TIME, value.getSaveTime());
        jsonGenerator.writeArrayFieldStart(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT_LIST);
        for (RuntimeVariableStruct runtimeVariableStruct : value.getRuntimeVariableStructList()) {
            String className = runtimeVariableStruct.getClass().getName();
            String contents = runtimeWriter.write(runtimeVariableStruct);
            factory.streamReadConstraints().validateStringLength(contents.length());
            SaveFileContent.validateRuntimeDocument(factory, className, contents);
            jsonGenerator.writeStartObject();
            jsonGenerator.writeStringField(SaveFileContent.STRING_CLASS_NAME, className);
            jsonGenerator.writeStringField(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT, contents);
            jsonGenerator.writeEndObject();
        }
        jsonGenerator.writeEndArray();
        jsonGenerator.writeEndObject();
    }
}

/** Reuses character storage across the runtime documents in one save or rollback snapshot. */
final class RuntimeDocumentWriteBatch {
    private static final int MIN_REUSABLE_CHARS = 16 * 1024;
    private static final int MAX_REUSABLE_CHARS = 240 * 1024;
    private static final int BUFFER_GROWTH_INCREMENT = 8 * 1024;

    private final ObjectWriter writer = SaveFileContent.runtimeDocumentWriter();
    private BufferRecycler recycler;
    private char[] reusableChars;
    private int preferredCapacity;
    private boolean previousDocumentFits;

    JsonFactory factory() {
        return writer.getFactory();
    }

    String write(RuntimeVariableStruct value) throws JsonProcessingException {
        if (preferredCapacity > 0 && (reusableChars == null || reusableChars.length < preferredCapacity)) {
            reusableChars = new char[preferredCapacity];
            if (recycler == null) {
                recycler = new BufferRecycler();
            }
        }
        String document = reusableChars == null ? writer.writeValueAsString(value) : writeWithBuffer(value);
        int length = document.length();
        // Size the buffer for later documents after observing two sizeable entries in a row.
        boolean fits = length >= MIN_REUSABLE_CHARS && length <= MAX_REUSABLE_CHARS;
        if (fits && previousDocumentFits && length > preferredCapacity) {
            preferredCapacity = (length + BUFFER_GROWTH_INCREMENT - 1)
                    / BUFFER_GROWTH_INCREMENT * BUFFER_GROWTH_INCREMENT;
        }
        previousDocumentFits = fits;
        return document;
    }

    RuntimeVariableStruct snapshot(RuntimeVariableStruct value) throws IOException {
        String document = write(value);
        return SaveFileContent.readRuntimeDocument(document, value.getClass(), recycler);
    }

    private String writeWithBuffer(RuntimeVariableStruct value) throws JsonProcessingException {
        // Use the same writer class and generator configuration as ObjectWriter.writeValueAsString.
        recycler.releaseCharBuffer(BufferRecycler.CHAR_TEXT_BUFFER, reusableChars);
        try (var output = new SegmentedStringWriter(recycler)) {
            writer.writeValue(output, value);
            return output.getAndClear();
        } catch (JsonProcessingException failure) {
            throw failure;
        } catch (IOException failure) {
            throw JsonMappingException.fromUnexpectedIOE(failure);
        }
    }
}

/**
 * SaveFileContent is a class used as a bridge / pojo between json string and saveTime / runtimeVariableStructList
 * I don't think user have any need to change / invoke this class.
 * If you wanna store some more information please go build your own RuntimeVariableStruct and register it into
 * ResourceManager.
 *
 * @see RuntimeVariableStruct
 */
@Data
@JsonSerialize(using = SaveFileContentSerializer.class)
class SaveFileContent {
    private static final int LARGE_GENERATION_BYTES = 2 * 1024 * 1024;
    private static final int GENERATION_READ_BUFFER_BYTES = 32 * 1024;
    private static final int GENERATION_TEXT_BUFFER_CHARS = 256 * 1024;
    private static final int STRING_READER_THRESHOLD_CHARS = 32 * 1024;

    static SaveFileContent readGeneration(InputStream input, Class<?>[] registeredTypes) throws IOException {
        var reader = DataCenter.getObjectMapper().reader()
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        InputStream generationInput = prepareGenerationInput(input, reader.getFactory());
        JsonNode node = reader.readTree(generationInput);
        if (node == null || !node.isObject()
                || !node.path(STRING_RUNTIME_VARIABLE_STRUCT_LIST).isArray()) {
            throw new IOException("Invalid save content");
        }

        JsonNode entries = node.path(STRING_RUNTIME_VARIABLE_STRUCT_LIST);
        List<RuntimeDocument> documents = new ArrayList<>(entries.size());
        for (JsonNode entry : entries) {
            JsonNode className = entry.path(STRING_CLASS_NAME);
            JsonNode contents = entry.path(STRING_RUNTIME_VARIABLE_STRUCT);
            if (!className.isTextual() || !contents.isTextual()) {
                throw new IOException("Invalid runtime variable entry");
            }
            var type = resolveStructClass(className.textValue(), registeredTypes, documents.size());
            documents.add(new RuntimeDocument(type, contents.textValue()));
        }

        SaveFileContent result = new SaveFileContent();
        result.setSaveTime(node.path(STRING_SAVE_TIME).asLong());
        BufferRecycler recycler = generationInput instanceof GenerationInput generation ? generation.bufferRecycler() : null;
        for (RuntimeDocument document : documents) {
            result.runtimeVariableStructList.add(readRuntimeDocument(document.json(), document.type(), recycler));
        }
        return result;
    }

    private static InputStream prepareGenerationInput(InputStream input, JsonFactory factory) {
        if (input instanceof BufferRecycler.Gettable || factory.getInputDecorator() != null) {
            return input;
        }
        try {
            if (input.available() >= LARGE_GENERATION_BYTES) {
                return new GenerationInput(input);
            }
        } catch (IOException unavailableSize) {
            // The size estimate is optional. Let the parser report any read failure.
        }
        return input;
    }

    private static final class GenerationInput extends FilterInputStream implements BufferRecycler.Gettable {
        private final BufferRecycler recycler = new BufferRecycler();

        private GenerationInput(InputStream input) {
            super(input);
            recycler.releaseByteBuffer(BufferRecycler.BYTE_READ_IO_BUFFER, new byte[GENERATION_READ_BUFFER_BYTES]);
            // Keep typical large embedded documents in one segment for this parse.
            recycler.releaseCharBuffer(BufferRecycler.CHAR_TEXT_BUFFER, new char[GENERATION_TEXT_BUFFER_CHARS]);
        }

        @Override
        public BufferRecycler bufferRecycler() {
            return recycler;
        }
    }

    private static final class RuntimeDocumentInput extends StringReader implements BufferRecycler.Gettable {
        private final BufferRecycler recycler;

        private RuntimeDocumentInput(String document, BufferRecycler recycler) {
            super(document);
            this.recycler = recycler;
        }

        @Override
        public BufferRecycler bufferRecycler() {
            return recycler;
        }
    }

    private record RuntimeDocument(Class<? extends RuntimeVariableStruct> type, String json) {
    }

    private static Class<? extends RuntimeVariableStruct> resolveStructClass(String className,
            Class<?>[] registeredTypes, int index) throws IOException {
        if (registeredTypes != null && index < registeredTypes.length) {
            Class<?> registeredType = registeredTypes[index];
            if (registeredType != null && registeredType.getName().equals(className)) {
                return registeredType.asSubclass(RuntimeVariableStruct.class);
            }
        }
        try {
            return Class.forName(className, false, RuntimeVariableStruct.class.getClassLoader())
                    .asSubclass(RuntimeVariableStruct.class);
        } catch (ClassNotFoundException | ClassCastException failure) {
            throw new IOException("Unknown runtime variable type " + className, failure);
        }
    }
    static ObjectWriter runtimeDocumentWriter() {
        return DataCenter.getObjectMapper().writer().with(JsonGenerator.Feature.STRICT_DUPLICATE_DETECTION);
    }

    static void validateRuntimeDocument(JsonFactory factory, String className, String contents) throws IOException {
        try (JsonParser parser = factory.createParser(contents)) {
            parser.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
            JsonToken root = parser.nextToken();
            if (root == null || root == JsonToken.VALUE_NULL) {
                throw new IOException("Missing serialized runtime data for " + className);
            }
            parser.skipChildren();
            if (parser.nextToken() != null) {
                throw new IOException("Multiple root values in serialized runtime data for " + className);
            }
        }
    }

    static RuntimeVariableStruct readRuntimeDocument(String document, Class<? extends RuntimeVariableStruct> type)
            throws IOException {
        return readRuntimeDocument(document, type, null);
    }

    static RuntimeVariableStruct readRuntimeDocument(String document, Class<? extends RuntimeVariableStruct> type,
            BufferRecycler recycler) throws IOException {
        var reader = RuntimeVariableStruct.runtimeDocumentReader(type);
        // Jackson also uses a StringReader for these documents, so keep the same parser and settings.
        RuntimeVariableStruct value = recycler != null && document.length() > STRING_READER_THRESHOLD_CHARS
                && reader.getFactory().getInputDecorator() == null
                ? reader.readValue(new RuntimeDocumentInput(document, recycler)) : reader.readValue(document);
        if (value == null) {
            throw new IOException("Missing runtime variable " + type.getName());
        }
        return value;
    }

    /**
     * Constant <code>ClassNameString="className"</code>
     */
    public static final String STRING_CLASS_NAME = "className";

    /**
     * Constant <code>RuntimeVariableStructString="runtimeVariableStruct"</code>
     */
    public static final String STRING_RUNTIME_VARIABLE_STRUCT = "runtimeVariableStruct";

    /**
     * Constant <code>SaveTimeString="saveTime"</code>
     */
    public static final String STRING_SAVE_TIME = "saveTime";

    /**
     * Constant <code>RuntimeVariableStructList="runtimeVariableStructList"</code>
     */
    public static final String STRING_RUNTIME_VARIABLE_STRUCT_LIST = "runtimeVariableStructList";

    /** Epoch milliseconds when serialization of this generation began. */
    private long saveTime;

    /**
     * runtimeVariableStructList means what to save.
     */
    private final List<RuntimeVariableStruct> runtimeVariableStructList = new ArrayList<>();

    /**
     * <p>Constructor for SaveFileContent.</p>
     */
    SaveFileContent() {
        this.setSaveTime(System.currentTimeMillis());
    }

    /**
     * <p>Getter for the field <code>runtimeVariableStructList</code>.</p>
     *
     * @param runtimeVariableStructList a {@link java.util.List} object.
     */
    @SuppressWarnings("unused")
    public void setRuntimeVariableStructList(List<RuntimeVariableStruct> runtimeVariableStructList) {
        this.runtimeVariableStructList.clear();
        this.runtimeVariableStructList.addAll(runtimeVariableStructList);
    }
}
