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

package com.xenoamess.cyan_potion.base.visual;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.commons.as_final_field.AsFinalField;
import com.xenoamess.commons.main_thread_only.MainThreadOnly;
import com.xenoamess.commons.primitive.collections.lists.array_lists.IntArrayList;
import com.xenoamess.commons.primitive.iterators.IntIterator;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.io.VfsInputStreams;
import com.xenoamess.cyan_potion.base.memory.NormalResource;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Shader;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.Synchronized;
import lombok.ToString;
import org.apache.commons.vfs2.FileContent;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystemException;
import org.joml.Vector4fc;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.stb.STBTTAlignedQuad;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTTPackContext;
import org.lwjgl.stb.STBTTPackedchar;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.zip.CRC32;

import static com.xenoamess.commons.as_final_field.AsFinalFieldUtils.asFinalFieldSet;
import static org.lwjgl.glfw.GLFW.glfwGetCurrentContext;
import static org.lwjgl.opengl.GL11.GL_ALPHA;
import static org.lwjgl.opengl.GL11.GL_LINEAR;
import static org.lwjgl.opengl.GL11.GL_MAX_TEXTURE_SIZE;
import static org.lwjgl.opengl.GL11.GL_MODELVIEW;
import static org.lwjgl.opengl.GL11.GL_PROJECTION;
import static org.lwjgl.opengl.GL11.GL_QUADS;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_WIDTH;
import static org.lwjgl.opengl.GL11.GL_UNPACK_ALIGNMENT;
import static org.lwjgl.opengl.GL11.GL_UNPACK_ROW_LENGTH;
import static org.lwjgl.opengl.GL11.GL_UNPACK_SKIP_PIXELS;
import static org.lwjgl.opengl.GL11.GL_UNPACK_SKIP_ROWS;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11.glBegin;
import static org.lwjgl.opengl.GL11.glBindTexture;
import static org.lwjgl.opengl.GL11.glColor4f;
import static org.lwjgl.opengl.GL11.glDeleteTextures;
import static org.lwjgl.opengl.GL11.glEnable;
import static org.lwjgl.opengl.GL11.glEnd;
import static org.lwjgl.opengl.GL11.glGenTextures;
import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.GL11.glGetTexLevelParameteri;
import static org.lwjgl.opengl.GL11.glLoadIdentity;
import static org.lwjgl.opengl.GL11.glMatrixMode;
import static org.lwjgl.opengl.GL11.glOrtho;
import static org.lwjgl.opengl.GL11.glPixelStorei;
import static org.lwjgl.opengl.GL11.glTexCoord2f;
import static org.lwjgl.opengl.GL11.glTexImage2D;
import static org.lwjgl.opengl.GL11.glTexParameteri;
import static org.lwjgl.opengl.GL11.glVertex2f;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER_BINDING;
import static org.lwjgl.stb.STBImageWrite.stbi_write_bmp;
import static org.lwjgl.stb.STBTruetype.stbtt_FindGlyphIndex;
import static org.lwjgl.stb.STBTruetype.stbtt_GetFontOffsetForIndex;
import static org.lwjgl.stb.STBTruetype.stbtt_InitFont;
import static org.lwjgl.stb.STBTruetype.stbtt_PackBegin;
import static org.lwjgl.stb.STBTruetype.stbtt_PackEnd;
import static org.lwjgl.stb.STBTruetype.stbtt_PackFontRange;
import static org.lwjgl.stb.STBTruetype.stbtt_PackSetOversampling;
import static org.lwjgl.stb.STBTruetype.stbtt_PackSetSkipMissingCodepoints;

/**
 * <p>Font class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString(exclude = {
        "maxCharHeight", "supplementary", "textMeasurements", "recentMeasurementMisses",
        "recentMeasurementLabels", "atlasRevision", "narrowNoBreakSpaceCharacter", "arabicDigitFallbacks",
        "figureSpaceAdvance", "pageWidths", "pageHeights", "vertexBatch"
})
public class Font extends NormalResource {

    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(Font.class);

    /**
     * Constant <code>TEST_PRINT_FONT_BMP=false</code>
     * notice that open this shall create a lot of pictures onto your disk when loading your ttf.
     * Only open it when you are debugging a new ttf file.
     */
    @Getter
    @Setter
    private static volatile boolean testPrintFontBmp = false;

    /**
     * size of each font pic.
     */
    public static final int EACH_SIZE = 1024;
    /**
     * num of characters on each font pic.
     */
    public static final int EACH_CHAR_NUM = 1024;
    /**
     * num of characters on each font pic.
     */
    public static final int PIC_NUM = ((int) (Character.MAX_VALUE) + 1) / EACH_CHAR_NUM;
    /**
     * Constant <code>BITMAP_W=MAX_SIZE</code>
     */
    public static final int BITMAP_W = EACH_SIZE;
    /**
     * Constant <code>BITMAP_H=MAX_SIZE</code>
     */
    public static final int BITMAP_H = EACH_SIZE;
    /**
     * Constant <code>SCALE=36.0f</code>
     */
    public static final float SCALE = 36.0f;

    @Getter
    private final IntArrayList fontTextures = new IntArrayList();

    @EqualsAndHashCode.Exclude
    private FontVertexBatch vertexBatch;

    @Getter
    private final List<STBTTPackedchar.Buffer> charDatas = new ArrayList<>(PIC_NUM);

    @Getter
    @Setter
    @AsFinalField
    private static Font defaultFont;

    private static Font currentFont;

    @Synchronized
    public static Font getCurrentFont() {
        return currentFont;
    }

    @Synchronized
    public static void setCurrentFont(Font currentFont) {
        Font.currentFont = currentFont;
    }

    @Getter
    @Setter
    private GameWindow gameWindow;

    @Getter
    @Setter
    private final STBTTAlignedQuad q = STBTTAlignedQuad.create();

    @Getter
    @Setter
    private final FloatBuffer xb = BufferUtils.createFloatBuffer(1);

    @Getter
    @Setter
    private final FloatBuffer yb = BufferUtils.createFloatBuffer(1);

    /**
     * !!!NOTICE!!!
     * <p>
     * This class shall never build from this constructor directly.
     * You shall always use ResourceManager.fetchResource functions to get this instance.
     *
     * @param resourceManager resource Manager
     * @param resourceJson    resource Json
     * @see ResourceManager#fetchResource(Class, ResourceInfo)
     */
    public Font(ResourceManager resourceManager, ResourceInfo<Font> resourceJson) {
        super(resourceManager, resourceJson);
    }

    /**
     * Constant <code>STRING_TTF_FILE="ttfFile"</code>
     */
    public static final String STRING_TTF_FILE = "ttfFile";

    /**
     * !!!NOTICE!!!
     * This function is used by reflection and don't delete it if you don't know about the plugin mechanism here.
     */
    @SuppressWarnings({"unused", "unchecked"})
    public static final Function<GameManager, Void> PUT_FONT_LOADER_TTF_FILE = (GameManager gameManager) -> {
        gameManager.getResourceManager().putResourceLoader(Font.class, STRING_TTF_FILE,
                (Font font) -> font.loadAsTtfFileFont(font.getResourceInfo())
        );
        return null;
    };

    private boolean loadAsTtfFileFont(ResourceInfo<Font> resourceInfo) {
        return this.packBitmap(resourceInfo.getFileObject());
    }

    /**
     * this buffer will be freed after init(),
     * so please does never use it after that.
     */
    private final List<AtlasBitmap> bitmaps = new ArrayList<>(PIC_NUM);
    @EqualsAndHashCode.Exclude
    private final int[] pageWidths = new int[PIC_NUM];
    @EqualsAndHashCode.Exclude
    private final int[] pageHeights = new int[PIC_NUM];
    private static final char NARROW_NO_BREAK_SPACE = '\u202F';
    private static final char THIN_SPACE = '\u2009';
    private static final char FIGURE_SPACE = '\u2007';
    private static final char ARABIC_INDIC_ZERO = '\u0660';
    private static final char EXTENDED_ARABIC_INDIC_ZERO = '\u06F0';
    @EqualsAndHashCode.Exclude
    private char narrowNoBreakSpaceCharacter = NARROW_NO_BREAK_SPACE;
    @EqualsAndHashCode.Exclude
    private int arabicDigitFallbacks;
    @EqualsAndHashCode.Exclude
    private float figureSpaceAdvance = Float.NaN;
    @EqualsAndHashCode.Exclude
    private final SupplementaryAtlas supplementary = new SupplementaryAtlas();
    @EqualsAndHashCode.Exclude
    private final TextMeasurement[] textMeasurements = new TextMeasurement[TEXT_MEASUREMENT_BUCKETS * 2];
    @EqualsAndHashCode.Exclude
    private final long[] recentMeasurementMisses = new long[TEXT_MEASUREMENT_BUCKETS];
    @EqualsAndHashCode.Exclude
    private final String[] recentMeasurementLabels = new String[TEXT_MEASUREMENT_BUCKETS];
    @EqualsAndHashCode.Exclude
    private volatile long atlasRevision;
    private long textureContext;
    private GLCapabilities textureCapabilities;
    private GameWindow textureWindow;

    private record AtlasBitmap(ByteBuffer pixels, int width, int height) {
        void close() {
            MemoryUtil.memFree(pixels);
        }
    }

    private record AtlasPage(AtlasBitmap bitmap, STBTTPackedchar.Buffer characters) {
        void close() {
            bitmap.close();
            characters.free();
        }
    }

    private static final int FONT_READ_BLOCK_SIZE = 8192;
    private static final int MAX_INITIAL_FONT_BUFFER_SIZE = 32 * 1024 * 1024;
    private static final int MAX_BMP_PAGE_SIZE = 4096;
    private static final int SUPPLEMENTARY_PAGE_GLYPHS = 128;
    private static final int SUPPLEMENTARY_PAGES_PER_PLANE = (Character.MAX_VALUE + 1) / SUPPLEMENTARY_PAGE_GLYPHS;
    private static final int SUPPLEMENTARY_PAGE_SIZE = 512;
    private static final long SUPPLEMENTARY_RETRY_DELAY_NANOS = TimeUnit.SECONDS.toNanos(1);

    private static final class SupplementaryPage {
        private final STBTTPackedchar.Buffer characters;
        private AtlasBitmap bitmap;
        private int texture;

        private SupplementaryPage(AtlasPage page) {
            characters = page.characters();
            bitmap = page.bitmap();
        }

        private void releaseBitmap() {
            if (bitmap != null) {
                bitmap.close();
                bitmap = null;
            }
        }
    }

    private final class SupplementaryAtlas {
        // Plane zero is stored in the BMP atlas. Allocate each remaining plane's page table on demand.
        private final SupplementaryPage[][] planes =
                new SupplementaryPage[(Character.MAX_CODE_POINT >>> Character.SIZE) + 1][];
        private final int[] missingCodePoints = new int[256];
        private FileObject source;
        private long sourceChecksum;
        private volatile boolean retryPending;
        private long retryAfterNanos;
        private boolean retryDeferred;
        private ByteBuffer data;
        private STBTTFontinfo face;

        void prepare(FileObject source, long checksum) {
            this.source = source;
            this.sourceChecksum = checksum;
        }

        private boolean loadFace() {
            if (face != null) {
                return true;
            }
            FileObject pending = source;
            if (pending == null || (retryPending
                    && (retryDeferred || supplementaryRetryTimeNanos() - retryAfterNanos < 0))) {
                return false;
            }
            ByteBuffer candidate = null;
            STBTTFontinfo candidateFace = null;
            try {
                if (retryPending) {
                    pending.refresh();
                }
                candidate = readFont(pending);
                if (checksum(candidate) != sourceChecksum) {
                    throw new IOException("Font source changed after the BMP atlas was loaded");
                }
                candidateFace = STBTTFontinfo.malloc();
                int offset = stbtt_GetFontOffsetForIndex(candidate, 0);
                if (offset < 0 || !stbtt_InitFont(candidateFace, candidate, offset)) {
                    throw new IOException("Unsupported OpenType font face");
                }
                data = candidate;
                face = candidateFace;
                account((long) data.capacity() + STBTTFontinfo.SIZEOF);
                source = null;
                if (retryPending) {
                    clearTextMeasurements();
                    atlasRevision++;
                    retryPending = false;
                }
                return true;
            } catch (IOException failure) {
                retryAfterNanos = supplementaryRetryTimeNanos() + SUPPLEMENTARY_RETRY_DELAY_NANOS;
                retryPending = true;
                LOGGER.warn("Cannot load supplementary glyphs from {}", pending, failure);
                return false;
            } finally {
                if (face == null) {
                    if (candidateFace != null) {
                        candidateFace.free();
                    }
                    MemoryUtil.memFree(candidate);
                }
            }
        }

        SupplementaryPage lookup(int pageNumber, int codePoint) {
            int planeNumber = pageNumber / SUPPLEMENTARY_PAGES_PER_PLANE;
            int pageInPlane = pageNumber % SUPPLEMENTARY_PAGES_PER_PLANE;
            SupplementaryPage[] plane = planes[planeNumber];
            SupplementaryPage page = plane == null ? null : plane[pageInPlane];
            if (page == null) {
                int missSlot = codePoint & (missingCodePoints.length - 1);
                if (missingCodePoints[missSlot] == codePoint || !loadFace()) {
                    return null;
                }
                if (stbtt_FindGlyphIndex(face, codePoint) == 0) {
                    missingCodePoints[missSlot] = codePoint;
                    return null;
                }
                AtlasPage packed = packPage(data, pageNumber, SUPPLEMENTARY_PAGE_GLYPHS, SUPPLEMENTARY_PAGE_SIZE, true);
                page = new SupplementaryPage(packed);
                if (plane == null) {
                    plane = new SupplementaryPage[SUPPLEMENTARY_PAGES_PER_PLANE];
                    planes[planeNumber] = plane;
                }
                plane[pageInPlane] = page;
                account((long) SUPPLEMENTARY_PAGE_SIZE * SUPPLEMENTARY_PAGE_SIZE
                        + SUPPLEMENTARY_PAGE_GLYPHS * STBTTPackedchar.SIZEOF);
            }
            // Packed rectangles have a one-pixel guard. Skipped and unplaced entries remain zeroed.
            return page.characters.get(codePoint % SUPPLEMENTARY_PAGE_GLYPHS).x0() == 0 ? null : page;
        }

        int texture(int pageNumber) {
            SupplementaryPage[] plane = planes[pageNumber / SUPPLEMENTARY_PAGES_PER_PLANE];
            SupplementaryPage page = plane[pageNumber % SUPPLEMENTARY_PAGES_PER_PLANE];
            if (page.texture == 0) {
                requireTextureContext(glfwGetCurrentContext(), GL.getCapabilities());
                page.texture = uploadTextures(List.of(page.bitmap), textureCapabilities)[0];
                page.releaseBitmap();
            }
            return page.texture;
        }

        void close(boolean deleteTextures) {
            for (SupplementaryPage[] plane : planes) {
                if (plane == null) {
                    continue;
                }
                for (SupplementaryPage page : plane) {
                    if (page == null) {
                        continue;
                    }
                    if (deleteTextures && page.texture != 0) {
                        glDeleteTextures(page.texture);
                    }
                    page.releaseBitmap();
                    page.characters.free();
                }
            }
            Arrays.fill(planes, null);
            Arrays.fill(missingCodePoints, 0);
            if (face != null) {
                face.free();
                face = null;
            }
            MemoryUtil.memFree(data);
            data = null;
            source = null;
            retryPending = false;
        }

        private void account(long bytes) {
            setMemorySize(getMemorySize() + bytes);
            getResourceManager().load(Font.this);
        }
    }

    private static long checksum(ByteBuffer data) {
        CRC32 crc = new CRC32();
        crc.update(data.duplicate());
        return crc.getValue();
    }

    /**
     * <p>loadBitmap.</p>
     *
     * @param fileObject fileObject
     * @return a boolean.
     */
    public synchronized boolean loadBitmap(FileObject fileObject) {
        if (!packBitmap(fileObject)) {
            return false;
        }
        getResourceManager().load(this);
        return true;
    }

    private boolean packBitmap(FileObject fileObject) {
        if (Thread.currentThread().isInterrupted()) {
            return false;
        }
        AtlasPage[] staged = new AtlasPage[PIC_NUM];
        ByteBuffer ttf = null;
        boolean published = false;
        try {
            ttf = readFont(fileObject);
            char narrowNoBreakSpace = NARROW_NO_BREAK_SPACE;
            int digitFallbacks;
            boolean bmpOnly;
            boolean needsFigureSpaceFallback;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                int face = stbtt_GetFontOffsetForIndex(ttf, 0);
                STBTTFontinfo info = STBTTFontinfo.calloc(stack);
                if (face < 0 || !stbtt_InitFont(info, ttf, face)) {
                    throw new IOException("Unsupported OpenType font face");
                }
                if (stbtt_FindGlyphIndex(info, NARROW_NO_BREAK_SPACE) == 0) {
                    narrowNoBreakSpace = stbtt_FindGlyphIndex(info, THIN_SPACE) != 0 ? THIN_SPACE : ' ';
                }
                digitFallbacks = findArabicDigitFallbacks(info);
                bmpOnly = hasOnlyBmpCmap(ttf, face);
                needsFigureSpaceFallback = stbtt_FindGlyphIndex(info, FIGURE_SPACE) == 0
                        && stbtt_FindGlyphIndex(info, '0') != 0;
            }
            packPages(ttf, staged);
            long sourceChecksum = bmpOnly ? 0 : checksum(ttf);
            forceClose();
            supplementary.prepare(bmpOnly ? null : fileObject, sourceChecksum);
            narrowNoBreakSpaceCharacter = narrowNoBreakSpace;
            arabicDigitFallbacks = digitFallbacks;
            if (needsFigureSpaceFallback) {
                STBTTPackedchar.Buffer firstPage = staged[0].characters();
                if (hasBlankBounds(firstPage.get(' '))) {
                    figureSpaceAdvance = firstPage.get('0').xadvance();
                }
            }
            long bytes = 0;
            for (int i = 0; i < staged.length; i++) {
                AtlasPage page = staged[i];
                AtlasBitmap bitmap = page.bitmap();
                bitmaps.add(bitmap);
                charDatas.add(page.characters());
                pageWidths[i] = bitmap.width();
                pageHeights[i] = bitmap.height();
                bytes += bitmap.pixels().capacity() + (long) EACH_CHAR_NUM * STBTTPackedchar.SIZEOF;
            }
            setMemorySize(bytes);
            atlasRevision++;
            published = true;
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (IOException | ExecutionException | RuntimeException failure) {
            LOGGER.warn("Cannot pack font atlas from {}", fileObject, failure);
            return false;
        } finally {
            MemoryUtil.memFree(ttf);
            if (!published) {
                for (AtlasPage page : staged) {
                    if (page != null) {
                        page.close();
                    }
                }
            }
        }
    }

    private static int findArabicDigitFallbacks(STBTTFontinfo info) {
        int fallback = 0;
        for (int digit = 0; digit < 10; digit++) {
            if (stbtt_FindGlyphIndex(info, '0' + digit) == 0) {
                continue;
            }
            if (stbtt_FindGlyphIndex(info, ARABIC_INDIC_ZERO + digit) == 0) {
                fallback |= 1 << digit;
            }
            if (stbtt_FindGlyphIndex(info, EXTENDED_ARABIC_INDIC_ZERO + digit) == 0) {
                fallback |= 1 << (digit + 10);
            }
        }
        return fallback;
    }

    private static ByteBuffer readFont(FileObject fileObject) throws IOException {
        if (fileObject == null) {
            throw new IOException("Missing font file");
        }
        FileContent content = fileObject.getContent();
        ByteBuffer font = MemoryUtil.memAlloc(initialFontBufferSize(content));
        boolean complete = false;
        try {
            try (InputStream input = VfsInputStreams.open(content, fileObject.getFileSystem())) {
                byte[] block = new byte[FONT_READ_BLOCK_SIZE];
                int read;
                while ((read = input.read(block)) != -1) {
                    if (read > font.remaining()) {
                        long needed = (long) font.position() + read;
                        if (needed > Integer.MAX_VALUE) {
                            throw new IOException("Font exceeds the maximum buffer size");
                        }
                        long grown = Math.max(needed, 2L * font.capacity());
                        font = MemoryUtil.memRealloc(font, (int) Math.min(grown, Integer.MAX_VALUE));
                    }
                    font.put(block, 0, read);
                }
            }
            font.flip();
            if (!hasFontDirectory(font.duplicate().order(ByteOrder.BIG_ENDIAN))) {
                throw new IOException("Missing or incomplete OpenType font directory");
            }
            if (font.remaining() != font.capacity()) {
                font = MemoryUtil.memRealloc(font, font.remaining());
            }
            complete = true;
            return font;
        } finally {
            if (!complete) {
                MemoryUtil.memFree(font);
            }
        }
    }

    private static int initialFontBufferSize(FileContent content) {
        try {
            long size = content.getSize();
            if (size > 0 && size <= MAX_INITIAL_FONT_BUFFER_SIZE) {
                return (int) size;
            }
        } catch (FileSystemException unavailable) {
            // Some providers can open a stream without reporting its size.
        }
        return FONT_READ_BLOCK_SIZE;
    }

    // STB reads font tables through a native pointer. Check the first face's directory before handing it over.
    private static boolean hasFontDirectory(ByteBuffer font) {
        if (font.limit() < 12) {
            return false;
        }
        int face = 0;
        if (font.getInt(0) == 0x74746366) { // ttcf
            int version = font.getInt(4);
            if (font.limit() < 16 || font.getInt(8) <= 0 || (version != 0x10000 && version != 0x20000)) {
                return false;
            }
            face = font.getInt(12);
        }
        if (face < 0 || face > font.limit() - 12) {
            return false;
        }
        int signature = font.getInt(face);
        if (signature != 0x00010000 && signature != 0x4f54544f // OpenType/CFF OTTO
                && signature != 0x74727565 && signature != 0x31000000) { // true, old TrueType
            return false;
        }
        int tables = Short.toUnsignedInt(font.getShort(face + 4));
        int directory = face + 12;
        if (tables == 0 || tables > (font.limit() - directory) / 16) {
            return false;
        }
        for (int record = directory; record < directory + 16 * tables; record += 16) {
            long offset = Integer.toUnsignedLong(font.getInt(record + 8));
            long length = Integer.toUnsignedLong(font.getInt(record + 12));
            if (offset + length > font.limit()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasOnlyBmpCmap(ByteBuffer data, int face) {
        ByteBuffer font = data.duplicate().order(ByteOrder.BIG_ENDIAN);
        int tables = Short.toUnsignedInt(font.getShort(face + 4));
        int directory = face + 12;
        for (int record = directory; record < directory + tables * 16; record += 16) {
            if (font.getInt(record) == 0x636d6170) { // cmap
                // readFont already validated these table bounds.
                ByteBuffer cmap = font.slice(font.getInt(record + 8), font.getInt(record + 12));
                return hasOnlyBmpSubtables(cmap.order(ByteOrder.BIG_ENDIAN));
            }
        }
        return false;
    }

    private static boolean hasOnlyBmpSubtables(ByteBuffer cmap) {
        if (cmap.limit() < 4 || cmap.getShort(0) != 0) {
            return false;
        }
        int count = Short.toUnsignedInt(cmap.getShort(2));
        int recordsEnd = 4 + count * 8;
        if (count == 0 || recordsEnd > cmap.limit()) {
            return false;
        }
        for (int record = 4; record < recordsEnd; record += 8) {
            int offset = cmap.getInt(record + 4);
            if (offset < recordsEnd || offset > cmap.limit() - 4) {
                return false;
            }
            int format = Short.toUnsignedInt(cmap.getShort(offset));
            int length = Short.toUnsignedInt(cmap.getShort(offset + 2));
            // STB reads only byte codes in format 0 and rejects supplementary code points in format 4.
            if ((format != 0 && format != 4) || length < (format == 0 ? 262 : 24)
                    || length > cmap.limit() - offset) {
                return false;
            }
        }
        return true;
    }

    private static void packPages(ByteBuffer ttf, AtlasPage[] staged) throws InterruptedException, ExecutionException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Interrupted before packing font atlas pages");
        }
        int workers = Math.min(PIC_NUM, Math.min(8, Runtime.getRuntime().availableProcessors()));
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        try {
            List<Callable<Void>> tasks = new ArrayList<>(PIC_NUM);
            for (int page = 0; page < PIC_NUM; page++) {
                int index = page;
                tasks.add(() -> {
                    staged[index] = packPage(ttf, index, EACH_CHAR_NUM, BITMAP_W, false);
                    return null;
                });
            }
            for (Future<Void> task : executor.invokeAll(tasks)) {
                task.get();
            }
        } finally {
            executor.shutdown();
            // Cancellation interrupts workers, but native packing can keep reading ttf until the call returns.
            boolean interrupted = false;
            while (!executor.isTerminated()) {
                try {
                    executor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
                } catch (InterruptedException failure) {
                    interrupted = true;
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Interrupted while waiting for font atlas packers");
        }
    }

    private static AtlasPage packPage(ByteBuffer ttf, int page, int glyphCount, int size, boolean skipMissing) {
        int limit = skipMissing ? size : MAX_BMP_PAGE_SIZE;
        for (int width = size; width <= limit; width *= 2) {
            AtlasPage packed = packPageAtSize(ttf, page, glyphCount, width, skipMissing);
            if (packed != null) {
                return packed;
            }
        }
        throw new IllegalStateException("Font glyphs exceed the maximum atlas size on page " + page);
    }

    private static AtlasPage packPageAtSize(ByteBuffer ttf, int page, int glyphCount, int size, boolean skipMissing) {
        ByteBuffer bitmap = null;
        STBTTPackedchar.Buffer characters = null;
        boolean complete = false;
        try (STBTTPackContext context = STBTTPackContext.malloc()) {
            bitmap = MemoryUtil.memAlloc(size * size);
            characters = STBTTPackedchar.calloc(glyphCount);
            if (!stbtt_PackBegin(context, bitmap, size, size, 0, 1, 0)) {
                throw new IllegalStateException("Cannot begin packing font atlas page " + page);
            }
            try {
                stbtt_PackSetOversampling(context, 1, 1);
                stbtt_PackSetSkipMissingCodepoints(context, skipMissing);
                boolean packed = stbtt_PackFontRange(context, ttf, 0, SCALE, page * glyphCount, characters);
                // STB reports false for missing code points when packing a sparse supplementary page.
                if (!packed && !skipMissing) {
                    return null;
                }
            } finally {
                stbtt_PackEnd(context);
            }
            int height = size;
            if (!skipMissing) {
                // Keep a blank row for the texture filter and discard the unused tail.
                height = 1;
                for (int i = 0; i < glyphCount; i++) {
                    height = Math.max(height, characters.get(i).y1() + 1);
                }
                if (height < size) {
                    bitmap = MemoryUtil.memRealloc(bitmap, size * height);
                }
            }
            if (testPrintFontBmp) {
                stbi_write_bmp("font_texture" + page + ".bmp", size, height, 1, bitmap);
            }
            AtlasPage result = new AtlasPage(new AtlasBitmap(bitmap, size, height), characters);
            complete = true;
            return result;
        } finally {
            if (!complete) {
                MemoryUtil.memFree(bitmap);
                if (characters != null) {
                    characters.free();
                }
            }
        }
    }


    /**
     * <p>init.</p>
     *
     * @param gameWindow gameWindow
     */
    @MainThreadOnly
    public synchronized void init(GameWindow gameWindow) {
        long context = glfwGetCurrentContext();
        if (gameWindow == null || context == 0 || context != gameWindow.getWindow()) {
            throw new IllegalStateException("Font upload requires the current game window's OpenGL context");
        }
        GLCapabilities capabilities = GL.getCapabilities();
        requireAtlas();
        if (!fontTextures.isEmpty()) {
            requireTextureContext(context, capabilities);
            return;
        }

        int[] textures = uploadTextures(bitmaps, capabilities);
        for (int texture : textures) {
            fontTextures.addPrimitive(texture);
        }
        textureContext = context;
        textureCapabilities = capabilities;
        textureWindow = gameWindow;
        this.gameWindow = gameWindow;
        releaseBitmaps();
    }

    private static int[] uploadTextures(List<AtlasBitmap> images, GLCapabilities capabilities) {
        int maxTextureSize = glGetInteger(GL_MAX_TEXTURE_SIZE);
        int previousTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int unpackBuffer = capabilities.OpenGL21 ? glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING) : 0;
        int unpackAlignment = glGetInteger(GL_UNPACK_ALIGNMENT);
        int unpackRowLength = glGetInteger(GL_UNPACK_ROW_LENGTH);
        int unpackSkipRows = glGetInteger(GL_UNPACK_SKIP_ROWS);
        int unpackSkipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS);
        int[] staged = new int[images.size()];
        boolean complete = false;
        try {
            if (unpackBuffer != 0) {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            }
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            for (int page = 0; page < images.size(); page++) {
                AtlasBitmap image = images.get(page);
                int width = image.width();
                int height = image.height();
                if (width > maxTextureSize || height > maxTextureSize) {
                    throw new IllegalStateException("Font atlas page exceeds the maximum OpenGL texture dimension");
                }
                int texture = glGenTextures();
                if (texture == 0) {
                    throw new IllegalStateException("Cannot create font atlas texture " + page);
                }
                staged[page] = texture;
                glBindTexture(GL_TEXTURE_2D, texture);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_ALPHA, width, height, 0,
                        GL_ALPHA, GL_UNSIGNED_BYTE, image.pixels());
                // A fresh image has width zero, and TexImage2D defines both dimensions together.
                if (glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) != width) {
                    throw new IllegalStateException("Cannot upload font atlas texture " + page);
                }
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            }
            complete = true;
            return staged;
        } finally {
            glBindTexture(GL_TEXTURE_2D, previousTexture);
            if (!complete) {
                glDeleteTextures(staged);
            }
            glPixelStorei(GL_UNPACK_ALIGNMENT, unpackAlignment);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, unpackRowLength);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, unpackSkipRows);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, unpackSkipPixels);
            if (unpackBuffer != 0) {
                glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
            }
        }
    }

    private void requireAtlas() {
        if (!load() || charDatas.isEmpty()) {
            throw new IllegalStateException("Font atlas is not available for " + getResourceInfo());
        }
    }

    private void requireTextureContext(long context, GLCapabilities capabilities) {
        if (textureContext != context || textureCapabilities != capabilities) {
            throw new IllegalStateException("Font textures belong to a different OpenGL context");
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void bind(int sampler) {
        GameWindow window = getGameWindow();
        if (window == null) {
            window = getResourceManager().getGameManager().getGameWindow();
        }
        init(window);
        Shader.unbind();
        window.bindGlViewportToFullWindow();
        glMatrixMode(GL_PROJECTION);
        glLoadIdentity();
        glOrtho(
                0.0,
                window.getRealWindowWidth(),
                window.getRealWindowHeight(),
                0.0,
                -1.0,
                1.0
        );
        glMatrixMode(GL_MODELVIEW);
        glLoadIdentity();
    }


    /**
     * <p>drawBoxTC.</p>
     *
     * @param x0 a float.
     * @param y0 a float.
     * @param x1 a float.
     * @param y1 a float.
     * @param s0 a float.
     * @param t0 a float.
     * @param s1 a float.
     * @param t1 a float.
     */
    public static void drawBoxTC(float x0, float y0, float x1, float y1,
                                 float s0, float t0, float s1, float t1) {
        glTexCoord2f(s0, t0);
        glVertex2f(x0, y0);
        glTexCoord2f(s1, t0);
        glVertex2f(x1, y0);
        glTexCoord2f(s1, t1);
        glVertex2f(x1, y1);
        glTexCoord2f(s0, t1);
        glVertex2f(x0, y1);
    }

    /**
     * <p>drawText.</p>
     *
     * @param leftTopPosX    a float.
     * @param leftTopPosY    a float.
     * @param scaleX         a float.
     * @param scaleY         a float.
     * @param characterSpace a float.
     * @param color          a {@link org.joml.Vector4f} object.
     * @param text           a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    @SuppressWarnings("unused")
    public DrawTextStruct drawTextLeftTop(
            float leftTopPosX,
            float leftTopPosY,
            float scaleX,
            float scaleY,
            float characterSpace,
            Vector4fc color,
            String text
    ) {
        DrawTextStruct drawTextStruct = new DrawTextStruct();
        drawTextStruct.setLeftTopPosXY(leftTopPosX, leftTopPosY);
        drawTextStruct.setScaleXY(scaleX, scaleY);
        drawTextStruct.setCharacterSpace(characterSpace);
        drawTextStruct.setColor(color);
        drawTextStruct.setText(text);
        return drawTextLeftTop(drawTextStruct);
    }

    /**
     * <p>drawText.</p>
     *
     * @param drawTextStruct drawStruct.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     * @see Font#drawTextLeftTop(float, float, float, float, float, Vector4fc, String)
     */
    @SuppressWarnings("UnusedReturnValue")
    public DrawTextStruct drawTextLeftTop(DrawTextStruct drawTextStruct) {
        drawTextStruct.setFont(this);
        drawTextStruct.draw();
        return drawTextStruct;
    }

    synchronized void paintTextLeftTop(DrawTextStruct layout) {
        String text = layout.getText();
        if (getClass() == Font.class && textureCapabilities != null
                && (textureCapabilities.OpenGL30 || textureCapabilities.GL_ARB_vertex_array_object)
                && isBatchableText(text)) {
            paintBatchedText(layout, text);
        } else {
            paintImmediateText(layout, text);
        }
    }

    private void paintImmediateText(DrawTextStruct layout, String text) {
        if (text.isEmpty()) {
            return;
        }
        float left = layout.getLeftTopPosX();
        float baseline = layout.getLeftTopPosY() + layout.getHeight() * 0.8f;
        boolean checkPackedSpace = getClass() == Font.class;
        float blankSpaceAdvance = Float.NaN;
        int activePage = -1;
        boolean previousDeferred = supplementary.retryDeferred;
        supplementary.retryDeferred = true;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer penX = stack.floats(0.0f);
            FloatBuffer penY = stack.floats(0.0f);
            STBTTAlignedQuad quad = STBTTAlignedQuad.malloc(stack);
            for (int i = 0; i < text.length();) {
                int character = text.codePointAt(i);
                i += Character.charCount(character);
                if (isSkippedInSingleLine(character)) {
                    continue;
                }
                if (character == ' ') {
                    if (checkPackedSpace && !charDatas.isEmpty()) {
                        checkPackedSpace = false;
                        STBTTPackedchar space = charDatas.get(0).get(' ');
                        if (hasBlankBounds(space)) {
                            blankSpaceAdvance = space.xadvance();
                        }
                    }
                    if (Float.isFinite(blankSpaceAdvance)) {
                        penX.put(0, penX.get(0) + blankSpaceAdvance - layout.getCharacterSpace());
                        continue;
                    }
                }
                int page = writeGlyphQuad(character, penX, penY, quad);
                penX.put(0, penX.get(0) - layout.getCharacterSpace());
                if (quad.x0() == quad.x1() || quad.y0() == quad.y1()) {
                    continue;
                }
                if (page != activePage) {
                    if (activePage >= 0) {
                        glEnd();
                        activePage = -1;
                    } else {
                        bind();
                        glEnable(GL_TEXTURE_2D);
                        Vector4fc color = layout.getColor();
                        if (color != null) {
                            glColor4f(color.x(), color.y(), color.z(), color.w());
                        }
                    }
                    glBindTexture(GL_TEXTURE_2D, atlasTexture(page));
                    glBegin(GL_QUADS);
                    activePage = page;
                }
                drawBoxTC(
                        left + quad.x0() * layout.getScaleX(), baseline + quad.y0() * layout.getScaleY(),
                        left + quad.x1() * layout.getScaleX(), baseline + quad.y1() * layout.getScaleY(),
                        quad.s0(), quad.t0(), quad.s1(), quad.t1());
            }
        } finally {
            supplementary.retryDeferred = previousDeferred;
            if (activePage >= 0) {
                glEnd();
            }
        }
    }

    private void paintBatchedText(DrawTextStruct layout, String text) {
        FontVertexBatch batch = vertexBatch;
        if (batch != null) {
            batch.penX.put(0, 0.0f);
            batch.penY.put(0, 0.0f);
            paintBatchedText(layout, text, batch.penX, batch.penY, batch.quad);
        } else {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                paintBatchedText(layout, text, stack.floats(0.0f), stack.floats(0.0f), STBTTAlignedQuad.malloc(stack));
            }
        }
    }

    private void paintBatchedText(DrawTextStruct layout, String text, FloatBuffer penX, FloatBuffer penY,
                                  STBTTAlignedQuad quad) {
        int length = text.length();
        float left = layout.getLeftTopPosX();
        float baseline = layout.getLeftTopPosY() + layout.getHeight() * 0.8f;
        boolean checkPackedSpace = true;
        float blankSpaceAdvance = Float.NaN;
        FontVertexBatch batch = null;
        for (int i = 0; i < length; i++) {
            char character = text.charAt(i);
            if (isSkippedInSingleLine(character)) {
                continue;
            }
            if (character == ' ') {
                if (checkPackedSpace) {
                    checkPackedSpace = false;
                    STBTTPackedchar space = charDatas.get(0).get(' ');
                    if (hasBlankBounds(space)) {
                        blankSpaceAdvance = space.xadvance();
                    }
                }
                if (Float.isFinite(blankSpaceAdvance)) {
                    penX.put(0, penX.get(0) + blankSpaceAdvance - layout.getCharacterSpace());
                    continue;
                }
            }
            int page = writeGlyphQuad(character, penX, penY, quad);
            penX.put(0, penX.get(0) - layout.getCharacterSpace());
            if (quad.x0() == quad.x1() || quad.y0() == quad.y1()) {
                continue;
            }
            if (batch == null) {
                bind();
                glEnable(GL_TEXTURE_2D);
                Vector4fc color = layout.getColor();
                if (color != null) {
                    glColor4f(color.x(), color.y(), color.z(), color.w());
                }
                if (vertexBatch == null) {
                    vertexBatch = new FontVertexBatch(length);
                }
                batch = vertexBatch;
                batch.reset(length);
            }
            batch.add(page,
                    left + quad.x0() * layout.getScaleX(), baseline + quad.y0() * layout.getScaleY(),
                    left + quad.x1() * layout.getScaleX(), baseline + quad.y1() * layout.getScaleY(),
                    quad.s0(), quad.t0(), quad.s1(), quad.t1());
        }
        if (batch != null) {
            batch.draw(this);
        }
    }

    private static boolean isBatchableText(String text) {
        int length = text.length();
        if (length < 128 || length > FontVertexBatch.MAX_GLYPHS) {
            return false;
        }
        // Estimating the atlas runs avoids uploading text that switches pages almost every glyph.
        int remainingRuns = length / 4;
        int previousPage = -1;
        for (int i = 0; i < length; i++) {
            char character = text.charAt(i);
            if (Character.isSurrogate(character)) {
                return false;
            }
            int page = character / EACH_CHAR_NUM;
            if (page != previousPage) {
                if (--remainingRuns < 0) {
                    return false;
                }
                previousPage = page;
            }
        }
        return true;
    }

    private static boolean isSkippedInSingleLine(int codePoint) {
        // Soft hyphens mark optional breaks, so they stay invisible in a single-line layout.
        return codePoint < ' ' || codePoint == '\u00AD' || codePoint == '\u200B' || isVariationSelector(codePoint);
    }

    private static boolean hasBlankBounds(STBTTPackedchar glyph) {
        return glyph.xoff() == glyph.xoff2() || glyph.yoff() == glyph.yoff2();
    }

    /**
     * Returns whether the code point has Unicode's Variation_Selector property.
     *
     * @param codePoint the Unicode code point
     * @return whether the character selects a variant of a preceding base glyph
     */
    public static boolean isVariationSelector(int codePoint) {
        if (codePoint < 0x180B) {
            return false;
        }
        if (codePoint <= 0x180F) {
            return codePoint != 0x180E;
        }
        return (codePoint >= 0xFE00 && codePoint <= 0xFE0F)
                || (codePoint >= 0xE0100 && codePoint <= 0xE01EF);
    }

    /**
     * Advances the pen by one code point, writes its atlas coordinates and returns the atlas page.
     * Unsupported supplementary code points and isolated UTF-16 surrogates use one replacement glyph.
     * This method uses CPU font data and can be called before binding a window.
     */
    public synchronized int writeGlyphQuad(int codePoint, FloatBuffer penX, FloatBuffer penY, STBTTAlignedQuad quad) {
        if (charDatas.isEmpty()) {
            requireAtlas();
        }
        if (Character.isSupplementaryCodePoint(codePoint)) {
            int pageNumber = codePoint / SUPPLEMENTARY_PAGE_GLYPHS;
            SupplementaryPage page = supplementary.lookup(pageNumber, codePoint);
            if (page != null) {
                writePackedQuad(page.characters, SUPPLEMENTARY_PAGE_SIZE, SUPPLEMENTARY_PAGE_SIZE,
                        codePoint % SUPPLEMENTARY_PAGE_GLYPHS, penX, penY, quad);
                return pageNumber;
            }
        }
        char character = codePoint >= 0 && codePoint <= Character.MAX_VALUE && !Character.isSurrogate((char) codePoint)
                ? (char) codePoint : '\uFFFD';
        if (character == FIGURE_SPACE && Float.isFinite(figureSpaceAdvance)) {
            int index = penX.position();
            float figureEnd = penX.get(index) + figureSpaceAdvance;
            getPackedQuad(' ', penX, penY, quad);
            penX.put(index, figureEnd);
            return ' ' / EACH_CHAR_NUM;
        }
        if (character == NARROW_NO_BREAK_SPACE) {
            character = narrowNoBreakSpaceCharacter;
        } else if (character >= ARABIC_INDIC_ZERO && character <= EXTENDED_ARABIC_INDIC_ZERO + 9) {
            character = fallbackArabicDigit(character);
        }
        getPackedQuad(character, penX, penY, quad);
        return character / EACH_CHAR_NUM;
    }

    private char fallbackArabicDigit(char character) {
        int digit = Character.digit(character, 10);
        if (digit < 0) {
            return character;
        }
        int slot = character < EXTENDED_ARABIC_INDIC_ZERO ? digit : digit + 10;
        return (arabicDigitFallbacks & (1 << slot)) == 0 ? character : (char) ('0' + digit);
    }

    /**
     * Returns the selected page's texture. Bind the font first and keep this call outside a drawing batch
     * so that supplementary pages can be uploaded lazily.
     */
    public synchronized int atlasTexture(int page) {
        return page < PIC_NUM ? fontTextures.getPrimitive(page) : supplementary.texture(page);
    }

    private void getPackedQuad(char character, FloatBuffer penX, FloatBuffer penY, STBTTAlignedQuad quad) {
        int page = character / EACH_CHAR_NUM;
        writePackedQuad(charDatas.get(page), pageWidths[page], pageHeights[page],
                character % EACH_CHAR_NUM, penX, penY, quad);
    }

    // The unrounded packed-quad calculation from stb_truetype, using the existing STB structures.
    private static void writePackedQuad(STBTTPackedchar.Buffer packed, int width, int height, int index,
                                        FloatBuffer penX, FloatBuffer penY, STBTTAlignedQuad quad) {
        STBTTPackedchar glyph = packed.get(packed.position() + index);
        int position = penX.position();
        float x = penX.get(position);
        float y = penY.get(penY.position());
        float uScale = 1f / width;
        float vScale = 1f / height;
        long address = quad.address();
        MemoryUtil.memPutFloat(address + STBTTAlignedQuad.X0, x + glyph.xoff());
        MemoryUtil.memPutFloat(address + STBTTAlignedQuad.Y0, y + glyph.yoff());
        MemoryUtil.memPutFloat(address + STBTTAlignedQuad.X1, x + glyph.xoff2());
        MemoryUtil.memPutFloat(address + STBTTAlignedQuad.Y1, y + glyph.yoff2());
        MemoryUtil.memPutFloat(address + STBTTAlignedQuad.S0, Short.toUnsignedInt(glyph.x0()) * uScale);
        MemoryUtil.memPutFloat(address + STBTTAlignedQuad.T0, Short.toUnsignedInt(glyph.y0()) * vScale);
        MemoryUtil.memPutFloat(address + STBTTAlignedQuad.S1, Short.toUnsignedInt(glyph.x1()) * uScale);
        MemoryUtil.memPutFloat(address + STBTTAlignedQuad.T1, Short.toUnsignedInt(glyph.y1()) * vScale);
        penX.put(position, x + glyph.xadvance());
    }

    long atlasRevision() {
        return atlasRevision;
    }

    long supplementaryRetryTimeNanos() {
        return System.nanoTime();
    }

    void retrySupplementaryIfDue() {
        if (supplementary.retryPending) {
            synchronized (this) {
                if (supplementary.retryPending) {
                    supplementary.loadFace();
                }
            }
        }
    }

    /** The dimensions of a single line in font atlas units at scale 1. */
    public record TextMetrics(float width, float height) {
    }

    private static final int SHORT_TEXT_MEASUREMENT_BUCKETS = 64;
    private static final int LONG_TEXT_MEASUREMENT_BUCKETS = 4;
    private static final int TEXT_MEASUREMENT_BUCKETS = SHORT_TEXT_MEASUREMENT_BUCKETS + LONG_TEXT_MEASUREMENT_BUCKETS;
    private static final int MAX_SHORT_TEXT_LENGTH = 256;
    private static final int MAX_CACHED_TEXT_LENGTH = 4096;

    private record TextMeasurement(String text, int spacingBits, TextMetrics metrics) {
        boolean matches(String label, int spacing) {
            return spacingBits == spacing && text.equals(label);
        }
    }

    /** Measures one line without preparing a game window or binding textures. */
    public synchronized TextMetrics measureText(String text, float characterSpace) {
        if (!Float.isFinite(characterSpace)) {
            throw new IllegalArgumentException("Character spacing must be finite");
        }
        requireAtlas();
        retrySupplementaryIfDue();
        int length = text.length();
        if (length > MAX_CACHED_TEXT_LENGTH) {
            return measureLine(text, characterSpace);
        }
        int spacingBits = Float.floatToIntBits(characterSpace);
        int hash = 31 * text.hashCode() + spacingBits;
        int mixedHash = hash ^ (hash >>> 16);
        boolean shortText = length <= MAX_SHORT_TEXT_LENGTH;
        int bucket = shortText
                ? mixedHash & (SHORT_TEXT_MEASUREMENT_BUCKETS - 1)
                : SHORT_TEXT_MEASUREMENT_BUCKETS + (mixedHash & (LONG_TEXT_MEASUREMENT_BUCKETS - 1));
        int first = bucket * 2;
        TextMeasurement newest = textMeasurements[first];
        if (newest != null && newest.matches(text, spacingBits)) {
            return newest.metrics();
        }

        TextMeasurement other = textMeasurements[first + 1];
        if (other == null || !other.matches(text, spacingBits)) {
            TextMetrics measured = measureLine(text, characterSpace);
            // Long lines can fill empty slots immediately. Replacing an entry requires a repeat.
            long fingerprint = Integer.toUnsignedLong(hash) + 1;
            boolean needsRepeat = shortText || (newest != null && other != null);
            if (needsRepeat && (recentMeasurementMisses[bucket] != fingerprint
                    || !text.equals(recentMeasurementLabels[bucket]))) {
                recentMeasurementMisses[bucket] = fingerprint;
                recentMeasurementLabels[bucket] = text;
                return measured;
            }
            recentMeasurementLabels[bucket] = null;
            other = new TextMeasurement(text, spacingBits, measured);
        }
        textMeasurements[first + 1] = newest;
        textMeasurements[first] = other;
        return other.metrics();
    }

    private TextMetrics measureLine(String text, float characterSpace) {
        float top = Float.POSITIVE_INFINITY;
        float bottom = Float.NEGATIVE_INFINITY;
        float right = 0.0f;
        boolean adjustSpacing = Float.floatToRawIntBits(characterSpace) != 0;
        boolean previousDeferred = supplementary.retryDeferred;
        supplementary.retryDeferred = true;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer penX = stack.floats(0.0f);
            FloatBuffer penY = stack.floats(0.0f);
            STBTTAlignedQuad quad = STBTTAlignedQuad.malloc(stack);
            for (int i = 0; i < text.length();) {
                int character = text.codePointAt(i);
                i += Character.charCount(character);
                if (isSkippedInSingleLine(character)) {
                    continue;
                }
                writeGlyphQuad(character, penX, penY, quad);
                float glyphRight = Character.isSpaceChar(character) ? penX.get(0) : quad.x1();
                right = Math.max(right, glyphRight);
                float glyphTop = quad.y0();
                float glyphBottom = quad.y1();
                if (glyphBottom > glyphTop) {
                    top = Math.min(top, glyphTop);
                    bottom = Math.max(bottom, glyphBottom);
                }
                if (adjustSpacing) {
                    penX.put(0, penX.get(0) - characterSpace);
                }
            }
        } finally {
            supplementary.retryDeferred = previousDeferred;
        }
        float height = bottom - top;
        return new TextMetrics(right, height > 0.0f ? height : getMaxCharHeight());
    }

    /**
     * <p>drawTextFillAreaLeftTop.</p>
     *
     * @param leftTopPosX    a float.
     * @param leftTopPosY    a float.
     * @param width          a float.
     * @param height         a float.
     * @param characterSpace a float.
     * @param color          a {@link org.joml.Vector4f} object.
     * @param text           a {@link java.lang.String} object.
     * @return a {@link com.xenoamess.cyan_potion.base.visual.DrawTextStruct} object.
     */
    @SuppressWarnings("unused")
    public DrawTextStruct drawTextFillAreaLeftTop(
            float leftTopPosX,
            float leftTopPosY,
            float width,
            float height,
            float characterSpace,
            Vector4fc color,
            String text
    ) {
        DrawTextStruct drawTextStruct = new DrawTextStruct();
        drawTextStruct.setLeftTopPosXY(leftTopPosX, leftTopPosY);
        drawTextStruct.setWidthHeight(width, height);
        drawTextStruct.setCharacterSpace(characterSpace);
        drawTextStruct.setColor(color);
        drawTextStruct.setText(text);
        return drawTextLeftTop(drawTextStruct);
    }

    private float maxCharHeight = Float.NaN;

    @SuppressWarnings("SpellCheckingInspection")
    static final String ALL_CHARACTERS =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";

    /**
     * <p>Getter for the field <code>maxCharHeight</code>.</p>
     *
     * @return a float.
     */
    public synchronized float getMaxCharHeight() {
        requireAtlas();
        if (Float.isNaN(maxCharHeight)) {
            float minY = Float.POSITIVE_INFINITY;
            float maxY = 0.0f;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                FloatBuffer penX = stack.floats(0.0f);
                FloatBuffer penY = stack.floats(0.0f);
                STBTTAlignedQuad quad = STBTTAlignedQuad.malloc(stack);
                for (int i = 0; i < ALL_CHARACTERS.length(); i++) {
                    getPackedQuad(ALL_CHARACTERS.charAt(i), penX, penY, quad);
                    minY = Math.min(minY, quad.y0());
                    maxY = Math.max(maxY, quad.y1());
                }
            }
            float height = maxY - minY;
            maxCharHeight = Float.isFinite(height) && height > 0.0f ? height : SCALE;
        }
        return maxCharHeight;
    }

    /**
     * <p>getScale.</p>
     *
     * @param height a float.
     * @return a float.
     */
    public float getScale(float height) {
        return height / getMaxCharHeight();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void forceClose() {
        boolean deleteTextures = textureContext != 0 && textureWindow.getWindow() == textureContext;
        if (deleteTextures) {
            requireTextureContext(glfwGetCurrentContext(), GL.getCapabilities());
            IntIterator textures = fontTextures.iterator();
            while (textures.hasNext()) {
                glDeleteTextures(textures.nextPrimitive());
            }
        }
        fontTextures.clear();
        if (vertexBatch != null) {
            vertexBatch.close(deleteTextures);
            vertexBatch = null;
        }
        supplementary.close(deleteTextures);
        textureContext = 0;
        textureCapabilities = null;
        textureWindow = null;
        releaseBitmaps();
        if (!charDatas.isEmpty()) {
            for (STBTTPackedchar.Buffer characters : charDatas) {
                characters.free();
            }
            charDatas.clear();
            atlasRevision++;
        }
        clearTextMeasurements();
        maxCharHeight = Float.NaN;
        narrowNoBreakSpaceCharacter = NARROW_NO_BREAK_SPACE;
        arabicDigitFallbacks = 0;
        figureSpaceAdvance = Float.NaN;
        setMemorySize(0);
    }

    private void clearTextMeasurements() {
        Arrays.fill(textMeasurements, null);
        Arrays.fill(recentMeasurementMisses, 0);
        Arrays.fill(recentMeasurementLabels, null);
    }

    private void releaseBitmaps() {
        for (AtlasBitmap bitmap : bitmaps) {
            bitmap.close();
        }
        bitmaps.clear();
    }

    /**
     * <p>Setter for the field <code>defaultFont</code>.</p>
     *
     * @param defaultFont defaultFont
     */
    public static void setDefaultFont(Font defaultFont) {
        asFinalFieldSet(Font.class, "defaultFont", defaultFont);
    }
}
