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

package com.xenoamess.cyan_potion.coordinate.physic.dynamics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tracks contacts at the end of each committed physics step.
 */
final class ContactTracker {
    private static final Comparator<ContactEvent> PAIR_ORDER =
            Comparator.comparingLong((ContactEvent event) -> event.first().id())
                    .thenComparingLong(event -> event.second().id());

    private record Pair(BodyHandle first, BodyHandle second) {
        ContactEvent event(long tick, ContactEvent.Type type, boolean sensor) {
            return new ContactEvent(tick, type, first, second, sensor);
        }
    }

    private Map<Pair, Boolean> activeContacts = Map.of();

    /**
     * Compares final staged poses in body ID order before replacing the previous contact set.
     */
    List<ContactEvent> update(long tick, List<PhysicsWorld2D.Body> bodies) {
        Map<Pair, Boolean> nextContacts = new LinkedHashMap<>();
        List<ContactEvent> events = new ArrayList<>();
        for (int firstIndex = 0; firstIndex < bodies.size(); firstIndex++) {
            PhysicsWorld2D.Body first = bodies.get(firstIndex);
            for (int secondIndex = firstIndex + 1; secondIndex < bodies.size(); secondIndex++) {
                PhysicsWorld2D.Body second = bodies.get(secondIndex);
                if (!first.allowsContactWith(second)
                        || !CollisionGeometry.intersects(first.definition.shape(), first.nextX, first.nextY,
                        second.definition.shape(), second.nextX, second.nextY)) {
                    continue;
                }

                Pair pair = new Pair(first.handle, second.handle);
                boolean sensor = first.definition.sensor() || second.definition.sensor();
                nextContacts.put(pair, sensor);
                if (!activeContacts.containsKey(pair)) {
                    events.add(pair.event(tick, ContactEvent.Type.BEGIN, sensor));
                }
            }
        }

        for (Map.Entry<Pair, Boolean> contact : activeContacts.entrySet()) {
            Pair pair = contact.getKey();
            if (!nextContacts.containsKey(pair)) {
                events.add(pair.event(tick, ContactEvent.Type.END, contact.getValue()));
            }
        }

        events.sort(PAIR_ORDER);
        List<ContactEvent> result = List.copyOf(events);
        activeContacts = nextContacts;
        return result;
    }

    List<ContactEvent> remove(long tick, BodyHandle body) {
        List<ContactEvent> events = new ArrayList<>();
        var iterator = activeContacts.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Pair, Boolean> contact = iterator.next();
            Pair pair = contact.getKey();
            if (pair.first() == body || pair.second() == body) {
                events.add(pair.event(tick, ContactEvent.Type.END, contact.getValue()));
                iterator.remove();
            }
        }
        return List.copyOf(events);
    }
}
