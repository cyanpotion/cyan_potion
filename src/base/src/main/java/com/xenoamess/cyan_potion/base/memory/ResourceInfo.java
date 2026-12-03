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

package com.xenoamess.cyan_potion.base.memory;


import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.InjectableValues;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.node.ArrayNode;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import org.apache.commons.lang3.ClassUtils;
import org.apache.commons.vfs2.FileObject;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import static com.xenoamess.cyan_potion.base.DataCenter.getObjectMapper;

@SuppressWarnings("rawtypes")
class ResourceInfoSerializer extends JsonSerializer<ResourceInfo> {
    /**
     * {@inheritDoc}
     */
    @Override
    public void serialize(ResourceInfo value, JsonGenerator jsonGenerator, SerializerProvider provider)
            throws IOException {
        jsonGenerator.writeStartArray();
        jsonGenerator.writeString(value.getResourceClass().getName());
        jsonGenerator.writeString(value.getType());
        jsonGenerator.writeString(value.getFileString());
        value.writeArguments(jsonGenerator);
        jsonGenerator.writeEndArray();
    }
}

@SuppressWarnings("rawtypes")
class ResourceInfoDeserializer extends JsonDeserializer<ResourceInfo> {
    static final Object REQUESTED_RESOURCE_CLASS = new Object();

    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(ResourceInfoDeserializer.class);

    /**
     * {@inheritDoc}
     */
    @Override
    public ResourceInfo deserialize(JsonParser jp, DeserializationContext deserializationContext)
            throws IOException {
        JsonNode node = jp.getCodec().readTree(jp);
        if (!node.isArray() || node.size() < 3) {
            return null;
        }
        ArrayNode arrayNode = (ArrayNode) node;

        if (!arrayNode.get(0).isTextual() || !arrayNode.get(1).isTextual() || !arrayNode.get(2).isTextual()) {
            return null;
        }
        String className = arrayNode.get(0).asText();
        Class<? extends AbstractResource> resourceInfoResourceClass;
        try {
            Class<?> requestedClass = (Class<?>) deserializationContext.getAttribute(REQUESTED_RESOURCE_CLASS);
            resourceInfoResourceClass = loadResourceClass(className, requestedClass).asSubclass(AbstractResource.class);
        } catch (ClassNotFoundException | ClassCastException failure) {
            LOGGER.error("Cannot use class {} as a resource", className, failure);
            return null;
        }

        String resourceInfoType = arrayNode.get(1).asText();
        String resourceInfoFileString = arrayNode.get(2).asText();
        int len = arrayNode.size();
        String[] resourceInfoValues = new String[len - 3];
        for (int i = 3; i < len; i++) {
            JsonNode value = arrayNode.get(i);
            resourceInfoValues[i - 3] = value.isNull() ? null : value.asText();
        }

        return ResourceInfo.of(
                resourceInfoResourceClass,
                resourceInfoType,
                resourceInfoFileString,
                resourceInfoValues
        );
    }

    private static Class<?> loadResourceClass(String className, Class<?> requestedClass) throws ClassNotFoundException {
        if (requestedClass != null && (className.equals(requestedClass.getName())
                || requestedClass.isMemberClass() && className.equals(requestedClass.getCanonicalName()))) {
            return requestedClass;
        }
        ClassLoader loader = ResourceInfo.class.getClassLoader();
        try {
            return loader.loadClass(className);
        } catch (ClassNotFoundException missing) {
            Class<?> member = ClassUtils.getClass(loader, className, false);
            if (member.isMemberClass() && className.equals(member.getCanonicalName())) {
                return member;
            }
            throw missing;
        }
    }
}

/**
 * Identifies a resource class, loader type, path and arguments.
 * Within a resource manager, equal descriptors identify the same cached resource.
 * Equality includes the actual class, including its defining class loader.
 * Factory lookups share the same descriptor while it is reachable.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@JsonSerialize(using = ResourceInfoSerializer.class)
@JsonDeserialize(using = ResourceInfoDeserializer.class)
public final class ResourceInfo<T extends AbstractResource> {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(ResourceInfo.class);

    private static volatile DescriptorReader cachedDescriptorReader;

    private static final ClassValue<DescriptorCache> DESCRIPTORS = new ClassValue<>() {
        @Override
        protected DescriptorCache computeValue(Class<?> type) {
            return new DescriptorCache();
        }
    };

    private static final class DescriptorCache {
        private static final int MAX_REMOVALS_PER_LOOKUP = 64;
        private final ConcurrentHashMap<DescriptorKey, DescriptorReference> entries = new ConcurrentHashMap<>();
        private final ReferenceQueue<ResourceInfo<?>> collected = new ReferenceQueue<>();

        private void removeCollected() {
            for (int i = 0; i < MAX_REMOVALS_PER_LOOKUP; i++) {
                var reference = (DescriptorReference) collected.poll();
                if (reference == null) {
                    return;
                }
                entries.remove(reference.key, reference);
            }
        }
    }

    private static final class DescriptorReference extends WeakReference<ResourceInfo<?>> {
        private final DescriptorKey key;

        private DescriptorReference(DescriptorKey key, ResourceInfo<?> value, ReferenceQueue<ResourceInfo<?>> queue) {
            super(value, queue);
            this.key = key;
        }
    }

    private record DescriptorKey(String type, String fileString, String[] values) {
        @Override
        public boolean equals(Object object) {
            return object instanceof DescriptorKey other
                    && Objects.equals(type, other.type)
                    && Objects.equals(fileString, other.fileString)
                    && Arrays.equals(values, other.values);
        }

        @Override
        public int hashCode() {
            int hash = 31 * Objects.hashCode(type) + Objects.hashCode(fileString);
            return 31 * hash + Arrays.hashCode(values);
        }
    }


    @Getter
    private final Class<T> resourceClass;

    @Getter
    private final String type;

    @Getter
    private final String fileString;

    private volatile FileObject fileObject;

    private final String[] values;


    private final String toString;

    /**
     * <p>Constructor for ResourceInfo.</p>
     *
     * @param resourceClass    a {@link java.lang.Class} object.
     * @param type             a {@link java.lang.String} object.
     * @param fileObjectString a {@link java.lang.String} object.
     * @param values           a {@link java.lang.String} object.
     */
    private ResourceInfo(Class<T> resourceClass,
                         String type,
                         String fileObjectString,
                         String[] values) {
        this.resourceClass = resourceClass;
        this.type = type;
        this.fileString = fileObjectString;
        this.values = values;

        try {
            this.toString = getObjectMapper().writeValueAsString(this);
        } catch (JsonProcessingException failure) {
            throw new UncheckedIOException("Cannot serialize resource descriptor for " + resourceClass.getName(), failure);
        }
    }


    /**
     * Returns the shared descriptor for the given resource and loader arguments.
     *
     * @throws UncheckedIOException if the descriptor cannot be serialized
     */
    @SuppressWarnings("unchecked")
    public static <T extends AbstractResource> ResourceInfo<T> of(
            Class<T> resourceClass,
            String type,
            String fileObjectString,
            String... values
    ) {
        DescriptorCache cache = DESCRIPTORS.get(resourceClass);
        cache.removeCollected();
        var key = new DescriptorKey(type, fileObjectString, values);
        ResourceInfo<T> created = null;
        DescriptorReference replacement = null;
        for (;;) {
            var previous = cache.entries.get(key);
            var cached = previous == null ? null : (ResourceInfo<T>) previous.get();
            if (cached != null) {
                return cached;
            }
            if (created == null) {
                // The stored key and the descriptor both own this snapshot.
                key = new DescriptorKey(type, fileObjectString, values.clone());
                created = new ResourceInfo<>(resourceClass, type, fileObjectString, key.values());
                replacement = new DescriptorReference(key, created, cache.collected);
            }
            boolean published = previous == null
                    ? cache.entries.putIfAbsent(key, replacement) == null
                    : cache.entries.replace(key, previous, replacement);
            if (published) {
                return created;
            }
        }
    }

    public static <T extends AbstractResource> T fetchResource(
            ResourceManager resourceManager,
            Class<T> resourceClass,
            String type,
            String fileObjectString,
            String... values
    ) {
        return new ResourceInfo<>(resourceClass, type, fileObjectString, values.clone())
                .fetchResource(resourceManager);
    }

    /**
     * shortcut of resourceManager.fetchResource(this);
     *
     * @param resourceManager a {@link com.xenoamess.cyan_potion.base.memory.ResourceManager} object.
     * @return a T object.
     */
    @SuppressWarnings("unused")
    public T fetchResource(ResourceManager resourceManager) {
        return resourceManager.fetchResource(this);
    }

    /**
     * Reads one complete JSON resource descriptor.
     *
     * @param json json String.
     * @return the decoded resource descriptor, or null if the JSON is unusable
     */
    @SuppressWarnings("rawtypes")
    public static ResourceInfo of(String json) {
        return of(json, null);
    }

    private record DescriptorReader(DeserializationConfig config, DeserializationContext context,
                                    InjectableValues injectableValues, ObjectReader reader) {
    }

    private static ObjectReader descriptorReader() {
        var mapper = getObjectMapper();
        var config = mapper.getDeserializationConfig();
        var context = mapper.getDeserializationContext();
        var injectableValues = mapper.getInjectableValues();
        var cached = cachedDescriptorReader;
        if (cached == null || cached.config() != config || cached.context() != context
                || cached.injectableValues() != injectableValues) {
            var reader = mapper.readerFor(ResourceInfo.class).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
            cached = new DescriptorReader(config, context, injectableValues, reader);
            cachedDescriptorReader = cached;
        }
        return cached.reader();
    }

    static ResourceInfo<?> of(String json, Class<? extends AbstractResource> requestedClass) {
        try {
            var reader = descriptorReader();
            if (requestedClass != null && requestedClass.getClassLoader() != ResourceInfo.class.getClassLoader()) {
                reader = reader.withAttribute(ResourceInfoDeserializer.REQUESTED_RESOURCE_CLASS, requestedClass);
            }
            return reader.readValue(json);
        } catch (JsonProcessingException | UncheckedIOException e) {
            LOGGER.error("getResourceJson(String json) fails, {}", json, e);
            return null;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String toString() {
        return toString;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        return obj instanceof ResourceInfo<?> other
                && resourceClass == other.resourceClass
                && toString.equals(other.toString);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int hashCode() {
        return 31 * resourceClass.hashCode() + toString.hashCode();
    }

    /**
     * Returns a copy of the descriptor arguments.
     *
     * @return the descriptor arguments
     */
    public @NotNull String[] getValues() {
        return values.clone();
    }

    void writeArguments(JsonGenerator jsonGenerator) throws IOException {
        for (String value : values) {
            jsonGenerator.writeString(value);
        }
    }

    /** Returns the number of descriptor arguments. */
    public int getValueCount() {
        return values.length;
    }

    /** Returns one descriptor argument by zero-based index. An argument can be null. */
    public String getValue(int index) {
        return values[index];
    }

    /** Resolves the file on demand and retains the successful result. A failed lookup can be retried. */
    public FileObject getFileObject() {
        FileObject resolved = fileObject;
        if (resolved == null) {
            synchronized (this) {
                resolved = fileObject;
                if (resolved == null) {
                    resolved = ResourceManager.resolveFile(fileString);
                    fileObject = resolved;
                }
            }
        }
        return resolved;
    }
}
