/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.fun.sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.element.Member;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

/**
 * Tests for {@link Sorter#compareValues(Object, Object)} method.
 */
class SorterCompareValuesTest {

    /**
     * Test that compareValues correctly compares two different OrderKey objects.
     * This test exposes the bug where value0 was checked twice instead of value0 and value1,
     * causing all OrderKey comparisons to incorrectly return 0.
     */
    @Test
    void testCompareValuesWithDifferentOrderKeys() {
        // Create two members with different order keys
        Member memberA = mock(Member.class, Mockito.withSettings().stubOnly());
        Member memberB = mock(Member.class, Mockito.withSettings().stubOnly());

        when(memberA.isCalculatedInQuery()).thenReturn(false);
        when(memberB.isCalculatedInQuery()).thenReturn(false);
        when(memberA.getOrderKey()).thenReturn("A");
        when(memberB.getOrderKey()).thenReturn("B");

        OrderKey orderKey1 = new OrderKey(memberA);
        OrderKey orderKey2 = new OrderKey(memberB);

        // The comparison should NOT be 0 since they have different order keys
        int result = Sorter.compareValues(orderKey1, orderKey2);

        // "A".compareTo("B") should return negative value
        assertThat(result)
            .as("Comparing OrderKey with 'A' to OrderKey with 'B' should return negative")
            .isLessThan(0);

        // Also test the reverse
        int reverseResult = Sorter.compareValues(orderKey2, orderKey1);
        assertThat(reverseResult)
            .as("Comparing OrderKey with 'B' to OrderKey with 'A' should return positive")
            .isGreaterThan(0);
    }

    /**
     * Test that compareValues returns 0 for equal OrderKey objects.
     */
    @Test
    void testCompareValuesWithEqualOrderKeys() {
        Member memberA = mock(Member.class, Mockito.withSettings().stubOnly());
        Member memberB = mock(Member.class, Mockito.withSettings().stubOnly());

        when(memberA.isCalculatedInQuery()).thenReturn(false);
        when(memberB.isCalculatedInQuery()).thenReturn(false);
        when(memberA.getOrderKey()).thenReturn("Same");
        when(memberB.getOrderKey()).thenReturn("Same");

        OrderKey orderKey1 = new OrderKey(memberA);
        OrderKey orderKey2 = new OrderKey(memberB);

        int result = Sorter.compareValues(orderKey1, orderKey2);

        assertThat(result)
            .as("Comparing OrderKeys with same value 'Same' should return 0")
            .isEqualTo(0);
    }

    /** A member with a key, calculated or not, whose compareTo answers by its name. */
    private static Member member(String name, Comparable<?> key, boolean calculated) {
        Member member = mock(Member.class, Mockito.withSettings().stubOnly());
        when(member.isCalculatedInQuery()).thenReturn(calculated);
        when(member.getOrderKey()).thenReturn((Comparable) key);
        when(member.getName()).thenReturn(name);
        when(member.compareTo(ArgumentMatchers.any())).thenAnswer(
                call -> Integer.signum(name.compareTo(((Member) call.getArgument(0)).getName())));
        return member;
    }

    private static int compare(Member a, Member b) {
        return Integer.signum(new OrderKey(a).compareTo(new OrderKey(b)));
    }

    /**
     * Pairs as the target lists them: a calculated member after a stored one whatever the keys, two keys
     * decide, a missing key falls back to Member.compareTo, and keys of different classes take the same
     * fallback instead of a ClassCastException.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("pairs")
    void eachPairOfOrderKeysComparesAsTheRuleSays(String pair, Member a, Member b, int expected) {
        assertThat(compare(a, b)).isEqualTo(expected);
        assertThat(compare(b, a)).isEqualTo(-expected);
    }

    static Stream<Arguments> pairs() {
        return Stream.of(
                Arguments.of("calculated after stored", member("a", 1, true),
                        member("b", 9, false), 1),
                Arguments.of("two keys decide", member("z", 1, false),
                        member("a", 2, false), -1),
                Arguments.of("a missing key falls back", member("a", null, false),
                        member("b", 1, false), -1),
                Arguments.of("number against text falls back",
                        member("b", 1, false), member("a", "x", false), 1),
                Arguments.of("int against long falls back",
                        member("a", 5, false), member("b", 1L, false), -1));
    }
}
