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

package com.xenoamess.cyan_potion.base.runtime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.SubManager;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * RuntimeManager
 * A manager class for holding runtimeVariableStructList of RuntimeVariableStructs,
 * and load/save them
 * (invoking functions in SaveManager).
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class RuntimeManager extends SubManager {
    @SuppressWarnings("unused")
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(RuntimeManager.class);

    private final List<RuntimeVariableStruct> runtimeVariableStructList = new ArrayList<>();
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean restoringRuntimeVariables;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean savingRuntimeVariables;

    /**
     * <p>Constructor for DataCenter.</p>
     *
     * @param gameManager gameManager
     */
    public RuntimeManager(GameManager gameManager) {
        super(gameManager);
    }

    @SuppressWarnings("unused")
    @Override
    public void init() {
        //do nothing
    }

    @SuppressWarnings("unused")
    @Override
    public void update() {
        //do nothing
    }

    @Override
    public void close() {
        //do nothing
    }

    /**
     * register a RuntimeVariableStruct to RuntimeManager
     * notice that we will not change the RuntimeVariableStruct instances in runtimeVariableStructList.
     * so the common use is first you build a RuntimeVariableStruct / RuntimeVariableStructs at somewhere,
     * then you register it / them into RuntimeManager here.
     * then you invoke save / load,
     * and the data in objects in runtimeVariableStructList changes(but the objects will not add / remove)
     * that is the basic logic of this this functions (and this class).
     *
     * @param runtimeVariableStruct runtimeVariableStruct
     * @throws NullPointerException if the runtime variable is null
     */
    public synchronized void registerRuntimeVariableStruct(RuntimeVariableStruct runtimeVariableStruct) {
        runtimeVariableStructList.add(Objects.requireNonNull(runtimeVariableStruct, "A runtime variable is required"));
    }

    synchronized Class<?>[] registeredRuntimeTypeSnapshot() {
        return runtimeVariableStructList.stream()
                .map(RuntimeVariableStruct::getClass)
                .toArray(Class<?>[]::new);
    }

    /**
     * Load index'th save file.
     * Notice that you can always add new RuntimeVariableStruct to your game, as well as you make sure every of them
     * are registered.
     * But:
     * 1. you can't change the order they add.
     * 2. you can't delete some of the RuntimeVariableStruct in runtimeVariableStructList
     * 3. all RuntimeVariableStructs MUST be added to runtimeVariableStructList before you load a save file.
     *
     * @param index a int.
     * @throws IllegalStateException if the slot has no published save or this manager is already loading or saving
     */
    @SuppressWarnings("unused")
    public synchronized void load(int index) {
        requireCanLoad();
        SaveManager saveManager = getGameManager().getSaveManager();
        SaveFileObject slot = saveManager.openExistingSaveFileObject(index);
        if (slot.getNowIndex() == -1) {
            throw new IllegalStateException("Cannot load unpublished save slot " + index);
        }
        load(slot);
        saveManager.setCurrentSaveFileObject(slot);
    }

    /**
     * load from the current SaveFileObject.
     *
     * @throws IllegalStateException if this manager is already loading or saving
     */
    public synchronized void load() {
        requireCanLoad();
        load(getGameManager().getSaveManager().getCurrentSaveFileObject());
    }

    private void load(SaveFileObject slot) {
        int registeredCount = runtimeVariableStructList.size();
        boolean completed = false;
        restoringRuntimeVariables = true;
        try {
            restoreRuntimeVariables(slot.load());
            completed = true;
        } finally {
            if (!completed) {
                runtimeVariableStructList.subList(registeredCount, runtimeVariableStructList.size()).clear();
            }
            restoringRuntimeVariables = false;
        }
    }

    private void restoreRuntimeVariables(List<RuntimeVariableStruct> loaded) {
        if (loaded.size() > runtimeVariableStructList.size()) {
            throw new IllegalStateException("Save contains more runtime variables than are registered");
        }
        for (int index = 0; index < loaded.size(); index++) {
            if (loaded.get(index).getClass() != runtimeVariableStructList.get(index).getClass()) {
                throw new IllegalStateException("Incompatible runtime variable type at index " + index);
            }
        }

        List<RuntimeVariableStruct> snapshots = new ArrayList<>(loaded.size());
        var writer = SaveFileContent.runtimeDocumentWriter();
        for (int index = 0; index < loaded.size(); index++) {
            RuntimeVariableStruct target = runtimeVariableStructList.get(index);
            try {
                String document = writer.writeValueAsString(target);
                snapshots.add(SaveFileContent.readRuntimeDocument(document, target.getClass()));
            } catch (IOException failure) {
                throw new IllegalArgumentException("Cannot capture runtime variable at index " + index, failure);
            }
        }

        int index = 0;
        try {
            for (; index < loaded.size(); index++) {
                runtimeVariableStructList.get(index).loadFrom(loaded.get(index));
            }
        } catch (RuntimeException | Error failure) {
            for (; index >= 0; index--) {
                try {
                    runtimeVariableStructList.get(index).loadFrom(snapshots.get(index));
                } catch (RuntimeException | Error rollbackFailure) {
                    if (rollbackFailure != failure) {
                        failure.addSuppressed(rollbackFailure);
                    }
                }
            }
            throw failure;
        }
    }


    /**
     * Save into index'th save file.
     * Notice that you can always add new RuntimeVariableStruct to your game, as well as you make sure every of them
     * are registered.
     * But:
     * 1. you can't change the order they add.
     * 2. you can't delete some of the RuntimeVariableStruct in runtimeVariableStructList
     * 3. all RuntimeVariableStructs MUST be added to runtimeVariableStructList before you load a save file.
     *
     * @param index a int.
     */
    @SuppressWarnings("unused")
    public synchronized void save(int index) {
        requireNoRestoreOnCurrentThread();
        SaveManager saveManager = getGameManager().getSaveManager();
        SaveFileObject slot = saveManager.getSaveFileObject(index);
        save(slot);
        saveManager.setCurrentSaveFileObject(slot);
    }

    /**
     * save into the current SaveFileObject.
     */
    public synchronized void save() {
        requireNoRestoreOnCurrentThread();
        save(getGameManager().getSaveManager().getCurrentSaveFileObject());
    }

    private void save(SaveFileObject slot) {
        boolean wasSaving = savingRuntimeVariables;
        savingRuntimeVariables = true;
        try {
            slot.save(runtimeVariableStructList);
        } finally {
            savingRuntimeVariables = wasSaving;
        }
    }

    void requireCanSelectSaveSlot() {
        if (Thread.holdsLock(this) && (restoringRuntimeVariables || savingRuntimeVariables)) {
            String operation = restoringRuntimeVariables ? "restoring" : "saving";
            throw new IllegalStateException("Cannot select a save slot while " + operation + " runtime variables");
        }
    }

    private void requireCanLoad() {
        requireNoRestoreOnCurrentThread();
        if (savingRuntimeVariables) {
            throw new IllegalStateException("Cannot load runtime variables while a save is in progress");
        }
    }

    void requireNoRestoreOnCurrentThread() {
        if (Thread.holdsLock(this) && restoringRuntimeVariables) {
            throw new IllegalStateException("Cannot load or save runtime variables while a restore is in progress");
        }
    }

}
