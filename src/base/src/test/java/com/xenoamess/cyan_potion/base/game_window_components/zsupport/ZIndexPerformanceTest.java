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

package com.xenoamess.cyan_potion.base.game_window_components.zsupport;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTreeNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZIndexPerformanceTest {
    @Test
    void sortsHundredShuffledComponentsWithBoundedZReads() {
        assertBoundedZReads(100);
    }

    @Test
    void sortsThousandShuffledComponentsWithBoundedZReads() {
        assertBoundedZReads(1_000);
    }

    private static void assertBoundedZReads(int size) {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new CountedComponent(window, 0))) {
                var inZOrder = IntStream.range(0, size)
                        .mapToObj(z -> tree.getRoot().newNode(new CountedComponent(window, z - size / 2)))
                        .toList();
                var shuffled = new ArrayList<>(inZOrder);
                Collections.shuffle(shuffled, new Random(42));
                var original = List.copyOf(shuffled);

                assertEquals(inZOrder, ZIndexSorter.sortByZ(shuffled));
                assertEquals(original, shuffled);

                int reads = inZOrder.stream().mapToInt(node -> ((CountedComponent) node.getGameWindowComponent()).zReads)
                        .sum();
                // Allow up to 16 comparisons per component when the comparator reads both keys.
                assertTrue(reads <= 32 * size, () -> "Sorting " + size + " children read Z " + reads + " times");
            }
        }
    }

    @Test
    void preservesInsertionOrderWithinEveryTieGroupInBothDirections() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new CountedComponent(window, 0))) {
                var groups = IntStream.range(0, 5).mapToObj(z -> new ArrayList<GameWindowComponentTreeNode>()).toList();
                var insertionOrder = new ArrayList<GameWindowComponentTreeNode>();
                for (int i = 0; i < 500; i++) {
                    int z = (i * 3) % groups.size();
                    var node = tree.getRoot().newNode(new CountedComponent(window, z));
                    groups.get(z).add(node);
                    insertionOrder.add(node);
                }
                var drawOrder = groups.stream().flatMap(List::stream).toList();
                var inputOrder = IntStream.range(0, groups.size())
                        .mapToObj(i -> groups.get(groups.size() - 1 - i))
                        .flatMap(List::stream).toList();

                assertSameOrder(drawOrder, ZIndexSorter.sortByZ(insertionOrder));
                assertSameOrder(inputOrder, ZIndexSorter.sortByZDescending(insertionOrder));
            }
        }
    }

    @Test
    void sortsExtremeFiniteZValuesAndSignedZero() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new CountedComponent(window, 0))) {
                var inZOrder = List.of(-Float.MAX_VALUE, -1e30f, -0.0f, 0.0f, Float.MIN_VALUE, 1e30f, Float.MAX_VALUE)
                        .stream().map(z -> tree.getRoot().newNode(new CountedComponent(window, z))).toList();
                var shuffled = new ArrayList<>(inZOrder);
                Collections.shuffle(shuffled, new Random(42));

                assertEquals(inZOrder, ZIndexSorter.sortByZ(shuffled));
            }
        }
    }

    @Test
    void reusesCachedOrdersAcrossBranchesUntilTheirZChanges() {
        try (var manager = new GameManager()) {
            var window = new GameWindow(manager);
            try (var tree = new GameWindowComponentTree(manager, new CountedComponent(window, 0))) {
                var branches = new ArrayList<GameWindowComponentTreeNode>();
                var snapshots = new ArrayList<List<GameWindowComponentTreeNode>>();
                var changed = new CountedComponent(window, 200);
                for (int i = 0; i < 10; i++) {
                    var branch = tree.getRoot().newNode(new CountedComponent(window, 0));
                    for (int z = 99; z >= 0; z--) {
                        branch.newNode(new CountedComponent(window, z));
                    }
                    if (i == 0) {
                        branch.newNode(changed);
                    }
                    branches.add(branch);
                    snapshots.add(branch.getSortedChildren());
                }
                int readsAfterSort = changed.zReads;
                for (int i = 0; i < branches.size(); i++) {
                    assertSame(snapshots.get(i), branches.get(i).getSortedChildren());
                }
                assertEquals(readsAfterSort, changed.zReads);

                changed.setZ(-1);
                var updated = branches.get(0).getSortedChildren();
                assertSame(changed, updated.get(0).getGameWindowComponent());
                assertSame(updated, branches.get(0).getSortedChildren());
                for (int i = 1; i < branches.size(); i++) {
                    assertSame(snapshots.get(i), branches.get(i).getSortedChildren());
                }
            }
        }
    }

    private static void assertSameOrder(List<GameWindowComponentTreeNode> expected,
                                        List<GameWindowComponentTreeNode> actual) {
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            assertSame(expected.get(i), actual.get(i), "Different node at position " + i);
        }
    }

    private static final class CountedComponent extends AbstractGameWindowComponent {
        private int zReads;

        CountedComponent(GameWindow window, float z) {
            super(window);
            setZ(z);
        }

        @Override
        public float getZ() {
            zReads++;
            return super.getZ();
        }

        @Override
        protected void initProcessors() {
        }
    }
}
