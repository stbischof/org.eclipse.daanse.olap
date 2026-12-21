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
package org.eclipse.daanse.olap.itests.function.nonempty;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.LoadTrace;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * NonEmptyCrossJoin checks emptiness with the measure the query asks for, not with the default measure.
 */
class NonEmptyCrossJoinMeasuresTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("A", d -> d.hierarchy(h -> h.level("L")))
                    .dimension("B", d -> d.hierarchy(h -> h.level("L"))).measure("K0").measure("K1")
                    .defaultMeasure("K0"))
            .build(), store -> store.fact("Sales").at("A", "a1").at("B", "b1").value("K0", 1).add()
                    .fact("Sales").at("A", "a2").at("B", "b2").value("K1", 2).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @Test
    void theMeasureOnTheAxisDecidesNotTheDefault() {
        assertThatMdx(SHOP.run("SELECT {[Measures].[K1]} ON 0,"
                + " NonEmptyCrossJoin([A].[A].[L].Members, [B].[B].[L].Members) ON 1 FROM [Sales]")).rows()
                .hasNames("a2 / b2");
    }

    @Test
    void theMeasureInTheSlicerDecides() {
        assertThatMdx(SHOP.run("SELECT NonEmptyCrossJoin([A].[A].[L].Members, [B].[B].[L].Members) ON 0"
                + " FROM [Sales] WHERE [Measures].[K1]")).columns().hasNames("a2 / b2");
    }

    /** A calculated measure checks emptiness with the stored measure in its formula. */
    @Test
    void aCalculatedMeasureChecksWithTheStoredMeasureOfItsFormula() {
        assertThatMdx(SHOP.run("WITH MEMBER [Measures].[Twice] AS '[Measures].[K1] * 2' SELECT {[Measures].[Twice]} ON 0,"
                + " NonEmptyCrossJoin([A].[A].[L].Members, [B].[B].[L].Members) ON 1 FROM [Sales]")).rows()
                .hasNames("a2 / b2");
    }

    /**
     * A calculated measure that fixes a member checks under its own fixing: with B fixed to b2, a2 has facts beside
     * b1 as well, and a1 beside neither (NonEmptyCrossJoin redirects to the fixed member).
     */
    @Test
    void aCalculatedMeasureThatFixesAMemberChecksUnderItsOwnFixing() {
        assertThatMdx(SHOP.run("WITH MEMBER [Measures].[AtB2] AS '([Measures].[K1], [B].[B].[b2])' SELECT {[Measures].[AtB2]} ON 0,"
                + " NonEmptyCrossJoin([A].[A].[L].Members, [B].[B].[L].Members) ON 1 FROM [Sales]")).rows()
                .hasNames("a2 / b1", "a2 / b2");
    }

    /**
     * A calculated measure that navigates a hierarchy without an All member (PrevMember): with an All member
     * the check would count a tuple whose facts lie anywhere in the hierarchy; without one the check goes
     * over the top-level members, which is the same: a1 has its fact at t1, not at t2, and stays.
     */
    @Test
    void aFormulaNavigatingAHierarchyWithoutAllIsChecked() {
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("A", d -> d.hierarchy(h -> h.level("L")))
                        .dimension("T", d -> d.hierarchy(h -> h.noAllMember().level("Y"))).measure("K1"))
                .build(), store -> store.fact("Sales").at("A", "a1").at("T", "t1").value("K1", 1).add()
                        .fact("Sales").at("A", "a2").at("T", "t2").value("K1", 2).add())) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[Before] AS '([Measures].[K1], [T].[T].CurrentMember.PrevMember)'"
                    + " SELECT {[Measures].[K1], [Measures].[Before]} ON 0,"
                    + " NonEmptyCrossJoin([A].[A].[L].Members, {[T].[T].[t2]}) ON 1 FROM [Sales]")).rows()
                    .hasNames("a1 / t2", "a2 / t2");
        }
    }

    /** The call contract: the default measure is never asked for while the query names another. */
    @Test
    void theDefaultMeasureIsNeverAskedFor() {
        LoadTrace[] trace = new LoadTrace[1];
        try (World world = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("A", d -> d.hierarchy(h -> h.level("L")))
                        .dimension("B", d -> d.hierarchy(h -> h.level("L"))).measure("K0").measure("K1")
                        .defaultMeasure("K0"))
                .build(), store -> store.fact("Sales").at("A", "a1").at("B", "b1").value("K0", 1).add()
                        .fact("Sales").at("A", "a2").at("B", "b2").value("K1", 2).add())
                .cellsThrough(source -> trace[0] = LoadTrace.around(source))) {
            assertThatMdx(world.run("SELECT {[Measures].[K1]} ON 0,"
                    + " NonEmptyCrossJoin([A].[A].[L].Members, [B].[B].[L].Members) ON 1 FROM [Sales]")).rows()
                    .hasNames("a2 / b2");
            Assertions.assertThat(trace[0].fetches()).flatExtracting(f -> f.measures())
                    .isNotEmpty().noneMatch(m -> m.contains("K0"));
        }
    }
}
