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
import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.io.AtomicFile;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.apache.commons.vfs2.FileObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * SaveFileObject
 * SaveFileObject means a save file.
 * It is a save file from user sight,
 * but actually is a set of FileObjects in a folder.
 * we use several files here for backup,
 * so if user get save file broken we can get a easy repair plan for them.
 * basically path is the path of the folder, and it is with the last / .
 * path+status is a file that contains some infos of this save file.
 * other files with number name, they are json file containing data.
 *
 * @author XenoAmess
 * @version 0.162.3
 * @see SaveFileObjectStatus
 * @see SaveFileContent
 */
@EqualsAndHashCode
@ToString
public class SaveFileObject {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(SaveFileObject.class);

    /**
     * Constant <code>saveFileObjectNum=10</code>
     */
    public static final int SAVE_FILE_OBJECT_NUM = 10;

    // A fixed set of locks stays valid for every open handle without retaining slot paths.
    private static final Object[] SLOT_LOCKS = new Object[64];

    static {
        Arrays.setAll(SLOT_LOCKS, ignored -> new Object());
    }

    @Getter(AccessLevel.PROTECTED)
    private final SaveManager saveManager;

    @Getter(AccessLevel.PROTECTED)
    private final String path;

    private final Path directory;
    private final Path statusPath;

    /**
     * Opens a local rotating save slot and reads its current metadata.
     *
     * @param saveManager saveManager
     * @param path        path
     */
    public SaveFileObject(SaveManager saveManager, String path) {
        this.saveManager = saveManager;
        this.path = path;
        try {
            FileObject location = ResourceManager.resolveFile(path);
            if (location == null || !"file".equals(location.getName().getScheme())) {
                throw new IOException("A local save directory is required");
            }
            directory = Files.createDirectories(Path.of(location.getURL().toURI())).toRealPath();
            statusPath = directory.resolve("status");
            synchronized (slotLock()) {
                long now = System.currentTimeMillis();
                if (Files.notExists(statusPath)) {
                    SaveFileObjectStatus status = new SaveFileObjectStatus();
                    status.setVersion(gameVersion());
                    status.setLastSaveTime(now);
                    status.setLastLoadTime(now);
                    writeJson(statusPath, status);
                } else {
                    SaveFileObjectStatus status = readStatus();
                    status.setLastLoadTime(now);
                    try {
                        writeJson(statusPath, status);
                    } catch (IOException failure) {
                        LOGGER.warn("Cannot update the last access time for {}", statusPath, failure);
                    }
                }
            }
        } catch (IOException | URISyntaxException failure) {
            throw new IllegalStateException("Cannot open save slot " + path, failure);
        }
    }

    /**
     * Loads the currently published generation of the save.
     *
     * @return loaded RuntimeVariableStructList
     */
    public List<RuntimeVariableStruct> load() {
        synchronized (slotLock()) {
            try {
                int index = readStatus().getNowIndex();
                if (index == -1) {
                    LOGGER.error("cannot load SaveFileContent : index==-1 means save file is empty : {}", getPath());
                    return new ArrayList<>();
                }
                Path contentPath = directory.resolve(Integer.toString(index));
                try (InputStream input = Files.newInputStream(contentPath)) {
                    SaveFileContent content = DataCenter.getObjectMapper().readValue(input, SaveFileContent.class);
                    if (content == null || content.getRuntimeVariableStructList().stream().anyMatch(Objects::isNull)) {
                        throw new IOException("Invalid runtime data in save");
                    }
                    return content.getRuntimeVariableStructList();
                }
            } catch (IOException failure) {
                throw new IllegalStateException("Cannot read save slot " + path, failure);
            }
        }
    }

    /**
     * Writes the next generation before publishing its index.
     *
     * @param runtimeVariableStructList list of runtimeVariableStruct to save.
     */
    public void save(List<RuntimeVariableStruct> runtimeVariableStructList) {
        Objects.requireNonNull(runtimeVariableStructList);
        SaveFileContent saveFileContent = new SaveFileContent();
        saveFileContent.getRuntimeVariableStructList().addAll(runtimeVariableStructList);
        if (saveFileContent.getRuntimeVariableStructList().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("A save cannot contain a missing runtime variable");
        }
        synchronized (slotLock()) {
            try {
                SaveFileObjectStatus next = readStatus();
                int nextIndex = (next.getNowIndex() + 1) % SAVE_FILE_OBJECT_NUM;
                long time = System.currentTimeMillis();
                saveFileContent.setSaveTime(time);
                next.setLastSaveTime(time);
                next.setLastLoadTime(time);
                next.setVersion(gameVersion());
                next.setNowIndex(nextIndex);
                writeJson(directory.resolve(Integer.toString(nextIndex)), saveFileContent);
                writeJson(statusPath, next);
            } catch (IOException failure) {
                throw new IllegalStateException("Cannot publish save slot " + path, failure);
            }
        }
    }

    private Object slotLock() {
        return SLOT_LOCKS[Math.floorMod(directory.hashCode(), SLOT_LOCKS.length)];
    }

    private SaveFileObjectStatus readStatus() throws IOException {
        try (InputStream input = Files.newInputStream(statusPath)) {
            SaveFileObjectStatus status = DataCenter.getObjectMapper().readValue(input, SaveFileObjectStatus.class);
            if (status == null || status.getNowIndex() < -1 || status.getNowIndex() >= SAVE_FILE_OBJECT_NUM) {
                throw new IOException("Invalid rotating save index");
            }
            return status;
        }
    }

    private String gameVersion() {
        return saveManager.getGameManager().getDataCenter().getGameSettings().getGameVersion();
    }

    private static void writeJson(Path destination, Object value) throws IOException {
        AtomicFile.replace(destination, output -> DataCenter.getObjectMapper().writeValue(output, value));
    }

    /**
     * Reads the current status for this slot.
     *
     * @return a detached snapshot of the published status
     */
    protected SaveFileObjectStatus getSaveFileObjectStatus() {
        synchronized (slotLock()) {
            try {
                return readStatus();
            } catch (IOException failure) {
                throw new IllegalStateException("Cannot read save status " + statusPath, failure);
            }
        }
    }

    /**
     * @return the current generation index, or -1 for an empty slot
     */
    protected int getNowIndex() {
        return this.getSaveFileObjectStatus().getNowIndex();
    }

    /**
     * Checks whether a generation has been published for this slot.
     *
     * @return whether the slot has a saved generation
     */
    public boolean exist() {
        return getNowIndex() != -1;
    }

}
