package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.junit.jupiter.api.Test;
import org.lwjgl.stb.STBTTAlignedQuad;

import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextBoxLayoutTest {
    @Test
    void wrapsAtZeroWidthSpaceWhenTheFollowingWordDoesNotFit() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (Font font = fixtureFont(box)) {
            String first = "Atlas";
            String second = "\uD842\uDFB7Cache";
            float scale = font.getScale(20);
            float realWidth = Math.max(font.measureText(first, 0).width(), font.measureText(second, 0).width())
                    * scale + 1;
            assertTrue(font.measureText(first + second, 0).width() * scale > realWidth);
            box.setWidth(realWidth * 2);

            List<Glyph> expected = layout(box, font, first + "\n" + second);
            assertEquals(List.of(36f, 56f), expected.stream().map(Glyph::baseline).distinct().toList());
            assertTrue(expected.get(first.length()).page() >= Font.PIC_NUM);
            assertEquals(expected, layout(box, font, first + "\u200B" + second));
        }
    }

    @Test
    void zeroWidthSpacesLeaveFittingGlyphPositionsUnchanged() {
        TextBox box = narrowTextBox();
        box.setWidth(420);
        try (Font font = fixtureFont(box)) {
            for (boolean wordWrap : List.of(false, true)) {
                box.setWordWrap(wordWrap);
                List<Glyph> expected = layout(box, font, "Atlas\uD842\uDFB7Cache");

                assertEquals(List.of(36f), expected.stream().map(Glyph::baseline).distinct().toList());
                assertEquals(expected, layout(box, font, "\u200BAtlas\u200B\u200B\uD842\uDFB7Cache\u200B"));
            }
        }
    }

    @Test
    void variationSelectorsDoNotDrawOrChangeEitherWrappingMode() {
        TextBox box = narrowTextBox();
        box.setWidth(80);
        try (Font font = fixtureFont(box)) {
            for (boolean wordWrap : List.of(false, true)) {
                box.setWordWrap(wordWrap);
                assertEquals(layout(box, font, "A \u2665\u845BH"),
                        layout(box, font, "A \u2665\uFE0F\u845B\uDB40\uDD00H"));
            }
        }
    }

    @Test
    void recognizesCarriageReturnsAndPreservesEmptyLines() {
        TextBox box = narrowTextBox();
        box.setWidth(160);
        try (CountingFont font = fixtureFont(box)) {
            for (boolean wordWrap : List.of(false, true)) {
                box.setWordWrap(wordWrap);
                List<Glyph> expected = layout(box, font, "A\n\n\uD842\uDFB7\nB");

                assertEquals(List.of(36f, 76f, 96f), expected.stream().map(Glyph::baseline).toList());
                assertTrue(expected.get(1).page() >= Font.PIC_NUM);
                assertEquals(expected, layout(box, font, "A\r\n\r\n\uD842\uDFB7\r\nB"));
                assertEquals(expected, layout(box, font, "A\r\n\r\uD842\uDFB7\rB"));
            }
        }
    }

    @Test
    void recognizesUnicodeLineAndParagraphSeparators() {
        TextBox box = narrowTextBox();
        box.setWidth(160);
        try (CountingFont font = fixtureFont(box)) {
            for (boolean wordWrap : List.of(false, true)) {
                box.setWordWrap(wordWrap);
                List<Glyph> expected = layout(box, font, "A\n\uD842\uDFB7");

                for (String separator : List.of("\u0085", "\u2028", "\u2029")) {
                    font.glyphCalls = 0;
                    assertEquals(expected, layout(box, font, "A" + separator + "\uD842\uDFB7"),
                            () -> "separator U+" + Integer.toHexString(separator.codePointAt(0)));
                    assertEquals(2, font.glyphCalls);
                }
            }
        }
    }

    @Test
    void pageAndLineTabulationBreaksPreserveEmptyRowsInBothWrappingModes() {
        TextBox box = narrowTextBox();
        box.setWidth(160);
        try (CountingFont font = fixtureFont(box)) {
            for (boolean wordWrap : List.of(false, true)) {
                box.setWordWrap(wordWrap);
                List<Glyph> expected = layout(box, font, "A\n\n\uD842\uDFB7\nB");
                List<Glyph> actual = layout(box, font, "A\f\u000B\t\uD842\uDFB7\r\nB");

                assertEquals(List.of(36f, 76f, 96f), actual.stream().map(Glyph::baseline).toList());
                assertEquals(expected, actual);
            }
        }
    }

    @Test
    void stopsWordMeasurementAtUnicodeNextLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (CountingFont font = fixtureFont(box)) {
            float realWidth = font.measureText("A B", 0).width() * font.getScale(20) + 1;
            box.setWidth(realWidth * 2);

            List<Glyph> expected = layout(box, font, "A B\nCDEFG");

            assertEquals(36f, expected.get(2).baseline());
            assertEquals(56f, expected.get(3).baseline());
            assertEquals(expected, layout(box, font, "A B\u0085CDEFG"));
        }
    }

    @Test
    void keepsAnOverwideFirstWordOnEachExplicitLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (Font font = fixtureFont(box)) {
            List<Glyph> glyphs = layout(box, font, "  OVER\nWIDE");

            assertEquals(10, glyphs.size());
            assertEquals(List.of(36f, 56f), glyphs.stream().map(Glyph::baseline).distinct().toList());
            assertTrue(font.getFontTextures().isEmpty());
        }
    }

    @Test
    void keepsAnOverwideSupplementaryGlyphOnTheFirstLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(false);
        try (Font font = fixtureFont(box)) {
            List<Glyph> glyphs = layout(box, font, "\uD842\uDFB7Z");

            assertEquals(2, glyphs.size());
            assertTrue(glyphs.get(0).page() >= Font.PIC_NUM);
            assertEquals(36f, glyphs.get(0).baseline());
            assertEquals(56f, glyphs.get(1).baseline());
            assertTrue(font.getFontTextures().isEmpty());
        }
    }

    @Test
    void stillWrapsAWordAfterTextOnTheCurrentLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (Font font = fixtureFont(box)) {
            float realWidth = font.measureText("A B", 0).width() * font.getScale(20) + 1;
            box.setWidth(realWidth * 2);

            List<Glyph> explicit = layout(box, font, "A \nBC");
            List<Glyph> automatic = layout(box, font, "A BC");

            assertEquals(List.of(36f, 56f), automatic.stream().map(Glyph::baseline).distinct().toList());
            assertEquals(explicit, automatic);
        }
    }

    @Test
    void narrowNoBreakSpaceKeepsThePercentSignWithItsNumber() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (Font font = fixtureFont(box)) {
            float realWidth = font.measureText("MMMM 100 ", 0).width() * font.getScale(20) + 0.1f;
            box.setWidth(realWidth * 2);

            List<Glyph> explicit = layout(box, font, "MMMM \n100 %");
            List<Glyph> narrowSpace = layout(box, font, "MMMM 100\u202F%");
            List<Glyph> ordinarySpace = layout(box, font, "MMMM 100 %");

            assertEquals(explicit, narrowSpace);
            assertEquals(56f, narrowSpace.get(5).baseline());
            assertEquals(36f, ordinarySpace.get(5).baseline());
            assertEquals(56f, ordinarySpace.get(ordinarySpace.size() - 1).baseline());
        }
    }

    @Test
    void stopsMeasuringALongLinkOnceItAlreadyNeedsANewLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (CountingFont font = fixtureFont(box)) {
            String label = "A ";
            String link = "https://example.test/" + "archive/".repeat(32) + "\uD842\uDFB7";
            float scale = font.getScale(20);
            List<Glyph> explicitlyWrapped = layout(box, font, label + "\n" + link);
            assertEquals(List.of(36f, 56f), explicitlyWrapped.stream().map(Glyph::baseline).distinct().toList());
            assertTrue(explicitlyWrapped.get(explicitlyWrapped.size() - 1).page() >= Font.PIC_NUM);

            for (int fittingPrefix : new int[]{0, 3}) {
                float fit = font.measureText(label + link.substring(0, fittingPrefix), 0).width();
                float overflow = font.measureText(label + link.substring(0, fittingPrefix + 1), 0).width();
                assertTrue(overflow > fit);
                box.setWidth((fit + overflow) * scale);
                font.glyphCalls = 0;

                assertEquals(explicitlyWrapped, layout(box, font, label + link));
                assertEquals(explicitlyWrapped.size() + fittingPrefix + 1, font.glyphCalls,
                        "only the prefix up to the first overflow needs to be measured on the previous line");
            }
        }
    }

    @Test
    void wrapsWhenTheGraveAccentExtendsPastTheFinalAccent() {
        assertWrapsStackedAccents("x\u0300\u0301");
    }

    @Test
    void wrapsWhenTheCaronExtendsPastTheFinalAccent() {
        assertWrapsStackedAccents("W\u030C\u0301");
    }

    private static void assertWrapsStackedAccents(String word) {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        box.setWidth(160);
        try (Font font = fixtureFont(box)) {
            List<Glyph> unwrapped = layout(box, font, "A " + word);
            float earlierRight = unwrapped.get(unwrapped.size() - 2).right();
            float lastRight = unwrapped.get(unwrapped.size() - 1).right();
            assertTrue(earlierRight > lastRight);

            float realWidth = (earlierRight + lastRight) * 0.5f - 10;
            box.setWidth(realWidth * 2);

            List<Glyph> explicit = layout(box, font, "A \n" + word);
            List<Glyph> automatic = layout(box, font, "A " + word);
            assertEquals(List.of(36f, 56f), automatic.stream().map(Glyph::baseline).distinct().toList());
            assertEquals(explicit, automatic);
        }
    }

    @Test
    void computesTheFirstWordOnEachLineOnlyOnce() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (CountingFont font = fixtureFont(box)) {
            List<Glyph> glyphs = layout(box, font, "  A\uD842\uDFB7\nBC");

            assertEquals(6, glyphs.size());
            assertEquals(List.of(36f, 56f), glyphs.stream().map(Glyph::baseline).distinct().toList());
            assertTrue(glyphs.get(2).left() > 10);
            assertTrue(glyphs.get(3).page() >= Font.PIC_NUM);
            assertEquals(6, font.glyphCalls);
        }
    }

    @Test
    void computesSingleCodePointsOnExplicitLinesOnlyOnce() {
        TextBox box = narrowTextBox();
        box.setWordWrap(false);
        try (CountingFont font = fixtureFont(box)) {
            List<Glyph> glyphs = layout(box, font, "A\n\uD842\uDFB7\nZ");

            assertEquals(List.of(36f, 56f, 76f), glyphs.stream().map(Glyph::baseline).toList());
            assertTrue(glyphs.get(1).page() >= Font.PIC_NUM);
            assertEquals(3, font.glyphCalls);
        }
    }

    @Test
    void reusesFittingCodePointMeasurementsAndKeepsTheirGeometry() {
        TextBox box = narrowTextBox();
        box.setWidth(160);
        try (CountingFont font = fixtureFont(box)) {
            String text = "A\uD842\uDFB7BC";
            box.setWordWrap(true);
            List<Glyph> wholeFirstWord = layout(box, font, text);
            box.setWordWrap(false);
            font.glyphCalls = 0;

            List<Glyph> codePoints = layout(box, font, text);

            assertEquals(wholeFirstWord, codePoints);
            assertTrue(codePoints.get(1).page() >= Font.PIC_NUM);
            assertEquals(4, font.glyphCalls);
        }
    }

    @Test
    void reusesFittingSingleCodePointWordsAndKeepsWhitespace() {
        TextBox box = narrowTextBox();
        box.setWidth(160);
        box.setWordWrap(true);
        try (CountingFont font = fixtureFont(box)) {
            List<Glyph> glyphs = layout(box, font, "A \uD842\uDFB7 B");

            assertEquals(5, glyphs.size());
            assertEquals(List.of(36f), glyphs.stream().map(Glyph::baseline).distinct().toList());
            assertTrue(glyphs.get(2).page() >= Font.PIC_NUM);
            assertTrue(glyphs.get(2).left() > glyphs.get(0).right());
            assertEquals(5, font.glyphCalls);
        }
    }

    @Test
    void recomputesTheGlyphWhenItMovesToTheNextLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(false);
        try (CountingFont font = fixtureFont(box)) {
            float realWidth = font.measureText("A", 0).width() * font.getScale(20) + 1;
            box.setWidth(realWidth * 2);
            List<Glyph> explicit = layout(box, font, "A\n\uD842\uDFB7\nB");
            font.glyphCalls = 0;

            List<Glyph> automatic = layout(box, font, "A\uD842\uDFB7B");

            assertEquals(explicit, automatic);
            assertEquals(5, font.glyphCalls);
        }
    }

    @Test
    void existingTextBoxUsesTheCurrentLanguageForEachLayout() {
        TextBox box = narrowTextBox();
        MultiLanguageStructure texts = box.getGameWindow().getGameManager().getDataCenter().getTextStructure();
        try (Font font = fixtureFont(box)) {
            float realWidth = font.measureText("A B", 0).width() * font.getScale(20) + 1;
            box.setWidth(realWidth * 2);

            List<Glyph> english = layout(box, font, "A \nBC");
            assertEquals(english, layout(box, font, "A BC"));

            assertTrue(texts.setCurrentLanguage(MultiLanguageStructure.SCHINESE));
            List<Glyph> chinese = layout(box, font, "A B\nC");
            assertEquals(chinese, layout(box, font, "A BC"));

            assertTrue(texts.setCurrentLanguage(MultiLanguageStructure.ENGLISH));
            assertEquals(english, layout(box, font, "A BC"));
        }
    }

    @Test
    void explicitWordWrappingSurvivesLanguageChanges() {
        TextBox box = narrowTextBox();
        MultiLanguageStructure texts = box.getGameWindow().getGameManager().getDataCenter().getTextStructure();
        try (Font font = fixtureFont(box)) {
            float realWidth = font.measureText("A B", 0).width() * font.getScale(20) + 1;
            box.setWidth(realWidth * 2);
            box.setWordWrap(true);

            List<Glyph> wordWrapped = layout(box, font, "A \nBC");
            assertTrue(texts.setCurrentLanguage(MultiLanguageStructure.SCHINESE));
            assertEquals(wordWrapped, layout(box, font, "A BC"));

            box.setWordWrap(false);
            List<Glyph> codePointWrapped = layout(box, font, "A B\nC");
            assertTrue(texts.setCurrentLanguage(MultiLanguageStructure.ENGLISH));
            assertEquals(codePointWrapped, layout(box, font, "A BC"));
        }
    }

    @Test
    void canConstructATextBoxBeforeInitializingLanguages() {
        GameManager manager = new GameManager();
        TextBox box = new TextBox(new GameWindow(manager));
        assertFalse(box.isWordWrap());

        manager.getDataCenter().setTextStructure(testLanguages());
        assertTrue(box.isWordWrap());
    }

    @Test
    void keepsVisibleContentPendingWhileThereIsNoCurrentFont() {
        TextBox box = narrowTextBox();
        box.setContentString("Visible label");
        Font previous = Font.getCurrentFont();
        Font.setCurrentFont(null);
        try {
            assertTrue(box.ifVisibleThenDraw());
            assertEquals("Visible label", box.getContentString());
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    @Test
    void keepsTheBaselineAfterThousandsOfExplicitRowsAtFractionalScale() {
        int rows = 12_000;
        TextBox box = fractionallyScaledTextBox(rows);
        box.setWordWrap(false);
        try (Font font = fixtureFont(box)) {
            assertVisibleFinalBaseline(layout(box, font, "\n".repeat(rows) + "\uD842\uDFB7"), 1);
            assertVisibleFinalBaseline(layout(box, font, "Log\n".repeat(rows) + "\uD842\uDFB7"), rows * 3 + 1);
        }
    }

    @Test
    void keepsTheBaselineAfterThousandsOfAutomaticWrapsAtFractionalScale() {
        int rows = 12_000;
        TextBox box = fractionallyScaledTextBox(rows);
        try (Font font = fixtureFont(box)) {
            box.setWidth(1);
            box.setWordWrap(false);
            assertVisibleFinalBaseline(layout(box, font, "H".repeat(rows) + "\uD842\uDFB7"), rows + 1);

            box.setWidth(7);
            box.setWordWrap(true);
            assertVisibleFinalBaseline(layout(box, font, "H ".repeat(rows) + "\uD842\uDFB7"), rows * 2 + 1);
        }
    }

    @Test
    void drawsBlankTextWithoutUploadingAnAtlas() {
        TextBox box = narrowTextBox();
        box.setContentString("  \n\t ");
        Font previous = Font.getCurrentFont();
        try (Font font = fixtureFont(box)) {
            Font.setCurrentFont(font);

            assertTrue(box.ifVisibleThenDraw());
            assertTrue(font.getFontTextures().isEmpty());
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    private static MultiLanguageStructure testLanguages() {
        MultiLanguageStructure texts = new MultiLanguageStructure();
        texts.putText(MultiLanguageStructure.ENGLISH, "text-box-test", "Text box layout");
        texts.putText(MultiLanguageStructure.SCHINESE, "text-box-test", "\u6587\u672C\u6846");
        texts.setCurrentLanguage(MultiLanguageStructure.ENGLISH);
        return texts;
    }

    private static TextBox fractionallyScaledTextBox(int rows) {
        TextBox box = narrowTextBox();
        box.getGameWindow().setLogicWindowSize(480, 360);
        box.getGameWindow().setRealWindowSize(800, 677);
        box.setWidth(160);
        box.setCharHeight(13);
        box.setLeftTopPosY(40 - rows * 13);
        return box;
    }

    private static void assertVisibleFinalBaseline(List<Glyph> glyphs, int glyphCount) {
        assertEquals(glyphCount, glyphs.size());
        Glyph last = glyphs.get(glyphCount - 1);
        assertEquals(94.78f, last.baseline(), 0.001f);
        assertTrue(last.page() >= Font.PIC_NUM);
    }

    private static TextBox narrowTextBox() {
        GameManager manager = new GameManager();
        manager.getDataCenter().setTextStructure(testLanguages());
        Font.PUT_FONT_LOADER_TTF_FILE.apply(manager);
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(200, 100);
        window.setRealWindowSize(100, 80);
        TextBox box = new TextBox(window);
        box.init(20, 25, 2, 60);
        box.setCharHeight(25);
        return box;
    }

    private static CountingFont fixtureFont(TextBox box) {
        Path assets = Path.of("resources");
        if (!Files.isDirectory(assets)) {
            assets = Path.of("../../resources").normalize();
        }
        Path asset = assets.resolve("www/fonts/SourceHanSans-Normal.ttc");
        assertTrue(Files.isRegularFile(asset), asset.toString());
        return new CountingFont(box.getGameWindow().getGameManager(), asset);
    }

    private static List<Glyph> layout(TextBox box, Font font, String text) {
        box.setContentString(text);
        List<Glyph> glyphs = new ArrayList<>();
        box.layoutText(box.getContentString(), font, (page, left, baseline, scale, quad) ->
                glyphs.add(new Glyph(page, left + quad.x0() * scale, left + quad.x1() * scale, baseline)));
        return glyphs;
    }

    private record Glyph(int page, float left, float right, float baseline) { }

    private static final class CountingFont extends Font {
        private int glyphCalls;

        private CountingFont(GameManager manager, Path asset) {
            super(manager.getResourceManager(), ResourceInfo.of(Font.class, STRING_TTF_FILE, asset.toUri().toString()));
        }

        @Override
        protected boolean forceLoad() {
            return getResourceManager().getResourceLoader(Font.class, STRING_TTF_FILE).test(this);
        }

        @Override
        public synchronized int writeGlyphQuad(int codePoint, FloatBuffer penX, FloatBuffer penY, STBTTAlignedQuad quad) {
            glyphCalls++;
            return super.writeGlyphQuad(codePoint, penX, penY, quad);
        }
    }
}
