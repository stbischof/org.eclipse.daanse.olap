/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.compile;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatExpr;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatSet;

import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class TestCatalogExpressionsTest {

    private static final String SOUTH_CHILDREN = "[Geo].[All Geo].[South].Children";

    @Nested
    class Sets {

        @Test
        void aSetIsItsTuplesInOrder() {
            thatSet("[Geo].[All Geo].[North].Children").is("[Geo].[Geo].[North].[A]", "[Geo].[Geo].[North].[B]")
                    .hasSize(2);
        }

        @Test
        void aTupleJoinsItsMembers() {
            thatSet("CrossJoin({[Geo].[All Geo].[North]}, {[Sparse].[All Sparse].[Y]})")
                    .is("[Geo].[Geo].[North] / [Sparse].[Sparse].[Y]");
        }

        @Test
        void aFilterThatKeepsNothingIsEmpty() {
            thatSet("Filter(" + SOUTH_CHILDREN + ", [Measures].[Amount] > 1000)").isEmpty();
        }

        @Test
        void otherTuplesFailWithExpectedAndActual() {
            assertThatThrownBy(() -> thatSet("[Geo].[All Geo].[North].Children").is("[Geo].[Geo].[North].[A]"))
                    .isInstanceOf(AssertionError.class)
                    .hasMessageContaining("[Geo].[All Geo].[North].Children")
                    .hasMessageContaining("[[Geo].[Geo].[North].[A]]")
                    .hasMessageContaining("[[Geo].[Geo].[North].[A], [Geo].[Geo].[North].[B]]");
        }

        @Test
        void aWrongSizeFails() {
            assertThatThrownBy(() -> thatSet(SOUTH_CHILDREN).hasSize(2)).isInstanceOf(AssertionError.class)
                    .hasMessageContaining("expected 2 positions but has 3");
        }

        @Test
        void aSetThatDoesNotParseFailsWithTheReason() {
            assertThatThrownBy(() -> thatSet("[Geo].[All Geo].[Nowhere].Children").isEmpty())
                    .isInstanceOf(AssertionError.class).hasMessageContaining("expected a result")
                    .hasMessageContaining("Nowhere");
        }
    }

    @Nested
    class Values {

        @Test
        void aNumberComparesByValue() {
            thatExpr("Sum(" + SOUTH_CHILDREN + ", [Measures].[Amount])").is(120).is(120.0);
        }

        @Test
        void anAllNullSumIsAnEmptyCell() {
            thatExpr("Sum({[Geo].[All Geo].[North].[B]}, [Measures].[Gaps])").isNull();
        }

        @Test
        void aComparisonIsTrueOrFalse() {
            thatExpr("1 < 2").isTrue();
            thatExpr("2 < 1").isFalse();
        }

        @Test
        void anotherValueFailsWithExpectedAndActual() {
            assertThatThrownBy(() -> thatExpr("Sum(" + SOUTH_CHILDREN + ", [Measures].[Amount])").is(121))
                    .isInstanceOf(AssertionError.class).hasMessageContaining("Sum(" + SOUTH_CHILDREN)
                    .hasMessageContaining("121").hasMessageContaining("120");
        }

        @Test
        void aValueIsNotEmpty() {
            assertThatThrownBy(() -> thatExpr("1").isNull()).isInstanceOf(AssertionError.class);
        }

        @Test
        void anUnknownFunctionFailsWithItsName() {
            thatExpr("NoSuchFunction(1)").fails().withMessageContaining("NoSuchFunction");
        }

        @Test
        void aFailureWithAnotherMessageFails() {
            assertThatThrownBy(() -> thatExpr("NoSuchFunction(1)").fails().withMessageContaining("elsewhere"))
                    .isInstanceOf(AssertionError.class).hasMessageContaining("elsewhere")
                    .hasMessageContaining("NoSuchFunction");
        }

        @Test
        void aValueIsNoFailure() {
            assertThatThrownBy(() -> thatExpr("1 + 1").fails()).isInstanceOf(AssertionError.class)
                    .hasMessageContaining("1 + 1");
        }
    }

    @Nested
    class Compiled {

        @Test
        void aSumOverASetDoesNotDependOnTheHierarchyOfTheSet() {
            compile("Sum(" + SOUTH_CHILDREN + ", [Measures].[Amount])").doesNotDependOn("[Geo].[Geo]")
                    .dependsOn("[Time].[Time]", "[Sparse].[Sparse]");
        }

        @Test
        void aDependencyThatIsMissingFails() {
            assertThatThrownBy(() -> compile("Sum(" + SOUTH_CHILDREN + ", [Measures].[Amount])")
                    .dependsOn("[Geo].[Geo]")).isInstanceOf(AssertionError.class)
                    .hasMessageContaining("Missing: [[Geo].[Geo]]");
        }

        @Test
        void aDependencyThatIsThereFails() {
            assertThatThrownBy(() -> compile("[Measures].[Amount] + 1").doesNotDependOn("[Geo].[Geo]"))
                    .isInstanceOf(AssertionError.class).hasMessageContaining("Unexpected: [[Geo].[Geo]]");
        }

        @Test
        void anUnknownHierarchyIsRefused() {
            assertThatThrownBy(() -> compile("1").doesNotDependOn("[Nowhere]"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("[Geo].[Geo]");
        }

        @Test
        void aSumEvaluatesItsValueOncePerTuple() {
            compile("Sum(" + SOUTH_CHILDREN + ", [Measures].[Amount])").evaluatesArgument(0, 1)
                    .evaluatesArgument(1, 3);
        }

        @Test
        void iifEvaluatesOnlyTheChosenBranch() {
            compile("IIf(1 < 2, 10, 20)").evaluatesArgument(1, 1).neverEvaluatesArgument(2);
        }

        @Test
        void anotherCountFailsWithExpectedAndActual() {
            assertThatThrownBy(() -> compile("IIf(1 < 2, 10, 20)").evaluatesArgument(2, 1))
                    .isInstanceOf(AssertionError.class).hasMessageContaining("evaluated 1 times")
                    .hasMessageContaining("evaluated 0 times");
        }

        @Test
        void aCompiledSetEvaluatesToItsTuples() {
            assertThat(compile(SOUTH_CHILDREN).evaluate()).isInstanceOfSatisfying(TupleIterable.class,
                    tuples -> assertThat(tuples).hasSize(3));
            assertThat(compile("Sum(" + SOUTH_CHILDREN + ", [Measures].[Amount])").evaluate()).isEqualTo(120.0);
        }
    }
}
