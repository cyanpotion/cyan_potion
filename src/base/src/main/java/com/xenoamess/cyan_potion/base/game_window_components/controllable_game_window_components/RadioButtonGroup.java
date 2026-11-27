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

import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Closeable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * RadioButtonGroup
 * <p>
 * a manager of a group of radio buttons, and operations / management.
 *
 * @author XenoAmess
 * @version 0.162.3
 * @see RadioButton
 */
@EqualsAndHashCode
@ToString
public class RadioButtonGroup implements Closeable {
    /**
     * the max buttons that can be selected.
     * notice that this value shall never be less than 1.
     * otherwise strange things might happen.
     * <p>
     * usually just use 1 is enough.
     */
    private final AtomicInteger selectLimit = new AtomicInteger();
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Deque<RadioButton> selectedRadioButtons = new ArrayDeque<>();

    /**
     * <p>Constructor for RadioButtonGroup.</p>
     */
    public RadioButtonGroup() {
        this(1);
    }

    /**
     * <p>Constructor for RadioButtonGroup.</p>
     *
     * @param selectLimit this.selectLimit
     */
    public RadioButtonGroup(int selectLimit) {
        this.setSelectLimit(selectLimit);
    }

    /**
     * select a RadioButton.
     *
     * @param radioButton a
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *     {@link com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.RadioButton}
     *                    object.
     * @return whether the button became selected. Selecting it again refreshes its order.
     * @throws IllegalArgumentException if the button belongs to a different group
     */
    @SuppressWarnings("UnusedReturnValue")
    public synchronized boolean select(RadioButton radioButton) {
        return select(radioButton, true);
    }

    synchronized boolean selectIfUnselected(RadioButton radioButton) {
        return select(radioButton, false);
    }

    synchronized void toggle(RadioButton radioButton) {
        if (!deselect(radioButton)) {
            select(radioButton, false);
        }
    }

    private boolean select(RadioButton radioButton, boolean refreshOrder) {
        requireMember(radioButton);
        boolean changed = radioButton.setSelectedByGroup(true);
        if (!changed) {
            if (!refreshOrder) {
                return false;
            }
            selectedRadioButtons.removeIf(button -> button == radioButton);
        }
        selectedRadioButtons.addLast(radioButton);
        ensureSelectedRatioButtonsToSelectLimit();
        return changed;
    }

    /**
     * deselect a RadioButton.
     *
     * @param radioButton a
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *
     *     {@link com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.RadioButton}
     *                    object.
     * @return whether the button was deselected
     * @throws IllegalArgumentException if the button belongs to a different group
     */
    @SuppressWarnings("UnusedReturnValue")
    public synchronized boolean deselect(RadioButton radioButton) {
        requireMember(radioButton);
        boolean changed = radioButton.setSelectedByGroup(false);
        if (changed) {
            selectedRadioButtons.removeIf(button -> button == radioButton);
        }
        return changed;
    }

    private void requireMember(RadioButton radioButton) {
        if (!radioButton.belongsTo(this)) {
            throw new IllegalArgumentException("Radio button belongs to a different selection group");
        }
    }

    /**
     * <p>Getter for the field <code>selectLimit</code>.</p>
     *
     * @return a int.
     */
    public int getSelectLimit() {
        return selectLimit.get();
    }

    /**
     * Sets the selection limit and deselects the oldest entries that exceed it.
     *
     * @param selectLimit the maximum number of selections
     * @throws IllegalArgumentException if the limit is less than one
     */
    public synchronized void setSelectLimit(int selectLimit) {
        if (selectLimit < 1) {
            throw new IllegalArgumentException("Selection limit must be positive, got " + selectLimit);
        }
        this.selectLimit.set(selectLimit);
        if (selectedRadioButtons.size() > selectLimit) {
            ensureSelectedRatioButtonsToSelectLimit();
        }
    }

    /**
     * pop more Buttons than selectLimit, and deselect them.
     * will pop them one by one according to select timeline.
     */
    public synchronized void ensureSelectedRatioButtonsToSelectLimit() {
        while (selectedRadioButtons.size() > this.getSelectLimit()) {
            selectedRadioButtons.removeFirst().setSelectedByGroup(false);
        }
    }


    /**
     * delete all RadioButtons
     */
    public synchronized void clear() {
        while (!selectedRadioButtons.isEmpty()) {
            selectedRadioButtons.removeFirst().setSelectedByGroup(false);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        this.clear();
    }

    /**
     * get a copy of this.selectedRadioButtons
     *
     * @return a {@link java.util.List} object.
     */
    public synchronized List<RadioButton> getSelectedRadioButtons() {
        return new ArrayList<>(selectedRadioButtons);
    }
}
