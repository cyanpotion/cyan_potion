package com.xenoamess.cyan_potion.base.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

class ModelIndexBoundsTest {
    @Test
    void rejectsAnIndexOutsideThePositionBuffer() {
        assertThrows(IllegalArgumentException.class,
                () -> new Model(new float[9], new float[8], new int[]{0, 1, 3}));
    }

    @Test
    void rejectsAnIndexWithoutACompleteTextureCoordinate() {
        assertThrows(IllegalArgumentException.class,
                () -> new Model(new float[9], new float[5], new int[]{0, 1, 2}));
    }

    @Test
    void rejectsANegativeIndex() {
        assertThrows(IllegalArgumentException.class,
                () -> new Model(new float[9], new float[6], new int[]{0, 1, -1}));
    }
}
