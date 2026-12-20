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
package org.eclipse.daanse.olap.calc.base.aggregate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.ExecutionContext;
import org.eclipse.daanse.olap.api.execution.ExecutionMetadata;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.ArrayTupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Shortening the list of tuples a total stands on.
 *
 * <pre>
 * A  >  X, Y, Z          P  >  M, N
 * </pre>
 *
 * A whole group of children may be written as the member above them, because together they are it. The
 * shortening is only ever allowed to name the same facts: a list that is not the full cross product of its
 * own members must stay as it is, since replacing a position there would let in tuples nobody asked for.
 */
@ExtendWith(MockitoExtension.class)
class ShorteningATupleListKeepsWhatItNamesTest {

    @Mock
    private CatalogReader reader;
    @Mock
    private Measure measure;
    @Mock
    private Dimension dimension;

    private Member a;
    private Member x;
    private Member y;
    private Member z;
    private Member p;
    private Member m;
    private Member n;

    private Member member(String name, Member parent) {
        Member member = Mockito.mock(Member.class);
        lenient().when(member.getUniqueName()).thenReturn(name);
        lenient().when(member.getParentMember()).thenReturn(parent);
        lenient().when(member.isAll()).thenReturn(false);
        lenient().when(member.getDimension()).thenReturn(dimension);
        return member;
    }

    @BeforeEach
    void setUp() {
        a = member("[A]", null);
        x = member("[A].[X]", a);
        y = member("[A].[Y]", a);
        z = member("[A].[Z]", a);
        p = member("[P]", null);
        m = member("[P].[M]", p);
        n = member("[P].[N]", p);
        lenient().when(reader.getChildrenCountFromCache(a)).thenReturn(3);
        lenient().when(reader.getChildrenCountFromCache(p)).thenReturn(2);
        lenient().when(measure.varies(dimension)).thenReturn(true);
    }

    /** The shortening asks the running query for its limits, so the cases run inside one. */
    private static <T> T whileAQueryRuns(Supplier<T> body) {
        ExecutionContext scope = ExecutionContext.root(Optional.empty(), ExecutionMetadata.empty());
        AtomicReference<T> result = new AtomicReference<>();
        ExecutionContext.where(scope, () -> result.set(body.get()));
        return result.get();
    }

    private TupleList shortened(TupleList given) {
        return whileAQueryRuns(() -> AggregateCalc.optimizeChildren(given, reader, measure));
    }

    private static TupleList pairs(List<List<Member>> tuples) {
        TupleList list = new ArrayTupleList(2, tuples.size());
        tuples.forEach(list::add);
        return list;
    }

    /** A whole group of children at one place becomes the member above them. */
    @Test
    void aWholeGroupBecomesTheMemberAboveIt() {
        TupleList shortened = shortened(new UnaryTupleList(List.of(x, y, z)));

        assertThat(shortened.slice(0)).containsExactly(a);
    }

    /** A group missing one of its children stays as it is. */
    @Test
    void aGroupMissingOneStaysAsItIs() {
        TupleList shortened = shortened(new UnaryTupleList(List.of(x, y)));

        assertThat(shortened.slice(0)).containsExactly(x, y);
    }

    /** A full cross product of two whole groups becomes the two members above them. */
    @Test
    void aFullCrossProductBecomesTheMembersAbove() {
        TupleList shortened = shortened(pairs(List.of(
                List.of(x, m), List.of(x, n), List.of(y, m), List.of(y, n), List.of(z, m), List.of(z, n))));

        assertThat(shortened).containsExactlyInAnyOrder(List.of(a, p));
    }

    /**
     * A list that is not a full cross product stays as it is.
     *
     * <p>Here X, Y and Z appear once each, which is a whole group at that place, but they do not appear
     * against the same partner. Writing them as A and crossing with M and N would name six tuples where
     * three were asked for -- (Z, M) among them, which nobody named.
     */
    @Test
    void aListThatIsNotAFullCrossProductStaysAsItIs() {
        TupleList given = pairs(List.of(List.of(x, m), List.of(y, m), List.of(z, n)));

        TupleList result = shortened(given);

        assertThat(result).containsExactly(List.of(x, m), List.of(y, m), List.of(z, n));
    }

    /** A tuple named twice stays named twice, because a total over it counts it twice. */
    @Test
    void aTupleNamedTwiceStaysNamedTwice() {
        TupleList given = pairs(List.of(List.of(x, m), List.of(x, m)));

        TupleList result = shortened(given);

        assertThat(result).containsExactly(List.of(x, m), List.of(x, m));
    }

    /**
     * Tuples named twice can make up for tuples missing, so that the places multiplied out come to the
     * length of the list -- and it is still not a cross product. Only counting the distinct tuples tells.
     */
    @Test
    void tuplesNamedTwiceDoNotMakeUpForTuplesMissing() {
        TupleList given = pairs(List.of(List.of(x, m), List.of(x, m), List.of(y, n), List.of(y, n)));

        TupleList result = shortened(given);

        assertThat(result).containsExactly(List.of(x, m), List.of(x, m), List.of(y, n), List.of(y, n));
    }

    /** Where every place holds a whole group but the list is short of tuples, nothing is shortened. */
    @Test
    void wholeGroupsWithTuplesMissingAreNotShortened() {
        TupleList given = pairs(List.of(List.of(x, m), List.of(y, n)));

        TupleList result = shortened(given);

        assertThat(result).containsExactly(List.of(x, m), List.of(y, n));
    }
}
