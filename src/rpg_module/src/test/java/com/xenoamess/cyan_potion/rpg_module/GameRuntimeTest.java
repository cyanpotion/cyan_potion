package com.xenoamess.cyan_potion.rpg_module;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GameRuntimeTest {
    private static final String SAVED_RUNTIME = "{\"runtimeSwitches\":[true,false,true],\"runtimeIntegerVariables\":[7,0,-2]}";

    @Test
    void loadsSavedJsonIntoExistingLists() {
        GameRuntime runtime = new GameRuntime();
        var switches = runtime.getRuntimeSwitches();
        var variables = runtime.getRuntimeIntegerVariables();
        switches.addPrimitive(false);
        variables.addPrimitive(12);

        runtime.loadFrom(SAVED_RUNTIME);

        assertSame(switches, runtime.getRuntimeSwitches());
        assertSame(variables, runtime.getRuntimeIntegerVariables());
        assertIterableEquals(List.of(true, false, true), switches);
        assertIterableEquals(List.of(7, 0, -2), variables);
    }

    @Test
    void restoresLogicalValuesFromListsWithSpareCapacity() {
        GameRuntime source = new GameRuntime();
        int count = 65;
        source.getRuntimeIntegerVariables().ensureCapacity(256);
        source.getRuntimeSwitches().ensureCapacity(256);
        for (int index = 0; index < count; index++) {
            source.getRuntimeIntegerVariables().addPrimitive(-index);
            source.getRuntimeSwitches().addPrimitive(index % 2 == 0);
        }

        GameRuntime target = new GameRuntime();
        var variables = target.getRuntimeIntegerVariables();
        var switches = target.getRuntimeSwitches();
        target.loadFrom(source);

        assertEquals(count, variables.size());
        assertEquals(count, switches.size());
        for (int index = 0; index < count; index++) {
            assertEquals(-index, variables.getPrimitive(index));
            assertEquals(index % 2 == 0, switches.getPrimitive(index));
        }

        target.loadFrom(new GameRuntime());
        assertSame(variables, target.getRuntimeIntegerVariables());
        assertSame(switches, target.getRuntimeSwitches());
        assertEquals(0, variables.size());
        assertEquals(0, switches.size());
    }

    @Test
    void loadsThroughRuntimeManager(@TempDir Path directory) {
        GameManager manager = new GameManager();
        GameSettings settings = new GameSettings(null);
        settings.setGameName("rpg-runtime-test");
        settings.setGameVersion("test");
        manager.getDataCenter().setGameSettings(settings);
        manager.getSaveManager().setCurrentSaveFilePath(directory.toString() + "/");
        manager.getSaveManager().init();
        GameRuntime runtime = new GameRuntime(manager.getDataCenter());
        runtime.getRuntimeSwitches().addPrimitive(true);
        runtime.getRuntimeIntegerVariables().addPrimitive(7);
        String saved = runtime.saveToString();

        manager.getRuntimeManager().save();
        runtime.getRuntimeSwitches().addPrimitive(false);
        runtime.getRuntimeIntegerVariables().setPrimitive(0, 8);
        manager.getRuntimeManager().load();

        assertEquals(saved, runtime.saveToString());
    }

    @Test
    void keepsCurrentValuesWhenSavedJsonCannotLoad() {
        GameRuntime runtime = new GameRuntime();
        runtime.getRuntimeSwitches().addPrimitive(true);
        runtime.getRuntimeIntegerVariables().addPrimitive(7);
        String saved = runtime.saveToString();

        for (String invalidSave : List.of("{", "null", SAVED_RUNTIME + " {}")) {
            assertThrows(IllegalArgumentException.class, () -> runtime.loadFrom(invalidSave), invalidSave);
            assertEquals(saved, runtime.saveToString(), invalidSave);
        }
        for (String invalidSave : List.of(
                "{\"runtimeSwitches\":[false],\"runtimeIntegerVariables\":null}",
                "{\"runtimeSwitches\":null,\"runtimeIntegerVariables\":[8]}")) {
            assertThrows(NullPointerException.class, () -> runtime.loadFrom(invalidSave), invalidSave);
            assertEquals(saved, runtime.saveToString(), invalidSave);
        }
    }

    @Test
    void keepsCurrentValuesWhenLoadingFromItself() {
        GameRuntime runtime = new GameRuntime();
        runtime.getRuntimeSwitches().addPrimitive(true);
        runtime.getRuntimeIntegerVariables().addPrimitive(7);
        String saved = runtime.saveToString();

        runtime.loadFrom(runtime);

        assertEquals(saved, runtime.saveToString());
    }
}
