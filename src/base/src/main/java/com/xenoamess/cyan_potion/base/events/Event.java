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

package com.xenoamess.cyan_potion.base.events;

import com.xenoamess.cyan_potion.base.GameManager;

import java.util.Set;
import java.util.function.Function;

/**
 * Event is an Event that notify GameManager of what happened.
 * <p>
 * The game thread dispatches a snapshot of pending events in each logic frame.
 * Regular events run in enqueue order, followed by main-thread events and deferred processors.
 * Follow-up events posted by handlers run in a later frame.
 *
 * @author XenoAmess
 * @version 0.162.3
 * @see com.xenoamess.cyan_potion.base.GameManager#eventListAdd(Event)
 * @see com.xenoamess.cyan_potion.base.GameManager#solveEvents()
 * @see com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree#process(Event)
 * @see com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent#process(Event)
 */
@FunctionalInterface
public interface Event extends Function<GameManager, Set<Event>> {
    /**
     * use this instead of null for safety.
     *
     * @see EmptyEvent
     */
    @SuppressWarnings("unused")
    Event EMPTY = new EmptyEvent() {
        //do nothing
    };

    /**
     * Applies this event to the game manager and returns any follow-up events.
     * <p>
     * Input events can add their own handling before passing the event to the component tree.
     * The tree can stop traversal when a component consumes the event.
     * The game manager queues returned events for the next dispatch batch.
     *
     * @param gameManager the manager dispatching the event
     * @return a non-null set of follow-up events, possibly empty
     * @see com.xenoamess.cyan_potion.base.io.input.mouse.MouseButtonEvent#apply(GameManager)
     */
    @Override
    Set<Event> apply(GameManager gameManager);
}
