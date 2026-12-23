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
package org.eclipse.daanse.olap.itests.function.dependency;

import static org.eclipse.daanse.olap.testkit.function.eval.CalcAssertions.assertThatScalarExpr;
import static org.eclipse.daanse.olap.testkit.function.eval.CalcAssertions.assertThatSetExpr;

import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What a compiled CoalesceEmpty depends on, and that Head, Tail and Except hand out lists of their own. */
class CoalesceEmptyAndSetCopiesTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("A", d -> d.hierarchy(h -> h.level("L")))
                    .dimension("B", d -> d.hierarchy(h -> h.level("L"))).measure("M1").measure("M2"))
            .build(), store -> store.fact("Sales").at("A", "a1").at("B", "b1").value("M1", 1).value("M2", 2).add()
                    .fact("Sales").at("A", "a2").at("B", "b2").value("M1", 3).value("M2", 4).add());

    static Connection connection;

    @BeforeAll
    static void open() {
        connection = SHOP.connection();
    }

    @AfterAll
    static void close() {
        connection.close();
        SHOP.close();
    }

    @Test
    void memberBranchesDependOnTheOtherHierarchiesAndTupleBranchesOnlyOnWhatTheyLeaveOpen() {
        assertThatScalarExpr(connection, "Sales", "CoalesceEmpty([Measures].[M1], [Measures].[M2])")
                .dependsOn("[A].[A]", "[B].[B]");
        assertThatScalarExpr(connection, "Sales",
                "CoalesceEmpty(([A].[A].[a1], [Measures].[M1]), ([A].[A].[a2], [Measures].[M2]))")
                .dependsOn("[B].[B]").doesNotDependOn("[A].[A]");
        assertThatScalarExpr(connection, "Sales", "CoalesceEmpty(([A].[A].[a1], [Measures].[M1]), [Measures].[M2])")
                .dependsOn("[A].[A]", "[B].[B]");
    }

    /**
     * The measures hierarchy is a hierarchy like the others: branches that each name a measure fix it, a branch
     * that names a member of another hierarchy leaves it open, and then the whole depends on it again.
     */
    @Test
    void measureBranchesFixTheMeasureAndABranchWithoutOneOpensItAgain() {
        assertThatScalarExpr(connection, "Sales", "CoalesceEmpty([Measures].[M1], [Measures].[M2])")
                .doesNotDependOn("[Measures]");
        assertThatScalarExpr(connection, "Sales",
                "CoalesceEmpty(([A].[A].[a1], [Measures].[M1]), ([A].[A].[a2], [Measures].[M2]))")
                .doesNotDependOn("[Measures]");
        assertThatScalarExpr(connection, "Sales", "CoalesceEmpty([Measures].[M1], [A].[A].[a1])")
                .dependsOn("[Measures]");
    }

    @Test
    void headTailAndExceptHandOutListsOfTheirOwn() {
        assertThatSetExpr(connection, "Sales", "Tail({[A].[A].[a1], [A].[A].[a2]}, 10)").producesIndependentMutableList();
        assertThatSetExpr(connection, "Sales", "Tail([A].[A].[L].Members, 1)").producesIndependentMutableList();
        assertThatSetExpr(connection, "Sales", "Head({[A].[A].[a1], [A].[A].[a2]}, 1)").producesIndependentMutableList();
        assertThatSetExpr(connection, "Sales", "Except({[A].[A].[a1], [A].[A].[a2]}, {})").producesIndependentMutableList();
    }

    /** Union ALL with an empty side and CachedExists hand out lists of their own; NonEmptyCrossJoin promises none. */
    @Test
    void unionAllCachedExistsAndNonEmptyCrossJoinHandOutListsOfTheirOwn() {
        assertThatSetExpr(connection, "Sales", "Union({[A].[A].[a1], [A].[A].[a2]}, {}, ALL)").producesIndependentMutableList();
        assertThatSetExpr(connection, "Sales", "Union({}, [A].[A].[L].Members, ALL)").producesIndependentMutableList();
        assertThatSetExpr(connection, "Sales", "CachedExists(CrossJoin([A].[A].[L].Members, [B].[B].[L].Members), ([B].[B].[b1]), \"k\")")
                .producesIndependentMutableList();
        // NonEmptyCrossJoin promises no list of the caller's own (LIST, not MUTABLE_LIST): the compiler copies it
        // where a caller needs to change it
        assertThatSetExpr(connection, "Sales", "NonEmptyCrossJoin([A].[A].[L].Members, [B].[B].[L].Members)")
                .hasResultStyle(ResultStyle.LIST);
    }
}
