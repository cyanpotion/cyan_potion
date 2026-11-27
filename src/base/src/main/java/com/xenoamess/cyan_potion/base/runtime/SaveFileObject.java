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

    @Getter(AccessLevel.PROTECTED)
    private final SaveManager saveManager;

    @Getter(AccessLevel.PROTECTED)
    private final String path;

    @Getter(AccessLevel.PROTECTED)
    private final SaveFileObjectStatus saveFileObjectStatus;

    private final Path directory;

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
            directory = Path.of(location.getURL().toURI());
            Path statusPath = directory.resolve("status");
            long now = System.currentTimeMillis();
            if (Files.notExists(statusPath)) {
                saveFileObjectStatus = new SaveFileObjectStatus();
                saveFileObjectStatus.setVersion(gameVersion());
                saveFileObjectStatus.setLastSaveTime(now);
                saveFileObjectStatus.setLastLoadTime(now);
                writeJson(statusPath, saveFileObjectStatus);
            } else {
                try (InputStream input = Files.newInputStream(statusPath)) {
                    saveFileObjectStatus = DataCenter.getObjectMapper().readValue(input, SaveFileObjectStatus.class);
                }
                if (saveFileObjectStatus == null || getNowIndex() < -1 || getNowIndex() >= SAVE_FILE_OBJECT_NUM) {
                    throw new IOException("Invalid rotating save index");
                }
                saveFileObjectStatus.setLastLoadTime(now);
                try {
                    writeJson(statusPath, saveFileObjectStatus);
                } catch (IOException failure) {
                    LOGGER.warn("Cannot update the last access time for {}", statusPath, failure);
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
    public synchronized List<RuntimeVariableStruct> load() {
        if (!this.exist()) {
            LOGGER.error("cannot load SaveFileContent : index==-1 means save file is empty : {}", getPath());
            return new ArrayList<>();
        }
        Path contentPath = directory.resolve(Integer.toString(getNowIndex()));
        try (InputStream input = Files.newInputStream(contentPath)) {
            SaveFileContent content = DataCenter.getObjectMapper().readValue(input, SaveFileContent.class);
            if (content == null || content.getRuntimeVariableStructList().stream().anyMatch(Objects::isNull)) {
                throw new IOException("Invalid runtime data in save");
            }
            return content.getRuntimeVariableStructList();
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read save " + contentPath, failure);
        }
    }


    /**
     * Writes the next generation before publishing its index.
     *
     * @param runtimeVariableStructList list of runtimeVariableStruct to save.
     */
    public synchronized void save(List<RuntimeVariableStruct> runtimeVariableStructList) {
        Objects.requireNonNull(runtimeVariableStructList);
        if (runtimeVariableStructList.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("A save cannot contain a missing runtime variable");
        }
        int nextIndex = (getNowIndex() + 1) % SAVE_FILE_OBJECT_NUM;
        long time = System.currentTimeMillis();
        SaveFileObjectStatus next = new SaveFileObjectStatus(saveFileObjectStatus);
        next.setLastSaveTime(time);
        next.setLastLoadTime(time);
        next.setVersion(gameVersion());
        next.setNowIndex(nextIndex);
        SaveFileContent saveFileContent = new SaveFileContent();
        saveFileContent.getRuntimeVariableStructList().addAll(runtimeVariableStructList);
        try {
            writeJson(directory.resolve(Integer.toString(nextIndex)), saveFileContent);
            writeJson(directory.resolve("status"), next);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot publish save slot " + path, failure);
        }
        saveFileObjectStatus.setNowIndex(nextIndex);
        saveFileObjectStatus.setVersion(next.getVersion());
        saveFileObjectStatus.setLastSaveTime(time);
        saveFileObjectStatus.setLastLoadTime(time);
    }

    private String gameVersion() {
        return saveManager.getGameManager().getDataCenter().getGameSettings().getGameVersion();
    }

    private static void writeJson(Path destination, Object value) throws IOException {
        AtomicFile.replace(destination, output -> DataCenter.getObjectMapper().writeValue(output, value));
    }

    /**
     * set now used fileObject index
     *
     * @return now index
     */
    protected int getNowIndex() {
        return this.getSaveFileObjectStatus().getNowIndex();
    }

    /**
     * set now used fileObject index
     *
     * @return now index
     */
    public synchronized boolean exist() {
        return this.getSaveFileObjectStatus().getNowIndex() != -1;
    }

}
