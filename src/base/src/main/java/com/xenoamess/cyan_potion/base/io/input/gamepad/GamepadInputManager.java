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

package com.xenoamess.cyan_potion.base.io.input.gamepad;

import com.codedisaster.steamworks.SteamController;
import com.codedisaster.steamworks.SteamControllerHandle;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.github.strikerx3.jxinput.XInputDevice;
import com.github.strikerx3.jxinput.exceptions.XInputNotLoadedException;
import com.studiohartman.jamepad.Configuration;
import com.studiohartman.jamepad.ControllerManager;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.SubManager;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;

/**
 * <p>GamepadInput class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class GamepadInputManager extends SubManager {
    public enum Readiness { UNAVAILABLE, LOADING, READY, FAILED }

    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(GamepadInputManager.class);
    private static final int JAMEPAD_SLOT_COUNT = 4;

    @Getter
    private final ArrayList<AbstractGamepadData> gamepadDatas = new ArrayList<>();
    @Getter
    @Setter
    private ControllerManager jamepadControllerManager = null;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean backendInitialized;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private AsyncJamepad asyncJamepad;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Runnable afterReady;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile Readiness readiness = Readiness.UNAVAILABLE;

    /**
     * <p>Constructor for GamepadInputManager.</p>
     *
     * @param gameManager a {@link com.xenoamess.cyan_potion.base.GameManager} object.
     */
    public GamepadInputManager(GameManager gameManager) {
        super(gameManager);
    }

    /**
     * {@inheritDoc}
     *
     * Initializes the selected backend once until the manager is closed.
     */
    @Override
    public synchronized void init() {
        if (backendInitialized || asyncJamepad != null) {
            return;
        }
        if (this.getGameManager().getDataCenter().isUsingJXInput()) {
            try {
                int jXInputDeviceNum = XInputDevice.getAllDevices().length;
                for (int i = 0; i < jXInputDeviceNum; i++) {
                    AbstractGamepadDevice jXInputGamepadDevice =
                            new JXInputGamepadDevice(i);
                    getGamepadDatas().add(new JXInputGamepadData(jXInputGamepadDevice));
                }
                backendInitialized = true;
            } catch (XInputNotLoadedException e) {
                readiness = Readiness.FAILED;
                LOGGER.debug("XInputNotLoadedException", e);
            }
        } else {
            ControllerManager controllerManager = createJamepadControllerManager(JAMEPAD_SLOT_COUNT);
            this.setJamepadControllerManager(controllerManager);
            controllerManager.initSDLGamepad();

            // Poll every slot so Jamepad can report controllers connected after startup.
            for (int i = 0; i < JAMEPAD_SLOT_COUNT; i++) {
                var device = new JamepadGamepadDevice(controllerManager, i);
                getGamepadDatas().add(new JamepadGamepadData(device));
            }
            backendInitialized = true;
        }
        if (backendInitialized) readiness = Readiness.READY;
        logSteamControllers();
    }

    private void logSteamControllers() {
        if (this.getGameManager().getSteamManager().isRunWithSteam()) {
            SteamControllerHandle[] steamControllerHandles =
                    new SteamControllerHandle[SteamController.STEAM_CONTROLLER_MAX_COUNT];
            SteamController steamController = new SteamController();
            int steamControllerNum =
                    steamController.getConnectedControllers(steamControllerHandles);
            LOGGER.debug("steamControllerNum : {}", steamControllerNum);
        }
    }

    /** Starts a Windows Jamepad worker. The callback runs on the game thread once input is ready. */
    public synchronized void startAsyncJamepad(Runnable onReady) {
        if (backendInitialized || asyncJamepad != null) return;
        afterReady = onReady;
        readiness = Readiness.LOADING;
        asyncJamepad = new AsyncJamepad(JAMEPAD_SLOT_COUNT, this);
        asyncJamepad.start();
    }

    public Readiness readiness() { return readiness; }

    private void receiveAsyncReadiness() {
        if (asyncJamepad == null) return;
        Readiness latest = asyncJamepad.readiness();
        if (readiness == latest) return;
        readiness = latest;
        if (readiness == Readiness.READY) {
            for (int slot = 0; slot < JAMEPAD_SLOT_COUNT; slot++) {
                gamepadDatas.add(new JamepadGamepadData(new JamepadGamepadDevice(asyncJamepad, slot)));
            }
            logSteamControllers();
            var callback = afterReady;
            afterReady = null;
            if (callback != null) callback.run();
        } else {
            afterReady = null;
            disconnect(new ArrayList<>(gamepadDatas));
            gamepadDatas.clear();
        }
    }

    ControllerManager createJamepadControllerManager(int slots) {
        var configuration = new Configuration();
        configuration.maxNumControllers = slots;
        return new ControllerManager(configuration);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void close() {
        var devices = new ArrayList<>(gamepadDatas);
        ControllerManager controllerManager = jamepadControllerManager;
        gamepadDatas.clear();
        jamepadControllerManager = null;
        backendInitialized = false;
        if (asyncJamepad != null) asyncJamepad.close();
        asyncJamepad = null;
        afterReady = null;
        readiness = Readiness.UNAVAILABLE;
        try {
            disconnect(devices);
        } finally {
            if (controllerManager != null) {
                controllerManager.quitSDLGamepad();
            }
        }
    }

    private void disconnect(ArrayList<AbstractGamepadData> devices) {
        if (devices.isEmpty()) return;
        GameWindow window = getGameManager().getGameWindow();
        for (AbstractGamepadData device : devices) device.disconnect(window);
    }

    /**
     * <p>update.</p>
     */
    @Override
    public void update() {
        receiveAsyncReadiness();
        ControllerManager controllerManager = getJamepadControllerManager();
        if (controllerManager != null) {
            controllerManager.update();
        }
        for (AbstractGamepadData gamepadData : gamepadDatas) {
            GameWindow window = getGameManager().getGameWindow();
            if (controllerManager != null
                    && gamepadData.getGamepadDevice() instanceof JamepadGamepadDevice device
                    && device.getJamepadControllerManager() == controllerManager
                    && !isJamepadSlotConnected(controllerManager, device.getJamepadGamepadDeviceIndex())) {
                // Jamepad supplies its shared disconnected snapshot for an invalid index.
                device.setJamepadControllerState(controllerManager.getState(-1));
                gamepadData.disconnect(window);
            } else {
                gamepadData.update(window);
            }
        }
    }

    boolean isJamepadSlotConnected(ControllerManager controllerManager, int slot) {
        return slot >= 0 && slot < JAMEPAD_SLOT_COUNT && controllerManager.getControllerIndex(slot).isConnected();
    }
}
