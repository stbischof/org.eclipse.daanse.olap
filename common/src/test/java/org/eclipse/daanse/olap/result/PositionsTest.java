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
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.junit.jupiter.api.Test;

/**
 * A position is the tuple at its place: its members by index, as many as the arity, and itself as the list.
 */
class PositionsTest {

    static TupleList listOf(int arity, int tuples) {
        TupleList list = TupleCollections.createList(arity);
        for (int t = 0; t < tuples; t++) {
            Member[] members = new Member[arity];
            for (int i = 0; i < arity; i++) {
                members[i] = new TestMember("t" + t + "m" + i);
            }
            list.add(List.of(members));
        }
        return list;
    }

    @Test
    void anAxisWithoutAnExpressionHasOnePositionWithoutMembers() {
        List<Position> positions = new AxisImpl(listOf(0, 1)).getPositions();
        assertThat(positions).hasSize(1);
        assertThat(positions.get(0)).isEmpty();
        assertThat(positions.get(0).getMembers()).isEmpty();
    }

    @Test
    void aPositionOfOneMemberAnswersIt() {
        List<Position> positions = new AxisImpl(listOf(1, 2)).getPositions();
        assertThat(positions).hasSize(2);
        Position second = positions.get(1);
        assertThat(second).hasSize(1);
        assertThat(second.get(0).toString()).isEqualTo("t1m0");
        assertThat(second.getMembers()).isSameAs(second);
    }

    @Test
    void aPositionOfThreeMembersAnswersEachByIndex() {
        List<Position> positions = new AxisImpl(listOf(3, 2)).getPositions();
        Position second = positions.get(1);
        assertThat(second).hasSize(3);
        assertThat(second.get(0).toString()).isEqualTo("t1m0");
        assertThat(second.get(2).toString()).isEqualTo("t1m2");
        assertThat(second.getMembers()).containsExactlyElementsOf(second);
    }
}
