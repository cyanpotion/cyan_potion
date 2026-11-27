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

import com.xenoamess.cyan_potion.coordinate.physic.dynamics.PhysicsWorld2D.Body;

import java.util.ArrayList;
import java.util.List;

/**
 * Tracks contacts at the end of each committed physics step.
 */
final class ContactTracker {
    private record Pair(BodyHandle first, BodyHandle second, boolean sensor) {
        int compareTo(BodyHandle otherFirst, BodyHandle otherSecond) {
            int firstOrder = Long.compare(first.id(), otherFirst.id());
            return firstOrder != 0 ? firstOrder : Long.compare(second.id(), otherSecond.id());
        }

        ContactEvent event(long tick, ContactEvent.Type type) {
            return new ContactEvent(tick, type, first, second, sensor);
        }
    }

    private ArrayList<Pair> activeContacts = new ArrayList<>();

    /**
     * Merges contacts in body ID order before publishing the new contact set.
     */
    List<ContactEvent> update(long tick, List<Body> bodies, BodyBroadPhase broadPhase) {
        var update = new ContactUpdate(tick, activeContacts);
        broadPhase.visitCandidates(bodies, Body::allowsContactWith, update::visit);
        List<ContactEvent> result = update.finish();
        if (update.nextContacts != null) {
            activeContacts = update.publishContacts();
        }
        return result;
    }

    List<ContactEvent> remove(long tick, BodyHandle body) {
        if (activeContacts.isEmpty()) {
            return List.of();
        }
        List<ContactEvent> events = new ArrayList<>();
        activeContacts.removeIf(contact -> {
            if (contact.first() != body && contact.second() != body) {
                return false;
            }
            events.add(contact.event(tick, ContactEvent.Type.END));
            return true;
        });
        return List.copyOf(events);
    }

    private static final class ContactUpdate {
        private final long tick;
        private final ArrayList<Pair> previous;
        private ArrayList<Pair> nextContacts;
        private List<ContactEvent> events;
        private int previousIndex;
        private int suffixStart;

        private ContactUpdate(long tick, ArrayList<Pair> previous) {
            this.tick = tick;
            this.previous = previous;
        }

        private void visit(Body first, Body second) {
            if (!CollisionGeometry.intersects(first.definition.shape(), first.nextX, first.nextY,
                    second.definition.shape(), second.nextX, second.nextY)) {
                return;
            }

            while (previousIndex < previous.size()) {
                Pair contact = previous.get(previousIndex);
                int order = contact.compareTo(first.handle, second.handle);
                if (order > 0) {
                    break;
                }
                if (order == 0) {
                    previousIndex++;
                    if (nextContacts != null) {
                        nextContacts.add(contact);
                    }
                    return;
                }
                recordChange(contact, ContactEvent.Type.END);
                previousIndex++;
            }
            var contact = new Pair(first.handle, second.handle, first.definition.sensor() || second.definition.sensor());
            recordChange(contact, ContactEvent.Type.BEGIN);
            nextContacts.add(contact);
        }

        private void recordChange(Pair contact, ContactEvent.Type type) {
            if (nextContacts == null) {
                // Keep a long verified prefix in place and stage only the suffix that follows it.
                if (previousIndex > previous.size() / 2) {
                    suffixStart = previousIndex;
                    nextContacts = new ArrayList<>();
                } else {
                    nextContacts = new ArrayList<>(previousIndex);
                    for (int i = 0; i < previousIndex; i++) {
                        nextContacts.add(previous.get(i));
                    }
                }
                events = new ArrayList<>();
            }
            events.add(contact.event(tick, type));
        }

        private ArrayList<Pair> publishContacts() {
            if (suffixStart == 0) {
                return nextContacts;
            }
            int size = Math.addExact(suffixStart, nextContacts.size());
            // Reserve before overwriting any committed contacts.
            previous.ensureCapacity(size);
            int overlapEnd = Math.min(size, previous.size());
            for (int i = suffixStart; i < overlapEnd; i++) {
                previous.set(i, nextContacts.get(i - suffixStart));
            }
            for (int i = overlapEnd; i < size; i++) {
                previous.add(nextContacts.get(i - suffixStart));
            }
            while (previous.size() > size) {
                previous.remove(previous.size() - 1);
            }
            return previous;
        }

        private List<ContactEvent> finish() {
            for (; previousIndex < previous.size(); previousIndex++) {
                recordChange(previous.get(previousIndex), ContactEvent.Type.END);
            }
            return events == null ? List.of() : List.copyOf(events);
        }
    }
}
