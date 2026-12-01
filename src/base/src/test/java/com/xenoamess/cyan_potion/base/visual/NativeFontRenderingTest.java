package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.InputBox;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.TextBox;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.render.FramebufferCapture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.joml.Vector2f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.stb.STBTTAlignedQuad;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

import static com.xenoamess.multi_language.MultiLanguageStructure.ENGLISH;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.opengl.GL11.GL_BACK;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_NO_ERROR;
import static org.lwjgl.opengl.GL11.GL_RGBA;
import static org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;
import static org.lwjgl.opengl.GL11.glGetError;
import static org.lwjgl.opengl.GL11.glIsTexture;
import static org.lwjgl.opengl.GL11.glReadBuffer;
import static org.lwjgl.opengl.GL11.glReadPixels;

@EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
class NativeFontRenderingTest {
    @Test
    void growingTextBatchMatchesImmediateDrawingWithCallerVertexArraysAndClipping() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();
        Path asset = DrawTextStructTest.assetsPath().resolve("www/fonts/SourceHanSans-Normal.ttc");
        ResourceInfo<Font> source = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, asset.toUri().toString());
        try (window; Font font = DrawTextStructTest.fixtureFont(manager);
             BatchCountingFont immediate = new BatchCountingFont(manager, source)) {
            window.init();
            window.showWindow();
            font.init(window);
            int vao = GL30.glGenVertexArrays();
            int buffer = GL15.glGenBuffers();
            try {
                GL30.glBindVertexArray(vao);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, 4096L * 4 * Float.BYTES, GL15.GL_STATIC_DRAW);
                GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, buffer);
                GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
                GL11.glColorPointer(4, GL11.GL_FLOAT, 0, 0L);
                GL13.glClientActiveTexture(GL13.GL_TEXTURE1);
                GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 0, 0L);

                GL11.glEnable(GL11.GL_SCISSOR_TEST);
                GL11.glScissor(40, 0, window.getFramebufferWidth() - 40, window.getFramebufferHeight());
                glClearColor(0, 0, 0, 1);
                DrawTextStruct layout = new DrawTextStruct();
                layout.setLeftTopPosXY(24, 28);
                layout.setWidthHeight(264, 23);
                layout.setColor(Colors.WHITE);
                String first = "A".repeat(68) + " ".repeat(14) + "\u4E2D".repeat(68);
                String larger = "A".repeat(512) + "\u4E2D".repeat(512);
                for (String text : List.of(first, larger, first)) {
                    layout.setText(text);
                    layout.setFont(immediate);
                    glClear(GL_COLOR_BUFFER_BIT);
                    layout.draw();
                    int[] expected = capturePixels(window);
                    float[] immediateCoordinate = new float[4];
                    GL11.glGetFloatv(GL11.GL_CURRENT_TEXTURE_COORDS, immediateCoordinate);
                    assertTrue(Arrays.stream(expected).anyMatch(pixel -> (pixel & 0xffffff) != 0));

                    layout.setFont(font);
                    glClear(GL_COLOR_BUFFER_BIT);
                    layout.draw();
                    assertArrayEquals(expected, capturePixels(window));
                    float[] batchedCoordinate = new float[4];
                    GL11.glGetFloatv(GL11.GL_CURRENT_TEXTURE_COORDS, batchedCoordinate);
                    assertArrayEquals(immediateCoordinate, batchedCoordinate);
                    assertEquals(vao, GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING));
                    assertEquals(buffer, GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING));
                    assertEquals(buffer, GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING));
                    assertEquals(GL13.GL_TEXTURE1, GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE));
                    assertEquals(buffer, GL11.glGetInteger(GL15.GL_TEXTURE_COORD_ARRAY_BUFFER_BINDING));
                    assertTrue(GL11.glIsEnabled(GL11.GL_TEXTURE_COORD_ARRAY));
                    assertTrue(GL11.glIsEnabled(GL11.GL_COLOR_ARRAY));
                    assertTrue(GL11.glIsEnabled(GL11.GL_SCISSOR_TEST));
                    assertEquals(GL_NO_ERROR, glGetError());
                }
            } finally {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
                GL30.glBindVertexArray(0);
                GL15.glDeleteBuffers(buffer);
                GL30.glDeleteVertexArrays(vao);
            }
        }
    }

    @Test
    void unshapedVariationSequencesDrawOnlyTheBaseGlyphs() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();
        try (window) {
            window.init();
            window.showWindow();
            try (Font font = DrawTextStructTest.fixtureFont(manager)) {
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                window.drawTextCenter(font, 160, 80, 30, -3, Colors.WHITE, "\u2665 \u845BH");
                int[] expected = capturePixels(window);

                glClear(GL_COLOR_BUFFER_BIT);
                window.drawTextCenter(font, 160, 80, 30, -3, Colors.WHITE,
                        "\u2665\uFE0F \u845B\uDB40\uDD00H");
                int[] observed = capturePixels(window);

                assertTrue(Arrays.stream(expected).anyMatch(pixel -> (pixel & 0xffffff) != 0));
                assertTrue(Arrays.equals(expected, observed), () -> "variation selectors changed the rendered frame ("
                        + Arrays.hashCode(expected) + " vs " + Arrays.hashCode(observed) + ")");
            }
        }
    }

    @Test
    void blankGlyphsKeepVisibleGlyphPositionsAndDoNotSplitAtlasBatches() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();
        Path asset = DrawTextStructTest.assetsPath().resolve("www/fonts/SourceHanSans-Normal.ttc");
        ResourceInfo<Font> source = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, asset.toUri().toString());

        try (window; BatchCountingFont font = new BatchCountingFont(manager, source)) {
            window.init();
            window.showWindow();

            assertSpacedGlyphsBatchTogether(window, font, "\u4E0A");
            assertSpacedGlyphsBatchTogether(window, font, "\uD842\uDFB7");
            assertSpacedGlyphsBatchTogether(window, font, "\uD83D\uDE80");
        }
    }

    private static void assertSpacedGlyphsBatchTogether(GameWindow window, BatchCountingFont font, String glyph) {
        String label = glyph + " " + glyph + " " + glyph;
        int codePoint = glyph.codePointAt(0);
        float characterSpace = -2;
        float stride;
        int page;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var penX = stack.floats(0);
            var penY = stack.floats(0);
            var quad = STBTTAlignedQuad.malloc(stack);
            page = font.writeGlyphQuad(codePoint, penX, penY, quad);
            penX.put(0, penX.get(0) - characterSpace);
            font.writeGlyphQuad(' ', penX, penY, quad);
            stride = penX.get(0) - characterSpace;
        }

        glClearColor(0, 0, 0, 1);
        Font.TextMetrics natural = font.measureText(glyph, characterSpace);
        glClear(GL_COLOR_BUFFER_BIT);
        font.pages.clear();
        DrawTextStruct layout = window.drawTextLeftTop(font, 28, 32, natural.height(), characterSpace,
                Colors.WHITE, label);
        var usedPages = List.copyOf(font.pages);
        int[] together = capturePixels(window);

        glClear(GL_COLOR_BUFFER_BIT);
        for (int i = 0; i < 3; i++) {
            font.drawTextLeftTop(layout.getLeftTopPosX() + i * stride * layout.getScaleX(), layout.getLeftTopPosY(),
                    layout.getScaleX(), layout.getScaleY(), layout.getCharacterSpace(), Colors.WHITE, glyph);
        }
        int[] reference = capturePixels(window);

        assertTrue(Arrays.stream(together).anyMatch(pixel -> (pixel & 0xffffff) != 0));
        assertArrayEquals(reference, together);
        assertEquals(List.of(page), usedPages, () -> "visible atlas batches for U+" + Integer.toHexString(codePoint)
                + ", frame hash " + Arrays.hashCode(together));
    }

    private static int[] capturePixels(GameWindow window) {
        var frame = FramebufferCapture.readBackBuffer(window, false);
        assertEquals(GL_NO_ERROR, glGetError());
        return frame.getRGB(0, 0, frame.getWidth(), frame.getHeight(), null, 0, frame.getWidth());
    }

    private static final class BatchCountingFont extends Font {
        private final List<Integer> pages = new ArrayList<>();

        private BatchCountingFont(GameManager manager, ResourceInfo<Font> source) {
            super(manager.getResourceManager(), source);
        }

        @Override
        public synchronized int atlasTexture(int page) {
            pages.add(page);
            return super.atlasTexture(page);
        }
    }

    @Test
    void textBoxKeepsSpacedSupplementaryGlyphsInOneAtlasBatch() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();
        Path asset = DrawTextStructTest.assetsPath().resolve("www/fonts/SourceHanSans-Normal.ttc");
        ResourceInfo<Font> source = ResourceInfo.of(Font.class, Font.STRING_TTF_FILE, asset.toUri().toString());
        Font previous = Font.getCurrentFont();

        try (window; BatchCountingFont font = new BatchCountingFont(manager, source)) {
            window.init();
            window.showWindow();
            Font.setCurrentFont(font);
            String glyph = "\uD842\uDFB7";
            float left = 30;
            TextBox box = new TextBox(window);
            box.init(left, 30, 240, 100);
            box.setWordWrap(false);
            box.setCharHeight(font.getMaxCharHeight());

            float[] offsets = new float[3];
            int glyphPage = -1;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var penX = stack.floats(0);
                var penY = stack.floats(0);
                var quad = STBTTAlignedQuad.malloc(stack);
                for (int i = 0; i < offsets.length; i++) {
                    offsets[i] = penX.get(0);
                    glyphPage = font.writeGlyphQuad(glyph.codePointAt(0), penX, penY, quad);
                    font.writeGlyphQuad(' ', penX, penY, quad);
                }
            }

            font.pages.clear();
            int[] together = drawTextBox(window, box, glyph + " " + glyph + " " + glyph);
            List<Integer> pages = List.copyOf(font.pages);
            glClear(GL_COLOR_BUFFER_BIT);
            box.setContentString(glyph);
            float scale = font.getScale(box.getCharHeight() / window.getLogicWindowHeight() * window.getRealWindowHeight());
            float clientToLogical = (float) window.getLogicWindowWidth() / window.getRealWindowWidth();
            for (float offset : offsets) {
                box.setLeftTopPosX(left + offset * scale * clientToLogical);
                box.ifVisibleThenDraw();
            }

            assertArrayEquals(capturePixels(window), together);
            assertTrue(Arrays.stream(together).anyMatch(pixel -> (pixel & 0xffffff) != 0));
            assertEquals(List.of(glyphPage), pages, () -> "TextBox atlas batches, frame hash " + Arrays.hashCode(together));
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    @Test
    void drawsBakedMixedAtlasTextAgainAndReloadsItsTextures() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();

        try {
            window.init();
            window.showWindow();
            try (Font font = DrawTextStructTest.fixtureFont(manager)) {
                assertTrue(font.load());
                font.init(window);

                int latinPage = 'H' / Font.EACH_CHAR_NUM;
                int cjkPage = '\u4E2D' / Font.EACH_CHAR_NUM;
                assertNotEquals(latinPage, cjkPage);
                int latinTexture = font.getFontTextures().getPrimitive(latinPage);
                int cjkTexture = font.getFontTextures().getPrimitive(cjkPage);
                assertTrue(glIsTexture(latinTexture));
                assertTrue(glIsTexture(cjkTexture));

                DrawTextStruct layout = new DrawTextStruct();
                layout.setFont(font);
                layout.setText("H\u4E2DH");
                layout.setColor(Colors.WHITE);
                layout.setLeftTopPosXY(32, 50);
                layout.setScaleXY(1, 1);
                layout.setCharacterSpace(-24);
                layout.bake();

                GlyphCoverage first = drawAndRead(window, layout);
                assertTrue(first.left() > 0 && first.middle() > 0 && first.right() > 0, first.toString());
                assertEquals(0, first.outside());
                assertEquals(first, drawAndRead(window, layout));

                font.close();
                assertTrue(font.getFontTextures().isEmpty());
                assertFalse(glIsTexture(latinTexture));
                assertFalse(glIsTexture(cjkTexture));

                assertTrue(font.load());
                assertTrue(font.getFontTextures().isEmpty());
                assertEquals(first, drawAndRead(window, layout));
                assertTrue(glIsTexture(font.getFontTextures().getPrimitive(latinPage)));
                assertTrue(glIsTexture(font.getFontTextures().getPrimitive(cjkPage)));
            }
        } finally {
            window.close();
        }
    }

    @Test
    void selectsAndMovesAcrossScaledTextRowsInARealWindow() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();
        window.setLogicWindowSize(640, 240);
        manager.getGameWindowComponentTree().init();
        manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
        Font previous = Font.getCurrentFont();
        try (window) {
            window.init();
            window.showWindow();
            window.pollEvents();
            try (Font font = DrawTextStructTest.fixtureFont(manager)) {
                Font.setCurrentFont(font);
                InputBox input = new InputBox(window);
                input.init(40, 24, 560, 180);
                input.setCharHeight(32);
                input.setUseAllowCharSet(false);
                input.setInFocusNow(true);
                input.setContentString("A\ud83d\ude80 A\n\nA\ud83d\ude80 A");
                manager.getGameWindowComponentTree().getRoot().newNode(input);

                mouseAtClientPosition(window, 22, 30, GLFW_PRESS);
                assertEquals(0, input.getNowInsertPos());
                assertEquals(0, input.getNowSelectStartPos());
                mouseAtClientPosition(window, 180, 30, GLFW_RELEASE);
                assertEquals(0, input.getNowSelectStartPos());
                assertEquals(5, input.getNowSelectEndPos());

                var boundaries = new LinkedHashSet<Integer>();
                for (int x = 20; x <= 180; x++) {
                    boundaries.add(input.drawTextGivenHeightLeftTopAndGetIndex(x, 30, false, null));
                }
                assertEquals(List.of(0, 1, 3, 4, 5), List.copyOf(boundaries));
                assertTrue(font.getFontTextures().isEmpty());
                assertDrawsSelectionAndCaret(window, input);

                key(window, GLFW_KEY_DOWN);
                assertEquals(6, input.getNowInsertPos());
                key(window, GLFW_KEY_DOWN);
                assertEquals(12, input.getNowInsertPos());
                key(window, GLFW_KEY_UP);
                assertEquals(6, input.getNowInsertPos());

                Vector2f caret = new Vector2f();
                input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, caret);
                assertEquals(20, caret.x, 0.001);
                assertEquals(54, caret.y, 0.001);
                assertEquals(GL_NO_ERROR, glGetError());
            }
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    @Test
    void inputCaretRendersOnlyBetweenMouseFocusAndEscape() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();
        var sceneTree = manager.getGameWindowComponentTree();
        sceneTree.init();
        manager.getKeymap().put("GLFW_MOUSE_BUTTON_LEFT", "XENOAMESS_MOUSE_BUTTON_LEFT");
        Font previous = Font.getCurrentFont();
        try (window) {
            window.init();
            window.showWindow();
            window.pollEvents();
            try (Font font = DrawTextStructTest.fixtureFont(manager)) {
                Font.setCurrentFont(font);
                InputBox input = new InputBox(window);
                input.init(40, 24, 180, 80);
                input.setCharHeight(30);
                input.setCursorShineTime(0);
                input.setCursorColor(1, 0, 0, 1);
                sceneTree.getRoot().newNode(input);

                assertFalse(input.isInFocusNow());
                int[] initial = drawInput(window, input, "Edit");
                mouseAtClientPosition(window, 100, 45, GLFW_PRESS);
                sceneTree.update();
                mouseAtClientPosition(window, 100, 45, GLFW_RELEASE);
                assertTrue(input.isInFocusNow());
                int[] focused = drawInput(window, input, "Edit");

                key(window, GLFW_KEY_ESCAPE);
                sceneTree.update();
                assertFalse(input.isInFocusNow());
                int[] blurred = drawInput(window, input, "Edit");

                assertTrue(Arrays.stream(initial).anyMatch(pixel -> (pixel & 0xff) > 64),
                        "unfocused text remains visible");
                assertFalse(hasRedCaret(initial), "unfocused input has no caret");
                assertTrue(hasRedCaret(focused), "focused input shows the caret");
                assertArrayEquals(initial, blurred, "Escape hides the caret while preserving the text");
            }
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    private static boolean hasRedCaret(int[] pixels) {
        return Arrays.stream(pixels).anyMatch(pixel -> (pixel & 0xffffff) == 0xff0000);
    }

    @Test
    void drawsSupportedSupplementaryGlyphAndReusesItsTexture() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();
        Font previous = Font.getCurrentFont();
        try (window) {
            window.init();
            window.showWindow();
            try (Font font = DrawTextStructTest.fixtureFont(manager)) {
                Font.setCurrentFont(font);
                InputBox input = new InputBox(window);
                input.init(30, 30, 240, 100);
                input.setCharHeight(48);
                input.setUseAllowCharSet(false);
                input.setCursorColor(0, 0, 0, 0);
                input.setCursorShineTime(0);

                int glyphPage;
                int secondPage;
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    var penX = stack.floats(0);
                    var penY = stack.floats(0);
                    var quad = STBTTAlignedQuad.malloc(stack);
                    glyphPage = font.writeGlyphQuad(0x20BB7, penX, penY, quad);
                    secondPage = font.writeGlyphQuad(0x1F100, penX.put(0, 0), penY.put(0, 0), quad);
                }
                assertTrue(font.getFontTextures().isEmpty());

                int[] glyphPixels = drawInput(window, input, "A\uD842\uDFB7Z");
                int[] glyphOnly = drawInput(window, input, "\uD842\uDFB7");
                assertTrue(Arrays.stream(glyphOnly).anyMatch(rgb -> (rgb & 0xFFFFFF) != 0));
                int texture = font.atlasTexture(glyphPage);
                assertTrue(glIsTexture(texture));

                int[] secondGlyph = drawInput(window, input, "\uD83C\uDD00");
                assertTrue(Arrays.stream(secondGlyph).anyMatch(rgb -> (rgb & 0xFFFFFF) != 0));
                assertFalse(Arrays.equals(glyphOnly, secondGlyph));
                int secondTexture = font.atlasTexture(secondPage);
                assertTrue(glIsTexture(secondTexture));
                assertNotEquals(texture, secondTexture);
                assertArrayEquals(glyphPixels, drawInput(window, input, "A\uD842\uDFB7Z"));
                assertArrayEquals(secondGlyph, drawInput(window, input, "\uD83C\uDD00"));
                assertEquals(texture, font.atlasTexture(glyphPage));
                assertEquals(secondTexture, font.atlasTexture(secondPage));

                int[] replacementPixels = drawInput(window, input, "A\uFFFDZ");
                assertArrayEquals(replacementPixels, drawInput(window, input, "A\uD83D\uDE80Z"));
                assertFalse(Arrays.equals(glyphPixels, replacementPixels));

                font.close();
                assertFalse(glIsTexture(texture));
                assertFalse(glIsTexture(secondTexture));
                assertEquals(GL_NO_ERROR, glGetError());
            }
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    @Test
    void textBoxPreservesWrappingAndDrawsSupplementaryCodePoints() {
        GameManager manager = createManager();
        GameWindow window = manager.getGameWindow();
        Font previous = Font.getCurrentFont();
        try (window) {
            window.init();
            window.showWindow();
            try (Font font = DrawTextStructTest.fixtureFont(manager)) {
                Font.setCurrentFont(font);
                TextBox textBox = new TextBox(window);
                textBox.init(30, 30, 220, 100);
                textBox.setCharHeight(24);
                float width = font.measureText("A B", 0).width() * font.getScale(textBox.getCharHeight()) + 1;

                textBox.setWordWrap(true);
                int[] expectedWordWrap = drawTextBox(window, textBox, "A \nBC");
                textBox.setWidth(width);
                assertArrayEquals(expectedWordWrap, drawTextBox(window, textBox, "A BC"), "whole-word wrapping");

                textBox.setWordWrap(false);
                textBox.setWidth(220);
                int[] expectedCharacterWrap = drawTextBox(window, textBox, "A B\nC");
                textBox.setWidth(width);
                assertArrayEquals(expectedCharacterWrap, drawTextBox(window, textBox, "A BC"), "per-character wrapping");

                textBox.setWidth(220);
                int[] replacement = drawTextBox(window, textBox, "A\uFFFDZ");
                assertArrayEquals(replacement, drawTextBox(window, textBox, "A\uD83D\uDE80Z"),
                        "a missing supplementary code point uses one replacement glyph");
                int[] glyph = drawTextBox(window, textBox, "A\uD842\uDFB7Z");
                assertFalse(Arrays.equals(replacement, glyph));
                assertArrayEquals(glyph, drawTextBox(window, textBox, "A\uD842\uDFB7Z"));

                int[] expectedGlyphWrap = drawTextBox(window, textBox, "A\n\uD842\uDFB7\nZ");
                textBox.setWidth(font.measureText("A", 0).width() * font.getScale(textBox.getCharHeight()) + 1);
                assertArrayEquals(expectedGlyphWrap, drawTextBox(window, textBox, "A\uD842\uDFB7Z"),
                        "a supplementary code point wraps as one unit");
            }
        } finally {
            Font.setCurrentFont(previous);
        }
    }

    private static int[] drawTextBox(GameWindow window, TextBox box, String text) {
        box.setContentString(text);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        box.ifVisibleThenDraw();
        var frame = FramebufferCapture.readBackBuffer(window, false);
        assertEquals(GL_NO_ERROR, glGetError());
        return frame.getRGB(0, 0, frame.getWidth(), frame.getHeight(), null, 0, frame.getWidth());
    }

    private static int[] drawInput(GameWindow window, InputBox input, String text) {
        input.setContentString(text);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        input.ifVisibleThenDraw();
        var frame = FramebufferCapture.readBackBuffer(window, false);
        assertEquals(GL_NO_ERROR, glGetError());
        return frame.getRGB(0, 0, frame.getWidth(), frame.getHeight(), null, 0, frame.getWidth());
    }

    private static void assertDrawsSelectionAndCaret(GameWindow window, InputBox input) {
        input.setCursorShineTime(0);
        input.setCursorColor(1, 0, 0, 1);
        input.setTextSelectColor(0, 1, 0, 1);
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        input.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, true, null);
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        try {
            glReadBuffer(GL_BACK);
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            assertEquals(GL_NO_ERROR, glGetError());
            int[] colors = new int[3];
            for (int pixelY = 0; pixelY < height; pixelY++) {
                float y = (height - pixelY - 0.5f) * window.getRealWindowHeight() / height;
                if (y < 18 || y >= 90) {
                    continue;
                }
                int row = (int) ((y - 18) / 24);
                for (int x = 0; x < width; x++) {
                    int pixel = (pixelY * width + x) * 4;
                    int red = Byte.toUnsignedInt(rgba.get(pixel));
                    int green = Byte.toUnsignedInt(rgba.get(pixel + 1));
                    int blue = Byte.toUnsignedInt(rgba.get(pixel + 2));
                    if (red > 64 || green > 64 || blue > 64) {
                        colors[row] |= blue > 64 ? 4 : red > green ? 1 : 2;
                    }
                }
            }
            assertEquals(3, colors[0], "selected glyphs and caret on the first row");
            assertEquals(0, colors[1], "empty middle row");
            assertEquals(4, colors[2], "unselected glyphs on the last row");
        } finally {
            MemoryUtil.memFree(rgba);
        }
    }

    private static void mouseAtClientPosition(GameWindow window, double x, double y, int action) {
        // These synthetic clicks use the real window's geometry independently of desktop focus.
        float logicalX = (float) (x / window.getRealWindowWidth() * window.getLogicWindowWidth());
        float logicalY = (float) (y / window.getRealWindowHeight() * window.getLogicWindowHeight());
        window.setMousePosX(logicalX);
        window.setMousePosY(logicalY);
        var manager = window.getGameManager();
        manager.eventListAdd(new MouseButtonEvent(window.getWindow(), GLFW_MOUSE_BUTTON_LEFT, action, 0, logicalX, logicalY));
        manager.solveEvents();
    }

    private static void key(GameWindow window, int key) {
        var manager = window.getGameManager();
        manager.getCallbackManager().getKeyCallback().invoke(window.getWindow(), key, 0, GLFW_PRESS, 0);
        manager.solveEvents();
    }

    private static GameManager createManager() {
        GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        };
        GameWindow window = manager.getGameWindow();
        configureWindow(manager, window);
        Font.PUT_FONT_LOADER_TTF_FILE.apply(manager);
        return manager;
    }

    private static void configureWindow(GameManager manager, GameWindow window) {
        Path assets = DrawTextStructTest.assetsPath();
        GameSettings settings = new GameSettings(null);
        settings.setTitleTextID("font-test");
        settings.setIconFilePath(assets.resolve("www/icon/icon.png").toUri().toString());
        settings.setShaderFolderPath(assets.resolve("shaders").toUri().toString());
        manager.getDataCenter().setGameSettings(settings);
        MultiLanguageStructure text = new MultiLanguageStructure();
        text.putText(ENGLISH, "font-test", "Cyan Potion font test");
        text.setCurrentLanguage(ENGLISH);
        manager.getDataCenter().setTextStructure(text);
        window.setLogicWindowSize(320, 180);
        window.setRealWindowSize(320, 180);
    }

    private static GlyphCoverage drawAndRead(GameWindow window, DrawTextStruct layout) {
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        layout.draw();

        Font font = layout.getFont();
        float spacing = layout.getCharacterSpace();
        float startX = layout.getLeftTopPosX();
        float startY = layout.getLeftTopPosY();
        float firstSplit = startX + font.measureText("H", spacing).width() - spacing / 2;
        float secondSplit = startX + font.measureText("H\u4E2D", spacing).width() - spacing / 2;
        float endX = startX + layout.getWidth();
        float endY = startY + layout.getHeight();
        int width = window.getFramebufferWidth();
        int height = window.getFramebufferHeight();
        assertTrue(width > 0 && height > 0);
        float scaleX = (float) window.getRealWindowWidth() / width;
        float scaleY = (float) window.getRealWindowHeight() / height;

        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        int left = 0;
        int middle = 0;
        int right = 0;
        int outside = 0;
        try {
            glReadBuffer(GL_BACK);
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            assertEquals(GL_NO_ERROR, glGetError());
            for (int row = 0; row < height; row++) {
                float y = (height - row - 0.5f) * scaleY;
                for (int column = 0; column < width; column++) {
                    if (Byte.toUnsignedInt(rgba.get((row * width + column) * 4)) < 32) {
                        continue;
                    }
                    float x = (column + 0.5f) * scaleX;
                    if (x < startX - 2 || x > endX + 2 || y < startY - 12 || y > endY + 12) {
                        outside++;
                    } else if (x < firstSplit) {
                        left++;
                    } else if (x < secondSplit) {
                        middle++;
                    } else {
                        right++;
                    }
                }
            }
        } finally {
            MemoryUtil.memFree(rgba);
        }
        return new GlyphCoverage(left, middle, right, outside);
    }

    private record GlyphCoverage(int left, int middle, int right, int outside) {
    }
}
