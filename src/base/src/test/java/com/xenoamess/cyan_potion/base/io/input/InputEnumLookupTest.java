package com.xenoamess.cyan_potion.base.io.input;

import com.xenoamess.cyan_potion.base.io.input.gamepad.JXInputGamepadKeyEnum;
import com.xenoamess.cyan_potion.base.io.input.gamepad.JamepadGamepadKeyEnum;
import com.xenoamess.cyan_potion.base.io.input.key.KeyActionEnum;
import com.xenoamess.cyan_potion.base.io.input.key.KeyModEnum;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardKeyEnum;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonKeyEnum;
import org.junit.jupiter.api.Test;

import java.util.function.IntFunction;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class InputEnumLookupTest {
    @Test
    void editingReturnedArraysDoesNotChangeInputCodeLookups() {
        assertAll(
                () -> verifySnapshot(KeyboardKeyEnum::getValues, KeyboardKeyEnum::getByValue,
                        KeyboardKeyEnum::getStringByValue, KeyboardKeyEnum.GLFW_KEY_A.value, KeyboardKeyEnum.GLFW_KEY_A),
                () -> verifySnapshot(MouseButtonKeyEnum::getValues, MouseButtonKeyEnum::getByValue,
                        MouseButtonKeyEnum::getStringByValue,
                        MouseButtonKeyEnum.GLFW_MOUSE_BUTTON_1.value, MouseButtonKeyEnum.GLFW_MOUSE_BUTTON_1),
                () -> verifySnapshot(KeyActionEnum::getValues, KeyActionEnum::getByValue,
                        KeyActionEnum::getStringByValue, KeyActionEnum.GLFW_PRESS.value, KeyActionEnum.GLFW_PRESS),
                () -> verifySnapshot(KeyModEnum::getValues, KeyModEnum::getByValue,
                        KeyModEnum::getStringByValue, KeyModEnum.GLFW_MOD_SHIFT.value, KeyModEnum.GLFW_MOD_SHIFT),
                () -> verifySnapshot(JamepadGamepadKeyEnum::getValues, JamepadGamepadKeyEnum::getByValue,
                        JamepadGamepadKeyEnum::getStringByValue,
                        JamepadGamepadKeyEnum.JAMEPAD_KEY_A.value, JamepadGamepadKeyEnum.JAMEPAD_KEY_A),
                () -> verifySnapshot(JXInputGamepadKeyEnum::getValues, JXInputGamepadKeyEnum::getByValue,
                        JXInputGamepadKeyEnum::getStringByValue,
                        JXInputGamepadKeyEnum.JXINPUT_KEY_A.value, JXInputGamepadKeyEnum.JXINPUT_KEY_A));
    }

    private static <E extends Enum<E>> void verifySnapshot(Supplier<E[]> snapshots, IntFunction<E> lookup,
                                                          IntFunction<String> lookupName, int code, E expected) {
        E[] snapshot = snapshots.get();
        E original = snapshot[code];
        assertSame(expected, original);
        try {
            snapshot[code] = null;
            assertAll(expected.name(),
                    () -> assertSame(expected, snapshots.get()[code]),
                    () -> assertSame(expected, lookup.apply(code)),
                    () -> assertEquals(expected.name(), lookupName.apply(code)));
        } finally {
            snapshot[code] = original;
        }
    }
}
