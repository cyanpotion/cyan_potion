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

import com.xenoamess.commonx.java.lang.IllegalArgumentExceptionUtilsx;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.io.ClipboardUtil;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.TextEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.visual.Font;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.apache.commons.lang3.StringUtils;
import org.joml.Vector2f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.stb.STBTTAlignedQuad;
import org.lwjgl.system.MemoryStack;

import java.awt.HeadlessException;
import java.nio.FloatBuffer;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.xenoamess.cyan_potion.base.visual.Font.EACH_CHAR_NUM;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_C;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_V;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_X;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_REPEAT;
import static org.lwjgl.opengl.GL11.GL_QUADS;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.glBegin;
import static org.lwjgl.opengl.GL11.glBindTexture;
import static org.lwjgl.opengl.GL11.glColor4f;
import static org.lwjgl.opengl.GL11.glDisable;
import static org.lwjgl.opengl.GL11.glEnable;
import static org.lwjgl.opengl.GL11.glEnd;
import static org.lwjgl.opengl.GL11.glRectf;
import static org.lwjgl.stb.STBTruetype.stbtt_GetPackedQuad;


/**
 * <p>InputBox class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class InputBox extends AbstractControllableGameWindowComponent {

    /**
     * Constant <code>NEXT_LINE_STRING="\n"</code>
     */
    public static final String NEXT_LINE_STRING = "\n";

    /**
     * the time between every single slash shines.
     */
    @Getter
    @Setter
    private long cursorShineTime = 1000L;

    @Getter
    @Setter
    private String contentString = "";

    @Getter
    @Setter
    private int nowInsertPos = 0;

    @Getter
    @Setter
    private int nowSelectStartPos = -1;

    @Getter
    @Setter
    private int nowSelectEndPos = -1;

    @Getter
    @Setter
    private float charHeight = 20.0f;

    private final Vector4f textColor = new Vector4f(1, 1, 1, 1);

    private final Vector4f textSelectColor = new Vector4f(0.3f, 0.5f, 0.5f, 1);

    private final Vector4f cursorColor = new Vector4f(1f, 1f, 1f, 1);

    /**
     * if allowMultiLine is true then this InputBox allows multiline.
     * otherwise does not allow multiLine(all contents must be in one line. all /n will be deleted).
     */
    private final AtomicBoolean allowMultiLine = new AtomicBoolean(true);

    @Getter
    @Setter
    private int contentStringLengthLimit = -1;

    /**
     * if useAllowCharSet is true then this InputBox use {@link #allowCharSet},
     * and only chars in {@link #allowCharSet} are allowed in this InputBox.
     */
    private final AtomicBoolean useAllowCharSet = new AtomicBoolean(true);

    /**
     * @see #useAllowCharSet
     */
    @Getter
    private final Set<Character> allowCharSet = new HashSet<>();

    /**
     * if useAllowCharSet is true then this InputBox use {@link #disallowCharSet},
     * and only chars not in {@link #disallowCharSet} are allowed in this InputBox.
     */
    private final AtomicBoolean useDisallowCharSet = new AtomicBoolean(true);

    /**
     * @see #useDisallowCharSet
     */
    @Getter
    private final Set<Character> disallowCharSet = new HashSet<>();

    /**
     * <p>Constructor for InputBox.</p>
     *
     * @param gameWindow gameWindow
     */
    public InputBox(GameWindow gameWindow) {
        super(gameWindow);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void initProcessors() {
        super.initProcessors();
        this.registerOnMouseButtonLeftDownCallback(new MainThreadEventProcessor<MouseButtonEvent>(
                this,
                (MouseButtonEvent event) -> {
                    int clickIndex = indexAtMouse(event);
                    setNowSelectStartPos(clickIndex);
                    setNowSelectEndPos(clickIndex);
                    setNowInsertPos(clickIndex);
                    InputBox.this.slashStartTime = getGameManager().getCurrentTimeMillis();
                    return null;
                })
        );

//        this.registerOnMouseLeaveAreaCallback(
//                (MouseButtonEvent event) -> InputBox.this.onMouseButtonLeftUp(MouseButtonEvent
//                .generateEmptyMouseButtonEvent(this.getGameWindow()))
//        );

        this.registerOnMouseButtonLeftUpCallback(
                new MainThreadEventProcessor<MouseButtonEvent>(
                        this,
                        (MouseButtonEvent event) -> {
                            if (getNowSelectStartPos() < 0) {
                                return null;
                            }
                            IllegalArgumentExceptionUtilsx.isAnyNullInParamsThenThrowIllegalArgumentException(event);
                            int releaseIndex = indexAtMouse(event);
                            setNowSelectEndPos(releaseIndex);
                            setNowInsertPos(getNowSelectEndPos());
                            if (getNowSelectStartPos() > getNowSelectEndPos()) {
                                int tmpInt = getNowSelectStartPos();
                                setNowSelectStartPos(getNowSelectEndPos());
                                setNowSelectEndPos(tmpInt);
                            }
                            if (getNowSelectStartPos() < 0) {
                                setNowSelectStartPos(0);
                            }
                            if (getNowSelectStartPos() == getNowSelectEndPos()) {
                                setNowSelectStartPos(-1);
                                setNowSelectEndPos(-1);
                            }
                            return null;
                        }
                )
        );

        this.registerOnMouseButtonLeftPressingCallback(
                new MainThreadEventProcessor<MouseButtonEvent>(
                        this,
                        (MouseButtonEvent event) -> {
                            if (getNowSelectStartPos() == -1) {
                                return null;
                            }
                            int clickIndex = indexAtMouse(event);
                            setNowSelectEndPos(clickIndex);
                            return null;
                        }
                )
        );

        this.registerProcessor(KeyboardEvent.class,
                new MainThreadEventProcessor<KeyboardEvent>(
                        this,
                        (KeyboardEvent keyboardEvent) -> {
                            synchronized (InputBox.this) {
                                if (!this.isInFocusNow()) {
                                    return keyboardEvent;
                                }
                                this.slashStartTime = getGameManager().getCurrentTimeMillis();

                                if (keyboardEvent.getAction() == GLFW_PRESS || keyboardEvent.getAction() == GLFW_REPEAT) {
                                    limitNowInsertPos();
                                    limitSelection();
                                    switch (keyboardEvent.getKeyRaw().getKey()) {
                                        case GLFW_KEY_ENTER:
                                            if (this.isAllowMultiLine()) {
                                                this.insertString(NEXT_LINE_STRING);
                                            }
                                            return null;
                                        case GLFW_KEY_TAB:
                                            this.insertString("  ");
                                            return null;
                                        case GLFW_KEY_ESCAPE:
                                            this.loseFocus();
                                            return null;
                                        case GLFW_KEY_DELETE:
                                            if (hasSelection()) {
                                                insertStringToBetweenNowSelectStartPosAndNowSelectEndPos("");
                                            } else if (getNowInsertPos() < getContentString().length()) {
                                                String text = getContentString();
                                                int position = getNowInsertPos();
                                                int end = text.offsetByCodePoints(position, 1);
                                                setContentString(text.substring(0, position) + text.substring(end));
                                            }
                                            return null;
                                        case GLFW_KEY_BACKSPACE:
                                            if (hasSelection()) {
                                                insertStringToBetweenNowSelectStartPosAndNowSelectEndPos("");
                                            } else if (getNowInsertPos() > 0) {
                                                String text = getContentString();
                                                int position = getNowInsertPos();
                                                int start = text.offsetByCodePoints(position, -1);
                                                setContentString(text.substring(0, start) + text.substring(position));
                                                setNowInsertPos(start);
                                                this.limitNowInsertPos();
                                            }
                                            return null;
                                        case GLFW_KEY_LEFT:
                                            moveInsertPos(-1);
                                            return null;
                                        case GLFW_KEY_RIGHT:
                                            moveInsertPos(1);
                                            return null;
                                        case GLFW_KEY_UP:
                                            moveInsertVertically(-1);
                                            return null;
                                        case GLFW_KEY_DOWN:
                                            moveInsertVertically(1);
                                            return null;
                                        case GLFW_KEY_A:
                                            if (keyboardEvent.getAction() == GLFW_PRESS && keyboardEvent.getMods() == GLFW_MOD_CONTROL) {
                                                setNowSelectStartPos(0);
                                                setNowSelectEndPos(this.getContentString().length());
                                                setNowInsertPos(0);
                                            }
                                            return null;
                                        case GLFW_KEY_C:
                                            if (keyboardEvent.getAction() == GLFW_PRESS && keyboardEvent.getMods() == GLFW_MOD_CONTROL) {
                                                copySelection();
                                            }
                                            return null;
                                        case GLFW_KEY_V:
                                            if (keyboardEvent.getAction() == GLFW_PRESS && keyboardEvent.getMods() == GLFW_MOD_CONTROL) {
                                                String pasted = ClipboardUtil.getText();
                                                if (!pasted.isEmpty()) {
                                                    insertString(pasted);
                                                }
                                            }
                                            return null;
                                        case GLFW_KEY_X:
                                            if (keyboardEvent.getAction() == GLFW_PRESS
                                                    && keyboardEvent.getMods() == GLFW_MOD_CONTROL && copySelection()) {
                                                insertStringToBetweenNowSelectStartPosAndNowSelectEndPos("");
                                            }
                                            return null;
                                        default:
                                            return null;
                                    }
                                }
                                return keyboardEvent;
                            }
                        }
                )
        );

        this.registerProcessor(TextEvent.class,
                new MainThreadEventProcessor<TextEvent>(
                        this,
                        (TextEvent textEvent) -> {
                            synchronized (InputBox.this) {
                                if (!this.isInFocusNow()) {
                                    return textEvent;
                                }
                                this.insertString(textEvent.getContentString());
                                return null;
                            }
                        }
                )
        );
    }

    private void limitNowInsertPos() {
        setNowInsertPos(textBoundary(getNowInsertPos()));
    }

    private int indexAtMouse(MouseButtonEvent event) {
        return drawTextGivenHeightLeftTopAndGetIndex(toRealX(event.getMousePosX()),
                toRealY(event.getMousePosY()), false, null);
    }

    private void moveInsertVertically(int direction) {
        Vector2f position = new Vector2f();
        drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, position);
        int index = drawTextGivenHeightLeftTopAndGetIndex(position.x, position.y + direction * toRealY(getCharHeight()),
                false, null);
        setNowInsertPos(textBoundary(index));
    }

    private float toRealX(float logicalX) {
        return logicalX / getGameWindow().getLogicWindowWidth() * getGameWindow().getRealWindowWidth();
    }

    private float toRealY(float logicalY) {
        return logicalY / getGameWindow().getLogicWindowHeight() * getGameWindow().getRealWindowHeight();
    }

    private int textBoundary(int offset) {
        String text = getContentString();
        int index = Math.max(0, Math.min(offset, text.length()));
        if (index > 0 && index < text.length() && Character.isSurrogatePair(text.charAt(index - 1), text.charAt(index))) {
            return index - 1;
        }
        return index;
    }

    private boolean hasSelection() {
        return getNowSelectStartPos() >= 0 && getNowSelectEndPos() >= 0
                && getNowSelectStartPos() != getNowSelectEndPos();
    }

    private boolean copySelection() {
        if (!hasSelection()) {
            return false;
        }
        int start = Math.min(getNowSelectStartPos(), getNowSelectEndPos());
        int end = Math.max(getNowSelectStartPos(), getNowSelectEndPos());
        try {
            ClipboardUtil.setText(getContentString().substring(start, end));
            return true;
        } catch (HeadlessException | IllegalStateException | SecurityException unavailable) {
            return false;
        }
    }

    private void clearSelection() {
        setNowSelectStartPos(-1);
        setNowSelectEndPos(-1);
    }

    private void limitSelection() {
        if (hasSelection()) {
            setNowSelectStartPos(textBoundary(getNowSelectStartPos()));
            setNowSelectEndPos(textBoundary(getNowSelectEndPos()));
        }
        if (!hasSelection()) {
            clearSelection();
        }
    }

    private void moveInsertPos(int direction) {
        if (hasSelection()) {
            int start = getNowSelectStartPos();
            int end = getNowSelectEndPos();
            setNowInsertPos(direction < 0 ? Math.min(start, end) : Math.max(start, end));
            clearSelection();
        } else {
            String text = getContentString();
            int position = getNowInsertPos();
            int boundary = direction < 0 ? 0 : text.length();
            if (position != boundary) {
                setNowInsertPos(text.offsetByCodePoints(position, direction));
            }
        }
        limitNowInsertPos();
    }

    /**
     * <p>insertString.</p>
     *
     * @param insertString insertString
     */
    public void insertString(String insertString) {
        limitSelection();
        if (!hasSelection()) {
            this.insertStringToInsertPos(insertString);
        } else {
            this.insertStringToBetweenNowSelectStartPosAndNowSelectEndPos(insertString);
        }
    }

    private void insertStringToInsertPos(String insertString) {
        limitNowInsertPos();
        int position = getNowInsertPos();
        setContentString(getContentString().substring(0, position) + insertString + getContentString().substring(position));
        setNowInsertPos(position + insertString.length());
        limitNowInsertPos();
    }

    private void insertStringToBetweenNowSelectStartPosAndNowSelectEndPos(String insertString) {
        if (insertString == null) {
            insertString = "";
        }
        int start = Math.min(getNowSelectStartPos(), getNowSelectEndPos());
        int end = Math.max(getNowSelectStartPos(), getNowSelectEndPos());
        clearSelection();
        setContentString(getContentString().substring(0, start) + insertString + getContentString().substring(end));
        setNowInsertPos(start + insertString.length());
        limitNowInsertPos();
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public boolean ifVisibleThenDraw() {
        this.drawTextGivenHeightLeftTopAndGetIndex(Float.NaN,
                Float.NaN, true, null);
        return true;
    }

    private long slashStartTime = 0;

    /**
     * <p>drawTextGivenHeightLeftTopAndGetIndex.</p>
     *
     * @param distPosX  horizontal hit-test position in window coordinates
     * @param distPosY  vertical hit-test position in window coordinates
     * @param ifDraw    a boolean.
     * @param insertPos optional output for the insertion point in window coordinates
     * @return a int.
     */
    public int drawTextGivenHeightLeftTopAndGetIndex(float distPosX,
                                                     float distPosY,
                                                     boolean ifDraw,
                                                     Vector2f insertPos) {
        float left = toRealX(getLeftTopPosX());
        float top = toRealY(getLeftTopPosY());
        float rowHeight = toRealY(getCharHeight());
        if (!Float.isFinite(rowHeight) || rowHeight <= 0 || !Float.isFinite(left) || !Float.isFinite(top)) {
            return 0;
        }

        Font font = Font.getCurrentFont();
        float scale = font.getScale(rowHeight);
        String text = getContentString();
        int cursor = textBoundary(getNowInsertPos());
        int selectionStart = hasSelection() ? Math.min(getNowSelectStartPos(), getNowSelectEndPos()) : -1;
        int selectionEnd = Math.max(getNowSelectStartPos(), getNowSelectEndPos());
        int hitLine = Float.isNaN(distPosX) || Float.isNaN(distPosY) ? -1
                : Math.max(0, (int) Math.floor((distPosY - top) / rowHeight));
        int hit = 0;
        float caretX = left;
        float caretTop = top;
        int activePage = -1;

        if (ifDraw) {
            font.bind();
            glEnable(GL_TEXTURE_2D);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer penX = stack.floats(0);
            FloatBuffer penY = stack.floats(0);
            STBTTAlignedQuad quad = STBTTAlignedQuad.malloc(stack);
            int line = 0;
            for (int start = 0; start <= text.length(); line++) {
                int newline = text.indexOf('\n', start);
                int end = newline < 0 ? text.length() : newline;
                boolean hitRow = line == hitLine || (newline < 0 && hitLine > line);
                if (hitRow) {
                    hit = start;
                }
                float rowTop = top + line * rowHeight;
                float baseline = rowTop + rowHeight * 0.8f;
                penX.put(0, 0);
                penY.put(0, 0);
                for (int offset = start; offset < end;) {
                    float before = penX.get(0);
                    if (cursor == offset) {
                        caretX = left + before * scale;
                        caretTop = rowTop;
                    }
                    int codePoint = text.codePointAt(offset);
                    int next = offset + Character.charCount(codePoint);
                    if (codePoint >= ' ') {
                        // The existing atlas covers the BMP. Give an unsupported code point one glyph and advance.
                        int glyph = codePoint > Character.MAX_VALUE || Character.isSurrogate((char) codePoint)
                                ? '\uFFFD' : codePoint;
                        int page = glyph / EACH_CHAR_NUM;
                        stbtt_GetPackedQuad(font.getCharDatas().get(page), Font.BITMAP_W, Font.BITMAP_H,
                                glyph % EACH_CHAR_NUM, penX, penY, quad, false);
                        if (ifDraw) {
                            if (page != activePage) {
                                if (activePage >= 0) {
                                    glEnd();
                                    activePage = -1;
                                }
                                glBindTexture(GL_TEXTURE_2D, font.getFontTextures().getPrimitive(page));
                                glBegin(GL_QUADS);
                                activePage = page;
                            }
                            Vector4fc color = selectionStart >= 0 && offset >= selectionStart && offset < selectionEnd
                                    ? textSelectColor : textColor;
                            glColor4f(color.x(), color.y(), color.z(), color.w());
                            Font.drawBoxTC(left + quad.x0() * scale, baseline + quad.y0() * scale,
                                    left + quad.x1() * scale, baseline + quad.y1() * scale,
                                    quad.s0(), quad.t0(), quad.s1(), quad.t1());
                        }
                    }
                    if (hitRow && distPosX >= left + (before + penX.get(0)) * 0.5f * scale) {
                        hit = next;
                    }
                    offset = next;
                }
                if (cursor == end) {
                    caretX = left + penX.get(0) * scale;
                    caretTop = rowTop;
                }
                start = end + 1;
            }
        } finally {
            if (activePage >= 0) {
                glEnd();
            }
        }

        if (insertPos != null) {
            insertPos.set(caretX, caretTop + rowHeight / 2);
        }
        if (ifDraw && (cursorShineTime <= 0
                || ((getGameManager().getCurrentTimeMillis() - slashStartTime) / cursorShineTime) % 2 == 0)) {
            glDisable(GL_TEXTURE_2D);
            glColor4f(cursorColor.x(), cursorColor.y(), cursorColor.z(), cursorColor.w());
            glRectf(caretX, caretTop, caretX + Math.max(1, toRealX(2)), caretTop + rowHeight);
            glEnable(GL_TEXTURE_2D);
        }
        return hit;
    }

    /**
     * delete all CRLF in this.contentString.
     */
    private void deleteAllCRLF() {
        this.contentString = StringUtils.join(
                this.contentString.split(
                        NEXT_LINE_STRING
                )
        );
    }

    /**
     * <p>Setter for the field <code>contentString</code>.</p>
     *
     * @param contentString contentString
     */
    public void setContentString(String contentString) {
        this.contentString = contentString;
        if (!this.isAllowMultiLine()) {
            this.deleteAllCRLF();
        }
        this.applyContentStringLengthLimit();
        if (this.isUseAllowCharSet()) {
            this.applyAllowCharSet();
        }
        if (this.isUseDisallowCharSet()) {
            this.applyDisallowCharSet();
        }
        limitNowInsertPos();
        limitSelection();
    }

    /**
     * apply disallowCharSet on {@link #contentString}
     * notice that usually you shall check {@link #useDisallowCharSet} before you invoke this.
     *
     * @see #disallowCharSet
     */
    private void applyDisallowCharSet() {
        if (!this.getDisallowCharSet().isEmpty()) {
            StringBuilder stringBuilder = new StringBuilder();
            for (char chr : this.getContentString().toCharArray()) {
                if (!this.getDisallowCharSet().contains(chr)) {
                    stringBuilder.append(chr);
                }
            }
            this.contentString = stringBuilder.toString();
        }
    }

    /**
     * apply allowCharSet on {@link #contentString}
     * notice that usually you shall check {@link #useAllowCharSet} before you invoke this.
     *
     * @see #allowCharSet
     */
    private void applyAllowCharSet() {
        if (!this.getAllowCharSet().isEmpty()) {
            StringBuilder stringBuilder = new StringBuilder();
            for (char chr : this.getContentString().toCharArray()) {
                if (this.getAllowCharSet().contains(chr)) {
                    stringBuilder.append(chr);
                }
            }
            this.contentString = stringBuilder.toString();
        }
    }

    /**
     * cut {@link #contentString} 's longer than {@link #contentStringLengthLimit}'s part.
     *
     * @see #contentStringLengthLimit
     */
    public void applyContentStringLengthLimit() {
        if (this.getContentStringLengthLimit() != -1 && this.getContentString().length() > this.getContentStringLengthLimit()) {
            this.contentString = this.getContentString().substring(0, textBoundary(this.getContentStringLengthLimit()));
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
     * @param y textColor.x
     * @param z textColor.x
     * @param w textColor.x
     */
    @SuppressWarnings("unused")
    public void setTextColor(float x, float y, float z, float w) {
        this.textColor.set(x, y, z, w);
    }

    /**
     * <p>Getter for the field <code>textSelectColor</code>.</p>
     *
     * @return return
     */
    public Vector4fc getTextSelectColor() {
        return new Vector4f(textSelectColor);
    }

    /**
     * <p>Setter for the field <code>textSelectColor</code>.</p>
     *
     * @param textSelectColor textSelectColor
     */
    @SuppressWarnings("unused")
    public void setTextSelectColor(Vector4fc textSelectColor) {
        this.textSelectColor.set(textSelectColor);
    }

    /**
     * <p>Setter for the field <code>textSelectColor</code>.</p>
     *
     * @param x textSelectColor.x
     * @param y textSelectColor.y
     * @param z textSelectColor.z
     * @param w textSelectColor.w
     */
    @SuppressWarnings("unused")
    public void setTextSelectColor(float x, float y, float z, float w) {
        this.textSelectColor.set(x, y, z, w);
    }

    /**
     * <p>Getter for the field <code>insertColor</code>.</p>
     *
     * @return return
     */
    public Vector4fc getCursorColor() {
        return new Vector4f(cursorColor);
    }

    /**
     * <p>Setter for the field <code>insertColor</code>.</p>
     *
     * @param cursorColor insertColor
     */
    @SuppressWarnings("unused")
    public void setCursorColor(Vector4fc cursorColor) {
        this.cursorColor.set(cursorColor);
    }

    /**
     * <p>Setter for the field <code>cursorColor</code>.</p>
     *
     * @param x cursorColor.x
     * @param y cursorColor.y
     * @param z cursorColor.z
     * @param w cursorColor.w
     */
    @SuppressWarnings("unused")
    public void setCursorColor(float x, float y, float z, float w) {
        this.cursorColor.set(x, y, z, w);
    }

    /**
     * <p>isAllowMultiLine.</p>
     *
     * @return a boolean.
     */
    public boolean isAllowMultiLine() {
        return allowMultiLine.get();
    }

    /**
     * <p>Setter for the field <code>allowMultiLine</code>.</p>
     *
     * @param allowMultiLine a boolean.
     */
    @SuppressWarnings("unused")
    public void setAllowMultiLine(boolean allowMultiLine) {
        this.allowMultiLine.set(allowMultiLine);
    }

    /**
     * <p>isUseAllowCharSet.</p>
     *
     * @return a boolean.
     */
    public boolean isUseAllowCharSet() {
        return this.useAllowCharSet.get();
    }

    /**
     * <p>Setter for the field <code>useAllowCharSet</code>.</p>
     *
     * @param useAllowCharSet a boolean.
     */
    @SuppressWarnings("unused")
    public void setUseAllowCharSet(boolean useAllowCharSet) {
        this.useAllowCharSet.set(useAllowCharSet);
    }

    /**
     * <p>isUseDisallowCharSet.</p>
     *
     * @return a boolean.
     */
    public boolean isUseDisallowCharSet() {
        return this.useDisallowCharSet.get();
    }

    /**
     * <p>Setter for the field <code>useDisallowCharSet</code>.</p>
     *
     * @param useDisallowCharSet a boolean.
     */
    @SuppressWarnings("unused")
    public void setUseDisallowCharSet(boolean useDisallowCharSet) {
        this.useDisallowCharSet.set(useDisallowCharSet);
    }
}

