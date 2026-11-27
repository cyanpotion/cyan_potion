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

package com.xenoamess.cyan_potion.rpg_module.event_unit_program_language_grammar;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * @author XenoAmess
 */
public class GrammarMapTest {
    @Test
    void resolvesKnownCommandsDuringConcurrentFirstLookups() throws Exception {
        byte[] definition;
        try (var input = GrammarMap.class.getResourceAsStream("GrammarMap.class")) {
            assertNotNull(input);
            definition = input.readAllBytes();
        }
        int workerCount = 24;
        var workers = Executors.newFixedThreadPool(workerCount);
        try {
            for (int round = 0; round < 12; round++) {
                var loader = new IndependentGrammarLoader();
                Class<?> grammarMap = loader.define(definition);
                Class.forName(grammarMap.getName(), true, loader);
                var lookup = grammarMap.getMethod("getMethodNum", String.class);
                var ready = new CountDownLatch(workerCount);
                var start = new CountDownLatch(1);
                var results = new ArrayList<Future<Object>>(workerCount);
                for (int worker = 0; worker < workerCount; worker++) {
                    results.add(workers.submit(() -> {
                        ready.countDown();
                        start.await();
                        return lookup.invoke(null, "PLUGIN_COMMAND_0");
                    }));
                }
                assertTrue(ready.await(15, TimeUnit.SECONDS));
                start.countDown();
                for (Future<Object> result : results) {
                    assertEquals(Grammar.G_PLUGIN_COMMAND_0, result.get(15, TimeUnit.SECONDS));
                }
            }
        } finally {
            workers.shutdownNow();
        }
    }

    private static final class IndependentGrammarLoader extends ClassLoader {
        Class<?> define(byte[] definition) {
            return defineClass(GrammarMap.class.getName(), definition, 0, definition.length);
        }
    }

    @Test
    public void test() {
        GrammarMap.getMethodNum("");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i <= 1000; i++) {
            if (StringUtils.isBlank(GrammarMap.getMethodName(i))) {
                sb.append("{\"code\":").append(i).append(", \"indent\":0, \"parameters\": []},");
            }
        }
        System.out.println(sb.toString());
    }
}
