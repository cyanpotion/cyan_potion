package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.InputBox;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.TextEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import org.joml.Vector2f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.stb.STBTTAlignedQuad;

import java.nio.FloatBuffer;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_HOME;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class InputBoxLayoutTest {
    private static final String LONG_TAIL = "unchanged filler\n".repeat(256);

    private Font previousFont;
    private CountingFont font;
    private InputBox input;

    @BeforeEach
    void setUp() {
        previousFont = Font.getCurrentFont();
        GameManager manager = new GameManager();
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(200, 100);
        window.setRealWindowSize(100, 80);
        manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
        input = new InputBox(window);
        input.init(20, 25, 160, 60);
        input.setCharHeight(25);
        Font.PUT_FONT_LOADER_TTF_FILE.apply(manager);
        font = new CountingFont(manager);
        Font.setCurrentFont(font);
    }

    @AfterEach
    void restoreFont() {
        Font.setCurrentFont(previousFont);
        if (font != null) {
            font.close();
        }
    }

    @Test
    void preservesVariationSelectorsAtTheSameCaretPositionAsTheirBaseGlyph() {
        for (String variant : List.of("\u2665\uFE0F", "\u845B\uDB40\uDD00")) {
            String text = "A" + variant + "B";
            input.setContentString(text);
            Vector2f afterBase = new Vector2f();
            input.setNowInsertPos(2);
            input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, afterBase);
            Vector2f afterSelector = new Vector2f();
            input.setNowInsertPos(1 + variant.length());
            input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, afterSelector);

            assertEquals(afterBase, afterSelector);
            assertEquals(text, input.getContentString());
        }
    }

    @Test
    void zeroWidthSpaceKeepsAnEditableOffsetWithoutMovingTheCaretOrFollowingGlyphs() {
        String plain = "A\uD842\uDFB7B";
        input.setContentString(plain);
        input.setNowInsertPos(3);
        Vector2f afterSupplementary = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, afterSupplementary);
        input.setNowInsertPos(1);
        Vector2f afterA = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, afterA);

        input.setInFocusNow(true);
        input.process(new TextEvent(0, "\u200B"));
        assertEquals("A\u200B\uD842\uDFB7B", input.getContentString());
        assertSelection(2, -1, -1);
        Vector2f afterSpace = new Vector2f();
        font.measuredGlyphs = 0;
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, afterSpace);
        assertEquals(afterA, afterSpace);
        assertEquals(1, font.measuredGlyphs);

        input.setNowInsertPos(4);
        Vector2f afterBoth = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, afterBoth);
        assertEquals(afterSupplementary, afterBoth);
        int hit = input.drawTextGivenHeightLeftTopAndGetIndex(afterA.x, afterA.y, false, null);
        assertEquals(2, hit);

        input.setNowInsertPos(hit);
        navigate(GLFW_KEY_BACKSPACE);
        assertEquals(plain, input.getContentString());
        assertSelection(1, -1, -1);
    }

    @Test
    void softHyphenStaysEditableWithoutMovingTheCaretOrFollowingGlyphs() {
        for (boolean multiLine : List.of(false, true)) {
            input.setAllowMultiLine(multiLine);
            String suffix = multiLine ? "\nB" : "";
            input.setContentString("Autobahn" + suffix);
            input.setInFocusNow(true);
            float endBefore = logicalCaretX(8, 1);
            float before = logicalCaretX(4, 1);

            input.process(new TextEvent(0, "\u00AD"));
            assertEquals("Auto\u00ADbahn" + suffix, input.getContentString());
            assertSelection(5, -1, -1);
            font.measuredGlyphs = 0;
            assertEquals(before, logicalCaretX(5, 1));
            assertEquals(4, font.measuredGlyphs);
            assertEquals(endBefore, logicalCaretX(9, 1));
            assertEquals(5, input.drawTextGivenHeightLeftTopAndGetIndex(before, 30, false, null));

            input.setNowInsertPos(5);
            navigate(GLFW_KEY_BACKSPACE);
            assertEquals("Autobahn" + suffix, input.getContentString());
            assertSelection(4, -1, -1);
        }
    }

    @Test
    void visibleHyphenStillAdvancesTheCaret() {
        input.setContentString("Autobahn");
        input.setInFocusNow(true);
        float before = logicalCaretX(4, 1);
        input.process(new TextEvent(0, "\u2010"));
        assertEquals("Auto\u2010bahn", input.getContentString());
        assertSelection(5, -1, -1);
        assertTrue(logicalCaretX(5, 1) > before);
    }

    @Test
    void pressingShiftBeforeMovingTheMouseKeepsTheOriginalDragAnchor() {
        input.setContentString("A\uD842\uDFB7B");
        input.setInFocusNow(true);
        Vector2f start = new Vector2f();
        input.setNowInsertPos(1);
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, start);
        Vector2f end = new Vector2f();
        input.setNowInsertPos(3);
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, end);
        GameWindow window = input.getGameWindow();
        float toLogicalX = (float) window.getLogicWindowWidth() / window.getRealWindowWidth();

        for (boolean updateBeforeRelease : List.of(false, true)) {
            input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, start.x * toLogicalX, 30));
            assertSelection(1, 1, 1);
            navigate(GLFW_KEY_LEFT_SHIFT, GLFW_MOD_SHIFT);

            if (updateBeforeRelease) {
                window.setMousePosX(end.x * toLogicalX);
                window.setMousePosY(30);
                input.update();
                assertSelection(3, 1, 3);
            }
            input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, end.x * toLogicalX, 30));
            assertSelection(3, 1, 3);
            Vector2f actual = new Vector2f();
            input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, actual);
            assertEquals(end, actual);
        }
    }

    @Test
    void switchesToSingleLineWithoutMovingTheActiveMouseAnchor() {
        GameWindow window = input.getGameWindow();
        float toLogicalX = (float) window.getLogicWindowWidth() / window.getRealWindowWidth();
        String singleLine = "AB\uD842\uDFB7CD";
        input.setContentString(singleLine);
        float singleLineEnd = logicalCaretX(5, toLogicalX);
        input.setInFocusNow(true);

        for (boolean updateBeforeRelease : List.of(false, true)) {
            input.setAllowMultiLine(true);
            input.setContentString("A\nB\uD842\uDFB7CD");
            float press = logicalCaretX(5, toLogicalX);
            float drag = logicalCaretX(6, toLogicalX);
            input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, press, 60));
            window.setMousePosX(drag);
            window.setMousePosY(60);
            input.update();
            assertSelection(6, 5, 6);

            input.setAllowMultiLine(false);
            assertEquals(singleLine, input.getContentString());
            assertSelection(5, 4, 5);

            if (updateBeforeRelease) {
                window.setMousePosX(singleLineEnd);
                window.setMousePosY(30);
                input.update();
                assertSelection(5, 4, 5);
            }
            input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, singleLineEnd, 30));
            assertSelection(5, 4, 5);
            assertEquals("C", singleLine.substring(input.getNowSelectStartPos(), input.getNowSelectEndPos()));
        }
    }

    @Test
    void losingFocusDuringADragLetsTheReleasePassWithoutChangingTheSelection() {
        for (Runnable loseFocus : List.<Runnable>of(() -> navigate(GLFW_KEY_ESCAPE), () -> input.setInFocusNow(false))) {
            dragToTheEndWithoutReleasing();

            loseFocus.run();
            MouseButtonEvent release = new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 10, 30);

            assertSame(release, input.process(release));
            assertSelection(4, 0, 4);
        }
    }

    @Test
    void reactivatingInputDoesNotResumeADragReleasedWhileInactive() {
        dragToTheEndWithoutReleasing();
        input.setActive(false);
        MouseButtonEvent release = new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 20, 30);
        assertSame(release, input.process(release));

        input.setActive(true);
        input.getGameWindow().setMousePosX(20);
        input.update();

        assertSelection(4, 0, 4);
    }

    private void dragToTheEndWithoutReleasing() {
        input.setContentString("A\uD842\uDFB7B");
        input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 20, 30));
        GameWindow window = input.getGameWindow();
        window.setMousePosX(160);
        window.setMousePosY(30);
        input.update();
        assertSelection(4, 0, 4);
    }

    @Test
    void caretFollowsTheActiveSelectionEndBeforeMouseRelease() {
        input.setContentString("A\uD842\uDFB7B");
        Vector2f anchor = new Vector2f();
        input.setNowInsertPos(1);
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, anchor);
        Vector2f end = new Vector2f();
        input.setNowInsertPos(3);
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, end);
        GameWindow window = input.getGameWindow();
        float toLogicalX = (float) window.getLogicWindowWidth() / window.getRealWindowWidth();

        input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, anchor.x * toLogicalX, 30));
        assertSelection(1, 1, 1);

        window.setMousePosX(end.x * toLogicalX);
        window.setMousePosY(30);
        input.update();

        assertEquals(3, input.getNowSelectEndPos());
        Vector2f liveCaret = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, liveCaret);
        assertEquals(end, liveCaret);
        assertSelection(3, 1, 3);

        window.setMousePosX(20);
        input.update();
        assertSelection(0, 1, 0);

        input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, 20, 30));
        assertSelection(0, 0, 1);
    }

    @Test
    void pastedTabsUseTheKeyboardTabWidthAndKeepOneEditableOffset() {
        input.setInFocusNow(true);
        input.setContentString("A\uD842\uDFB7B");
        input.setNowInsertPos(1);
        Vector2f beforeTab = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, beforeTab);

        navigate(GLFW_KEY_TAB);
        assertEquals("A  \uD842\uDFB7B", input.getContentString());
        Vector2f afterSpaces = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, afterSpaces);
        assertTrue(afterSpaces.x > beforeTab.x);

        input.setContentString("");
        input.process(new TextEvent(0, "A\t\uD842\uDFB7B"));
        assertEquals("A\t\uD842\uDFB7B", input.getContentString());
        input.setNowInsertPos(2);
        Vector2f afterTab = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, afterTab);
        assertEquals(afterSpaces, afterTab);

        float tabWidth = afterTab.x - beforeTab.x;
        assertEquals(1, input.drawTextGivenHeightLeftTopAndGetIndex(
                beforeTab.x + tabWidth * 0.25f, afterTab.y, false, null));
        assertEquals(2, input.drawTextGivenHeightLeftTopAndGetIndex(
                beforeTab.x + tabWidth * 0.75f, afterTab.y, false, null));

        navigate(GLFW_KEY_BACKSPACE);
        assertEquals("A\uD842\uDFB7B", input.getContentString());
        assertSelection(1, -1, -1);
    }

    @Test
    void standardFontTabLayoutMatchesTheSpaceGlyphPath() {
        String text = "Header\n" + "A\t\uD842\uDFB7B".repeat(256);
        input.setInFocusNow(true);
        input.process(new TextEvent(0, text));

        Vector2f expected = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, expected);
        int beforeTab = input.drawTextGivenHeightLeftTopAndGetIndex(22, expected.y, false, null);
        int afterTab = input.drawTextGivenHeightLeftTopAndGetIndex(28, expected.y, false, null);

        try (GameManager manager = new GameManager()) {
            Font.PUT_FONT_LOADER_TTF_FILE.apply(manager);
            try (Font standard = DrawTextStructTest.fixtureFont(manager)) {
                Font.setCurrentFont(standard);
                Vector2f actual = new Vector2f();
                input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, actual);
                assertEquals(expected, actual);
                assertEquals(beforeTab, input.drawTextGivenHeightLeftTopAndGetIndex(22, actual.y, false, null));
                assertEquals(afterTab, input.drawTextGivenHeightLeftTopAndGetIndex(28, actual.y, false, null));
            } finally {
                Font.setCurrentFont(font);
            }
        }
        assertEquals(text, input.getContentString());
        assertEquals(text.length(), input.getNowInsertPos());
    }

    @Test
    void clickingTheFirstRowMeasuresOnlyItsCodePoints() {
        input.setContentString("A\uD842\uDFB7B\n" + LONG_TAIL);

        input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 160, 30));

        assertEquals(4, input.getNowInsertPos());
        assertEquals(3, font.measuredGlyphs);
        assertTrue(font.getFontTextures().isEmpty());
    }

    @Test
    void drawingAnUnfocusedEmptyInputKeepsTheFontUnloaded() {
        assertFalse(input.isInFocusNow());
        assertFalse(font.isInMemory());
        assertTrue(input.ifVisibleThenDraw());

        Vector2f caret = new Vector2f(Float.NaN, Float.NaN);
        assertEquals(0, input.drawTextGivenHeightLeftTopAndGetIndex(20, 55, true, caret));
        assertEquals(new Vector2f(10, 30), caret);
        assertFalse(font.isInMemory());
        assertTrue(font.getFontTextures().isEmpty());
    }

    @Test
    void clickingAnEmptyInputKeepsTheFontUnloaded() {
        assertFalse(font.isInMemory());
        input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, 22, 32));

        assertEquals(0, input.getNowInsertPos());
        Vector2f caret = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
        assertEquals(new Vector2f(10, 30), caret);
        assertFalse(font.isInMemory());
    }

    @Test
    void queryingTheOriginOfALongLineOnlyLoadsFontWhenGlyphsAreNeeded() {
        input.setContentString("A\uD842\uDFB7B".repeat(4096));
        input.setNowInsertPos(0);
        assertFalse(font.isInMemory());
        Vector2f caret = new Vector2f();

        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);

        assertEquals(new Vector2f(10, 30), caret);
        assertFalse(font.isInMemory());

        input.setNowInsertPos(1);
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
        assertTrue(caret.x > 10);
        assertTrue(font.isInMemory());
    }

    @Test
    void queryingALaterLineStartOnlyLoadsTheFontAfterMovingPastAGlyph() {
        input.setInFocusNow(true);
        input.process(new TextEvent(0, "A\uD842\uDFB7\nB"));
        navigate(GLFW_KEY_ENTER);
        assertEquals(6, input.getNowInsertPos());
        Vector2f caret = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
        assertEquals(new Vector2f(10, 70), caret);
        assertFalse(font.isInMemory());

        input.process(new TextEvent(0, "C"));
        navigate(GLFW_KEY_HOME);
        assertEquals(6, input.getNowInsertPos());
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
        assertEquals(new Vector2f(10, 70), caret);
        assertFalse(font.isInMemory());

        navigate(GLFW_KEY_RIGHT);
        assertEquals(7, input.getNowInsertPos());
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
        assertTrue(caret.x > 10);
        assertEquals(70, caret.y);
        assertTrue(font.isInMemory());
        assertEquals(1, font.measuredGlyphs);
    }

    @Test
    void movingAcrossAnEmptyLineMeasuresOnlyTheCaretPrefixAndTargetRow() {
        input.setContentString("AB\n\nAB\n" + LONG_TAIL);
        input.setNowInsertPos(1);
        input.setInFocusNow(true);

        input.process(new KeyboardEvent(0, GLFW_KEY_DOWN, 0, GLFW_PRESS, 0));

        assertEquals(3, input.getNowInsertPos());
        assertEquals(1, font.measuredGlyphs);

        font.measuredGlyphs = 0;
        input.process(new KeyboardEvent(0, GLFW_KEY_DOWN, 0, GLFW_PRESS, 0));

        assertEquals(5, input.getNowInsertPos());
        assertEquals(2, font.measuredGlyphs);
    }

    @Test
    void reportsBothTheFirstRowCaretAndTheHitClampedToTheLastRow() {
        String text = "AB\n" + LONG_TAIL + "Z";
        input.setContentString(text);
        input.setNowInsertPos(1);
        Vector2f caret = new Vector2f();

        int hit = input.drawTextGivenHeightLeftTopAndGetIndex(
                Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, false, caret);

        assertEquals(text.length(), hit);
        assertTrue(caret.x > 10);
        assertEquals(30f, caret.y);
        assertEquals(2, font.measuredGlyphs);
    }

    @Test
    void typingAfterMovingDownDoesNotReplaceTheOldSelection() {
        String row = "A\uD842\uDFB7";
        input.setContentString(row + "\n" + row + "\n" + LONG_TAIL);
        input.setInFocusNow(true);
        dragSelect(20, 160, 30);
        assertEquals(0, input.getNowSelectStartPos());
        assertEquals(3, input.getNowSelectEndPos());

        input.process(new KeyboardEvent(0, GLFW_KEY_DOWN, 0, GLFW_PRESS, 0));
        assertEquals(7, input.getNowInsertPos());
        input.process(new TextEvent(0, "Z"));

        assertContentBeforeLongTail(row + "\n" + row + "Z\n");
    }

    @Test
    void typingAfterMovingUpDoesNotReplaceAReversedSelection() {
        input.setContentString("AB\nAB\n" + LONG_TAIL);
        input.setInFocusNow(true);
        dragSelect(160, 20, 60);
        assertEquals(3, input.getNowSelectStartPos());
        assertEquals(5, input.getNowSelectEndPos());

        input.process(new KeyboardEvent(0, GLFW_KEY_UP, 0, GLFW_PRESS, 0));
        assertEquals(0, input.getNowInsertPos());
        input.process(new TextEvent(0, "Z"));

        assertContentBeforeLongTail("ZAB\nAB\n");
    }

    @Test
    void keepsTheOriginalColumnAcrossShortAndEmptyRowsAndWindowResizing() {
        String row = "A\uD842\uDFB7B";
        input.setContentString(row + "\nQ\n\n" + row);
        input.setNowInsertPos(3);
        input.setInFocusNow(true);

        navigate(GLFW_KEY_DOWN);
        assertEquals(6, input.getNowInsertPos());
        navigate(GLFW_KEY_DOWN);
        assertEquals(7, input.getNowInsertPos());

        input.getGameWindow().setRealWindowSize(150, 100);
        navigate(GLFW_KEY_DOWN);
        assertEquals(11, input.getNowInsertPos());
        navigate(GLFW_KEY_UP);
        navigate(GLFW_KEY_UP);
        navigate(GLFW_KEY_UP);
        assertEquals(3, input.getNowInsertPos());
    }

    @Test
    void resetsTheColumnAfterHorizontalMovementAndTextReplacement() {
        String text = "AAAA\nA\nAAAA";
        input.setContentString(text);
        input.setInFocusNow(true);
        input.setNowInsertPos(3);

        navigate(GLFW_KEY_DOWN);
        assertEquals(6, input.getNowInsertPos());
        navigate(GLFW_KEY_LEFT);
        navigate(GLFW_KEY_DOWN);
        assertEquals(7, input.getNowInsertPos());

        input.setNowInsertPos(3);
        navigate(GLFW_KEY_DOWN);
        assertEquals(6, input.getNowInsertPos());
        input.setContentString(text + "!");
        navigate(GLFW_KEY_DOWN);
        assertEquals(8, input.getNowInsertPos());
    }

    @Test
    void switchingToSingleLineMovesTheCaretAndReverseSelectionToTheSameCharacters() {
        input.setContentString("A\r\n\uD842\uDFB7B\rC");
        input.setNowInsertPos(6);
        input.setNowSelectStartPos(6);
        input.setNowSelectEndPos(2);
        input.setInFocusNow(true);
        Vector2f caret = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
        assertEquals(70f, caret.y);

        input.setAllowMultiLine(false);

        assertEquals("A\uD842\uDFB7BC", input.getContentString());
        assertSelection(4, 4, 1);
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
        assertEquals(30f, caret.y);
        navigate(GLFW_KEY_HOME);
        assertSelection(0, -1, -1);
    }

    @Test
    void switchingToSingleLineClearsASelectionThatOnlyContainsLineBreaks() {
        input.setContentString("A\n\nB");
        input.setNowInsertPos(3);
        input.setNowSelectStartPos(1);
        input.setNowSelectEndPos(3);
        input.setInFocusNow(true);

        input.setAllowMultiLine(false);

        assertEquals("AB", input.getContentString());
        assertSelection(1, -1, -1);
        input.process(new TextEvent(0, "x"));
        assertEquals("AxB", input.getContentString());
        assertSelection(2, -1, -1);
    }

    @Test
    void replacementAtTheLengthLimitKeepsAReversedSelectionUntilDeletion() {
        String text = "A\uD842\uDFB7B";
        input.setContentString(text);
        input.setContentStringLengthLimit(3);
        input.setInFocusNow(true);
        input.setNowSelectStartPos(4);
        input.setNowSelectEndPos(3);
        input.setNowInsertPos(4);

        input.process(new TextEvent(0, "\r\n\uD83D\uDE80"));
        assertSame(text, input.getContentString());
        assertSelection(4, 4, 3);

        navigate(GLFW_KEY_BACKSPACE);
        assertEquals("A\uD842\uDFB7", input.getContentString());
        assertSelection(3, -1, -1);
    }

    @Test
    void singleLineInsertionRemovesWindowsLineEndingsBeforeLimitingLength() {
        input.setAllowMultiLine(false);
        input.setContentString("abcdef");
        input.setNowInsertPos(1);
        input.setContentStringLengthLimit(6);

        input.insertString("X\r\nY\rZ");

        assertEquals("aXYZbc", input.getContentString());
        assertEquals(4, input.getNowInsertPos());
    }

    @Test
    void singleLineInsertionOfOnlyLineBreaksKeepsTheSelectedCodePoint() {
        input.setAllowMultiLine(false);
        input.setContentString("A\uD842\uDFB7B");
        input.setNowSelectStartPos(3);
        input.setNowSelectEndPos(1);
        input.setNowInsertPos(3);

        input.insertString("\r\n\r");

        assertEquals("A\uD842\uDFB7B", input.getContentString());
        assertSelection(3, 3, 1);

        input.insertString("\r\nx\r");
        assertEquals("AxB", input.getContentString());
        assertSelection(2, -1, -1);
    }

    @Test
    void editingKeepsLineEndingNormalizationAcrossTheExistingTextBoundary() {
        input.setContentString("A\n\uD842\uDFB7B");
        input.setNowInsertPos(1);
        input.setInFocusNow(true);

        input.process(new TextEvent(0, "\r"));
        assertEquals("A\n\uD842\uDFB7B", input.getContentString());
        assertSelection(1, -1, -1);
        input.process(new TextEvent(0, "x"));
        assertEquals("Ax\n\uD842\uDFB7B", input.getContentString());
        assertSelection(2, -1, -1);

        input.setNowInsertPos(3);
        input.process(new TextEvent(0, "\r"));
        assertEquals("Ax\n\n\uD842\uDFB7B", input.getContentString());
        assertSelection(4, -1, -1);
        Vector2f caret = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
        assertEquals(10, caret.x);
        assertEquals(70, caret.y);
    }

    @Test
    void multilineTextEventsNormalizeLineEndingsAndKeepTheCaretBeforeTheSuffix() {
        input.setContentString("AB");
        input.setNowInsertPos(1);
        input.setInFocusNow(true);

        input.process(new TextEvent(0, "\r\n\uD842\uDFB7\rZ"));

        assertEquals("A\n\uD842\uDFB7\nZB", input.getContentString());
        assertEquals(6, input.getNowInsertPos());
    }

    @Test
    void multilineContentReplacementConvertsATrailingCarriageReturn() {
        input.setContentString("A\r\nB\r");

        assertEquals("A\nB\n", input.getContentString());
    }

    @Test
    void unicodeLineEndingsUseTheSameRowsAndCaretAsLineFeeds() {
        input.setContentString("AB");
        input.setNowInsertPos(1);
        input.setInFocusNow(true);
        input.process(new TextEvent(0, "\u2028\uD842\uDFB7\u0085\u2029Z"));

        assertEquals("A\n\uD842\uDFB7\n\nZB", input.getContentString());
        assertSelection(7, -1, -1);
        Vector2f unicodeCaret = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, unicodeCaret);

        input.setContentString("AB");
        input.setNowInsertPos(1);
        input.process(new TextEvent(0, "\n\uD842\uDFB7\n\nZ"));
        Vector2f lineFeedCaret = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, lineFeedCaret);
        assertEquals(90, unicodeCaret.y);
        assertEquals(lineFeedCaret, unicodeCaret);
    }

    @Test
    void pastedPageAndLineTabulationBreaksMatchLineFeedsWithoutRemovingTabs() {
        input.setContentString("AB");
        input.setNowInsertPos(1);
        input.setInFocusNow(true);
        input.process(new TextEvent(0, "\f\u000B\t\uD842\uDFB7"));

        assertEquals("A\n\n\t\uD842\uDFB7B", input.getContentString());
        assertSelection(6, -1, -1);
        Vector2f actual = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, actual);

        input.setContentString("AB");
        input.setNowInsertPos(1);
        input.process(new TextEvent(0, "\n\n\t\uD842\uDFB7"));
        Vector2f expected = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, expected);
        assertEquals(70, actual.y);
        assertEquals(expected, actual);
    }

    @Test
    void singleLineInsertionRemovesPageAndLineTabulationBreaksBeforeLimitingLength() {
        input.setAllowMultiLine(false);
        input.setContentString("abcdef");
        input.setNowInsertPos(1);
        input.setContentStringLengthLimit(6);

        input.insertString("X\fY\u000BZ");
        assertEquals("aXYZbc", input.getContentString());
        assertSelection(4, -1, -1);

        input.insertString("\f");
        input.insertString("\u000B");
        assertEquals("aXYZbc", input.getContentString());
        assertSelection(4, -1, -1);
    }

    @Test
    void singleLineInsertionRemovesUnicodeLineEndingsBeforeLimitingLength() {
        input.setAllowMultiLine(false);
        input.setContentString("abcdef");
        input.setNowInsertPos(1);
        input.setContentStringLengthLimit(6);

        input.insertString("X\u0085Y\u2028Z\u2029");

        assertEquals("aXYZbc", input.getContentString());
        assertSelection(4, -1, -1);
    }

    @Test
    void singleLineInputOfUnicodeLineEndingsKeepsTheSelectedCharacter() {
        input.setAllowMultiLine(false);
        input.setContentString("A\uD842\uDFB7B");
        input.setNowSelectStartPos(3);
        input.setNowSelectEndPos(1);
        input.setNowInsertPos(3);

        input.insertString("\u0085\u2028\u2029");

        assertEquals("A\uD842\uDFB7B", input.getContentString());
        assertSelection(3, 3, 1);
    }

    @Test
    void directlySetUnicodeLineEndingsAreRemovedWhenSwitchingToSingleLine() {
        input.setContentString("\u0085");
        assertEquals("\n", input.getContentString());
        input.setContentString("A\u0085\uD842\uDFB7\u2028\u2029B");
        assertEquals("A\n\uD842\uDFB7\n\nB", input.getContentString());
        input.setNowInsertPos(6);

        input.setAllowMultiLine(false);

        assertEquals("A\uD842\uDFB7B", input.getContentString());
        assertSelection(3, -1, -1);
    }

    @Test
    void shiftVerticalSelectionFollowsTheColumnAcrossAnEmptyRowAndReverses() {
        String row = "A\uD842\uDFB7B";
        input.setContentString(row + "\n" + row + "\n\n" + row);
        input.setNowInsertPos(8);
        input.setInFocusNow(true);

        navigate(GLFW_KEY_DOWN, GLFW_MOD_SHIFT);
        assertSelection(10, 8, 10);
        navigate(GLFW_KEY_DOWN, GLFW_MOD_SHIFT);
        assertSelection(14, 8, 14);
        navigate(GLFW_KEY_UP, GLFW_MOD_SHIFT);
        assertSelection(10, 8, 10);
        navigate(GLFW_KEY_UP, GLFW_MOD_SHIFT);
        assertSelection(8, -1, -1);
        navigate(GLFW_KEY_UP, GLFW_MOD_SHIFT);
        assertSelection(3, 3, 8);
    }

    @Test
    void shiftUpExtendsAReversedMouseSelectionBeforeTyping() {
        input.setContentString("AB\nAB\nCD");
        input.setInFocusNow(true);
        dragSelect(160, 20, 60);
        assertSelection(3, 3, 5);

        navigate(GLFW_KEY_UP, GLFW_MOD_SHIFT);
        assertEquals(0, input.getNowInsertPos());
        input.process(new TextEvent(0, "Z"));

        assertEquals("Z\nCD", input.getContentString());
        assertSelection(1, -1, -1);
    }

    @Test
    void keepsTheCaretAndAcceptsTextWhenTheFontIsUnavailable() {
        input.setContentString("AB\nAB");
        input.setNowInsertPos(1);
        input.setInFocusNow(true);
        Font.setCurrentFont(null);

        dragSelect(60, 60, 30);
        assertEquals(1, input.getNowInsertPos());
        navigate(GLFW_KEY_DOWN);
        assertEquals(1, input.getNowInsertPos());

        Font.setCurrentFont(font);
        navigate(GLFW_KEY_DOWN);
        assertEquals(4, input.getNowInsertPos());

        Font.setCurrentFont(null);
        input.process(new TextEvent(0, "x"));
        assertEquals("AB\nAxB", input.getContentString());
        assertEquals(5, input.getNowInsertPos());
    }

    private float logicalCaretX(int offset, float toLogicalX) {
        input.setNowInsertPos(offset);
        Vector2f position = new Vector2f();
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, position);
        return position.x * toLogicalX;
    }

    private void assertSelection(int caret, int start, int end) {
        assertEquals(caret, input.getNowInsertPos());
        assertEquals(start, input.getNowSelectStartPos());
        assertEquals(end, input.getNowSelectEndPos());
    }

    private void navigate(int key) {
        navigate(key, 0);
    }

    private void navigate(int key, int mods) {
        input.process(new KeyboardEvent(0, key, 0, GLFW_PRESS, mods));
    }

    private void assertContentBeforeLongTail(String expected) {
        String content = input.getContentString();
        assertTrue(content.endsWith(LONG_TAIL));
        assertEquals(expected, content.substring(0, content.length() - LONG_TAIL.length()));
    }

    private void dragSelect(float fromX, float toX, float y) {
        input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_PRESS, 0, fromX, y));
        input.process(new MouseButtonEvent(0, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE, 0, toX, y));
    }

    private static final class CountingFont extends Font {
        private int measuredGlyphs;

        private CountingFont(GameManager manager) {
            super(manager.getResourceManager(), ResourceInfo.of(Font.class, STRING_TTF_FILE,
                    DrawTextStructTest.assetsPath().resolve("www/fonts/SourceHanSans-Normal.ttc").toUri().toString()));
        }

        @Override
        protected boolean forceLoad() {
            return getResourceManager().getResourceLoader(Font.class, STRING_TTF_FILE).test(this);
        }

        @Override
        public synchronized int writeGlyphQuad(int codePoint, FloatBuffer penX, FloatBuffer penY, STBTTAlignedQuad quad) {
            measuredGlyphs++;
            return super.writeGlyphQuad(codePoint, penX, penY, quad);
        }
    }
}
