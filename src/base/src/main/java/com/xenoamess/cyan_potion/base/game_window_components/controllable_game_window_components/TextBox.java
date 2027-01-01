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

package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.cyan_potion.i18n.I18n;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.stb.STBTTAlignedQuad;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL11.GL_QUADS;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.glBegin;
import static org.lwjgl.opengl.GL11.glBindTexture;
import static org.lwjgl.opengl.GL11.glColor4f;
import static org.lwjgl.opengl.GL11.glEnable;
import static org.lwjgl.opengl.GL11.glEnd;


/**
 * <p>TextBox class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */

@EqualsAndHashCode(callSuper = true)
@ToString
public class TextBox extends AbstractControllableGameWindowComponent {

    /** Font override for this component. Null follows the current game font. */
    @Getter
    @Setter
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Font font;

    private static final int NEXT_LINE = '\u0085';
    private static final int ZERO_WIDTH_SPACE = '\u200B';

    private Boolean wordWrapOverride;

    private String contentString = "";
    @Getter
    private String textKey;
    private Object[] textArguments;
    private long textRevision = -1;

    /** A literal replaces the previous translation binding. */
    public void setContentString(String text) {
        textKey = null;
        textArguments = null;
        contentString = text;
    }

    /** Bind to a translation, optionally supplying alternating ICU argument names and values. */
    public void setTextKey(String key, Object... arguments) {
        textKey = java.util.Objects.requireNonNull(key);
        textArguments = arguments.clone();
        textRevision = -1;
    }

    public String getContentString() {
        if (textKey != null) {
            I18n texts = getGameWindow().getGameManager().getI18n();
            if (texts == null) return "[" + textKey + "]";
            long revision = texts.revision();
            if (textRevision != revision) {
                contentString = textArguments.length == 0 ? texts.get(textKey) : texts.format(textKey, textArguments);
                textRevision = revision;
            }
        }
        return contentString;
    }

    @Getter
    @Setter
    private float charHeight = 20.0f;

    @Getter
    @Setter
    private final Vector4f textColor = new Vector4f(1, 1, 1, 1);

    /**
     * <p>Constructor for TextBox.</p>
     *
     * @param gameWindow gameWindow
     */
    @SuppressWarnings("unused")
    public TextBox(GameWindow gameWindow) {
        super(gameWindow);
    }

    /**
     * Returns whether this text box wraps at word boundaries.
     *
     * @return the configured mode, or the current language's mode by default
     */
    public boolean isWordWrap() {
        if (wordWrapOverride != null) {
            return wordWrapOverride;
        }
        I18n texts = getGameWindow().getGameManager().getI18n();
        return texts != null && texts.settings().wordWrap();
    }

    /**
     * Sets an explicit wrapping mode.
     *
     * @param wordWrap whether to wrap at word boundaries
     */
    public void setWordWrap(boolean wordWrap) {
        wordWrapOverride = wordWrap;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean ifVisibleThenDraw() {
        this.drawText();
        return true;
    }


    /**
     * <p>drawText.</p>
     */
    public void drawText() {
        String text = getContentString();
        if (text.isEmpty()) {
            return;
        }
        Font font = this.font != null ? this.font : Font.getCurrentFont();
        if (font == null) {
            return;
        }
        try (GlyphPainter painter = new GlyphPainter(font, getTextColor())) {
            layoutText(text, font, painter);
        }
    }

    // The visitor consumes each quad before the next glyph reuses it.
    void layoutText(String text, Font font, GlyphVisitor visitor) {
        GameWindow window = getGameWindow();
        float left = getLeftTopPosX() / window.getLogicWindowWidth() * window.getRealWindowWidth();
        float width = getWidth() / window.getLogicWindowWidth() * window.getRealWindowWidth();
        int logicalHeight = window.getLogicWindowHeight();
        int realHeight = window.getRealWindowHeight();
        float charHeight = getCharHeight();
        float scale = font.getScale(charHeight / logicalHeight * realHeight);
        double lineHeight = charHeight / (double) logicalHeight * realHeight;
        double firstBaseline = getLeftTopPosY() / (double) logicalHeight * realHeight + lineHeight * 0.8;
        boolean wordWrap = isWordWrap();

        try (MemoryStack stack = MemoryStack.stackPush()) {
            var penX = stack.floats(0);
            var penY = stack.floats(0);
            var quad = STBTTAlignedQuad.malloc(stack);
            int line = 0;
            float baseline = (float) firstBaseline;
            boolean hasTextOnLine = false;

            for (int offset = 0; offset < text.length();) {
                int codePoint = text.codePointAt(offset);
                int firstEnd = offset + Character.charCount(codePoint);
                int runEnd = firstEnd;
                if (isExplicitLineBreak(codePoint)) {
                    line++;
                    baseline = (float) (firstBaseline + line * lineHeight);
                    penX.put(0, 0);
                    hasTextOnLine = false;
                    offset = firstEnd;
                    if (codePoint == '\r' && offset < text.length() && text.charAt(offset) == '\n') {
                        offset++;
                    }
                    continue;
                }
                if (codePoint < ' ' || codePoint == ZERO_WIDTH_SPACE || Font.isVariationSelector(codePoint)) {
                    offset = runEnd;
                    continue;
                }

                int preparedPage = -1;
                if (!Character.isWhitespace(codePoint)) {
                    float previousPenX = penX.get(0);
                    float runRight = Float.NaN;
                    if (hasTextOnLine) {
                        preparedPage = font.writeGlyphQuad(codePoint, penX, penY, quad);
                        runRight = quad.x1();
                    }
                    if (wordWrap) {
                        boolean measureRun = hasTextOnLine;
                        while (runEnd < text.length()) {
                            int next = text.codePointAt(runEnd);
                            if (Character.isWhitespace(next) || next == NEXT_LINE || next == ZERO_WIDTH_SPACE) {
                                break;
                            }
                            if (measureRun && next >= ' ' && !Font.isVariationSelector(next)) {
                                // The accumulated right edge cannot shrink at a nonnegative scale.
                                if (scale >= 0 && runRight * scale > width) {
                                    measureRun = false;
                                } else {
                                    font.writeGlyphQuad(next, penX, penY, quad);
                                    runRight = Math.max(runRight, quad.x1());
                                }
                            }
                            runEnd += Character.charCount(next);
                        }
                    }
                    if (hasTextOnLine && runRight * scale > width) {
                        line++;
                        baseline = (float) (firstBaseline + line * lineHeight);
                        penX.put(0, 0);
                        preparedPage = -1;
                    } else if (hasTextOnLine && runEnd > firstEnd) {
                        penX.put(0, previousPenX);
                        preparedPage = -1;
                    }
                    hasTextOnLine = true;
                }

                if (preparedPage >= 0) {
                    visitor.visit(preparedPage, left, baseline, scale, quad);
                    offset = firstEnd;
                    continue;
                }
                while (offset < runEnd) {
                    int character = text.codePointAt(offset);
                    offset += Character.charCount(character);
                    if (character < ' ' || Font.isVariationSelector(character)) {
                        continue;
                    }
                    int page = font.writeGlyphQuad(character, penX, penY, quad);
                    visitor.visit(page, left, baseline, scale, quad);
                }
            }
        }
    }

    private static boolean isExplicitLineBreak(int codePoint) {
        return switch (codePoint) {
            case '\n', '\u000B', '\f', '\r', NEXT_LINE, '\u2028', '\u2029' -> true;
            default -> false;
        };
    }

    @FunctionalInterface
    interface GlyphVisitor {
        void visit(int page, float left, float baseline, float scale, STBTTAlignedQuad quad);
    }

    private static final class GlyphPainter implements GlyphVisitor, AutoCloseable {
        private final Font font;
        private final Vector4fc color;
        private int activePage = -1;

        private GlyphPainter(Font font, Vector4fc color) {
            this.font = font;
            this.color = color;
        }

        @Override
        public void visit(int page, float left, float baseline, float scale, STBTTAlignedQuad quad) {
            if (quad.x0() == quad.x1() || quad.y0() == quad.y1()) {
                return;
            }
            if (page != activePage) {
                if (activePage >= 0) {
                    close();
                } else {
                    font.bind();
                    glEnable(GL_TEXTURE_2D);
                    if (color != null) {
                        glColor4f(color.x(), color.y(), color.z(), color.w());
                    }
                }
                glBindTexture(GL_TEXTURE_2D, font.atlasTexture(page));
                glBegin(GL_QUADS);
                activePage = page;
            }
            Font.drawBoxTC(left + quad.x0() * scale, baseline + quad.y0() * scale,
                    left + quad.x1() * scale, baseline + quad.y1() * scale,
                    quad.s0(), quad.t0(), quad.s1(), quad.t1());
        }

        @Override
        public void close() {
            if (activePage >= 0) {
                glEnd();
                activePage = -1;
            }
        }
    }

    /**
     * <p>Getter for the field <code>textColor</code>.</p>
     *
     * @return return
     */
    public Vector4fc getTextColor() {
        return new Vector4f(textColor);
    }

    /**
     * <p>Setter for the field <code>textColor</code>.</p>
     *
     * @param textColor textColor
     */
    @SuppressWarnings("unused")
    public void setTextColor(Vector4fc textColor) {
        this.textColor.set(textColor);
    }

    /**
     * <p>Setter for the field <code>textColor</code>.</p>
     *
     * @param x textColor.x
     * @param y textColor.y
     * @param z textColor.z
     * @param w textColor.w
     */
    @SuppressWarnings("unused")
    public void setTextColor(float x, float y, float z, float w) {
        this.textColor.set(x, y, z, w);
    }
}

