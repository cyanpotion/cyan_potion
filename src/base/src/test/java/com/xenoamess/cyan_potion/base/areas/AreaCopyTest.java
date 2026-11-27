package com.xenoamess.cyan_potion.base.areas;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AreaCopyTest {
    @Test
    void mutableCopyRetainsFractionalBoundsAndIncludesTheSourceCorner() {
        var source = Areas.generateImmutableAreaFromLeftTop(0.1f, -0.2f, 20f, 30f);
        var copy = Areas.generateMutableAreaFromArea(source);

        assertAll(
                () -> assertEquals(source.getLeftTopPosX(), copy.getLeftTopPosX()),
                () -> assertEquals(source.getLeftTopPosY(), copy.getLeftTopPosY()),
                () -> assertEquals(source.getWidth(), copy.getWidth()),
                () -> assertEquals(source.getHeight(), copy.getHeight()),
                () -> assertTrue(copy.ifPosInArea(source.getLeftTopPosX(), source.getLeftTopPosY()))
        );

        copy.setLeftTopPos(2f, 3f);
        copy.setSize(4f, 5f);
        assertEquals(Areas.generateImmutableAreaFromLeftTop(0.1f, -0.2f, 20f, 30f), source);
    }

    @Test
    void undefinedWidthDoesNotEraseTheKnownLeftEdge() {
        var source = Areas.generateMutableAreaFromLeftTop(25f, -15f, Float.NaN, 40f);
        var copy = Areas.generateMutableAreaFromArea(source);

        assertNotSame(source, copy);
        assertEquals(source, copy);
        copy.setWidth(10f);
        assertTrue(copy.ifPosInArea(25f, -15f));
        assertTrue(Float.isNaN(source.getWidth()));
    }
}
