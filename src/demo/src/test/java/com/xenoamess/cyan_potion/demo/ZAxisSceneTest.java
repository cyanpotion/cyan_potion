package com.xenoamess.cyan_potion.demo;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectReader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ZAxisSceneTest {
    private static final ObjectReader REQUESTS = JSON.reader().with(
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    @Test
    void acceptsExactIntegersFromJsonNumbersRegardlessOfSpelling() throws Exception {
        for (String value : List.of("210", "210.0", "2.1e2")) {
            assertEquals(210, ZAxisScene.coordinate(REQUESTS.readTree(value), 800), value);
        }
        assertEquals(0, ZAxisScene.coordinate(REQUESTS.readTree("0.0"), 800));
        assertEquals(799, ZAxisScene.coordinate(REQUESTS.readTree("7.99e2"), 800));
    }

    @Test
    void rejectsFractionalAndUnusableCoordinates() throws Exception {
        for (String value : List.of("210.0000000000000000001", "2.105e2", "4.294967297e9",
                "-1", "8e2", "\"210\"", "null", "false")) {
            var parsed = REQUESTS.readTree(value);
            assertThrows(IllegalArgumentException.class, () -> ZAxisScene.coordinate(parsed, 800), value);
        }
    }
}
