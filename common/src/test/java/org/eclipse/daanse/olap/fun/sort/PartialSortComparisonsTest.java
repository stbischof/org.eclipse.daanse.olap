/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.fun.sort;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * The heap variant of the partial sort needs fewer comparisons than the array and the quicksort variant: about
 * N + L log L for the L smallest of N, counted with a counting comparator instead of a clock.
 */
class PartialSortComparisonsTest {

    static final int N = 10_000;
    static final int L = 10;

    static List<Integer> numbers() {
        Random random = new Random(42);
        List<Integer> numbers = new ArrayList<>(N);
        for (int i = 0; i < N; i++) {
            numbers.add(random.nextInt(1_000_000));
        }
        return numbers;
    }

    static final class Counting implements Comparator<Integer> {
        long comparisons;

        @Override
        public int compare(Integer a, Integer b) {
            comparisons++;
            return Integer.compare(a, b);
        }
    }

    @Test
    void theHeapVariantComparesLeastAndAllThreeAgree() {
        List<Integer> numbers = numbers();
        Counting array = new Counting();
        Counting marc = new Counting();
        Counting julian = new Counting();

        List<Integer> byArray = Sorter.stablePartialSortArray(numbers, array, L);
        List<Integer> byMarc = Sorter.stablePartialSortMarc(numbers, marc, L);
        List<Integer> byJulian = Sorter.stablePartialSortJulian(numbers, julian, L);

        assertThat(byJulian).isEqualTo(byArray).isEqualTo(byMarc);
        assertThat(julian.comparisons).as("heap %d < array %d", julian.comparisons, array.comparisons)
                .isLessThan(array.comparisons);
        assertThat(julian.comparisons).as("heap %d < quick %d", julian.comparisons, marc.comparisons)
                .isLessThan(marc.comparisons);
        // the order of N + L log L: well below three times N
        assertThat(julian.comparisons).isLessThan(3L * N);
    }
}
