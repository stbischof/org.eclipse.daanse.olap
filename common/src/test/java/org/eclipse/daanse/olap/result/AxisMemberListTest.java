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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.exceptions.ResourceLimitExceededException;
import org.junit.jupiter.api.Test;

/**
 * The result limit is the product of the axes' sizes, and the product does not overflow back under the limit.
 */
class AxisMemberListTest {

    static TupleList axisOf(int positions) {
        TupleList axis = TupleCollections.createList(1);
        Member member = new TestMember("m");
        for (int i = 0; i < positions; i++) {
            axis.add(List.of(member));
        }
        return axis;
    }

    @Test
    void twoAxesWhoseProductOverflowsAnIntStillExceedTheLimit() {
        AxisMemberList counted = new AxisMemberList(Integer.MAX_VALUE);
        counted.countOnly(true);
        TupleList fiftyThousand = axisOf(50_000);

        counted.mergeTupleList(fiftyThousand);
        assertThatCode(counted::checkLimit).as("one axis of 50 000 is within the limit").doesNotThrowAnyException();

        counted.mergeTupleList(fiftyThousand);
        // 2 500 000 000 overflowed an int to a negative number, which was below every limit
        assertThatThrownBy(counted::checkLimit).isInstanceOf(ResourceLimitExceededException.class)
                .hasMessageContaining("exceeded limit");
    }

    @Test
    void theProductIsCheckedAfterEveryAxisAndClearedForTheNextPass() {
        AxisMemberList counted = new AxisMemberList(10);
        counted.countOnly(true);
        counted.mergeTupleList(axisOf(3));
        counted.checkLimit();
        counted.mergeTupleList(axisOf(3));
        counted.checkLimit();
        counted.mergeTupleList(axisOf(2));
        assertThatThrownBy(counted::checkLimit).isInstanceOf(ResourceLimitExceededException.class);

        // a new pass starts from nothing: product and the count of the open axis
        counted.clearMembers();
        counted.mergeTupleList(axisOf(9));
        assertThatCode(counted::checkLimit).doesNotThrowAnyException();
    }
}
