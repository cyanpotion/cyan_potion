package com.xenoamess.cyan_potion.base.steam;

import com.xenoamess.cyan_potion.base.GameManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SteamManagerTest {
    @Test
    void uninitializedManagerDoesNotUseSteamNatives() {
        SteamManager manager = new GameManager().getSteamManager();

        assertDoesNotThrow(manager::close);
        assertDoesNotThrow(manager::close);
        assertFalse(manager.isRunWithSteam());
    }
}
