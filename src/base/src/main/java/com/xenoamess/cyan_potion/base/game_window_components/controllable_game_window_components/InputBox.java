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
import com.xenoamess.cyan_potion.base.io.ClipboardUtil;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.TextEvent;
import com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent;
import com.xenoamess.cyan_potion.base.visual.Font;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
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

import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_C;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_END;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_HOME;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_V;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_X;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_CAPS_LOCK;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_NUM_LOCK;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SUPER;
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


/**
 * <p>InputBox class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class InputBox extends AbstractControllableGameWindowComponent {

    /** Font override for both display and caret layout. Null follows the current game font. */
    @Getter
    @Setter
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Font font;

    /**
     * Constant <code>NEXT_LINE_STRING="\n"</code>
     */
    public static final String NEXT_LINE_STRING = "\n";
    private static final String TAB_SPACES = "  ";
    private static final String ADDITIONAL_LINE_ENDINGS = "\u000B\f\u0085\u2028\u2029";
    private static final int SOFT_HYPHEN = '\u00AD';
    private static final int ZERO_WIDTH_SPACE = '\u200B';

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
    private int nowInsertPos = 0;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private float preferredVerticalColumn = Float.NaN;

    @Getter
    @Setter
    private int nowSelectStartPos = -1;

    @Getter
    @Setter
    private int nowSelectEndPos = -1;

    private int mouseSelectionAnchor = -1;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile boolean focusLossRequested;

    @Getter
    @Setter
    private float charHeight = 20.0f;

    private final Vector4f textColor = new Vector4f(1, 1, 1, 1);

    private final Vector4f textSelectColor = new Vector4f(0.3f, 0.5f, 0.5f, 1);

    private final Vector4f cursorColor = new Vector4f(1f, 1f, 1f, 1);

    /**
     * Whether content may contain line breaks. Stored line breaks use LF.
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
                    mouseSelectionAnchor = clickIndex;
                    setNowSelectStartPos(clickIndex);
                    setNowSelectEndPos(clickIndex);
                    setNowInsertPos(clickIndex);
                    InputBox.this.slashStartTime = getGameManager().getCurrentTimeMillis();
                    return null;
                })
        );

        this.registerOnMouseButtonLeftUpCallback(
                new MainThreadEventProcessor<MouseButtonEvent>(
                        this,
                        (MouseButtonEvent event) -> {
                            int anchor = mouseSelectionAnchor;
                            if (anchor < 0) {
                                return event;
                            }
                            mouseSelectionAnchor = -1;
                            int releaseIndex = indexAtMouse(event);
                            setNowInsertPos(releaseIndex);
                            selectBetween(anchor, releaseIndex);
                            return null;
                        }
                )
        );

        this.registerOnMouseButtonLeftPressingCallback(
                new MainThreadEventProcessor<MouseButtonEvent>(
                        this,
                        (MouseButtonEvent event) -> {
                            int anchor = mouseSelectionAnchor;
                            if (anchor >= 0) {
                                int end = indexAtMouse(event);
                                setNowSelectStartPos(anchor);
                                setNowSelectEndPos(end);
                                if (getNowInsertPos() != end) {
                                    setNowInsertPos(end);
                                }
                            }
                            return null;
                        }
                )
        );

        this.registerProcessor(KeyboardEvent.class,
                new MainThreadEventProcessor<KeyboardEvent>(
                        this,
                        (KeyboardEvent keyboardEvent) -> {
                            synchronized (InputBox.this) {
                                if (!acceptsKeyboardInput()) {
                                    return keyboardEvent;
                                }
                                this.slashStartTime = getGameManager().getCurrentTimeMillis();

                                if (keyboardEvent.getAction() == GLFW_PRESS || keyboardEvent.getAction() == GLFW_REPEAT) {
                                    limitNowInsertPos();
                                    limitSelection();
                                    int key = keyboardEvent.getKeyRaw().getKey();
                                    switch (key) {
                                        case GLFW_KEY_ENTER:
                                        case GLFW_KEY_KP_ENTER:
                                            if (this.isAllowMultiLine()) {
                                                this.insertString(NEXT_LINE_STRING);
                                            }
                                            return null;
                                        case GLFW_KEY_TAB:
                                            this.insertString(TAB_SPACES);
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
                                                replaceRange(position, end, "");
                                            }
                                            return null;
                                        case GLFW_KEY_BACKSPACE:
                                            if (hasSelection()) {
                                                insertStringToBetweenNowSelectStartPosAndNowSelectEndPos("");
                                            } else if (getNowInsertPos() > 0) {
                                                String text = getContentString();
                                                int position = getNowInsertPos();
                                                int start = text.offsetByCodePoints(position, -1);
                                                replaceRange(start, position, "");
                                            }
                                            return null;
                                        case GLFW_KEY_LEFT:
                                        case GLFW_KEY_RIGHT:
                                            moveInsertPos(key == GLFW_KEY_LEFT ? -1 : 1,
                                                    keyboardEvent.checkMods(GLFW_MOD_SHIFT));
                                            return null;
                                        case GLFW_KEY_HOME:
                                        case GLFW_KEY_END:
                                            moveInsertToBoundary(key == GLFW_KEY_HOME,
                                                    keyboardEvent.checkMods(GLFW_MOD_CONTROL),
                                                    keyboardEvent.checkMods(GLFW_MOD_SHIFT));
                                            return null;
                                        case GLFW_KEY_UP:
                                        case GLFW_KEY_DOWN:
                                            moveInsertVertically(key == GLFW_KEY_UP ? -1 : 1,
                                                    keyboardEvent.checkMods(GLFW_MOD_SHIFT));
                                            return null;
                                        case GLFW_KEY_A:
                                            if (isEditingShortcutPress(keyboardEvent)) {
                                                setNowSelectStartPos(0);
                                                setNowSelectEndPos(this.getContentString().length());
                                                setNowInsertPos(0);
                                            }
                                            return null;
                                        case GLFW_KEY_C:
                                            if (isEditingShortcutPress(keyboardEvent)) {
                                                copySelection();
                                            }
                                            return null;
                                        case GLFW_KEY_V:
                                            if (isEditingShortcutPress(keyboardEvent)) {
                                                String pasted = ClipboardUtil.getText();
                                                if (!pasted.isEmpty()) {
                                                    insertString(pasted);
                                                }
                                            }
                                            return null;
                                        case GLFW_KEY_X:
                                            if (isEditingShortcutPress(keyboardEvent) && copySelection()) {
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
                                if (!acceptsKeyboardInput()) {
                                    return textEvent;
                                }
                                this.insertString(textEvent.getContentString());
                                return null;
                            }
                        }
                )
        );
    }

    @Override
    public void setActive(boolean active) {
        if (!active) {
            mouseSelectionAnchor = -1;
        }
        super.setActive(active);
    }

    @Override
    public void setInFocusNow(boolean inFocusNow) {
        if (!inFocusNow) {
            mouseSelectionAnchor = -1;
        }
        super.setInFocusNow(inFocusNow);
        focusLossRequested = false;
    }

    @Override
    public void setWillStillInFocus(boolean willStillInFocus) {
        focusLossRequested = !willStillInFocus;
        if (!willStillInFocus) {
            mouseSelectionAnchor = -1;
        }
        super.setWillStillInFocus(willStillInFocus);
    }

    private boolean acceptsKeyboardInput() {
        // The component tree delivers focus callbacks on update, after the input batch.
        return isInFocusNow() && !focusLossRequested;
    }

    /**
     * Sets the insertion position and starts a new vertical navigation sequence.
     *
     * @param nowInsertPos insertion offset in UTF-16 code units
     */
    public void setNowInsertPos(int nowInsertPos) {
        this.nowInsertPos = nowInsertPos;
        preferredVerticalColumn = Float.NaN;
    }

    private void limitNowInsertPos() {
        int position = getNowInsertPos();
        int boundary = textBoundary(position);
        if (boundary != position) {
            setNowInsertPos(boundary);
        }
    }

    private int indexAtMouse(MouseButtonEvent event) {
        return drawTextGivenHeightLeftTopAndGetIndex(toRealX(event.getMousePosX()),
                toRealY(event.getMousePosY()), false, null);
    }

    private void moveInsertVertically(int direction, boolean extendSelection) {
        int anchor = extendSelection ? selectionAnchor(getNowInsertPos()) : -1;
        Vector2f position = new Vector2f(Float.NaN, Float.NaN);
        drawTextGivenHeightLeftTopAndGetIndex(Float.NaN, Float.NaN, false, position);
        if (!Float.isFinite(position.x) || !Float.isFinite(position.y)) {
            return;
        }
        float rowHeight = toRealY(getCharHeight());
        float left = toRealX(getLeftTopPosX());
        float column = preferredVerticalColumn;
        float targetX = position.x;
        if (Float.isFinite(left) && Float.isFinite(rowHeight) && rowHeight > 0) {
            if (Float.isFinite(column)) {
                targetX = left + column * rowHeight;
            } else {
                column = (position.x - left) / rowHeight;
            }
        }
        int index = drawTextGivenHeightLeftTopAndGetIndex(targetX, position.y + direction * rowHeight, false, null);
        int caret = textBoundary(index);
        setNowInsertPos(caret);
        preferredVerticalColumn = column;
        if (extendSelection) {
            selectBetween(anchor, caret);
        } else {
            clearSelection();
        }
    }

    private void moveInsertToBoundary(boolean toStart, boolean wholeText, boolean extendSelection) {
        String text = getContentString();
        int position = getNowInsertPos();
        int target;
        if (wholeText) {
            target = toStart ? 0 : text.length();
        } else if (toStart) {
            target = text.lastIndexOf('\n', position - 1) + 1;
        } else {
            int newline = text.indexOf('\n', position);
            target = newline < 0 ? text.length() : newline;
        }

        int anchor = extendSelection ? selectionAnchor(position) : -1;
        setNowInsertPos(target);
        if (extendSelection) {
            selectBetween(anchor, target);
        } else {
            clearSelection();
        }
    }

    private float toRealX(float logicalX) {
        return logicalX / getGameWindow().getLogicWindowWidth() * getGameWindow().getRealWindowWidth();
    }

    private float toRealY(float logicalY) {
        return logicalY / getGameWindow().getLogicWindowHeight() * getGameWindow().getRealWindowHeight();
    }

    private int textBoundary(int offset) {
        return textBoundary(getContentString(), offset);
    }

    private static int textBoundary(String text, int offset) {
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

    private static boolean isEditingShortcutPress(KeyboardEvent event) {
        int heldModifiers = event.getMods() & ~(GLFW_MOD_CAPS_LOCK | GLFW_MOD_NUM_LOCK);
        return event.getAction() == GLFW_PRESS
                && (heldModifiers == GLFW_MOD_CONTROL
                    || (heldModifiers == GLFW_MOD_SUPER && System.getProperty("os.name", "").startsWith("Mac")));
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

    private int selectionAnchor(int caret) {
        if (!hasSelection()) {
            return caret;
        }
        int start = Math.min(getNowSelectStartPos(), getNowSelectEndPos());
        int end = Math.max(getNowSelectStartPos(), getNowSelectEndPos());
        return caret == start ? end : start;
    }

    private void selectBetween(int anchor, int caret) {
        if (anchor == caret) {
            clearSelection();
        } else {
            setNowSelectStartPos(Math.min(anchor, caret));
            setNowSelectEndPos(Math.max(anchor, caret));
        }
    }

    private void clearSelection() {
        setNowSelectStartPos(-1);
        setNowSelectEndPos(-1);
    }

    private void limitSelection() {
        if (mouseSelectionAnchor >= 0) {
            mouseSelectionAnchor = textBoundary(mouseSelectionAnchor);
        }
        if (hasSelection()) {
            setNowSelectStartPos(textBoundary(getNowSelectStartPos()));
            setNowSelectEndPos(textBoundary(getNowSelectEndPos()));
        }
        if (!hasSelection()) {
            clearSelection();
        }
    }

    private void moveInsertPos(int direction, boolean extendSelection) {
        preferredVerticalColumn = Float.NaN;
        int position = getNowInsertPos();
        if (!extendSelection && hasSelection()) {
            int start = Math.min(getNowSelectStartPos(), getNowSelectEndPos());
            int end = Math.max(getNowSelectStartPos(), getNowSelectEndPos());
            setNowInsertPos(direction < 0 ? start : end);
            clearSelection();
            return;
        }

        String text = getContentString();
        int boundary = direction < 0 ? 0 : text.length();
        if (position == boundary) {
            return;
        }
        int next = text.offsetByCodePoints(position, direction);
        int anchor = extendSelection ? selectionAnchor(position) : -1;
        setNowInsertPos(next);
        if (extendSelection) {
            selectBetween(anchor, next);
        }
    }

    /**
     * <p>insertString.</p>
     *
     * @param insertString insertString
     */
    public synchronized void insertString(String insertString) {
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
        replaceRange(position, position, insertString);
    }

    private void insertStringToBetweenNowSelectStartPosAndNowSelectEndPos(String insertString) {
        if (insertString == null) {
            insertString = "";
        }
        int start = Math.min(getNowSelectStartPos(), getNowSelectEndPos());
        int end = Math.max(getNowSelectStartPos(), getNowSelectEndPos());
        if (replaceRange(start, end, insertString)) {
            clearSelection();
        }
    }

    private boolean replaceRange(int start, int end, String replacement) {
        boolean emptyReplacement = replacement.isEmpty();
        int limit = getContentStringLengthLimit();
        if (!emptyReplacement && limit != -1 && start >= limit) {
            // Normalization leaves the stored prefix intact, so no inserted text can survive truncation.
            return false;
        }
        String text = getContentString();
        String edited;
        if (emptyReplacement && end == text.length()) {
            edited = text.substring(0, start);
        } else if (emptyReplacement && start == 0) {
            edited = text.substring(end);
        } else {
            edited = text.substring(0, start) + replacement + text.substring(end);
        }
        int requiredStart = emptyReplacement ? -1 : start;
        return setContentString(edited, start + replacement.length(), requiredStart, replacement);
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

        int hitLine = Float.isNaN(distPosX) || Float.isNaN(distPosY) ? -1
                : Math.max(0, (int) Math.floor((distPosY - top) / rowHeight));
        boolean drawCaret = ifDraw && isInFocusNow();
        boolean needCaret = drawCaret || insertPos != null;
        if (!ifDraw && hitLine < 0 && !needCaret) {
            return 0;
        }

        Font font = this.font != null ? this.font : Font.getCurrentFont();
        if (font == null) {
            return hitLine < 0 ? 0 : textBoundary(getNowInsertPos());
        }
        String text = getContentString();
        int cursor = needCaret ? textBoundary(text, getNowInsertPos()) : -1;
        if ((!drawCaret && text.isEmpty()) || (!ifDraw && hitLine < 0 && cursor == 0)) {
            if (insertPos != null) {
                insertPos.set(left, top + rowHeight / 2);
            }
            return 0;
        }
        if (!ifDraw && hitLine < 0 && insertPos != null && cursor > 0 && text.charAt(cursor - 1) == '\n') {
            int line = 0;
            for (int newline = cursor - 1; newline >= 0; newline = text.lastIndexOf('\n', newline - 1)) {
                line++;
            }
            insertPos.set(left, top + line * rowHeight + rowHeight / 2);
            return 0;
        }
        float scale = font.getScale(rowHeight);
        int selectionStart = ifDraw && hasSelection() ? Math.min(getNowSelectStartPos(), getNowSelectEndPos()) : -1;
        int selectionEnd = selectionStart < 0 ? -1 : Math.max(getNowSelectStartPos(), getNowSelectEndPos());
        int hit = 0;
        float caretX = left;
        float caretTop = top;
        int activePage = -1;
        boolean standardFont = font.getClass() == Font.class;
        float tabSpaceAdvance = Float.NaN;
        Vector4fc activeColor = null;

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
                if (!ifDraw && !hitRow && (cursor < start || cursor > end)) {
                    start = end + 1;
                    continue;
                }
                if (hitRow) {
                    hit = start;
                }
                float rowTop = top + line * rowHeight;
                float baseline = rowTop + rowHeight * 0.8f;
                penX.put(0, 0);
                penY.put(0, 0);
                int glyphEnd = ifDraw || hitRow ? end : cursor;
                for (int offset = start; offset < glyphEnd;) {
                    float before = penX.get(0);
                    if (cursor == offset) {
                        caretX = left + before * scale;
                        caretTop = rowTop;
                    }
                    int codePoint = text.codePointAt(offset);
                    int next = offset + Character.charCount(codePoint);
                    if (codePoint == '\t') {
                        if (standardFont) {
                            if (Float.isNaN(tabSpaceAdvance)) {
                                penX.put(0, 0);
                                font.writeGlyphQuad(' ', penX, penY, quad);
                                tabSpaceAdvance = penX.get(0);
                            }
                            float tabEnd = before;
                            for (int space = 0; space < TAB_SPACES.length(); space++) {
                                tabEnd += tabSpaceAdvance;
                            }
                            penX.put(0, tabEnd);
                        } else {
                            for (int space = 0; space < TAB_SPACES.length(); space++) {
                                font.writeGlyphQuad(TAB_SPACES.charAt(space), penX, penY, quad);
                            }
                        }
                    } else if (codePoint >= ' ' && codePoint != SOFT_HYPHEN && codePoint != ZERO_WIDTH_SPACE
                            && !Font.isVariationSelector(codePoint)) {
                        int page = font.writeGlyphQuad(codePoint, penX, penY, quad);
                        if (ifDraw) {
                            if (page != activePage) {
                                if (activePage >= 0) {
                                    glEnd();
                                    activePage = -1;
                                }
                                glBindTexture(GL_TEXTURE_2D, font.atlasTexture(page));
                                glBegin(GL_QUADS);
                                activePage = page;
                                activeColor = null;
                            }
                            Vector4fc color = selectionStart >= 0 && offset >= selectionStart && offset < selectionEnd
                                    ? textSelectColor : textColor;
                            if (!standardFont || activeColor != color) {
                                glColor4f(color.x(), color.y(), color.z(), color.w());
                                activeColor = color;
                            }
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
                if (cursor == glyphEnd) {
                    caretX = left + penX.get(0) * scale;
                    caretTop = rowTop;
                }
                if (!ifDraw && line >= hitLine && cursor <= end) {
                    break;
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
        if (drawCaret && (cursorShineTime <= 0
                || ((getGameManager().getCurrentTimeMillis() - slashStartTime) / cursorShineTime) % 2 == 0)) {
            glDisable(GL_TEXTURE_2D);
            glColor4f(cursorColor.x(), cursorColor.y(), cursorColor.z(), cursorColor.w());
            glRectf(caretX, caretTop, caretX + Math.max(1, toRealX(2)), caretTop + rowHeight);
            glEnable(GL_TEXTURE_2D);
        }
        return hit;
    }

    /**
     * <p>Setter for the field <code>contentString</code>.</p>
     *
     * @param contentString contentString
     */
    public synchronized void setContentString(String contentString) {
        setContentString(contentString, -1, -1, contentString);
    }

    // A negative caret keeps the existing cursor. A nonnegative requiredStart marks the start of inserted
    // text that must retain some content up to caret before the edit can change the existing text.
    private boolean setContentString(String text, int caret, int requiredStart, String incomingText) {
        boolean multiLine = isAllowMultiLine();
        // Stored text already matches the current mode. If needed, normalize the whole splice to merge CR with LF.
        if (needsLineEndingNormalization(incomingText, multiLine)) {
            StringBuilder normalized = new StringBuilder(text.length());
            int removedBeforeCaret = 0;
            int removedBeforeStart = 0;
            for (int i = 0; i < text.length(); i++) {
                char unit = text.charAt(i);
                if (!isLineEnding(unit)) {
                    normalized.append(unit);
                } else if (multiLine && (unit != '\r' || i + 1 == text.length() || text.charAt(i + 1) != '\n')) {
                    normalized.append('\n');
                } else {
                    if (i < caret) {
                        removedBeforeCaret++;
                    }
                    if (i < requiredStart) {
                        removedBeforeStart++;
                    }
                }
            }
            text = normalized.toString();
            caret -= removedBeforeCaret;
            requiredStart -= removedBeforeStart;
        }

        int end = contentLengthEnd(text);
        caret = Math.min(caret, end);
        Set<Character> allowed = getAllowCharSet();
        Set<Character> disallowed = getDisallowCharSet();
        boolean filterAllowed = isUseAllowCharSet() && !allowed.isEmpty();
        boolean filterDisallowed = isUseDisallowCharSet() && !disallowed.isEmpty();
        StringBuilder filtered = null;
        if (filterAllowed || filterDisallowed) {
            int filteredCaret = caret;
            int filteredStart = requiredStart;
            for (int i = 0; i < end;) {
                int next = i + Character.charCount(text.codePointAt(i));
                boolean keep = true;
                for (int offset = i; offset < next; offset++) {
                    char unit = text.charAt(offset);
                    if ((filterAllowed && !allowed.contains(unit)) || (filterDisallowed && disallowed.contains(unit))) {
                        keep = false;
                        break;
                    }
                }
                if (!keep) {
                    if (filtered == null) {
                        filtered = new StringBuilder(end).append(text, 0, i);
                    }
                    if (i < caret) {
                        filteredCaret -= Math.min(caret, next) - i;
                    }
                    if (i < requiredStart) {
                        filteredStart -= Math.min(requiredStart, next) - i;
                    }
                } else if (filtered != null) {
                    filtered.append(text, i, next);
                }
                i = next;
            }
            caret = filteredCaret;
            requiredStart = filteredStart;
        }
        text = filtered == null ? text.substring(0, end) : filtered.toString();

        if (requiredStart >= 0 && caret <= requiredStart) {
            return false;
        }
        this.contentString = text;
        preferredVerticalColumn = Float.NaN;
        if (caret >= 0) {
            setNowInsertPos(caret);
        }
        limitNowInsertPos();
        limitSelection();
        return true;
    }

    private static boolean needsLineEndingNormalization(String text, boolean multiLine) {
        if (text.isEmpty()) {
            return false;
        }
        if (text.length() == 1) {
            char unit = text.charAt(0);
            return (!multiLine || unit != '\n') && isLineEnding(unit);
        }
        if (text.indexOf('\r') >= 0 || (!multiLine && text.indexOf('\n') >= 0)) {
            return true;
        }
        for (int i = 0; i < ADDITIONAL_LINE_ENDINGS.length(); i++) {
            if (text.indexOf(ADDITIONAL_LINE_ENDINGS.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLineEnding(char unit) {
        // LF, vertical tab, form feed and CR occupy consecutive code points.
        return (unit >= '\n' && unit <= '\r') || (unit >= '\u0080' && ADDITIONAL_LINE_ENDINGS.indexOf(unit) >= 0);
    }

    private int contentLengthEnd(String text) {
        int limit = getContentStringLengthLimit();
        return limit == -1 || text.length() <= limit ? text.length() : textBoundary(text, limit);
    }

    /**
     * cut {@link #contentString} 's longer than {@link #contentStringLengthLimit}'s part.
     *
     * @see #contentStringLengthLimit
     */
    public synchronized void applyContentStringLengthLimit() {
        String text = getContentString();
        this.contentString = text.substring(0, contentLengthEnd(text));
        preferredVerticalColumn = Float.NaN;
        limitNowInsertPos();
        limitSelection();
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
     * Sets whether the content may contain line breaks. Switching to single-line mode
     * removes the stored line breaks and moves the caret and selection with the text.
     *
     * @param allowMultiLine whether line breaks are allowed
     */
    @SuppressWarnings("unused")
    public synchronized void setAllowMultiLine(boolean allowMultiLine) {
        String text = getContentString();
        if (!allowMultiLine && text.indexOf('\n') >= 0) {
            this.contentString = text.replace(NEXT_LINE_STRING, "");
            setNowInsertPos(offsetWithoutLineBreaks(text, getNowInsertPos()));
            setNowSelectStartPos(offsetWithoutLineBreaks(text, getNowSelectStartPos()));
            setNowSelectEndPos(offsetWithoutLineBreaks(text, getNowSelectEndPos()));
            if (mouseSelectionAnchor >= 0) {
                mouseSelectionAnchor = offsetWithoutLineBreaks(text, mouseSelectionAnchor);
            }
            limitNowInsertPos();
            limitSelection();
        }
        this.allowMultiLine.set(allowMultiLine);
    }

    private static int offsetWithoutLineBreaks(String text, int offset) {
        int adjustedOffset = offset;
        for (int lineBreak = text.indexOf('\n'); lineBreak >= 0 && lineBreak < offset;
             lineBreak = text.indexOf('\n', lineBreak + 1)) {
            adjustedOffset--;
        }
        return adjustedOffset;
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

