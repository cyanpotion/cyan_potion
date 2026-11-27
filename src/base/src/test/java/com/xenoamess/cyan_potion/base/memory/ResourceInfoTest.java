package com.xenoamess.cyan_potion.base.memory;

import com.xenoamess.cyan_potion.base.audio.WaveData;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.xenoamess.cyan_potion.base.DataCenter.getObjectMapper;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceInfoTest {
    @Test
    void cachedResourceArgumentsRemainConsistentAfterCallerArraysChange() {
        String[] arguments = {"original", "second"};
        var descriptor = ResourceInfo.of(WaveData.class, "test", "snapshot.ogg", arguments);
        var json = descriptor.toString();

        arguments[0] = "changed";
        descriptor.getValues()[1] = "also changed";

        var fromFactory = ResourceInfo.of(WaveData.class, "test", "snapshot.ogg", "original", "second");
        var fromJson = ResourceInfo.of(json);
        assertSame(descriptor, fromFactory);
        assertSame(descriptor, fromJson);
        assertArrayEquals(new String[]{"original", "second"}, fromFactory.getValues());
        assertArrayEquals(new String[]{"original", "second"}, fromJson.getValues());
    }

    @Test
    void nestedResourcesRoundTripFromBinaryAndLegacyCanonicalNames() throws Exception {
        var resourceClass = ResourceFamily.NestedResource.class;
        var descriptor = ResourceInfo.of(resourceClass, "test", "nested.asset", "one", "two");
        String binaryJson = getObjectMapper().writeValueAsString(
                List.of(resourceClass.getName(), "test", "nested.asset", "one", "two"));
        String canonicalJson = getObjectMapper().writeValueAsString(
                List.of(resourceClass.getCanonicalName(), "test", "nested.asset", "one", "two"));

        try (var manager = new ResourceManager(null)) {
            var resource = manager.fetchResource(resourceClass, binaryJson);
            assertNotNull(resource);
            assertSame(descriptor, resource.getResourceInfo());

            assertAll(
                    () -> assertEquals(binaryJson, descriptor.toString()),
                    () -> assertSame(descriptor, ResourceInfo.of(canonicalJson)),
                    () -> assertSame(resource, manager.fetchResource(resourceClass, descriptor.toString())),
                    () -> assertSame(resource, manager.fetchResource(resourceClass, canonicalJson)),
                    () -> assertSame(resource, manager.getResource(resourceClass, canonicalJson)));
        }
    }

    @Test
    void concurrentFirstRequestsShareOneDescriptor() throws Exception {
        int workers = 8;
        var ready = new CountDownLatch(workers);
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(workers);
        List<Future<ResourceInfo<WaveData>>> results = new ArrayList<>(workers);
        try {
            for (int i = 0; i < workers; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return ResourceInfo.of(WaveData.class, "test", "concurrent.ogg", "one", "two");
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            var first = results.get(0).get(5, TimeUnit.SECONDS);
            for (var result : results) {
                assertSame(first, result.get(5, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }
    }

    static final class ResourceFamily {
        public static final class NestedResource extends NormalResource {
            public NestedResource(ResourceManager manager, ResourceInfo<NestedResource> descriptor) {
                super(manager, descriptor);
            }

            @Override
            protected void forceClose() {
            }
        }
    }
}
