package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import org.apache.commons.vfs2.FileContent;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.impl.DecoratedFileObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.stb.STBTTAlignedQuad;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DrawTextStructTest {
    private static final float TOLERANCE = 0.001f;
    private static final String MIXED_TEXT = "H\u4E2DH";

    private GameManager manager;
    private Font font;

    @BeforeAll
    void loadFontWithoutWindow() {
        manager = new GameManager();
        Font.PUT_FONT_LOADER_TTF_FILE.apply(manager);
        font = fixtureFont(manager);
        assertTrue(font.load());
    }

    @AfterAll
    void closeFont() {
        if (font != null) {
            font.close();
        }
    }

    @Test
    void variationSelectorsDoNotAddGlyphMetricsOrCharacterSpacing() {
        for (String variant : List.of("\u2665\uFE0F", "\u845B\uDB40\uDD00", "\u1820\u180B", "\u1820\u180F")) {
            String base = variant.substring(0, variant.offsetByCodePoints(0, 1));
            for (float spacing : new float[]{0, -3}) {
                assertEquals(font.measureText(base + "H", spacing), font.measureText(variant + "H", spacing),
                        () -> "variant U+" + Integer.toHexString(variant.codePointAt(base.length())));
            }
        }
    }

    @Test
    void zeroWidthSpacesDoNotAddGlyphMetricsOrCharacterSpacing() {
        String plain = "H\uD842\uDFB7 H";
        String marked = "\u200BH\u200B\u200B\uD842\uDFB7 H\u200B";

        for (float spacing : new float[]{0, -3, 3}) {
            assertEquals(font.measureText(plain, spacing), font.measureText(marked, spacing));
        }
        assertTrue(font.measureText(plain, 0).width() > font.measureText("H\uD842\uDFB7H", 0).width());
    }

    @Test
    void drawsZeroWidthSpaceLabelsWithoutStartingGraphics() {
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(320, 180);
        window.setRealWindowSize(320, 180);
        String text = "\u200B\u200B";

        DrawTextStruct blank = window.drawTextCenter(font, 80, 45, 24, -3, Colors.WHITE, text);
        DrawTextStruct spaced = window.drawTextCenter(font, 80, 45, 24, -3, Colors.WHITE, " ");

        assertEquals(text, blank.getText());
        assertEquals(0, blank.getWidth(), TOLERANCE);
        assertEquals(80, blank.getLeftTopPosX(), TOLERANCE);
        assertEquals(45, blank.getCenterPosY(), TOLERANCE);
        assertEquals(24, blank.getHeight(), TOLERANCE);
        assertTrue(spaced.getWidth() > 0);
        assertTrue(font.getFontTextures().isEmpty());
    }

    @Test
    void singleLineMetricsSkipTheSoftHyphenAndKeepTheVisibleHyphen() {
        for (float spacing : new float[]{0, -3, 3}) {
            Font.TextMetrics plain = font.measureText("Autobahn", spacing);
            assertEquals(plain, font.measureText("Auto\u00ADbahn", spacing));
            assertTrue(font.measureText("Auto\u2010bahn", spacing).width() > plain.width());
        }
    }

    @Test
    void drawsASoftHyphenOnlyLabelWithoutStartingGraphics() {
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(320, 180);
        window.setRealWindowSize(320, 180);
        String text = "\u00AD";

        DrawTextStruct label = window.drawTextCenter(font, 80, 45, 24, 0, Colors.WHITE, text);

        assertEquals(text, label.getText());
        assertEquals(0, label.getWidth(), TOLERANCE);
        assertEquals(80, label.getLeftTopPosX(), TOLERANCE);
        assertEquals(45, label.getCenterPosY(), TOLERANCE);
        assertEquals(24, label.getHeight(), TOLERANCE);
        assertTrue(font.getFontTextures().isEmpty());
    }

    @Test
    void missingFigureSpaceUsesTheDigitAdvanceAndAnEmptyQuad() {
        for (float spacing : new float[]{0, -3, 3}) {
            assertEquals(font.measureText("032", spacing), font.measureText("\u200732", spacing));
        }

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var penX = stack.floats(150, 3);
            var penY = stack.floats(4, 10);
            var quad = STBTTAlignedQuad.malloc(stack);
            penX.position(1);
            penY.position(1);
            int digitPage = font.writeGlyphQuad('0', penX, penY, quad);
            float expectedX = penX.get(1);
            penX.put(1, 3);

            assertEquals(digitPage, font.writeGlyphQuad('\u2007', penX, penY, quad));
            assertEquals(expectedX, penX.get(1), TOLERANCE);
            assertEquals(150, penX.get(0), TOLERANCE);
            assertEquals(10, penY.get(1), TOLERANCE);
            assertEquals(1, penX.position());
            assertEquals(1, penY.position());
            assertEquals(quad.x0(), quad.x1(), TOLERANCE);
            assertEquals(quad.y0(), quad.y1(), TOLERANCE);
        }
    }

    @Test
    void drawsFigureSpaceWithoutUploadingATexture() {
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(320, 180);
        window.setRealWindowSize(320, 180);
        String figureSpace = "\u2007";

        DrawTextStruct layout = window.drawTextCenter(font, 80, 45, 24, 0, Colors.WHITE, figureSpace);

        assertEquals(figureSpace, layout.getText());
        assertTrue(layout.getWidth() > 0);
        assertEquals(80, layout.getCenterPosX(), TOLERANCE);
        assertEquals(45, layout.getCenterPosY(), TOLERANCE);
        assertEquals(24, layout.getHeight(), TOLERANCE);
        assertTrue(font.getFontTextures().isEmpty());
    }

    @Test
    void fallsBackToAWhitespaceGlyphForNarrowNoBreakSpace() {
        String plain = "100 %";
        String narrow = "100\u202F%";
        assertEquals(font.measureText(plain, 0), font.measureText(narrow, 0));
        assertEquals(font.measureText(plain, -3), font.measureText(narrow, -3));

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var penX = stack.floats(0);
            var penY = stack.floats(0);
            var quad = STBTTAlignedQuad.malloc(stack);
            int expectedPage = font.writeGlyphQuad(' ', penX, penY, quad);
            float expectedAdvance = penX.get(0);

            penX.put(0, 0);
            int page = font.writeGlyphQuad('\u202F', penX, penY, quad);
            assertEquals(expectedPage, page);
            assertEquals(expectedAdvance, penX.get(0), TOLERANCE);
            assertEquals(quad.x0(), quad.x1(), TOLERANCE);
            assertEquals(quad.y0(), quad.y1(), TOLERANCE);
        }
    }

    @Test
    void measuresLocalizedDateDigitsWithTheirReadableFallbacks() {
        String plain = "-11\u5E7410\u670821\u65E5";
        String arabic = "-\u0661\u0661\u5E74\u0661\u0660\u6708\u0662\u0661\u65E5";
        String persian = "-\u06F1\u06F1\u5E74\u06F1\u06F0\u6708\u06F2\u06F1\u65E5";
        for (float spacing : new float[]{0, -3}) {
            assertEquals(font.measureText(plain, spacing), font.measureText(arabic, spacing));
            assertEquals(font.measureText(plain, spacing), font.measureText(persian, spacing));
        }
    }

    @Test
    void missingArabicDigitsUseTheMatchingAsciiAtlasGlyph() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var x = stack.floats(0);
            var y = stack.floats(0);
            var expected = STBTTAlignedQuad.malloc(stack);
            var actual = STBTTAlignedQuad.malloc(stack);

            for (char zero : new char[]{'\u0660', '\u06F0'}) {
                for (int digit = 0; digit < 10; digit++) {
                    x.put(0, 0);
                    int page = font.writeGlyphQuad('0' + digit, x, y, expected);
                    float advance = x.get(0);

                    x.put(0, 0);
                    assertEquals(page, font.writeGlyphQuad(zero + digit, x, y, actual));
                    assertEquals(advance, x.get(0), TOLERANCE);
                    assertEquals(expected.s0(), actual.s0(), TOLERANCE);
                    assertEquals(expected.t0(), actual.t0(), TOLERANCE);
                    assertEquals(expected.s1(), actual.s1(), TOLERANCE);
                    assertEquals(expected.t1(), actual.t1(), TOLERANCE);
                }
            }
        }
    }

    @Test
    void laysOutBlankLabelsWithoutStartingGraphics() {
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(320, 180);
        window.setRealWindowSize(320, 180);
        String text = " \t \n";
        Font.TextMetrics expected = font.measureText(text, 0);

        DrawTextStruct blank = window.drawTextLeftTop(font, 20, 30, 24, 0, Colors.WHITE, text);

        assertTrue(expected.width() > 0, "the spaces still advance the pen");
        assertEquals(expected.width() * blank.getScaleX(), blank.getWidth(), TOLERANCE);
        assertEquals(24, blank.getHeight(), TOLERANCE);
        assertEquals(20, blank.getLeftTopPosX(), TOLERANCE);
        assertEquals(30, blank.getLeftTopPosY(), TOLERANCE);
        assertTrue(font.getFontTextures().isEmpty());
    }

    @Test
    void windowTextOverloadsUseTheHorizontalRatioForSpacing() {
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(1000, 1000);
        window.setRealWindowSize(500, 250);
        List<DrawTextStruct> painted = new ArrayList<>();
        float x = 100;
        float y = 80;
        float width = 120;
        float height = 40;
        float spacing = -8;
        try (Font recording = new Font(manager.getResourceManager(),
                ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, "window-text-layout")) {
            @Override
            public TextMetrics measureText(String text, float characterSpace) {
                return font.measureText(text, characterSpace);
            }

            @Override
            void paintTextLeftTop(DrawTextStruct prepared) {
                painted.add(prepared);
            }
        }) {
            List<DrawTextStruct> layouts = List.of(
                    window.drawTextFillAreaLeftTop(recording, x, y, width, height, spacing, null, MIXED_TEXT),
                    window.drawTextLeftTop(recording, x, y, width, height, spacing, null, MIXED_TEXT),
                    window.drawTextLeftTop(recording, x, y, height, spacing, null, MIXED_TEXT),
                    window.drawTextFillAreaCenter(recording, x, y, width, height, spacing, null, MIXED_TEXT),
                    window.drawTextCenter(recording, x, y, width, height, spacing, null, MIXED_TEXT),
                    window.drawTextCenter(recording, x, y, height, spacing, null, MIXED_TEXT));

            assertEquals(layouts, painted);
            assertEquals(List.of(-4f, -4f, -4f, -4f, -4f, -4f),
                    layouts.stream().map(DrawTextStruct::getCharacterSpace).toList());
            Font.TextMetrics natural = font.measureText(MIXED_TEXT, -4);
            for (int i = 0; i < 3; i++) {
                DrawTextStruct left = layouts.get(i);
                assertEquals(50, left.getLeftTopPosX(), TOLERANCE);
                assertEquals(20, left.getLeftTopPosY(), TOLERANCE);
                assertEquals(10, left.getHeight(), TOLERANCE);
                DrawTextStruct centered = layouts.get(i + 3);
                assertEquals(50, centered.getCenterPosX(), TOLERANCE);
                assertEquals(20, centered.getCenterPosY(), TOLERANCE);
                assertEquals(10, centered.getHeight(), TOLERANCE);

                float expectedWidth = i == 2 ? natural.width() * (10 / natural.height()) : 60;
                assertEquals(expectedWidth, left.getWidth(), TOLERANCE);
                assertEquals(expectedWidth, centered.getWidth(), TOLERANCE);
            }
        }
    }

    @Test
    void bakesExplicitScalesAndComputesCenterWithoutUploadingTextures() {
        float spacing = -3;
        Font.TextMetrics natural = font.measureText(MIXED_TEXT, spacing);
        assertTrue(Float.isFinite(natural.width()) && natural.width() > 0);
        assertTrue(Float.isFinite(natural.height()) && natural.height() > 0);
        assertTrue(natural.width() > font.measureText("HH", spacing).width());
        assertEquals(font.measureText(MIXED_TEXT, 0).width() - 2 * spacing, natural.width(), TOLERANCE);
        assertEquals(natural, font.measureText("H\t\u4E2D\nH", spacing));
        Font.TextMetrics trailingSpace = font.measureText("H\uD842\uDFB7 ", 0f);
        assertEquals(trailingSpace, font.measureText("H\uD842\uDFB7 ", -0.0f));
        assertEquals(trailingSpace.width() + 2 * spacing,
                font.measureText("H\uD842\uDFB7 ", -spacing).width(), TOLERANCE);

        DrawTextStruct layout = layout(MIXED_TEXT);
        layout.setCharacterSpace(spacing);
        layout.setScaleXY(1.5f, 0.75f);
        layout.setLeftTopPosXY(10, 20);
        layout.bake();

        assertEquals(natural.width() * 1.5f, layout.getWidth(), TOLERANCE);
        assertEquals(natural.height() * 0.75f, layout.getHeight(), TOLERANCE);
        assertEquals(10 + layout.getWidth() / 2, layout.getCenterPosX(), TOLERANCE);
        assertEquals(20 + layout.getHeight() / 2, layout.getCenterPosY(), TOLERANCE);
        assertNull(font.getGameWindow());
        assertTrue(font.getFontTextures().isEmpty());
    }

    @Test
    void measuresTheUnionOfAscenderAndDescenderInk() {
        float expectedHeight;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var penX = stack.floats(0);
            var penY = stack.floats(0);
            var quad = STBTTAlignedQuad.malloc(stack);
            font.writeGlyphQuad('T', penX, penY, quad);
            float firstTop = quad.y0();
            float firstBottom = quad.y1();
            font.writeGlyphQuad('g', penX, penY, quad);
            float actualTop = Math.min(firstTop, quad.y0());
            float actualBottom = Math.max(firstBottom, quad.y1());
            expectedHeight = actualBottom - actualTop;
            assertTrue(expectedHeight > Math.max(firstBottom - firstTop, quad.y1() - quad.y0()));
        }

        assertEquals(expectedHeight, font.measureText("Tg", 0).height(), TOLERANCE);
        DrawTextStruct layout = layout("Tg");
        layout.setLeftTopPosXY(10, 20);
        layout.setHeight(60);
        layout.bake();
        assertEquals(60 / expectedHeight, layout.getScaleY(), TOLERANCE);
    }

    @Test
    void keepsBlankGlyphsOutOfTheInkHeight() {
        float punctuation = font.measureText("'", 0).height();
        assertEquals(punctuation, font.measureText(" ' \t", 0).height(), TOLERANCE);
        assertEquals(font.getMaxCharHeight(), font.measureText(" \t\n", 0).height(), TOLERANCE);
    }

    @Test
    void reusesTextMetricsAndUpdatesResourceUseUntilTheFontCloses() {
        font.measureText(MIXED_TEXT, 0);
        Font.TextMetrics first = font.measureText(MIXED_TEXT, 0);
        assertNotEquals(first, font.measureText(MIXED_TEXT, -3));
        long frame = manager.getNowFrameIndex();
        try {
            manager.setNowFrameIndex(frame + 1);
            assertSame(first, font.measureText(new String(MIXED_TEXT), 0));
            assertEquals(frame + 1, font.getLastUsedFrameIndex());
        } finally {
            manager.setNowFrameIndex(frame);
        }

        font.close();
        Font.TextMetrics reloaded = font.measureText(MIXED_TEXT, 0);
        assertEquals(first, reloaded);
        assertNotSame(first, reloaded);
    }

    @Test
    void unrelatedLabelsWithTheSameHashDoNotEvictRecurringMeasurements() {
        String title = "Player AaAaAa";
        String status = "Player BBBBBB";
        String firstVisitor = "Player AaBBAa";
        String secondVisitor = "Player BBBBAa";
        for (String label : List.of(status, firstVisitor, secondVisitor)) {
            assertEquals(title.hashCode(), label.hashCode());
        }

        font.measureText(title, 0);
        Font.TextMetrics titleMetrics = font.measureText(title, 0);
        font.measureText(status, 0);
        Font.TextMetrics statusMetrics = font.measureText(status, 0);

        font.measureText(firstVisitor, 0);
        font.measureText(secondVisitor, 0);

        assertSame(titleMetrics, font.measureText(title, 0));
        assertSame(statusMetrics, font.measureText(status, 0));
    }

    @Test
    void retainsRecentlyUsedLabelsAndDoesNotCacheOversizedText() {
        // These labels collide, so they compete for the same two cache slots.
        String coldText = "AaAa";
        String hotText = "BBBB";
        String newText = "AaBB";
        assertEquals(coldText.hashCode(), hotText.hashCode());
        assertEquals(hotText.hashCode(), newText.hashCode());
        font.measureText(coldText, 0);
        Font.TextMetrics cold = font.measureText(coldText, 0);
        font.measureText(hotText, 0);
        Font.TextMetrics hot = font.measureText(hotText, 0);
        assertSame(cold, font.measureText(coldText, 0));
        assertSame(hot, font.measureText(hotText, 0));
        font.measureText(newText, 0);
        assertSame(cold, font.measureText(coldText, 0));
        assertSame(hot, font.measureText(hotText, 0));
        font.measureText(newText, 0);
        assertSame(hot, font.measureText(hotText, 0));
        assertNotSame(cold, font.measureText(coldText, 0));

        for (int i = 0; i < 300; i++) {
            font.measureText("changing-label-" + i, 0);
        }
        assertSame(hot, font.measureText(hotText, 0));

        String longText = "possible long notice ".repeat(210);
        Font.TextMetrics measured = font.measureText(longText, 0);
        Font.TextMetrics measuredAgain = font.measureText(longText, 0);
        assertEquals(measured, measuredAgain);
        assertNotSame(measured, measuredAgain);
    }

    @Test
    void reusesLongMeasurementsInBucketsSeparateFromShortLabels() {
        font.close();
        String shortText = "Font AaAa";
        String prefix = "\0".repeat(1024);
        String firstLong = prefix + shortText;
        String secondLong = prefix + "Font BBBB";
        assertEquals(shortText.hashCode(), firstLong.hashCode());
        assertEquals(shortText.hashCode(), secondLong.hashCode());

        font.measureText(shortText, 0);
        var shortMetrics = font.measureText(shortText, 0);
        var firstMetrics = font.measureText(firstLong, 0);
        var secondMetrics = font.measureText(secondLong, 0);
        assertSame(firstMetrics, font.measureText(new String(firstLong), 0));
        assertSame(secondMetrics, font.measureText(secondLong, 0));
        font.measureText(prefix + "Font AaBB", 0);
        font.measureText(prefix + "Font BBAa", 0);
        assertSame(firstMetrics, font.measureText(firstLong, 0));
        assertSame(secondMetrics, font.measureText(secondLong, 0));
        assertSame(shortMetrics, font.measureText(shortText, 0));
        assertNotEquals(firstMetrics, font.measureText(firstLong, -3));

        font.close();
        var reloaded = font.measureText(firstLong, 0);
        assertEquals(firstMetrics, reloaded);
        assertNotSame(firstMetrics, reloaded);
    }

    @Test
    void missingSupplementaryCodePointUsesOneReplacementGlyph() {
        assertEquals(font.measureText("\uFFFD", 0), font.measureText("\uD83D\uDE80", 0));
    }

    @Test
    void createsCpuAtlasPagesOnlyForRequestedSupportedCodePoints() {
        font.close();
        assertTrue(font.load());
        long bmpMemory = font.getMemorySize();
        int replacementPage = '\uFFFD' / Font.EACH_CHAR_NUM;
        assertEquals(replacementPage, glyphPage(0x1F680));
        long sourceMemory = font.getMemorySize();
        assertTrue(sourceMemory > bmpMemory);
        assertEquals(replacementPage, glyphPage(0x20000));
        // A miss with the same low byte cannot suppress a supported code point.
        assertEquals(replacementPage, glyphPage(0x1F6B7));
        assertEquals(replacementPage, glyphPage(0x1F6B7));
        assertEquals(sourceMemory, font.getMemorySize());

        int page = glyphPage(0x20BB7);
        assertTrue(page >= Font.PIC_NUM);
        long packedMemory = font.getMemorySize();
        assertTrue(packedMemory > sourceMemory);
        assertEquals(page, glyphPage(0x20BB7));
        assertEquals(packedMemory, font.getMemorySize());
        int secondPage = glyphPage(0x2000B);
        assertTrue(secondPage >= Font.PIC_NUM);
        assertNotEquals(page, secondPage);
        assertTrue(font.getMemorySize() > packedMemory);
        int otherPlanePage = glyphPage(0x1F100);
        assertTrue(otherPlanePage >= Font.PIC_NUM);
        assertNotEquals(page, otherPlanePage);
        assertNotEquals(secondPage, otherPlanePage);
        long multiPageMemory = font.getMemorySize();
        assertEquals(page, glyphPage(0x20BB7));
        assertEquals(secondPage, glyphPage(0x2000B));
        assertEquals(otherPlanePage, glyphPage(0x1F100));
        assertEquals(replacementPage, glyphPage(0x20000)); // Missing in the same page as U+2000B.
        assertEquals(replacementPage, glyphPage(Character.MAX_CODE_POINT));
        assertEquals(multiPageMemory, font.getMemorySize());
        assertEquals(multiPageMemory, manager.getResourceManager().getTotalMemorySize());
        assertTrue(font.getFontTextures().isEmpty());

        String textAcrossPages = "\uD842\uDFB7\uD840\uDC0B\uD83C\uDD00";
        Font.TextMetrics beforeClose = font.measureText(textAcrossPages, 0);
        font.close();
        assertEquals(0, manager.getResourceManager().getTotalMemorySize());
        assertEquals(beforeClose, font.measureText(textAcrossPages, 0));
        assertEquals(page, glyphPage(0x20BB7));
        assertEquals(secondPage, glyphPage(0x2000B));
        assertEquals(otherPlanePage, glyphPage(0x1F100));
        assertEquals(multiPageMemory, font.getMemorySize());
        assertEquals(replacementPage, glyphPage(0x1F6B7));
        assertTrue(font.getFontTextures().isEmpty());
    }

    private int glyphPage(int codePoint) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var quad = STBTTAlignedQuad.malloc(stack);
            int page = font.writeGlyphQuad(codePoint, stack.floats(0), stack.floats(0), quad);
            assertTrue(quad.x1() > quad.x0() && quad.y1() > quad.y0());
            return page;
        }
    }

    @Test
    void fitsSingleDimensionProportionallyAndBothDimensionsIndependently() {
        Font.TextMetrics natural = font.measureText(MIXED_TEXT, 0);
        DrawTextStruct widthOnly = layout(MIXED_TEXT);
        widthOnly.setWidth(natural.width() * 2);
        widthOnly.setCenterPosXY(120, 80);
        widthOnly.bake();

        assertEquals(natural.height() * 2, widthOnly.getHeight(), TOLERANCE);
        assertEquals(2, widthOnly.getScaleX(), TOLERANCE);
        assertEquals(2, widthOnly.getScaleY(), TOLERANCE);
        assertEquals(120 - widthOnly.getWidth() / 2, widthOnly.getLeftTopPosX(), TOLERANCE);
        assertEquals(80 - widthOnly.getHeight() / 2, widthOnly.getLeftTopPosY(), TOLERANCE);

        DrawTextStruct heightOnly = layout(MIXED_TEXT);
        heightOnly.setHeight(natural.height() / 2);
        heightOnly.setLeftTopPosXY(0, 0);
        heightOnly.bake();

        assertEquals(natural.width() / 2, heightOnly.getWidth(), TOLERANCE);
        assertEquals(0.5f, heightOnly.getScaleX(), TOLERANCE);
        assertEquals(0.5f, heightOnly.getScaleY(), TOLERANCE);

        DrawTextStruct bothDimensions = layout(MIXED_TEXT);
        bothDimensions.setWidthHeight(natural.width() * 2, natural.height() / 2);
        bothDimensions.setLeftTopPosXY(0, 0);
        bothDimensions.bake();

        assertEquals(2, bothDimensions.getScaleX(), TOLERANCE);
        assertEquals(0.5f, bothDimensions.getScaleY(), TOLERANCE);
    }

    @Test
    void reflowsChangedTextAndSpacingAroundTheOriginalCenter() {
        DrawTextStruct layout = layout("H");
        layout.setCenterPosXY(120, 80);
        layout.setHeight(24);
        layout.bake();
        float oldWidth = layout.getWidth();

        layout.setText(MIXED_TEXT);
        layout.setCharacterSpace(-4);
        layout.bake();

        Font.TextMetrics expected = font.measureText(MIXED_TEXT, -4);
        float scale = 24 / expected.height();
        assertTrue(layout.getWidth() > oldWidth);
        assertEquals(expected.width() * scale, layout.getWidth(), TOLERANCE);
        assertEquals(24, layout.getHeight(), TOLERANCE);
        assertEquals(scale, layout.getScaleX(), TOLERANCE);
        assertEquals(scale, layout.getScaleY(), TOLERANCE);
        assertEquals(120, layout.getCenterPosX(), TOLERANCE);
        assertEquals(80, layout.getCenterPosY(), TOLERANCE);
        assertEquals(120 - layout.getWidth() / 2, layout.getLeftTopPosX(), TOLERANCE);
    }

    @Test
    void remeasuresAResizedLayoutWithAnotherFont() {
        DrawTextStruct layout = layout(MIXED_TEXT);
        layout.setWidth(80);
        layout.bake();
        layout.setFont(new Font(manager.getResourceManager(), null) {
            @Override
            public TextMetrics measureText(String text, float spacing) {
                return new TextMetrics(40, 10);
            }
        });
        layout.bake();

        assertEquals(80, layout.getWidth(), TOLERANCE);
        assertEquals(20, layout.getHeight(), TOLERANCE);
        assertEquals(2, layout.getScaleX(), TOLERANCE);

        layout.setWidth(20);
        layout.bake();
        assertEquals(5, layout.getHeight(), TOLERANCE);
        assertEquals(0.5f, layout.getScaleX(), TOLERANCE);
        assertEquals(0.5f, layout.getScaleY(), TOLERANCE);
    }

    @Test
    void aCopiedLayoutKeepsItsSizeConstraintsAndCanBeReanchored() {
        DrawTextStruct original = layout("H");
        original.setLeftTopPosXY(10, 20);
        original.setCenterPosXY(600, 500);
        original.setScaleXY(1, 2);
        original.bake();
        assertEquals(10 + original.getWidth() / 2, original.getCenterPosX(), TOLERANCE);

        DrawTextStruct copy = new DrawTextStruct(original);
        copy.setText(MIXED_TEXT);
        copy.setScaleXY(0.5f, 1.5f);
        copy.setCenterPosXY(100, 70);
        copy.bake();

        Font.TextMetrics expected = font.measureText(MIXED_TEXT, 0);
        assertEquals(expected.width() * 0.5f, copy.getWidth(), TOLERANCE);
        assertEquals(expected.height() * 1.5f, copy.getHeight(), TOLERANCE);
        assertEquals(100 - copy.getWidth() / 2, copy.getLeftTopPosX(), TOLERANCE);
        assertEquals(70 - copy.getHeight() / 2, copy.getLeftTopPosY(), TOLERANCE);
        assertEquals("H", original.getText());

        copy.setLeftTopPosXY(5, 8);
        copy.bake();
        assertEquals(5 + copy.getWidth() / 2, copy.getCenterPosX(), TOLERANCE);
        assertEquals(8 + copy.getHeight() / 2, copy.getCenterPosY(), TOLERANCE);
    }

    @Test
    void recalculatingScaleKeepsTheOnlyRequestedWidth() {
        DrawTextStruct layout = layout("H");
        layout.setWidth(42);
        layout.bake();
        layout.calculateScaleXYFromWidthHeight();
        layout.setText(MIXED_TEXT);
        layout.bake();

        Font.TextMetrics expected = font.measureText(MIXED_TEXT, 0);
        float scale = 42 / expected.width();
        assertEquals(42, layout.getWidth(), TOLERANCE);
        assertEquals(expected.height() * scale, layout.getHeight(), TOLERANCE);
        assertEquals(scale, layout.getScaleX(), TOLERANCE);
        assertEquals(scale, layout.getScaleY(), TOLERANCE);
    }

    @Test
    void recalculatingScaleKeepsTheOnlyRequestedScale() {
        DrawTextStruct layout = layout("H");
        layout.setScaleX(2);
        layout.bake();
        layout.calculateScaleXYFromWidthHeight();
        layout.setText(MIXED_TEXT);
        layout.bake();

        Font.TextMetrics expected = font.measureText(MIXED_TEXT, 0);
        assertEquals(expected.width() * 2, layout.getWidth(), TOLERANCE);
        assertEquals(expected.height() * 2, layout.getHeight(), TOLERANCE);
        assertEquals(2, layout.getScaleX(), TOLERANCE);
        assertEquals(2, layout.getScaleY(), TOLERANCE);
    }

    @Test
    void fallsBackToTheCompleteAnchorAfterClearingOneCoordinate() {
        DrawTextStruct layout = layout("H");
        layout.setHeight(24);
        layout.setCenterPosXY(120, 80);
        layout.bake();
        float left = layout.getLeftTopPosX();
        float top = layout.getLeftTopPosY();

        layout.setCenterPosY(Float.NaN);
        layout.setText(MIXED_TEXT);
        layout.bake();
        assertEquals(left, layout.getLeftTopPosX(), TOLERANCE);
        assertEquals(top, layout.getLeftTopPosY(), TOLERANCE);
        float center = layout.getCenterPosX();
        float middle = layout.getCenterPosY();

        layout.setLeftTopPosX(Float.NaN);
        layout.setText("H");
        layout.bake();
        assertEquals(center, layout.getCenterPosX(), TOLERANCE);
        assertEquals(middle, layout.getCenterPosY(), TOLERANCE);
        assertEquals(center - layout.getWidth() / 2, layout.getLeftTopPosX(), TOLERANCE);
    }

    @Test
    void keepsEmptyAndControlTextLayoutsFinite() {
        for (String text : new String[]{"", "\t\n\r"}) {
            DrawTextStruct layout = layout(text);
            layout.setHeight(18);
            layout.setLeftTopPosXY(12, 24);
            layout.bake();

            assertEquals(0, layout.getWidth(), TOLERANCE);
            assertEquals(18, layout.getHeight(), TOLERANCE);
            assertEquals(12, layout.getCenterPosX(), TOLERANCE);
            assertEquals(33, layout.getCenterPosY(), TOLERANCE);
            assertTrue(Float.isFinite(layout.getScaleX()));
            assertTrue(Float.isFinite(layout.getScaleY()));
        }
    }

    @Test
    void aLayoutWithoutAFontCanResolveItsSizeWhenTheFirstFontBecomesAvailable() {
        Font previous = Font.getCurrentFont();
        try {
            Font.setCurrentFont(null);
            DrawTextStruct pending = new DrawTextStruct();
            pending.setText(MIXED_TEXT);
            pending.setHeight(24);
            pending.setLeftTopPosXY(12, 34);
            pending.bake();
            assertNull(pending.getFont());

            Font.setCurrentFont(font);
            pending.calculateScaleXYFromWidthHeight();

            Font.TextMetrics natural = font.measureText(MIXED_TEXT, 0);
            assertTrue(pending.getFont() == font, "the layout uses the current font once it becomes available");
            assertEquals(24 / natural.height(), pending.getScaleY(), TOLERANCE);
            assertEquals(natural.width() * 24 / natural.height(), pending.getWidth(), TOLERANCE);
            Font.setCurrentFont(null);
            pending.bake();
            assertTrue(pending.getFont() == font, "the layout uses the current font once it becomes available");
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    @Test
    void anEarlyWindowLabelDrawsWithTheFontThatBecomesAvailableLater() {
        GameManager localManager = new GameManager();
        Font.PUT_FONT_LOADER_TTF_FILE.apply(localManager);
        GameWindow window = new GameWindow(localManager);
        window.setLogicWindowSize(240, 160);
        window.setRealWindowSize(240, 160);
        List<DrawTextStruct> painted = new ArrayList<>();
        Font previous = Font.getCurrentFont();
        try (Font recording = new Font(localManager.getResourceManager(), font.getResourceInfo()) {
            @Override
            void paintTextLeftTop(DrawTextStruct prepared) {
                painted.add(prepared);
            }
        }) {
            Font.setCurrentFont(null);
            DrawTextStruct pending = window.drawTextCenter(null, 120, 80, 24, 0, Colors.WHITE, MIXED_TEXT);
            assertTrue(painted.isEmpty());

            Font.setCurrentFont(recording);
            pending.draw();

            assertEquals(1, painted.size());
            assertSame(pending, painted.get(0));
            Font.TextMetrics natural = font.measureText(MIXED_TEXT, 0);
            float width = natural.width() * 24 / natural.height();
            assertEquals(width, pending.getWidth(), TOLERANCE);
            assertEquals(120 - width / 2, pending.getLeftTopPosX(), TOLERANCE);
            assertEquals(68, pending.getLeftTopPosY(), TOLERANCE);
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    @Test
    void releasesAndReloadsFontWithoutWindow() {
        Font.TextMetrics beforeClose = font.measureText(MIXED_TEXT, 0);
        font.close();
        assertFalse(font.isInMemory());
        assertTrue(font.getCharDatas().isEmpty());
        assertTrue(font.getFontTextures().isEmpty());

        assertTrue(font.load());
        assertEquals(beforeClose, font.measureText(MIXED_TEXT, 0));
        assertTrue(font.getFontTextures().isEmpty());
    }

    @Test
    void remeasuresBakedAndCopiedLayoutsAfterReplacingTheSameFontAtlas(@TempDir Path tempDirectory) throws IOException {
        Path source = assetsPath().resolve("www/fonts/SourceHanSans-Normal.ttc");
        Path replacement = Files.copy(source, tempDirectory.resolve("alternate-face.ttc"));
        // Select the existing fourth face. Its U+2018 glyph has a different advance from the first face.
        try (RandomAccessFile collection = new RandomAccessFile(replacement.toFile(), "rw")) {
            collection.seek(12 + 3 * Integer.BYTES);
            int faceOffset = collection.readInt();
            collection.seek(12);
            collection.writeInt(faceOffset);
        }

        GameManager localManager = new GameManager();
        Font.PUT_FONT_LOADER_TTF_FILE.apply(localManager);
        try (Font atlas = fixtureFont(localManager)) {
            String text = "A\u2018H";
            DrawTextStruct retained = new DrawTextStruct();
            retained.setFont(atlas);
            retained.setText(text);
            retained.setCenterPosXY(120, 80);
            retained.setHeight(24);
            retained.bake();
            float previousWidth = retained.getWidth();
            DrawTextStruct copied = new DrawTextStruct(retained);

            ResourceInfo<Font> replacementInfo = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE,
                    replacement.toUri().toString());
            assertTrue(atlas.loadBitmap(replacementInfo.getFileObject()));

            DrawTextStruct fresh = new DrawTextStruct();
            fresh.setFont(atlas);
            fresh.setText(text);
            fresh.setCenterPosXY(120, 80);
            fresh.setHeight(24);
            fresh.bake();
            assertNotEquals(previousWidth, fresh.getWidth(), TOLERANCE);

            for (DrawTextStruct layout : List.of(retained, copied)) {
                layout.bake();
                assertEquals(fresh.getWidth(), layout.getWidth(), TOLERANCE);
                assertEquals(24, layout.getHeight(), TOLERANCE);
                assertEquals(fresh.getScaleX(), layout.getScaleX(), TOLERANCE);
                assertEquals(fresh.getScaleY(), layout.getScaleY(), TOLERANCE);
                assertEquals(120, layout.getCenterPosX(), TOLERANCE);
                assertEquals(80, layout.getCenterPosY(), TOLERANCE);
                assertEquals(fresh.getLeftTopPosX(), layout.getLeftTopPosX(), TOLERANCE);
                assertEquals(fresh.getLeftTopPosY(), layout.getLeftTopPosY(), TOLERANCE);
            }

            assertFalse(atlas.loadBitmap(null));
            retained.bake();
            assertEquals(fresh.getWidth(), retained.getWidth(), TOLERANCE);

            atlas.close();
            retained.bake();
            assertEquals(previousWidth, retained.getWidth(), TOLERANCE);
        }
    }

    @Test
    void restoresSupplementaryMeasurementsAfterTheFontSourceReturns(@TempDir Path tempDirectory) throws IOException {
        Path source = assetsPath().resolve("www/fonts/SourceHanSans-Normal.ttc");
        Path activeSource = Files.copy(source, tempDirectory.resolve("active-font.ttc"));
        Path offlineSource = tempDirectory.resolve("offline-font.ttc");
        AtomicLong clock = new AtomicLong();
        ResourceInfo<Font> resource = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE,
                activeSource.toUri().toString());
        String text = "H\uD842\uDFB7H";
        Font.TextMetrics actual = font.measureText(text, 0);
        Font.TextMetrics replacement = font.measureText("H\uFFFDH", 0);
        assertNotEquals(actual, replacement);
        String longText = text.repeat(120);
        Font.TextMetrics actualLong = font.measureText(longText, 0);
        Font.TextMetrics replacementLong = font.measureText("H\uFFFDH".repeat(120), 0);
        assertNotEquals(actualLong, replacementLong);

        try (Font atlas = new Font(manager.getResourceManager(), resource) {
            @Override
            long supplementaryRetryTimeNanos() {
                return clock.get();
            }
        }) {
            assertTrue(atlas.load());
            long bmpMemory = atlas.getMemorySize();
            Files.move(activeSource, offlineSource);
            DrawTextStruct layout = new DrawTextStruct();
            layout.setFont(atlas);
            layout.setText(text);
            layout.setHeight(24);
            layout.bake();
            assertEquals(replacement.width() * 24 / replacement.height(), layout.getWidth(), TOLERANCE);
            Font.TextMetrics cachedReplacement = atlas.measureText(text, 0);
            assertEquals(replacement, cachedReplacement);
            assertEquals(replacementLong, atlas.measureText(longText, 0));
            Font.TextMetrics cachedLongReplacement = atlas.measureText(longText, 0);
            assertSame(cachedLongReplacement, atlas.measureText(longText, 0));
            assertEquals(bmpMemory, atlas.getMemorySize());

            Files.copy(offlineSource, activeSource);
            // A valid but different face cannot be mixed with the BMP atlas of the original face.
            try (RandomAccessFile collection = new RandomAccessFile(activeSource.toFile(), "rw")) {
                collection.seek(12 + 3 * Integer.BYTES);
                int faceOffset = collection.readInt();
                collection.seek(12);
                collection.writeInt(faceOffset);
            }
            clock.addAndGet(TimeUnit.SECONDS.toNanos(1));
            layout.bake();
            assertSame(cachedReplacement, atlas.measureText(text, 0));
            assertEquals(bmpMemory, atlas.getMemorySize());

            Files.move(offlineSource, activeSource, StandardCopyOption.REPLACE_EXISTING);
            assertSame(cachedReplacement, atlas.measureText(text, 0));

            clock.addAndGet(TimeUnit.SECONDS.toNanos(1));
            layout.bake();

            assertEquals(actual.width() * 24 / actual.height(), layout.getWidth(), TOLERANCE);
            assertEquals(actual, atlas.measureText(text, 0));
            assertEquals(actualLong, atlas.measureText(longText, 0));
            assertTrue(atlas.getMemorySize() > bmpMemory);
        }
    }

    @Test
    void bmpOnlyFontSkipsTheSupplementarySourceUntilReplaced(@TempDir Path directory) throws IOException {
        Path source = assetsPath().resolve("www/fonts/SourceHanSans-Normal.ttc");
        Path bmpOnly = Files.copy(source, directory.resolve("bmp-only.ttc"));
        retainOnlyBmpCmap(bmpOnly);
        String supplementary = "H\uD842\uDFB7H";

        try (Font atlas = fontAt(manager, bmpOnly)) {
            assertTrue(atlas.load());
            long bmpMemory = atlas.getMemorySize();
            Font.TextMetrics replacement = atlas.measureText("H\uFFFDH", 0);
            assertEquals(replacement, atlas.measureText(supplementary, 0));
            assertEquals(bmpMemory, atlas.getMemorySize());

            assertTrue(atlas.loadBitmap(font.getResourceInfo().getFileObject()));
            Font.TextMetrics restored = atlas.measureText(supplementary, 0);
            assertEquals(font.measureText(supplementary, 0), restored);
            assertNotEquals(replacement, restored);
            assertTrue(atlas.getMemorySize() > bmpMemory);
        }
    }

    private static void retainOnlyBmpCmap(Path path) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "rw")) {
            file.seek(12);
            int firstFace = file.readInt();
            file.seek(firstFace + 4L);
            int tables = file.readUnsignedShort();
            int cmap = -1;
            for (int i = 0; i < tables; i++) {
                file.seek(firstFace + 12L + i * 16L);
                if (file.readInt() == 0x636d6170) {
                    file.skipBytes(4);
                    cmap = file.readInt();
                    break;
                }
            }
            assertTrue(cmap >= 0, "font fixture has a cmap");
            file.seek(cmap + 2L);
            int mappings = file.readUnsignedShort();
            for (int i = 0; i < mappings; i++) {
                file.seek(cmap + 8L + i * 8L);
                int offset = file.readInt();
                file.seek(cmap + (long) offset);
                if (file.readUnsignedShort() == 4) {
                    file.seek(cmap + 2L);
                    file.writeShort(1);
                    file.writeShort(3);
                    file.writeShort(1);
                    file.writeInt(offset);
                    return;
                }
            }
            throw new IllegalStateException("Font fixture is missing a format 4 cmap");
        }
    }

    @Test
    void interruptedAtlasReplacementDoesNotReadTheFontAndCanBeRetried() throws IOException {
        FileObject source = font.getResourceInfo().getFileObject();
        AtomicInteger reads = new AtomicInteger();
        FileObject tracked = new DecoratedFileObject(source) {
            @Override
            public FileContent getContent() throws FileSystemException {
                reads.incrementAndGet();
                return super.getContent();
            }
        };
        Font.TextMetrics expected = font.measureText("Preserved", 0);
        long memory = font.getMemorySize();
        Thread.currentThread().interrupt();
        try {
            assertFalse(font.loadBitmap(tracked));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }

        assertEquals(0, reads.get());
        assertEquals(memory, font.getMemorySize());
        assertEquals(expected, font.measureText("Preserved", 0));
        assertTrue(font.loadBitmap(tracked));
        assertEquals(1, reads.get());
        assertEquals(expected, font.measureText("Preserved", 0));
    }

    @Test
    void loadsTheSameFontWithInaccurateOrUnavailableFileSizes() throws IOException {
        FileObject source = font.getResourceInfo().getFileObject();
        long actualSize = source.getContent().getSize();
        String text = "H\uD842\uDFB7H";
        Font.TextMetrics expected = font.measureText(text, 0);

        GameManager localManager = new GameManager();
        try (Font atlas = fixtureFont(localManager)) {
            assertTrue(atlas.loadBitmap(source));
            assertEquals(expected, atlas.measureText(text, 0));
            long expectedMemory = atlas.getMemorySize();

            for (long hint : new long[]{1024, actualSize + 32768, -1}) {
                assertTrue(atlas.loadBitmap(withReportedSize(source, hint)));
                assertEquals(expected, atlas.measureText(text, 0));
                assertEquals(expectedMemory, atlas.getMemorySize());
            }
        }
    }

    private static FileObject withReportedSize(FileObject source, long hint) throws FileSystemException {
        FileContent actualContent = source.getContent();
        FileContent reportedContent = (FileContent) Proxy.newProxyInstance(FileContent.class.getClassLoader(),
                new Class<?>[]{FileContent.class}, (proxy, method, arguments) -> {
                    return switch (method.getName()) {
                        case "getSize" -> {
                            if (hint < 0) {
                                throw new FileSystemException("Size unavailable");
                            }
                            yield hint;
                        }
                        case "getInputStream" -> actualContent.getInputStream();
                        default -> throw new UnsupportedOperationException(method.getName());
                    };
                });
        return new DecoratedFileObject(source) {
            @Override
            public FileContent getContent() {
                return reportedContent;
            }
        };
    }

    @Test
    void rejectsTruncatedFontFile(@TempDir Path tempDirectory) throws IOException {
        Path truncated = Files.write(tempDirectory.resolve("truncated.ttc"), new byte[]{0});
        try (Font damagedFont = fontAt(manager, truncated)) {
            assertFalse(damagedFont.load());
            assertFalse(damagedFont.isInMemory());
            assertTrue(damagedFont.getCharDatas().isEmpty());
            assertTrue(damagedFont.getFontTextures().isEmpty());
        }
    }

    private DrawTextStruct layout(String text) {
        DrawTextStruct result = new DrawTextStruct();
        result.setFont(font);
        result.setText(text);
        return result;
    }

    static Path assetsPath() {
        Path assets = Path.of("resources");
        return Files.isDirectory(assets) ? assets : Path.of("../../resources").normalize();
    }

    static Font fixtureFont(GameManager manager) {
        return fontAt(manager, assetsPath().resolve("www/fonts/SourceHanSans-Normal.ttc"));
    }

    private static Font fontAt(GameManager manager, Path path) {
        assertTrue(Files.isRegularFile(path), path.toString());
        Font result = manager.getResourceManager().fetchResource(Font.class, Font.STRING_TTF_FILE,
                path.toUri().toString());
        assertNotNull(result);
        return result;
    }
}
