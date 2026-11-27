package com.xenoamess.cyan_potion.base.mod;

import org.junit.jupiter.api.Test;

import javax.script.ScriptException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GroovyScriptCacheTest {
    @Test
    void differentSourceWithTheSameHashHasItsOwnCompiledScript() throws ScriptException {
        String first = "return 'Aa'";
        String second = "return 'BB'";
        assertEquals(first.hashCode(), second.hashCode());

        try (GroovyScriptEngine engine = new GroovyScriptEngine()) {
            assertEquals("Aa", engine.executeScript(first));
            assertEquals("BB", engine.executeScript(second));
            assertEquals("Aa", engine.executeScript(new String(first)));
            assertEquals(2, engine.getCacheSize());

            engine.clearCache();
            assertEquals(0, engine.getCacheSize());
            assertEquals("BB", engine.executeScript(second));
            assertEquals(1, engine.getCacheSize());
        }
    }

    @Test
    void invalidSourceReportsScriptExceptionAndDoesNotPopulateTheCache() throws ScriptException {
        try (GroovyScriptEngine engine = new GroovyScriptEngine()) {
            assertThrows(ScriptException.class, () -> engine.executeScript("if ("));
            assertEquals(0, engine.getCacheSize());
            assertEquals(42, engine.executeScript("return 42"));
            assertEquals(1, engine.getCacheSize());
        }
    }
}
