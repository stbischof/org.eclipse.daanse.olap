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

import static org.eclipse.daanse.olap.testkit.function.eval.CalcAssertions.assertThatMemberExpr;
import static org.eclipse.daanse.olap.testkit.function.eval.CalcAssertions.assertThatScalarExpr;
import static org.eclipse.daanse.olap.testkit.function.eval.CalcAssertions.assertThatSetExpr;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A compiled expression depends on exactly the hierarchies whose current member can change its result.
 */
class WhatAnExpressionDependsOnTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("A", d -> d.hierarchy(h -> h.level("L")))
                    .dimension("B", d -> d.hierarchy(h -> h.level("L")))
                    .dimension("C", d -> d.hierarchy(h -> h.level("L"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("A", "a1").at("B", "b1").at("C", "c1").value("Amount", 1).add()
                    .fact("Sales").at("A", "a2").at("B", "b2").at("C", "c2").value("Amount", 2).add());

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
    void aCurrentMemberAndItsParentDependOnTheirHierarchyAndANameOnNone() {
        assertThatMemberExpr(connection, "Sales", "[A].[A].CurrentMember").dependsOn("[A].[A]")
                .doesNotDependOn("[B].[B]", "[C].[C]");
        assertThatMemberExpr(connection, "Sales", "[A].[A].CurrentMember.Parent").dependsOn("[A].[A]")
                .doesNotDependOn("[B].[B]");
        assertThatScalarExpr(connection, "Sales", "[A].[A].Name").doesNotDependOn("[A].[A]", "[B].[B]", "[C].[C]");
        // a member as a number is the cell at that member: the other hierarchies decide, its own not
        assertThatScalarExpr(connection, "Sales", "[A].[A].[a1]").dependsOn("[B].[B]", "[C].[C]")
                .doesNotDependOn("[A].[A]");
    }

    @Test
    void aTupleAsANumberDependsOnAllButItsFixedMembersAlsoBesideACurrentMember() {
        assertThatScalarExpr(connection, "Sales", "([A].[A].[a1], [B].[B].[b1])").dependsOn("[C].[C]")
                .doesNotDependOn("[A].[A]", "[B].[B]");
        assertThatScalarExpr(connection, "Sales", "([A].[A].[a1], [B].[B].CurrentMember)")
                .dependsOn("[B].[B]", "[C].[C]").doesNotDependOn("[A].[A]");
    }

    // A tuple as a tuple is measured as the set of that one tuple, as a member is (assertThatMemberExpr): the
    // braces compile to the calc of the tuple itself.
    @Test
    void aTupleAsATupleDependsOnlyOnTheHierarchiesItNamesByTheirCurrentMember() {
        assertThatSetExpr(connection, "Sales", "{([A].[A].[a1], [B].[B].[b1])}").dependsOnNothing();
        assertThatSetExpr(connection, "Sales", "{([A].[A].[a1], [B].[B].CurrentMember)}")
                .dependsOnExactly("[B].[B]");
    }

    @Test
    void strToTupleOfAConstantTextDependsOnNoHierarchy() {
        assertThatSetExpr(connection, "Sales", "{StrToTuple(\"([A].[A].[a1], [B].[B].[b1])\", [A].[A], [B].[B])}")
                .dependsOnNothing();
    }

    /**
     * Generate sets the iterated hierarchy for each element, so it does not depend on it; a hierarchy the
     * expression or the delimiter reads from outside stays a dependency.
     */
    @Test
    void generateDependsOnWhatItsExpressionReadsBesideTheIteratedHierarchy() {
        assertThatSetExpr(connection, "Sales", "Generate([A].[A].[L].Members, {[A].[A].CurrentMember})")
                .doesNotDependOn("[A].[A]");
        assertThatSetExpr(connection, "Sales", "Generate([A].[A].[L].Members, {[B].[B].CurrentMember})")
                .dependsOn("[B].[B]").doesNotDependOn("[A].[A]");
        assertThatScalarExpr(connection, "Sales",
                "Generate([A].[A].[L].Members, [A].[A].CurrentMember.Name, [C].[C].CurrentMember.Name)")
                .dependsOn("[C].[C]").doesNotDependOn("[A].[A]");
    }
}
