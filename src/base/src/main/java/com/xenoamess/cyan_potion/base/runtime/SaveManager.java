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

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.SubManager;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;

/**
 * SaveManager
 * A manager class for saving and loading, and other save file operations.
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@ToString
public class SaveManager extends SubManager {
    /**
     * Constant <code>DEFAULT_SAVE_FILE_PATH="System.getProperty(user.home) +
     * /AppData/Roaming/cyan_potion_saves/"</code>
     */
    public static final String DEFAULT_SAVE_FILE_PATH =
            System.getProperty("user.home")
                    + "/AppData/Roaming"
                    + "/cyan_potion_saves/";

    @Getter
    private String currentSaveFilePath = DEFAULT_SAVE_FILE_PATH;

    @Getter
    @Setter(AccessLevel.PROTECTED)
    private SaveFileObject currentSaveFileObject;

    /**
     * <p>Constructor for SaveManager.</p>
     *
     * @param gameManager a {@link com.xenoamess.cyan_potion.base.GameManager} object.
     */
    public SaveManager(GameManager gameManager) {
        super(gameManager);
    }

    /**
     * <p>Constructor for SaveManager.</p>
     *
     * @param gameManager         a {@link com.xenoamess.cyan_potion.base.GameManager} object.
     * @param currentSaveFilePath the save root directory
     * @throws NullPointerException if the save root is null
     */
    public SaveManager(GameManager gameManager, String currentSaveFilePath) {
        this(gameManager);
        this.currentSaveFilePath = Objects.requireNonNull(currentSaveFilePath, "A save root is required");
    }

    /**
     * Sets the root directory used for subsequent slot resolution.
     *
     * @param currentSaveFilePath the save root directory
     * @throws NullPointerException if the save root is null
     */
    public void setCurrentSaveFilePath(String currentSaveFilePath) {
        this.currentSaveFilePath = Objects.requireNonNull(currentSaveFilePath, "A save root is required");
    }

    /**
     * get SaveFileObject
     *
     * @param index save file object index
     * @return a {@link com.xenoamess.cyan_potion.base.runtime.SaveFileObject} object.
     * @throws IllegalStateException if the game name has not been set
     */
    public SaveFileObject getSaveFileObject(int index) {
        return new SaveFileObject(this, resolveSlotPath(index));
    }

    SaveFileObject openExistingSaveFileObject(int index) {
        return new SaveFileObject(this, resolveSlotPath(index), false);
    }

    private String resolveSlotPath(int index) {
        String gameName = getGameManager().getDataCenter().getGameSettings().getGameName();
        if (gameName == null) {
            throw new IllegalStateException("A game name is required to resolve a save slot");
        }
        String root = currentSaveFilePath;
        String relativeSlot = gameName + "/" + index + "/";
        if (root.isEmpty()) {
            return relativeSlot;
        }
        boolean separated = root.endsWith("/") || root.endsWith(File.separator);
        String prefix = separated ? root : root + "/";
        String configured = prefix + relativeSlot;
        String concatenated = separated ? null : root + relativeSlot;
        if (root.regionMatches(true, 0, "file:", 0, "file:".length())) {
            String escapedSlot = escapeSlotPathForUri(relativeSlot);
            if (!escapedSlot.equals(relativeSlot)) {
                return chooseSlotPath(prefix + escapedSlot, configured, concatenated);
            }
        }
        return separated ? configured : chooseSlotPath(configured, null, concatenated);
    }

    private static String escapeSlotPathForUri(String relativeSlot) {
        try {
            String prefix = "./";
            return new URI(null, null, prefix + relativeSlot, null).getRawPath().substring(prefix.length());
        } catch (URISyntaxException failure) {
            throw new IllegalStateException("Cannot encode save slot path " + relativeSlot, failure);
        }
    }

    private static String chooseSlotPath(String configured, String unescapedUri, String concatenated) {
        try {
            Path directory = SaveFileObject.resolveLocalSavePath(configured);
            if (unescapedUri != null && Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)
                    && hasUnescapedUriSaveFiles(unescapedUri) && Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
                return unescapedUri;
            }
            if (concatenated != null && isMissingOrEmptyDirectory(directory)
                    && hasLegacySaveFiles(concatenated) && isMissingOrEmptyDirectory(directory)) {
                return concatenated;
            }
            return configured;
        } catch (IOException | URISyntaxException failure) {
            throw new IllegalStateException("Cannot resolve save slot " + configured, failure);
        }
    }

    private static boolean hasUnescapedUriSaveFiles(String unescapedUri) throws IOException {
        try {
            return SaveFileObject.hasSaveFilesForLegacyUri(Path.of(new URI(unescapedUri)).normalize());
        } catch (URISyntaxException | IllegalArgumentException ignored) {
            return false;
        }
    }

    private static boolean isMissingOrEmptyDirectory(Path directory) {
        if (Files.notExists(directory)) {
            return true;
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try (var entries = Files.newDirectoryStream(directory)) {
            return !entries.iterator().hasNext();
        } catch (IOException | DirectoryIteratorException ignored) {
            return false;
        }
    }

    private static boolean hasLegacySaveFiles(String legacy) throws IOException {
        Path directory;
        try {
            directory = SaveFileObject.resolveLocalSavePath(legacy);
        } catch (IOException | URISyntaxException | InvalidPathException ignored) {
            return false;
        }
        return SaveFileObject.hasSaveFiles(directory);
    }

    /**
     * pick save file object 0 at start.
     * some games only have 1 save slot,
     * and this mechanism can make their life easier.
     */
    @Override
    public void init() {
        this.pickCurrentSaveFileObject(0);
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
     * get a SaveFileObject using index,
     * then set it as default SaveFileObject
     * then return it.
     * <p>
     * this shall be invoked in a save GUI or something,
     * when you click a save slot,
     * then you invoke this,
     * then you call save to save.
     *
     * @param index save file object index
     * @return a {@link com.xenoamess.cyan_potion.base.runtime.SaveFileObject} object.
     * @throws IllegalStateException if called from a save or restore callback in this game manager
     */
    public SaveFileObject pickCurrentSaveFileObject(int index) {
        getGameManager().getRuntimeManager().requireCanSelectSaveSlot();
        SaveFileObject result = getSaveFileObject(index);
        setCurrentSaveFileObject(result);
        return result;
    }

    @Override
    public boolean equals(Object object) {
        return this == object;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(this);
    }

    @Override
    protected boolean canEqual(Object other) {
        return this == other;
    }
}
