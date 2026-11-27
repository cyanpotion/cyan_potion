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

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.xenoamess.cyan_potion.base.DataCenter;
import lombok.Data;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;


class SaveFileContentSerializer extends JsonSerializer<SaveFileContent> {
    /**
     * {@inheritDoc}
     */
    @Override
    public void serialize(SaveFileContent value, JsonGenerator jsonGenerator, SerializerProvider provider)
            throws IOException {
        var runtimeWriter = SaveFileContent.runtimeDocumentWriter();
        jsonGenerator.writeStartObject();
        jsonGenerator.writeNumberField(SaveFileContent.STRING_SAVE_TIME, value.getSaveTime());
        jsonGenerator.writeArrayFieldStart(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT_LIST);
        for (RuntimeVariableStruct runtimeVariableStruct : value.getRuntimeVariableStructList()) {
            String className = runtimeVariableStruct.getClass().getName();
            String contents = runtimeWriter.writeValueAsString(runtimeVariableStruct);
            validateRuntimeDocument(className, contents);
            jsonGenerator.writeStartObject();
            jsonGenerator.writeStringField(SaveFileContent.STRING_CLASS_NAME, className);
            jsonGenerator.writeStringField(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT, contents);
            jsonGenerator.writeEndObject();
        }
        jsonGenerator.writeEndArray();
        jsonGenerator.writeEndObject();
    }

    private static void validateRuntimeDocument(String className, String contents) throws IOException {
        var factory = DataCenter.getObjectMapper().getFactory();
        factory.streamReadConstraints().validateStringLength(contents.length());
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
}

class SaveFileContentDeserializer extends JsonDeserializer<SaveFileContent> {
    /**
     * {@inheritDoc}
     */
    @Override
    public SaveFileContent deserialize(JsonParser jp, DeserializationContext deserializationContext)
            throws IOException {
        SaveFileContent result = new SaveFileContent();

        JsonNode node = jp.getCodec().readTree(jp);
        if (node == null || !node.isObject()
                || !node.path(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT_LIST).isArray()) {
            throw new IOException("Invalid save content");
        }

        result.setSaveTime(node.path(SaveFileContent.STRING_SAVE_TIME).asLong());
        Class<?>[] registeredTypes = (Class<?>[]) deserializationContext.getAttribute(
                SaveFileContent.REGISTERED_RUNTIME_TYPES);
        for (JsonNode entry : node.path(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT_LIST)) {
            JsonNode className = entry.path(SaveFileContent.STRING_CLASS_NAME);
            JsonNode contents = entry.path(SaveFileContent.STRING_RUNTIME_VARIABLE_STRUCT);
            if (!className.isTextual() || !contents.isTextual()) {
                throw new IOException("Invalid runtime variable entry");
            }
            int index = result.getRuntimeVariableStructList().size();
            Class<? extends RuntimeVariableStruct> structClass = resolveStructClass(className.asText(),
                    registeredTypes, index);
            result.getRuntimeVariableStructList()
                    .add(SaveFileContent.readRuntimeDocument(contents.asText(), structClass));
        }
        return result;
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
@JsonDeserialize(using = SaveFileContentDeserializer.class)
class SaveFileContent {
    static final Object REGISTERED_RUNTIME_TYPES = new Object();

    static ObjectWriter runtimeDocumentWriter() {
        return DataCenter.getObjectMapper().writer().with(JsonGenerator.Feature.STRICT_DUPLICATE_DETECTION);
    }

    static RuntimeVariableStruct readRuntimeDocument(String document, Class<? extends RuntimeVariableStruct> type)
            throws IOException {
        RuntimeVariableStruct value = DataCenter.getObjectMapper().readerFor(type)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .readValue(document);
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
