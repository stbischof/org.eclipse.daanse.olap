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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.fun.sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.fun.MemberNavigation;
import org.junit.jupiter.api.Test;

/**
 * Two siblings compare in one way everywhere: a calculated member after a stored one; with the switch and an
 * order key at the level the keys, or the captions where the keys do not compare; otherwise the ordinals, then
 * the members themselves.
 */
class SiblingComparisonTest {

    static Member sibling(boolean calculated, boolean levelHasOrderKey, Comparable<?> orderKey, String caption,
            int ordinal) {
        Member member = mock(Member.class);
        Level level = mock(Level.class);
        when(level.hasOrderKey()).thenReturn(levelHasOrderKey);
        when(member.getLevel()).thenReturn(level);
        when(member.isCalculatedInQuery()).thenReturn(calculated);
        when(member.getOrderKey()).thenReturn((Comparable) orderKey);
        when(member.getCaption()).thenReturn(caption);
        when(member.getOrdinal()).thenReturn(ordinal);
        return member;
    }

    @Test
    void aCalculatedMemberStandsAfterAStoredOneWhateverTheSwitch() {
        Member stored = sibling(false, true, 9, "Z", 9);
        Member calculated = sibling(true, true, 1, "A", 1);
        for (boolean byOrderKey : new boolean[] { true, false }) {
            assertThat(Sorter.compareSiblingMembers(calculated, stored, byOrderKey)).isPositive();
            assertThat(Sorter.compareSiblingMembers(stored, calculated, byOrderKey)).isNegative();
        }
    }

    @Test
    void withTheSwitchAndAnOrderKeyAtTheLevelTheKeysDecide() {
        Member one = sibling(false, true, 1, "B", 2);
        Member two = sibling(false, true, 2, "A", 1);
        assertThat(Sorter.compareSiblingMembers(one, two, true)).isNegative();
        assertThat(Sorter.compareSiblingMembers(two, one, true)).isPositive();
    }

    @Test
    void keysOfTwoClassesOrAMissingOneLeaveItToTheCaptionsAndAMissingCaptionComesFirst() {
        Member number = sibling(false, true, 1, "B", 1);
        Member text = sibling(false, true, "x", "A", 2);
        assertThat(Sorter.compareSiblingMembers(number, text, true)).isPositive();

        Member keyless = sibling(false, true, null, "C", 3);
        assertThat(Sorter.compareSiblingMembers(keyless, number, true)).isPositive();

        Member captionless = sibling(false, true, null, null, 4);
        assertThat(Sorter.compareSiblingMembers(captionless, number, true)).isNegative();
        assertThat(Sorter.compareSiblingMembers(number, captionless, true)).isPositive();
        assertThat(Sorter.compareSiblingMembers(captionless, captionless, true)).isZero();
    }

    @Test
    void withoutTheSwitchOrWithoutAKeyAtTheLevelTheOrdinalsDecideThenTheMembers() {
        Member first = sibling(false, false, 2, "B", 1);
        Member second = sibling(false, false, 1, "A", 2);
        assertThat(Sorter.compareSiblingMembers(first, second, false)).isNegative();
        assertThat(Sorter.compareSiblingMembers(first, second, true)).as("no key at the level").isNegative();

        Member sameOrdinal = sibling(false, false, 1, "A", 1);
        when(first.compareTo(sameOrdinal)).thenReturn(5);
        assertThat(Sorter.compareSiblingMembers(first, sameOrdinal, false)).isEqualTo(5);
    }

    @Test
    void funUtilAnswersAsSorterDoes() {
        Member first = sibling(false, true, 2, "B", 1);
        Member second = sibling(false, true, 1, "A", 2);
        // outside an execution the switch is at its default; both copies read it the same way
        assertThat(MemberNavigation.compareSiblingMembers(first, second)).isEqualTo(Sorter.compareSiblingMembers(first, second));
        assertThat(MemberNavigation.compareSiblingMembers(second, first)).isEqualTo(Sorter.compareSiblingMembers(second, first));
    }
}
