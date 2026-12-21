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
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;

import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.query.component.LevelExpressionImpl;
import org.eclipse.daanse.olap.query.component.MemberExpressionImpl;
import org.eclipse.daanse.olap.query.component.NumericLiteralImpl;
import org.junit.jupiter.api.Test;

/**
 * Whether the rows behind a cell can still be named is read off the expression that produced it, and
 * that reading is the same whatever a catalog is made of.
 */
class ADrillThroughCheckReadsTheExpressionTest {

    @Test
    void aMemberThatIsNoFormulaNamesRows() {
        assertThat(new DrillThroughExpressionCheck().accepts(new Member[] { member(false, null) })).isTrue();
    }

    @Test
    void aFormulaThatIsOnlyANumberNamesRows() {
        Expression one = NumericLiteralImpl.create(BigDecimal.ONE);

        assertThat(new DrillThroughExpressionCheck().accepts(new Member[] { member(true, one) })).isTrue();
    }

    @Test
    void aFormulaWithNothingBehindItNamesNone() {
        assertThat(new DrillThroughExpressionCheck().accepts(new Member[] { member(true, null) })).isFalse();
    }

    @Test
    void aFormulaThatReachesForALevelNamesNone() {
        Expression level = new LevelExpressionImpl(mock(Level.class));

        assertThat(new DrillThroughExpressionCheck().accepts(new Member[] { member(true, level) })).isFalse();
    }

    /**
     * A formula that reads itself names no rows. Following it would walk for ever, which is what this says
     * instead: the walk gives up on meeting the same formula a second time.
     */
    @Test
    void aFormulaThatNamesItselfNamesNone() {
        Member[] loop = new Member[1];
        loop[0] = new TestMember("[Measures].[Loop]") {

            @Override
            public boolean isCalculated() {
                return true;
            }

            @Override
            public Expression getExpression() {
                return new MemberExpressionImpl(loop[0]);
            }
        };

        assertThat(new DrillThroughExpressionCheck().accepts(loop)).isFalse();
    }

    private static Member member(boolean calculated, Expression expression) {
        return new TestMember("[Geo].[Berlin]") {
            @Override
            public boolean isCalculated() {
                return calculated;
            }

            @Override
            public Expression getExpression() {
                return expression;
            }
        };
    }
}
