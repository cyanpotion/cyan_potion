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

package com.xenoamess.cyan_potion.base.io.input.keyboard;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.events.EmptyEvent;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.io.input.key.KeyModEnum;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import lombok.Data;
import net.jcip.annotations.GuardedBy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.Set;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_0;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_1;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_2;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_3;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_4;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_5;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_6;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_7;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_8;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_9;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_APOSTROPHE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_B;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSLASH;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_C;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_COMMA;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_D;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_E;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_EQUAL;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_G;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_GRAVE_ACCENT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_H;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_I;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_J;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_K;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_0;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_1;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_2;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_3;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_4;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_5;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_6;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_7;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_8;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_KP_9;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_L;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_BRACKET;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_MINUS;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_N;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_O;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_P;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_PERIOD;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Q;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_R;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_BRACKET;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_S;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SEMICOLON;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SLASH;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_T;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_U;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_V;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_W;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_X;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Y;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Z;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_CAPS_LOCK;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.GLFW_REPEAT;

/**
 * <p>KeyboardEvent class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@Data
public class KeyboardEvent implements Event {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(KeyboardEvent.class);

    private static final Key[] STANDARD_RAW_KEYS = new Key[GLFW_KEY_LAST - GLFW_KEY_UNKNOWN + 1];

    static {
        for (int key = GLFW_KEY_UNKNOWN; key <= GLFW_KEY_LAST; key++) {
            STANDARD_RAW_KEYS[key - GLFW_KEY_UNKNOWN] = new Key(Key.TYPE_KEY, key);
        }
    }

    private static class EmptyKeyboardEvent extends KeyboardEvent implements EmptyEvent {
        EmptyKeyboardEvent() {
            super(0, 0, 0, 0, 0);
        }

        @Override
        public Set<Event> apply(GameManager gameManager) {
            return null;
        }
    }

    /**
     * use this instead of null for safety.
     *
     * @see EmptyEvent
     */
    public static final KeyboardEvent EMPTY = new EmptyKeyboardEvent();

    private final long window;
    private final int key;
    private final int scancode;
    /**
     * action of the KeyboardEvent
     * The action is one of
     * {@link org.lwjgl.glfw.GLFW#GLFW_PRESS},
     * {@link org.lwjgl.glfw.GLFW#GLFW_REPEAT},
     * {@link org.lwjgl.glfw.GLFW#GLFW_RELEASE}
     *
     * @see org.lwjgl.glfw.GLFW
     * @see <a href="https://www.glfw.org/docs/latest/input_guide.html#input_key">GLFW documents</a>
     */
    private final int action;
    /**
     * mods of the KeyboardEvent.
     * notice that this shall be checked for the bit you use sometimes, and
     * not always the whole value.
     * <p>
     * #define  GLFW_MOD_SHIFT    0x0001
     * If this bit is set one or more Shift keys were held down.
     * <p>
     * #define  GLFW_MOD_CONTROL   0x0002
     * If this bit is set one or more Control keys were held down.
     * <p>
     * #define  GLFW_MOD_ALT   0x0004
     * If this bit is set one or more Alt keys were held down.
     * <p>
     * #define  GLFW_MOD_SUPER   0x0008
     * If this bit is set one or more Super keys were held down.
     * <p>
     * #define  GLFW_MOD_CAPS_LOCK   0x0010
     * If this bit is set the Caps Lock key is enabled.
     * <p>
     * #define  GLFW_MOD_NUM_LOCK   0x0020
     * If this bit is set the Num Lock key is enabled.
     *
     * @see org.lwjgl.glfw.GLFW
     * @see <a href="http://www.glfw.org/docs/latest/group__mods.html">GLFW documents</a>
     */
    private final int mods;

    /**
     * <p>Constructor for KeyboardEvent.</p>
     *
     * @param window   a long.
     * @param key      a int.
     * @param scancode a int.
     * @param action   a int.
     * @param mods     a int.
     */
    public KeyboardEvent(long window, int key, int scancode, int action, int mods) {
        super();
        this.window = window;
        this.key = key;
        this.scancode = scancode;
        this.action = action;
        this.mods = mods;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @GuardedBy("gameManager.keyMap")
    public Set<Event> apply(GameManager gameManager) {
        if (gameManager.getDataCenter().isDebugEnabled()) {
            LOGGER.debug("{}", this);
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_F5 && action == GLFW_PRESS && mods == 0) {
                gameManager.reloadTranslations();
            }
        }
        switch (getAction()) {
            case GLFW_RELEASE:
            case GLFW_PRESS:
                gameManager.getKeymap().setRawKeyDown(getKeyRaw(), getAction() == GLFW_PRESS);
                break;
            case GLFW_REPEAT:
                break;
            default:
        }
        return gameManager.getGameWindowComponentTree().process(this);
    }

    /**
     * Returns the raw keyboard key. GLFW-range numbers share an immutable key.
     *
     * @return the raw keyboard key
     */
    public Key getKeyRaw() {
        int key = getKey();
        if (key >= GLFW_KEY_UNKNOWN && key <= GLFW_KEY_LAST) {
            return STANDARD_RAW_KEYS[key - GLFW_KEY_UNKNOWN];
        }
        return new Key(Key.TYPE_KEY, key);
    }

    /**
     * <p>getKeyTranslated.</p>
     *
     * @param keymap keymap
     * @return return
     */
    public Key getKeyTranslated(Keymap keymap) {
        return keymap.get(this.getKeyRaw());
    }

    /**
     * <p>checkMods.</p>
     *
     * @param glfwModArgument a int.
     * @return a boolean.
     */
    public boolean checkMods(final int glfwModArgument) {
        return (this.getMods() & glfwModArgument) != 0;
    }

    /**
     * This function is deprecated.
     * you shall just use CharEvent.
     * <p>
     * This function is a product of my lack of knowledge about GLFW.
     * If you need to catch a text, please just use text input in GLFW, not
     * key input.
     *
     * @return the string that the key refers to
     * @deprecated
     */
    @Deprecated
    public String translate() {
        switch (this.getKeyRaw().getKey()) {
            case GLFW_KEY_KP_0:
                return "0";
            case GLFW_KEY_KP_1:
                return "1";
            case GLFW_KEY_KP_2:
                return "2";
            case GLFW_KEY_KP_3:
                return "3";
            case GLFW_KEY_KP_4:
                return "4";
            case GLFW_KEY_KP_5:
                return "5";
            case GLFW_KEY_KP_6:
                return "6";
            case GLFW_KEY_KP_7:
                return "7";
            case GLFW_KEY_KP_8:
                return "8";
            case GLFW_KEY_KP_9:
                return "9";
            case GLFW_KEY_SPACE:
                return " ";
            case GLFW_KEY_ENTER:
                return "\n";
            case GLFW_KEY_TAB:
                return "  ";
            default:
                break;
        }

        if (this.checkMods(GLFW_MOD_SHIFT) || this.checkMods(GLFW_MOD_CAPS_LOCK)) {
            switch (this.getKeyRaw().getKey()) {
                case GLFW_KEY_APOSTROPHE:
                    return "\"";
                case GLFW_KEY_COMMA:
                    return "<";
                case GLFW_KEY_MINUS:
                    return "_";
                case GLFW_KEY_PERIOD:
                    return ">";
                case GLFW_KEY_SLASH:
                    return "?";
                case GLFW_KEY_0:
                    return ")";
                case GLFW_KEY_1:
                    return "!";
                case GLFW_KEY_2:
                    return "@";
                case GLFW_KEY_3:
                    return "#";
                case GLFW_KEY_4:
                    return "$";
                case GLFW_KEY_5:
                    return "%";
                case GLFW_KEY_6:
                    return "^";
                case GLFW_KEY_7:
                    return "&";
                case GLFW_KEY_8:
                    return "*";
                case GLFW_KEY_9:
                    return "(";
                case GLFW_KEY_SEMICOLON:
                    return ":";
                case GLFW_KEY_EQUAL:
                    return "+";
                case GLFW_KEY_LEFT_BRACKET:
                    return "{";
                case GLFW_KEY_BACKSLASH:
                    return "|";
                case GLFW_KEY_RIGHT_BRACKET:
                    return "}";
                case GLFW_KEY_GRAVE_ACCENT:
                    return "~";
                case GLFW_KEY_A:
                    return "A";
                case GLFW_KEY_B:
                    return "B";
                case GLFW_KEY_C:
                    return "C";
                case GLFW_KEY_D:
                    return "D";
                case GLFW_KEY_E:
                    return "E";
                case GLFW_KEY_F:
                    return "F";
                case GLFW_KEY_G:
                    return "G";
                case GLFW_KEY_H:
                    return "H";
                case GLFW_KEY_I:
                    return "I";
                case GLFW_KEY_J:
                    return "J";
                case GLFW_KEY_K:
                    return "K";
                case GLFW_KEY_L:
                    return "L";
                case GLFW_KEY_M:
                    return "M";
                case GLFW_KEY_N:
                    return "N";
                case GLFW_KEY_O:
                    return "O";
                case GLFW_KEY_P:
                    return "P";
                case GLFW_KEY_Q:
                    return "Q";
                case GLFW_KEY_R:
                    return "R";
                case GLFW_KEY_S:
                    return "S";
                case GLFW_KEY_T:
                    return "T";
                case GLFW_KEY_U:
                    return "U";
                case GLFW_KEY_V:
                    return "V";
                case GLFW_KEY_W:
                    return "W";
                case GLFW_KEY_X:
                    return "X";
                case GLFW_KEY_Y:
                    return "Y";
                case GLFW_KEY_Z:
                    return "Z";
                default:
                    return "";
            }
        } else {
            switch (this.getKeyRaw().getKey()) {
                case GLFW_KEY_APOSTROPHE:
                    return "'";
                case GLFW_KEY_COMMA:
                    return ",";
                case GLFW_KEY_MINUS:
                    return "-";
                case GLFW_KEY_PERIOD:
                    return ".";
                case GLFW_KEY_SLASH:
                    return "/";
                case GLFW_KEY_0:
                    return "0";
                case GLFW_KEY_1:
                    return "1";
                case GLFW_KEY_2:
                    return "2";
                case GLFW_KEY_3:
                    return "3";
                case GLFW_KEY_4:
                    return "4";
                case GLFW_KEY_5:
                    return "5";
                case GLFW_KEY_6:
                    return "6";
                case GLFW_KEY_7:
                    return "7";
                case GLFW_KEY_8:
                    return "8";
                case GLFW_KEY_9:
                    return "9";
                case GLFW_KEY_SEMICOLON:
                    return ";";
                case GLFW_KEY_EQUAL:
                    return "=";
                case GLFW_KEY_LEFT_BRACKET:
                    return "[";
                case GLFW_KEY_BACKSLASH:
                    return "\\";
                case GLFW_KEY_RIGHT_BRACKET:
                    return "]";
                case GLFW_KEY_GRAVE_ACCENT:
                    return "`";
                case GLFW_KEY_A:
                    return "a";
                case GLFW_KEY_B:
                    return "b";
                case GLFW_KEY_C:
                    return "c";
                case GLFW_KEY_D:
                    return "d";
                case GLFW_KEY_E:
                    return "e";
                case GLFW_KEY_F:
                    return "f";
                case GLFW_KEY_G:
                    return "g";
                case GLFW_KEY_H:
                    return "h";
                case GLFW_KEY_I:
                    return "i";
                case GLFW_KEY_J:
                    return "j";
                case GLFW_KEY_K:
                    return "k";
                case GLFW_KEY_L:
                    return "l";
                case GLFW_KEY_M:
                    return "m";
                case GLFW_KEY_N:
                    return "n";
                case GLFW_KEY_O:
                    return "o";
                case GLFW_KEY_P:
                    return "p";
                case GLFW_KEY_Q:
                    return "q";
                case GLFW_KEY_R:
                    return "r";
                case GLFW_KEY_S:
                    return "s";
                case GLFW_KEY_T:
                    return "t";
                case GLFW_KEY_U:
                    return "u";
                case GLFW_KEY_V:
                    return "v";
                case GLFW_KEY_W:
                    return "w";
                case GLFW_KEY_X:
                    return "x";
                case GLFW_KEY_Y:
                    return "y";
                case GLFW_KEY_Z:
                    return "z";
                default:
                    return "";
            }
        }
    }

    /**
     * <p>getModEnums.</p>
     *
     * @return a {@link java.util.Collection} object.
     */
    @SuppressWarnings("unused")
    public Collection<KeyModEnum> getModEnums() {
        return KeyModEnum.getModEnumsByValue(this.getMods());
    }
}
