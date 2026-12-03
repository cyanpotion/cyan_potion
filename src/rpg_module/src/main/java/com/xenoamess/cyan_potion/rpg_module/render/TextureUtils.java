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

package com.xenoamess.cyan_potion.rpg_module.render;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.commons.main_thread_only.MainThreadOnly;
import com.xenoamess.commonx.java.lang.IllegalArgumentExceptionUtilsx;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.exceptions.TextureStateDisorderException;
import com.xenoamess.cyan_potion.base.exceptions.URITypeNotDefinedException;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.ImageDecoding;
import com.xenoamess.cyan_potion.base.render.Texture;
import org.apache.commons.vfs2.FileContent;
import org.apache.commons.vfs2.FileObject;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBufferByte;
import java.awt.image.PixelInterleavedSampleModel;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * <p>TextureUtils class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
public class TextureUtils {
    /**
     * Constant <code>STRING_CHARACTER="characters"</code>
     */
    public static final String STRING_CHARACTER = "characters";
    private static final int WALKING_ATLAS_CHARACTER_COUNT = 8;
    private static final int WALKING_CHARACTER_FRAME_COUNT = 12;
    private static final int MAX_B_C_ATLAS_ROWS = 16;
    private static final int A2_GROUP_COLUMNS = 8;
    /**
     * Constant <code>STRING_A5="A5"</code>
     */
    public static final String STRING_A5 = "A5";
    /**
     * Constant <code>STRING_B="B"</code>
     */
    public static final String STRING_B = "B";
    /**
     * Constant <code>STRING_C="C"</code>
     */
    public static final String STRING_C = "C";
    /**
     * Constant <code>STRING_A2="A2"</code>
     */
    public static final String STRING_A2 = "A2";

    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(TextureUtils.class);

    private TextureUtils() {
        //shall never
    }

    /**
     * <p>loadAsWalkingTexture.</p>
     *
     * @param texture a {@link com.xenoamess.cyan_potion.base.render.Texture} object.
     * @return a boolean.
     * @throws IllegalArgumentException if the descriptor does not select a frame in the atlas
     */
    @MainThreadOnly
    public static boolean loadAsWalkingTexture(Texture texture) {
        ResourceManager resources = texture.getResourceManager();
        if (!resources.isGameThread()) {
            return false;
        }

        ResourceInfo<Texture> resourceInfo = texture.getResourceInfo();

        requireAtlasSelectionArguments(resourceInfo);
        int textureIndex = canonicalIndex(resourceInfo.getValue(1), WALKING_CHARACTER_FRAME_COUNT);
        if (textureIndex < 0) throw invalidAtlasSelection(resourceInfo);

        FileObject characterFile = resourceInfo.getFileObject();
        if (characterFile == null) {
            return false;
        }
        boolean singleCharacter = isSingleCharacterSheet(characterFile);
        // A single-character sheet uses the requested character key for its one group of frames.
        int peopleIndex = singleCharacter ? parseAtlasIndex(resourceInfo, 0)
                : canonicalIndex(resourceInfo.getValue(0), WALKING_ATLAS_CHARACTER_COUNT);
        if (!singleCharacter && peopleIndex < 0) throw invalidAtlasSelection(resourceInfo);
        if (tryReloadWalkingFrame(texture, characterFile, peopleIndex, textureIndex, singleCharacter)) {
            return true;
        }
        BufferedImage bufferedImage = null;
        try {
            bufferedImage = ImageDecoding.read(characterFile.getContent());
        } catch (IOException e) {
            LOGGER.error("TextureUtils.loadAsWalkingTexture(Texture texture, ResourceInfo resourceInfo) fails:{},{}",
                    texture, resourceInfo, e);
        }
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(bufferedImage);
        final int entireWidth = bufferedImage.getWidth();
        final int entireHeight = bufferedImage.getHeight();
        final int singleWidth = entireWidth / (singleCharacter ? 3 : 12);
        final int singleHeight = entireHeight / (singleCharacter ? 4 : 8);
        int characterCount = singleCharacter ? 1 : WALKING_ATLAS_CHARACTER_COUNT;
        int requestedCharacter = singleCharacter ? 0 : peopleIndex;

        var rgbaRaster = bufferedImage.getType() == BufferedImage.TYPE_4BYTE_ABGR
                && bufferedImage.getColorModel().getColorSpace().isCS_sRGB() ? bufferedImage.getRaster() : null;
        byte[] frameRgba = null;
        int[] frameArgb = null;
        int[] atlasArgb = null;
        ByteBuffer staging = null;
        try {
            String atlasPath = resourceInfo.getFileString();
            for (int character = 0; character < characterCount; character++) {
                int startPosX = (character % 4) * singleWidth * 3;
                int startPosY = (character / 4) * singleHeight * 4;
                String group = Integer.toString(singleCharacter ? peopleIndex : character);
                for (int frame = 0; frame < WALKING_CHARACTER_FRAME_COUNT; frame++) {
                    Texture frameTexture = character == requestedCharacter && frame == textureIndex
                            ? texture
                            : resources.fetchResource(resourceInfo.getResourceClass(), STRING_CHARACTER,
                                    atlasPath, group, Integer.toString(frame));
                    if (frameTexture.isInMemory()) {
                        continue;
                    }
                    int frameX = startPosX + frame % 3 * singleWidth;
                    int frameY = startPosY + frame / 3 * singleHeight;
                    if (frameTexture.getClass() == Texture.class) {
                        if (staging == null) {
                            long pixelCount = (long) singleWidth * singleHeight;
                            if (pixelCount == 0) {
                                throw new IllegalArgumentException("Texture region must fit inside the source image");
                            }
                            if (pixelCount > Integer.MAX_VALUE / Integer.BYTES) {
                                throw new IllegalArgumentException("Texture region exceeds the RGBA buffer limit");
                            }
                            staging = MemoryUtil.memAlloc((int) pixelCount * Integer.BYTES);
                        }
                        staging.clear().order(ByteOrder.BIG_ENDIAN);
                        if (atlasArgb != null) {
                            int offset = frameY * entireWidth + frameX;
                            for (int y = 0; y < singleHeight; y++) {
                                appendRgbaRow(staging, atlasArgb, offset + y * entireWidth, singleWidth);
                            }
                        } else if (rgbaRaster != null) {
                            // Raster transfer elements follow RGBA band order, independently of storage order.
                            frameRgba = (byte[]) rgbaRaster.getDataElements(frameX, frameY, singleWidth, singleHeight,
                                    frameRgba);
                            staging.put(frameRgba);
                        } else {
                            frameArgb = bufferedImage.getRGB(frameX, frameY, singleWidth, singleHeight, frameArgb, 0,
                                    singleWidth);
                            appendRgbaRow(staging, frameArgb, 0, frameArgb.length);
                        }
                        frameTexture.bake(singleWidth, singleHeight, staging.flip().order(ByteOrder.nativeOrder()));
                    } else {
                        // Keep one shared atlas for the crop override and all following uploads.
                        if (atlasArgb == null) {
                            atlasArgb = bufferedImage.getRGB(0, 0, entireWidth, entireHeight, null, 0, entireWidth);
                        }
                        frameTexture.bake(singleWidth, singleHeight, entireWidth, entireHeight, frameX, frameY,
                                atlasArgb);
                    }
                    if ((frameTexture.getGlTexture2DInt() == -1) == frameTexture.isInMemory()) {
                        throw new TextureStateDisorderException(frameTexture);
                    }
                }
            }
            return texture.isInMemory();
        } finally {
            MemoryUtil.memFree(staging);
        }
    }

    private static boolean tryReloadWalkingFrame(Texture texture, FileObject file, int peopleIndex, int frame,
                                                 boolean singleCharacter) {
        if (texture.getClass() != Texture.class || texture.isInMemory() || !isLocalPng(file)) {
            return false;
        }
        var resources = texture.getResourceManager();
        String path = texture.getResourceInfo().getFileString();
        var frameInfo = ResourceInfo.of(Texture.class, STRING_CHARACTER, path, Integer.toString(peopleIndex),
                Integer.toString(frame));
        if (resources.getResource(frameInfo) != texture
                || !otherWalkingFramesResident(resources, path, peopleIndex, frame, singleCharacter)) return false;

        int character = singleCharacter ? 0 : peopleIndex;
        BufferedImage cell;
        try {
            cell = ImageDecoding.readLocalPngCell(file.getContent(), singleCharacter ? 3 : 12, singleCharacter ? 4 : 8,
                    (character % 4) * 3 + frame % 3, (character / 4) * 4 + frame / 3);
        } catch (IOException cannotReadCell) {
            // The whole-atlas path reports the decode error to the caller.
            return false;
        }
        if (cell == null) return false;

        uploadAtlasCell(texture, cell);
        return true;
    }

    private static boolean isLocalPng(FileObject file) {
        return file != null && "file".equals(file.getName().getScheme())
                && file.getName().getBaseName().toLowerCase(Locale.ROOT).endsWith(".png");
    }

    private static void uploadAtlasCell(Texture texture, BufferedImage cell) {
        int width = cell.getWidth();
        int height = cell.getHeight();
        texture.bake(width, height, width, height, 0, 0, cell.getRGB(0, 0, width, height, null, 0, width));
        if ((texture.getGlTexture2DInt() == -1) == texture.isInMemory()) {
            throw new TextureStateDisorderException(texture);
        }
    }

    private static boolean otherWalkingFramesResident(ResourceManager resources, String path, int selected,
                                                       int selectedFrame, boolean singleCharacter) {
        int characters = singleCharacter ? 1 : WALKING_ATLAS_CHARACTER_COUNT;
        for (int character = 0; character < characters; character++) {
            int group = singleCharacter ? selected : character;
            String key = Integer.toString(group);
            for (int frame = 0; frame < WALKING_CHARACTER_FRAME_COUNT; frame++) {
                if (group == selected && frame == selectedFrame) continue;
                var other = resources.getResource(ResourceInfo.of(Texture.class, STRING_CHARACTER, path, key,
                        Integer.toString(frame)));
                if (other == null || !other.isInMemory()) return false;
            }
        }
        return true;
    }

    private static boolean isSingleCharacterSheet(FileObject characterFile) {
        String fileName = characterFile.getName().getBaseName();
        int marker = 0;
        while (marker < fileName.length() && fileName.charAt(marker) == '!') {
            marker++;
        }
        return marker < fileName.length() && fileName.charAt(marker) == '$';
    }


    /**
     * <p>loadAsTilesetTextures8.</p>
     *
     * @param texture a {@link com.xenoamess.cyan_potion.base.render.Texture} object.
     * @return whether the tile loaded. A row absent from the current image can be retried after a resize
     * @throws IllegalArgumentException if the descriptor has malformed indices or an unknown column group
     */
    @MainThreadOnly
    public static boolean loadAsTilesetTextures8(Texture texture) {
        ResourceManager resources = texture.getResourceManager();
        if (!resources.isGameThread()) {
            return false;
        }

        ResourceInfo<Texture> resourceInfo = texture.getResourceInfo();
        final String resourceType = resourceInfo.getType();
        int columnNum;
        switch (resourceType) {
            case STRING_A5:
                columnNum = 1;
                break;
            case STRING_B:
            case STRING_C:
                columnNum = 2;
                break;
            default:
                throw new URITypeNotDefinedException(texture.getResourceInfo());
        }

        requireAtlasSelectionArguments(resourceInfo);
        int requestedGroup = canonicalIndex(resourceInfo.getValue(0), columnNum);
        int requestedTile = parseAtlasIndex(resourceInfo, 1);
        if (requestedGroup < 0 || requestedTile < 0) throw invalidAtlasSelection(resourceInfo);

        String atlasPath = resourceInfo.getFileString();
        FileObject atlasFile = resourceInfo.getFileObject();
        if (atlasFile == null) {
            return false;
        }
        if (tryReloadTilesetTile(texture, atlasFile, columnNum, requestedGroup, requestedTile)) return true;
        BufferedImage bufferedImage = readTilesetAtlas(atlasFile, atlasPath, ImageDecoding::read);
        final int entireWidth = bufferedImage.getWidth();
        final int entireHeight = bufferedImage.getHeight();
        final int tileSize = tilesetCellSize(entireWidth, entireHeight, columnNum, resourceType, atlasPath);
        final int rows = entireHeight / tileSize;
        if (requestedTile / 8 >= rows) return false;

        int[] argb = null;
        ByteBuffer pixels = null;
        try {
            for (int group = 0; group < columnNum; group++) {
                int groupX = group * (entireWidth / columnNum);
                String groupIndex = regularTileKey(group);
                for (int row = 0; row < rows; row++) {
                    for (int column = 0; column < 8; column++) {
                        int tileIndex = row * 8 + column;
                        Texture tile = group == requestedGroup && tileIndex == requestedTile
                                ? texture
                                : resources.fetchResource(Texture.class, resourceType, atlasPath,
                                        groupIndex, regularTileKey(tileIndex));
                        if (resources.getGameManager().getDataCenter().getGameSettings().isDebug()
                                && tile.getResourceInfo().equals(resourceInfo) && tile != texture) {
                            throw new IllegalStateException("Multiple textures share one RPG tile descriptor " + resourceInfo);
                        }
                        if (tile.isInMemory()) {
                            continue;
                        }
                        if (pixels == null) {
                            long pixelCount = (long) tileSize * tileSize;
                            if (pixelCount > Integer.MAX_VALUE / Integer.BYTES) {
                                throw new IllegalArgumentException("Texture region exceeds the RGBA buffer limit");
                            }
                            argb = new int[(int) pixelCount];
                            pixels = MemoryUtil.memAlloc((int) pixelCount * Integer.BYTES);
                        }
                        bufferedImage.getRGB(groupX + column * tileSize, row * tileSize, tileSize, tileSize,
                                argb, 0, tileSize);
                        pixels.clear().order(ByteOrder.BIG_ENDIAN);
                        appendRgbaRow(pixels, argb, 0, argb.length);
                        tile.bake(tileSize, tileSize, pixels.flip().order(ByteOrder.nativeOrder()));
                        if ((tile.getGlTexture2DInt() == -1) == tile.isInMemory()) {
                            throw new TextureStateDisorderException(tile);
                        }
                    }
                }
            }
            return texture.isInMemory();
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private static boolean tryReloadTilesetTile(Texture texture, FileObject file, int columns, int group, int index) {
        if (texture.getClass() != Texture.class || texture.isInMemory() || !isLocalPng(file)) return false;

        var info = texture.getResourceInfo();
        var resources = texture.getResourceManager();
        String type = info.getType();
        String path = info.getFileString();
        if (resources.getResource(ResourceInfo.of(Texture.class, type, path, regularTileKey(group),
                regularTileKey(index))) != texture) return false;
        int residentRows = residentTilesetRows(resources, type, path, columns, group, index);
        int row = index / 8;
        if (row >= residentRows) return false;

        BufferedImage cell;
        try {
            cell = ImageDecoding.readLocalPngRegion(file.getContent(), (width, height) -> {
                int size;
                try {
                    size = tilesetCellSize(width, height, columns, type, path);
                } catch (IllegalArgumentException invalidDimensions) {
                    return null;
                }
                int rows = height / size;
                if (row >= rows || rows > residentRows) return null;
                return new Rectangle((8 * group + index % 8) * size, row * size, size, size);
            });
        } catch (IOException cannotReadCell) {
            // The whole-atlas path reports the decode error to the caller.
            return false;
        }
        if (cell == null) return false;

        uploadAtlasCell(texture, cell);
        return true;
    }

    private static int residentTilesetRows(ResourceManager resources, String type, String path, int columns,
                                           int requestedGroup, int requestedTile) {
        int rows = columns == 1 ? Integer.MAX_VALUE / 8 : MAX_B_C_ATLAS_ROWS;
        for (int group = 0; group < columns; group++) {
            String key = regularTileKey(group);
            for (int index = 0; index < rows * 8; index++) {
                if (group == requestedGroup && index == requestedTile) continue;
                var sibling = resources.getResource(ResourceInfo.of(Texture.class, type, path, key,
                        regularTileKey(index)));
                if (sibling == null) {
                    rows = index / 8;
                    break;
                }
                if (!sibling.isInMemory()) return 0;
            }
        }
        return rows;
    }

    @FunctionalInterface
    private interface TilesetRead<T> {
        T read(FileContent content) throws IOException;
    }

    private static <T> T readTilesetAtlas(FileObject source, String atlasPath, TilesetRead<T> decode) {
        if (source == null) {
            throw new IllegalArgumentException("Cannot resolve RPG tile atlas " + atlasPath);
        }
        T image;
        try {
            image = decode.read(source.getContent());
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read RPG tile atlas " + atlasPath, failure);
        }
        if (image == null) {
            throw new IllegalArgumentException("Unsupported image for RPG tile atlas " + atlasPath);
        }
        return image;
    }

    private static int tilesetCellSize(int width, int height, int columnNum, String resourceType, String atlasPath) {
        long cellsAcross = (long) columnNum * 8;
        int cellSize = cellsAcross > 0 ? (int) (width / cellsAcross) : 0;
        if (cellSize == 0 || width % cellsAcross != 0 || height % cellSize != 0) {
            throw new IllegalArgumentException("Invalid RPG tile atlas dimensions " + width + " × "
                    + height + " for " + atlasPath);
        }
        if ((STRING_B.equals(resourceType) || STRING_C.equals(resourceType))
                && height / cellSize > MAX_B_C_ATLAS_ROWS) {
            throw new IllegalArgumentException("RPG " + resourceType + " tile atlas dimensions " + width + " × "
                    + height + " exceed the " + MAX_B_C_ATLAS_ROWS + "-row limit for " + atlasPath);
        }
        return cellSize;
    }

    // Quadrants in top-left, top-right, bottom-left, bottom-right order for each variant.
    private static final int[][] A2_QUADRANTS = {
        {19, 18, 15, 14},
        {3, 18, 15, 14},
        {19, 4, 15, 14},
        {3, 4, 15, 14},
        {19, 18, 15, 8},
        {3, 18, 15, 8},
        {19, 4, 15, 8},
        {3, 4, 15, 8},
        {19, 18, 7, 14},
        {3, 18, 7, 14},
        {19, 4, 7, 14},
        {3, 4, 7, 14},
        {19, 18, 7, 8},
        {3, 18, 7, 8},
        {19, 4, 7, 8},
        {3, 4, 7, 8},
        {17, 18, 13, 14},
        {17, 4, 13, 14},
        {17, 18, 13, 8},
        {17, 4, 13, 8},
        {11, 10, 15, 14},
        {11, 10, 15, 8},
        {11, 10, 7, 14},
        {11, 10, 7, 8},
        {19, 20, 15, 16},
        {19, 20, 7, 16},
        {3, 20, 15, 16},
        {3, 20, 7, 16},
        {19, 18, 23, 22},
        {3, 18, 23, 22},
        {19, 4, 23, 22},
        {3, 4, 23, 22},
        {17, 20, 13, 16},
        {11, 10, 23, 22},
        {9, 10, 13, 14},
        {9, 10, 13, 8},
        {11, 12, 15, 16},
        {11, 12, 7, 16},
        {19, 20, 23, 24},
        {3, 20, 23, 24},
        {17, 18, 21, 22},
        {17, 4, 21, 22},
        {9, 12, 13, 16},
        {9, 10, 21, 22},
        {17, 20, 21, 24},
        {11, 12, 23, 24},
        {9, 12, 21, 24},
        {1, 2, 5, 6},
    };

    private static final String[] REGULAR_TILE_KEYS = indexKeys(MAX_B_C_ATLAS_ROWS * 8);
    private static final String[] A2_GROUP_KEYS = indexKeys(A2_GROUP_COLUMNS * 4);
    private static final String[] A2_VARIANT_KEYS = indexKeys(A2_QUADRANTS.length);
    private static final int A2_REGIONAL_GROUP_LIMIT = A2_GROUP_KEYS.length / 4;

    private static String[] indexKeys(int count) {
        String[] result = new String[count];
        for (int index = 0; index < count; index++) result[index] = Integer.toString(index);
        return result;
    }

    private static String regularTileKey(int index) {
        return index < REGULAR_TILE_KEYS.length ? REGULAR_TILE_KEYS[index] : Integer.toString(index);
    }

    private static void uploadA2Group(ResourceManager resources, String atlasPath, String group,
                                      int[] source, ByteBuffer abgr, int sourceWidth, int groupOffset, int quadrantSize,
                                      ByteBuffer pixels, Texture[] registrations, int requestedVariant,
                                      Texture requestedTexture) {
        int tileSize = quadrantSize * 2;
        String[] keys = registrations == null ? new String[]{group, null} : null;
        boolean uploaded = false;
        boolean supportsBatch = resources.getClass() == ResourceManager.class;
        if (supportsBatch) {
            var game = resources.getGameManager();
            supportsBatch = game == null || game.getClass() == GameManager.class;
        }
        Texture.RgbaUploadBatch uploads = null;
        try {
            for (int variant = 0; variant < A2_QUADRANTS.length; variant++) {
                Texture tile;
                if (registrations != null) {
                    tile = registrations[variant];
                } else if (variant == requestedVariant) {
                    tile = requestedTexture;
                } else {
                    keys[1] = A2_VARIANT_KEYS[variant];
                    tile = resources.fetchResource(Texture.class, STRING_A2, atlasPath, keys);
                }
                boolean canBatch = supportsBatch && tile.getClass() == Texture.class;
                if (!canBatch) {
                    // Inspecting a subclass can run custom code even when its texture is already resident.
                    if (uploads != null) {
                        uploads.close();
                        uploads = null;
                    }
                    uploaded = false;
                }
                if ((tile.getGlTexture2DInt() == -1) == tile.isInMemory()) {
                    throw new TextureStateDisorderException(tile);
                }
                if (tile.isInMemory()) {
                    continue;
                }
                int[] quadrants = A2_QUADRANTS[variant];
                int topLeft = a2QuadrantOffset(groupOffset, sourceWidth, quadrantSize, quadrants[0]);
                int topRight = a2QuadrantOffset(groupOffset, sourceWidth, quadrantSize, quadrants[1]);
                int bottomLeft = a2QuadrantOffset(groupOffset, sourceWidth, quadrantSize, quadrants[2]);
                int bottomRight = a2QuadrantOffset(groupOffset, sourceWidth, quadrantSize, quadrants[3]);
                pixels.clear().order(ByteOrder.BIG_ENDIAN);
                for (int row = 0; row < quadrantSize; row++) {
                    int rowOffset = row * sourceWidth;
                    appendA2Row(pixels, source, abgr, topLeft + rowOffset, quadrantSize);
                    appendA2Row(pixels, source, abgr, topRight + rowOffset, quadrantSize);
                }
                for (int row = 0; row < quadrantSize; row++) {
                    int rowOffset = row * sourceWidth;
                    appendA2Row(pixels, source, abgr, bottomLeft + rowOffset, quadrantSize);
                    appendA2Row(pixels, source, abgr, bottomRight + rowOffset, quadrantSize);
                }
                var packed = pixels.flip().order(ByteOrder.nativeOrder());
                if (uploads != null) {
                    uploads.bake(tile, packed);
                } else if (uploaded) {
                    uploads = Texture.RgbaUploadBatch.consecutive(tileSize, tileSize);
                    uploads.bake(tile, packed);
                } else {
                    tile.bake(tileSize, tileSize, packed);
                    uploaded = canBatch;
                }
            }
        } finally {
            if (uploads != null) uploads.close();
        }
    }

    private static void appendA2Row(ByteBuffer destination, int[] source, ByteBuffer abgr, int offset, int length) {
        if (abgr == null) {
            appendRgbaRow(destination, source, offset, length);
            return;
        }
        int start = offset * Integer.BYTES;
        int end = start + length * Integer.BYTES;
        for (int pixel = start; pixel < end; pixel += Integer.BYTES) {
            destination.putInt(abgr.getInt(pixel));
        }
    }

    private static int a2QuadrantOffset(int groupOffset, int sourceWidth, int quadrantSize, int number) {
        int index = number - 1;
        return groupOffset + (index / 4) * quadrantSize * sourceWidth + (index % 4) * quadrantSize;
    }

    private static void appendRgbaRow(ByteBuffer destination, int[] source, int offset, int length) {
        for (int column = 0; column < length; column++) {
            destination.putInt(Integer.rotateLeft(source[offset + column], Byte.SIZE));
        }
    }

    /**
     * <p>loadAsTilesetTexturesA2.</p>
     *
     * @param texture a {@link com.xenoamess.cyan_potion.base.render.Texture} object.
     * @return a boolean.
     * @throws IllegalArgumentException if the atlas is too small or the descriptor selects an unknown variant
     */
    @MainThreadOnly
    public static boolean loadAsTilesetTexturesA2(Texture texture) {
        ResourceManager resources = texture.getResourceManager();
        if (!resources.isGameThread()) {
            return false;
        }

        ResourceInfo<Texture> resourceInfo = texture.getResourceInfo();
        requireAtlasSelectionArguments(resourceInfo);
        int requestedGroup = canonicalIndex(resourceInfo.getValue(0), A2_GROUP_KEYS.length);
        int requestedVariant = canonicalIndex(resourceInfo.getValue(1), A2_VARIANT_KEYS.length);
        if (requestedGroup < 0 || requestedVariant < 0) throw invalidAtlasSelection(resourceInfo);

        String atlasPath = resourceInfo.getFileString();
        FileObject atlasFile = resourceInfo.getFileObject();
        if (atlasFile == null) {
            return false;
        }
        if (tryReloadA2Group(texture, atlasFile, atlasPath, requestedGroup, requestedVariant)) return true;
        BufferedImage image = null;
        try {
            image = ImageDecoding.read(atlasFile.getContent());
        } catch (IOException failure) {
            LOGGER.error("Cannot read RPG A2 tile atlas {}", atlasPath, failure);
        }
        IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(image);

        int atlasWidth = image.getWidth();
        int nominalTileSize = requireCompleteA2Layout(atlasWidth, image.getHeight(), atlasPath);
        int[] source = null;
        int quadrantSize = nominalTileSize / 2;
        int tileSize = 2 * quadrantSize;
        int groupWidth = 4 * quadrantSize;
        int groupHeight = 6 * quadrantSize;
        int sourceWidth = groupWidth;
        int extractedGroups = 0;
        boolean foundResidentTile = false;
        ByteBuffer abgr = null;
        ByteBuffer pixels = null;
        try {
            String[] keys = new String[2];
            for (int group = 0; group < A2_GROUP_KEYS.length; group++) {
                String groupIndex = A2_GROUP_KEYS[group];
                int targetVariant = group == requestedGroup ? requestedVariant : -1;
                keys[0] = groupIndex;
                for (int variant = 0; variant < A2_VARIANT_KEYS.length; variant++) {
                    keys[1] = A2_VARIANT_KEYS[variant];
                    Texture tile = variant == targetVariant ? texture
                            : resources.fetchResource(Texture.class, STRING_A2, atlasPath, keys);
                    if (tile.isInMemory()) {
                        foundResidentTile = true;
                        continue;
                    }
                    if (pixels == null) {
                        int byteCount = Math.multiplyExact(Math.multiplyExact(tileSize, tileSize), Integer.BYTES);
                        pixels = MemoryUtil.memAlloc(byteCount);
                        int residentThreshold = (A2_GROUP_KEYS.length - 1) * A2_VARIANT_KEYS.length;
                        // Dense uploads reuse a preconverted atlas instead of unpacking the same pixels repeatedly.
                        if (foundResidentTile && texture.getClass() == Texture.class
                                && resources.usage().residentResources() >= residentThreshold) {
                            abgr = packedA2Abgr(image);
                            if (abgr != null) sourceWidth = atlasWidth;
                        }
                    }
                    int groupX = group % A2_GROUP_COLUMNS * 2 * nominalTileSize;
                    int groupY = group / A2_GROUP_COLUMNS * 3 * nominalTileSize;
                    int groupOffset = 0;
                    // The first two groups reuse one buffer. Larger reloads share an atlas snapshot.
                    if (extractedGroups < 2 && sourceWidth == groupWidth) {
                        source = image.getRGB(groupX, groupY, groupWidth, groupHeight, source, 0, groupWidth);
                        extractedGroups++;
                    } else {
                        if (sourceWidth != atlasWidth) {
                            source = snapshotA2Argb(image);
                            sourceWidth = atlasWidth;
                        }
                        groupOffset = groupY * atlasWidth + groupX;
                    }
                    uploadA2Group(resources, atlasPath, groupIndex, source, abgr, sourceWidth, groupOffset,
                            quadrantSize, pixels, null, targetVariant, texture);
                    break;
                }
            }
            return texture.isInMemory();
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private static int requireCompleteA2Layout(int width, int height, String atlasPath) {
        int nominalTileSize = width / A2_GROUP_COLUMNS / 2;
        if (!hasCompleteA2Layout(nominalTileSize, height)) {
            throw new IllegalArgumentException("Invalid RPG A2 atlas dimensions " + width + " × " + height
                    + " for " + atlasPath);
        }
        return nominalTileSize;
    }

    private static boolean hasCompleteA2Layout(int nominalTileSize, int height) {
        int quadrantSize = nominalTileSize / 2;
        int lastGroupRow = A2_GROUP_KEYS.length / A2_GROUP_COLUMNS - 1;
        // With odd tile spacing, the final row only needs the pixels occupied by whole quadrants.
        return quadrantSize > 0 && height >= lastGroupRow * 3 * nominalTileSize + 6 * quadrantSize;
    }

    private static ByteBuffer packedA2Abgr(BufferedImage image) {
        if (image.getClass() != BufferedImage.class || image.getType() != BufferedImage.TYPE_4BYTE_ABGR
                || image.getColorModel().getClass() != ComponentColorModel.class
                || !image.getColorModel().getColorSpace().isCS_sRGB()) return null;
        var raster = image.getRaster();
        if (raster.getClass().getModule() != BufferedImage.class.getModule()
                || !(raster.getSampleModel() instanceof PixelInterleavedSampleModel model)
                || model.getClass() != PixelInterleavedSampleModel.class
                || model.getPixelStride() != Integer.BYTES
                || model.getScanlineStride() != (long) image.getWidth() * Integer.BYTES
                || !Arrays.equals(model.getBandOffsets(), new int[]{3, 2, 1, 0})
                || raster.getSampleModelTranslateX() != 0 || raster.getSampleModelTranslateY() != 0
                || !(raster.getDataBuffer() instanceof DataBufferByte data)
                || data.getNumBanks() != 1 || data.getOffset() != 0
                || (long) model.getScanlineStride() * image.getHeight() > data.getSize()) return null;
        // A little-endian read of the physical ABGR bytes yields the RGBA word the uploader writes.
        return ByteBuffer.wrap(data.getData()).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int[] snapshotA2Argb(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        if (image.getClass() != BufferedImage.class || image.getType() != BufferedImage.TYPE_4BYTE_ABGR
                || !image.getColorModel().getColorSpace().isCS_sRGB()) {
            return image.getRGB(0, 0, width, height, null, 0, width);
        }

        var raster = image.getRaster();
        int[] argb = new int[width * height];
        byte[] rgba = new byte[width * 4];
        int pixel = 0;
        for (int y = 0; y < height; y++) {
            // Raster access returns RGBA in band order regardless of the backing offsets.
            rgba = (byte[]) raster.getDataElements(0, y, width, 1, rgba);
            for (int channel = 0; channel < rgba.length; channel += 4) {
                argb[pixel++] = (Byte.toUnsignedInt(rgba[channel + 3]) << 24)
                        | (Byte.toUnsignedInt(rgba[channel]) << 16)
                        | (Byte.toUnsignedInt(rgba[channel + 1]) << 8)
                        | Byte.toUnsignedInt(rgba[channel + 2]);
            }
        }
        return argb;
    }

    private static boolean tryReloadA2Group(Texture texture, FileObject file, String path, int group, int variant) {
        if (texture.getClass() != Texture.class || texture.isInMemory() || !isLocalPng(file)) return false;

        var resources = texture.getResourceManager();
        String groupKey = A2_GROUP_KEYS[group];
        String variantKey = A2_VARIANT_KEYS[variant];
        if (resources.getResource(ResourceInfo.of(Texture.class, STRING_A2, path, groupKey, variantKey)) != texture) {
            return false;
        }
        var usage = resources.usage();
        if (usage.residentResources() < (A2_GROUP_KEYS.length - 1) * A2_VARIANT_KEYS.length) return false;
        if (!onlyA2GroupNeedsUpload(resources, path, group, variantKey, usage)) {
            return tryReloadA2Region(texture, file, path, group, variant, usage);
        }

        BufferedImage cell;
        try {
            cell = ImageDecoding.readLocalPngRegion(file.getContent(), (width, height) -> {
                int nominalTileSize = width / A2_GROUP_COLUMNS / 2;
                if (!hasCompleteA2Layout(nominalTileSize, height)) return null;
                int quadrantSize = nominalTileSize / 2;
                int x = group % A2_GROUP_COLUMNS * 2 * nominalTileSize;
                int y = group / A2_GROUP_COLUMNS * 3 * nominalTileSize;
                int groupWidth = 4 * quadrantSize;
                int groupHeight = 6 * quadrantSize;
                return new Rectangle(x, y, groupWidth, groupHeight);
            });
        } catch (IOException cannotReadGroup) {
            // The whole-atlas path reports the decode error to the caller.
            return false;
        }
        if (cell == null) return false;

        int width = cell.getWidth();
        int quadrantSize = width / 4;
        int size = 2 * quadrantSize;
        int byteCount = Math.multiplyExact(Math.multiplyExact(size, size), Integer.BYTES);
        var pixels = MemoryUtil.memAlloc(byteCount);
        try {
            int[] argb = snapshotA2Argb(cell);
            uploadA2Group(resources, path, groupKey, argb, null, width, 0, quadrantSize, pixels, null, variant, texture);
            return true;
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private static boolean tryReloadA2Region(Texture texture, FileObject file, String path, int requestedGroup,
                                             int requestedVariant, ResourceManager.Usage usage) {
        var resources = texture.getResourceManager();
        if (resources.getClass() != ResourceManager.class
                || usage.registeredResourceKeys() > 2L * A2_GROUP_KEYS.length * A2_VARIANT_KEYS.length) return false;
        var game = resources.getGameManager();
        if (game != null && game.getClass() != GameManager.class) return false;

        int requestedMask = 1 << requestedGroup;
        int groups = regionalA2Groups(resources, path, requestedMask, null);
        if (Integer.bitCount(groups) < 2 || (groups & requestedMask) == 0) return false;
        var bounds = A2GroupBounds.of(groups);
        int[] tileSize = new int[1];
        BufferedImage region;
        try {
            region = ImageDecoding.readLocalPngRegion(file.getContent(), (width, height) -> {
                int nominal = width / A2_GROUP_COLUMNS / 2;
                if (!hasCompleteA2Layout(nominal, height)) return null;
                int q = nominal / 2;
                int x = bounds.left() * 2 * nominal;
                int y = bounds.top() * 3 * nominal;
                int right = bounds.right() * 2 * nominal + 4 * q;
                int bottom = bounds.bottom() * 3 * nominal + 6 * q;
                tileSize[0] = nominal;
                return new Rectangle(x, y, right - x, bottom - y);
            });
        } catch (IOException cannotReadRegion) {
            return false;
        }
        if (region == null) return false;

        Texture[][] registrations = new Texture[A2_GROUP_KEYS.length][];
        for (int group = 0; group < registrations.length; group++) {
            if ((groups & (1 << group)) != 0) registrations[group] = new Texture[A2_VARIANT_KEYS.length];
        }
        // Recheck after decoding and take the ordinary registrations without holding the lock for GPU work.
        synchronized (resources) {
            if (regionalA2Groups(resources, path, requestedMask, registrations) != groups
                    || registrations[requestedGroup][requestedVariant] != texture) return false;
        }

        int nominal = tileSize[0];
        int quadrantSize = nominal / 2;
        int width = region.getWidth();
        ByteBuffer abgr = packedA2Abgr(region);
        int[] argb = abgr == null ? region.getRGB(0, 0, width, region.getHeight(), null, 0, width) : null;
        int size = 2 * quadrantSize;
        var pixels = MemoryUtil.memAlloc(Math.multiplyExact(Math.multiplyExact(size, size), Integer.BYTES));
        try {
            for (int group = 0; group < registrations.length; group++) {
                if (registrations[group] == null) continue;
                int x = (group % A2_GROUP_COLUMNS - bounds.left()) * 2 * nominal;
                int y = (group / A2_GROUP_COLUMNS - bounds.top()) * 3 * nominal;
                uploadA2Group(resources, path, A2_GROUP_KEYS[group], argb, abgr,
                        width, y * width + x, quadrantSize, pixels, registrations[group], -1, null);
            }
            return true;
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private record A2GroupBounds(int left, int top, int right, int bottom) {
        private static A2GroupBounds of(int groups) {
            int columns = (groups | groups >>> 8 | groups >>> 16 | groups >>> 24) & 0xff;
            return new A2GroupBounds(Integer.numberOfTrailingZeros(columns),
                    Integer.numberOfTrailingZeros(groups) / A2_GROUP_COLUMNS,
                    31 - Integer.numberOfLeadingZeros(columns),
                    (31 - Integer.numberOfLeadingZeros(groups)) / A2_GROUP_COLUMNS);
        }

        private int area() {
            return (right - left + 1) * (bottom - top + 1);
        }
    }

    private static int regionalA2Groups(ResourceManager resources, String path, int requestedMask,
                                        Texture[][] registrations) {
        int[] state = new int[2];
        boolean unavailable = resources.anyRegisteredResourceMatches(Texture.class, (info, tile) -> {
            if (!STRING_A2.equals(info.getType()) || !path.equals(info.getFileString()) || info.getValueCount() != 2) {
                return false;
            }
            int group = canonicalIndex(info.getValue(0), A2_GROUP_KEYS.length);
            int variant = canonicalIndex(info.getValue(1), A2_VARIANT_KEYS.length);
            if (group < 0 || variant < 0) return false;
            if (tile.getClass() != Texture.class) return true;
            state[0]++;
            if (registrations != null && registrations[group] != null) registrations[group][variant] = tile;
            if (!tile.isInMemory()) {
                int groups = state[1] | 1 << group;
                // The request bounds the region even if its registration appears late in traversal.
                if (groups != state[1]
                        && A2GroupBounds.of(groups | requestedMask).area() > A2_REGIONAL_GROUP_LIMIT) return true;
                state[1] = groups;
            }
            return false;
        });
        return !unavailable && state[0] == A2_GROUP_KEYS.length * A2_VARIANT_KEYS.length ? state[1] : 0;
    }

    private static boolean onlyA2GroupNeedsUpload(ResourceManager resources, String path, int selected,
                                                  String requestedVariant, ResourceManager.Usage usage) {
        int residentCount = usage.residentResources();
        int requiredResidents = (A2_GROUP_KEYS.length - 1) * A2_VARIANT_KEYS.length;
        String[] keys = {A2_GROUP_KEYS[selected], null};
        for (String variant : A2_VARIANT_KEYS) {
            keys[1] = variant;
            var tile = resources.getResource(ResourceInfo.of(Texture.class, STRING_A2, path, keys));
            if (tile == null || tile.getClass() != Texture.class) return false;
            if (tile.isInMemory()) requiredResidents++;
        }
        if (residentCount < requiredResidents) return false;

        // Bound the traversal when the registry also holds other large atlases.
        if (usage.registeredResourceKeys() <= 2L * A2_GROUP_KEYS.length * A2_VARIANT_KEYS.length) {
            return otherA2GroupsResident(resources, path, selected);
        }

        for (int group = 0; group < A2_GROUP_KEYS.length; group++) {
            if (group == selected) continue;
            keys[0] = A2_GROUP_KEYS[group];
            keys[1] = requestedVariant;
            if (!isA2VariantResident(resources, path, keys)) return false;
        }
        for (int group = 0; group < A2_GROUP_KEYS.length; group++) {
            if (group == selected) continue;
            keys[0] = A2_GROUP_KEYS[group];
            for (String variant : A2_VARIANT_KEYS) {
                keys[1] = variant;
                if (!isA2VariantResident(resources, path, keys)) return false;
            }
        }
        return true;
    }

    private static boolean otherA2GroupsResident(ResourceManager resources, String path, int selected) {
        int[] found = {0};
        boolean missing = resources.anyRegisteredResourceMatches(Texture.class, (info, tile) -> {
            if (!STRING_A2.equals(info.getType()) || !path.equals(info.getFileString())) return false;
            if (info.getValueCount() != 2) return false;
            int group = canonicalIndex(info.getValue(0), A2_GROUP_KEYS.length);
            if (group < 0 || group == selected || canonicalIndex(info.getValue(1), A2_VARIANT_KEYS.length) < 0) return false;
            if (!tile.isInMemory()) return true;
            found[0]++;
            return false;
        });
        return !missing && found[0] == (A2_GROUP_KEYS.length - 1) * A2_VARIANT_KEYS.length;
    }

    private static void requireAtlasSelectionArguments(ResourceInfo<?> descriptor) {
        if (descriptor.getValueCount() != 2) throw invalidAtlasSelection(descriptor);
    }

    private static IllegalArgumentException invalidAtlasSelection(ResourceInfo<?> descriptor) {
        return new IllegalArgumentException("Invalid RPG atlas selection for " + descriptor);
    }

    private static int parseAtlasIndex(ResourceInfo<?> descriptor, int argument) {
        String key = descriptor.getValue(argument);
        int index;
        try {
            index = Integer.parseInt(key);
        } catch (NumberFormatException invalidIndex) {
            throw invalidAtlasSelection(descriptor);
        }
        if (!Integer.toString(index).equals(key)) throw invalidAtlasSelection(descriptor);
        return index;
    }

    private static int canonicalIndex(String key, int limit) {
        // Fixed atlas groups, frames, and A2 variants have canonical ASCII indices below 100.
        if (key == null || key.isEmpty() || key.length() > 2) return -1;
        int index = key.charAt(0) - '0';
        if (index < 0 || index > 9) return -1;
        if (key.length() == 2) {
            int digit = key.charAt(1) - '0';
            if (index == 0 || digit < 0 || digit > 9) return -1;
            index = index * 10 + digit;
        }
        return index < limit ? index : -1;
    }

    private static boolean isA2VariantResident(ResourceManager resources, String path, String[] keys) {
        var tile = resources.getResource(ResourceInfo.of(Texture.class, STRING_A2, path, keys));
        return tile != null && tile.isInMemory();
    }


    /**
     * Enumerates the character groups provided by the atlas filename layout.
     *
     * @param resourceManager         the registry for the texture descriptors
     * @param walkingTexturesFilepath the atlas path or VFS URI
     * @return one group for a single-character atlas, or eight groups for a regular atlas
     * @throws IllegalArgumentException if the atlas path cannot be resolved
     */
    public static List<List<Texture>> getWalkingTextures(ResourceManager resourceManager,
                                                         String walkingTexturesFilepath) {
        FileObject characterFile = ResourceManager.resolveFile(walkingTexturesFilepath);
        if (characterFile == null) {
            throw new IllegalArgumentException("Cannot resolve RPG character sheet " + walkingTexturesFilepath);
        }
        int groupCount = isSingleCharacterSheet(characterFile) ? 1 : WALKING_ATLAS_CHARACTER_COUNT;
        List<List<Texture>> characters = new ArrayList<>(groupCount);
        for (int character = 0; character < groupCount; character++) {
            characters.add(getWalkingCharacterTextures(resourceManager, walkingTexturesFilepath, character));
        }
        return characters;
    }

    static List<Texture> getWalkingCharacterTextures(ResourceManager resourceManager, String atlasPath, int character) {
        Objects.checkIndex(character, WALKING_ATLAS_CHARACTER_COUNT);
        String characterKey = Integer.toString(character);
        List<Texture> frames = new ArrayList<>(WALKING_CHARACTER_FRAME_COUNT);
        for (int frame = 0; frame < WALKING_CHARACTER_FRAME_COUNT; frame++) {
            frames.add(resourceManager.fetchResource(Texture.class, STRING_CHARACTER, atlasPath,
                    characterKey, Integer.toString(frame)));
        }
        return frames;
    }


    /**
     * Enumerates A2 texture descriptors after checking the atlas dimensions.
     *
     * @param resourceManager         a {@link com.xenoamess.cyan_potion.base.memory.ResourceManager} object.
     * @param tilesetTexturesFilepath tilesetTexturesFilepath
     * @return the texture descriptors in group and variant order
     * @throws IllegalArgumentException if the atlas path cannot be resolved or its size is invalid
     * @throws IllegalStateException if the atlas file is missing or its image header cannot be read
     */
    public static List<Texture> getTilesetTexturesA2(ResourceManager resourceManager, String tilesetTexturesFilepath) {
        FileObject atlas = ResourceManager.resolveFile(tilesetTexturesFilepath);
        if (atlas == null) {
            throw new IllegalArgumentException("Cannot resolve RPG A2 tile atlas " + tilesetTexturesFilepath);
        }
        Dimension size;
        try {
            // A startup retry may follow a repair of the atlas file.
            atlas.refresh();
            if (!atlas.isFile()) {
                throw new FileNotFoundException(tilesetTexturesFilepath);
            }
            size = ImageDecoding.readSize(atlas.getContent());
            if (size == null) throw new IOException("No image reader recognized " + tilesetTexturesFilepath);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read RPG A2 tile atlas " + tilesetTexturesFilepath, failure);
        }
        requireCompleteA2Layout(size.width, size.height, tilesetTexturesFilepath);

        List<Texture> textures = new ArrayList<>(A2_GROUP_KEYS.length * A2_VARIANT_KEYS.length);
        String[] keys = new String[2];
        for (String groupKey : A2_GROUP_KEYS) {
            keys[0] = groupKey;
            for (String variantKey : A2_VARIANT_KEYS) {
                keys[1] = variantKey;
                textures.add(resourceManager.fetchResource(Texture.class, STRING_A2, tilesetTexturesFilepath, keys));
            }
        }
        return textures;
    }

    /**
     * <p>getTilesetTexturesA5.</p>
     *
     * @param resourceManager         a {@link com.xenoamess.cyan_potion.base.memory.ResourceManager} object.
     * @param tilesetTexturesFilepath tilesetTexturesFilepath
     * @return return
     */
    public static List<Texture> getTilesetTexturesA5(ResourceManager resourceManager, String tilesetTexturesFilepath) {
        return getTilesetTextures8(resourceManager, STRING_A5,
                tilesetTexturesFilepath, 1);
    }

    /**
     * <p>getTilesetTexturesB.</p>
     *
     * @param resourceManager         a {@link com.xenoamess.cyan_potion.base.memory.ResourceManager} object.
     * @param tilesetTexturesFilepath tilesetTexturesFilepath
     * @return return
     */
    public static List<Texture> getTilesetTexturesB(ResourceManager resourceManager, String tilesetTexturesFilepath) {
        return getTilesetTextures8(resourceManager, STRING_B,
                tilesetTexturesFilepath, 2);
    }

    /**
     * <p>getTilesetTexturesC.</p>
     *
     * @param resourceManager         a {@link com.xenoamess.cyan_potion.base.memory.ResourceManager} object.
     * @param tilesetTexturesFilepath tilesetTexturesFilepath
     * @return return
     */
    public static List<Texture> getTilesetTexturesC(ResourceManager resourceManager, String tilesetTexturesFilepath) {
        return getTilesetTextures8(resourceManager, STRING_C,
                tilesetTexturesFilepath, 2);
    }

    /**
     * <p>getTilesetTextures8.</p>
     *
     * @param resourceManager         a {@link com.xenoamess.cyan_potion.base.memory.ResourceManager} object.
     * @param resourceType            a {@link java.lang.String} object.
     * @param tilesetTexturesFilepath tilesetTexturesFilepath
     * @param columnNum               a int.
     * @return return
     */
    public static List<Texture> getTilesetTextures8(ResourceManager resourceManager, String resourceType, String
            tilesetTexturesFilepath, int columnNum) {
        Dimension size = readTilesetAtlas(ResourceManager.resolveFile(tilesetTexturesFilepath),
                tilesetTexturesFilepath, ImageDecoding::readValidatedSize);
        int cellSize = tilesetCellSize(size.width, size.height, columnNum, resourceType,
                tilesetTexturesFilepath);
        int tilesPerGroup = Math.multiplyExact(size.height / cellSize, 8);
        var tiles = new ArrayList<Texture>(Math.multiplyExact(tilesPerGroup, columnNum));

        for (int group = 0; group < columnNum; group++) {
            String groupKey = regularTileKey(group);
            for (int tile = 0; tile < tilesPerGroup; tile++) {
                tiles.add(resourceManager.fetchResource(Texture.class, resourceType, tilesetTexturesFilepath,
                        groupKey, regularTileKey(tile)));
            }
        }
        return tiles;
    }

}
