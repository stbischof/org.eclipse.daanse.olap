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
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A hierarchy that stands in the slicer with more than one member has no current member.
 *
 * <pre>
 * Part            Amount
 * └─ All Part       12
 *    ├─ a            3
 *    ├─ b            4
 *    └─ c            5
 * </pre>
 */
class CurrentMemberUnderASetSlicerTest {

    private static final String TWO_PARTS = "{[Part].[Part].[a], [Part].[Part].[b]}";
    private static final String WHICH = "MEMBER [Measures].[Which] AS '[Part].[Part].CurrentMember.Name'";
    private static final String HERE = "MEMBER [Measures].[Here] AS"
            + " '([Part].[Part].CurrentMember, [Measures].[Amount])'";

    private static CatalogDef catalog() {
        return Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Part", d -> d.hierarchy(h -> h.level("Leaf")))
                .measure("Amount")).build();
    }

    private static World shop() {
        return World.of(catalog(), store -> store
                .fact("Sales").at("Part", "a").value("Amount", 3).add()
                .fact("Sales").at("Part", "b").value("Amount", 4).add()
                .fact("Sales").at("Part", "c").value("Amount", 5).add());
    }

    private static QueryOutcome askedFor(World world, String definition, String measure, String slicer) {
        return world.run("WITH " + definition + " SELECT {[Measures].[" + measure + "]} ON 0 FROM [Sales]"
                + " WHERE " + slicer);
    }

    @Nested
    class WhenTheCheckIsOn {

        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(shop());

        @Test
        void oneMemberInTheSlicerStillHasACurrentMember(World world) {
            assertThatMdx(askedFor(world, WHICH, "Which", "{[Part].[Part].[a]}")).succeeded()
                    .cell(on("Measures", "Which")).hasText("a");
        }

        /** The cell that asks is an error naming the hierarchy, the query is answered (as in Analysis Services). */
        @Test
        void aSetInTheSlicerMakesTheCellAnErrorWithTheNameOfTheHierarchy(World world) {
            assertThatMdx(askedFor(world, WHICH, "Which", TWO_PARTS)).succeeded()
                    .cell(on("Measures", "Which")).hasErrorContaining("[Part].[Part]");
        }

        @Test
        void theSameHoldsWhereTheCurrentMemberSitsInsideATuple(World world) {
            assertThatMdx(askedFor(world, HERE, "Here", TWO_PARTS)).succeeded()
                    .cell(on("Measures", "Here")).hasErrorContaining("[Part].[Part]");
        }

        @Test
        void theSumItselfIsUntouchedByTheCheck(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE " + TWO_PARTS))
                    .succeeded().cell(on("Measures", "Amount")).hasValue(7);
        }
    }

    /**
     * A calculated slicer member that aggregates a set stands for the set: SSAS refuses CurrentMember under it as under
     * the set itself, with the expression cache or without, as an error in the cell that asks.
     */
    private static final String AGGREGATE = "MEMBER [Part].[Part].[Both] AS 'Aggregate(" + TWO_PARTS + ")'"
            + " MEMBER [Measures].[Rank] AS 'Rank([Part].[Part].CurrentMember, {[Part].[Part].[a]})'";

    @Nested
    class UnderAnAggregateMemberWithTheExpressionCache {
        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(shop().config("enableExpCache", true));

        @Test
        void theCurrentMemberIsRefused(World world) {
            assertThatMdx(askedFor(world, AGGREGATE, "Rank", "([Part].[Part].[Both])")).succeeded()
                    .cell(on("Measures", "Rank")).hasErrorContaining("contains a set").hasErrorContaining("[Part].[Part]");
        }
    }

    @Nested
    class UnderAnAggregateMemberWithoutTheExpressionCache {
        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(shop().config("enableExpCache", false));

        @Test
        void theCurrentMemberIsRefused(World world) {
            assertThatMdx(askedFor(world, AGGREGATE, "Rank", "([Part].[Part].[Both])")).succeeded()
                    .cell(on("Measures", "Rank")).hasErrorContaining("contains a set").hasErrorContaining("[Part].[Part]");
        }

        /** {@code {a : b}} is a literal of one element, but the element is a range: it stands for a set. */
        @Test
        void aRangeInTheAggregateStandsForASetToo(World world) {
            String range = "MEMBER [Part].[Part].[Both] AS 'Aggregate({[Part].[Part].[a] : [Part].[Part].[b]})'"
                    + " MEMBER [Measures].[Rank] AS 'Rank([Part].[Part].CurrentMember, {[Part].[Part].[a]})'";
            assertThatMdx(askedFor(world, range, "Rank", "([Part].[Part].[Both])")).succeeded()
                    .cell(on("Measures", "Rank")).hasErrorContaining("[Part].[Part]");
        }
    }

    @Nested
    class WhenTheCheckIsSwitchedOff {

        @RegisterExtension
        static OlapExtension olap = OlapExtension
                .of(shop().config("currentMemberWithCompoundSlicerAlert", "OFF"));

        @Test
        void theCurrentMemberIsThePlaceholderWhoseNameIsEmptyLikeTheNullMembers(World world) {
            assertThatMdx(askedFor(world, WHICH, "Which", TWO_PARTS)).succeeded()
                    .cell(on("Measures", "Which")).isEmpty();
        }

        @Test
        void aTupleAroundThePlaceholderHasNoValue(World world) {
            assertThatMdx(askedFor(world, HERE, "Here", TWO_PARTS)).succeeded()
                    .cell(on("Measures", "Here")).isEmpty();
        }
    }
}
