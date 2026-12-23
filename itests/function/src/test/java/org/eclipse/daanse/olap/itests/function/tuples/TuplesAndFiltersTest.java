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
package org.eclipse.daanse.olap.itests.function.tuples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.calc.base.type.tuplebase.MemberArrayValueCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.MemberValueCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleValueCalc;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Tuples as values and Filter over members.
 *
 * <pre>
 * Geo (All Geo) > Country DE, FR, IT;  Year (All Year) > 2023, 2024
 *   DE/2023 10, DE/2024 30, FR/2023 25, IT/2024 5
 * </pre>
 */
class TuplesAndFiltersTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 30).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2023").value("Amount", 25).add()
                        .fact("Sales").at("Geo", "IT").at("Year", "2024").value("Amount", 5).add());
    }

    private static Object value(World world, String formula) {
        var result = world.run("WITH MEMBER [Measures].[X] AS '" + formula.replace("'", "''") + "' SELECT {[Measures].[X]} ON 0 FROM [Sales]");
        return result.view().orElseThrow(() -> new AssertionError(result.failure().orElse(null))).cell(
                Coord.of(0)).orElseThrow().value();
    }

    private static List<String> rows(World world, String set) {
        var result = world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]");
        return result.view().orElseThrow(() -> new AssertionError(result.failure().orElse(null))).axis(1).orElseThrow().uniqueNames();
    }

    @Test
    void aTupleAsANumberReadsTheCellAtItsCoordinates() {
        try (World world = world()) {
            assertThat(((Number) value(world, "([Geo].[Geo].[DE], [Year].[Year].[2024], [Measures].[Amount])")).doubleValue()).isEqualTo(30.0);
            // no tuple object is built and then read: the value is read straight from the array of members
            world.compile("([Geo].[Geo].[DE], [Year].[Year].[2024], [Measures].[Amount])")
                    .isCalc(MemberArrayValueCalc.class);
        }
    }

    @Test
    void aHierarchyInATupleStandsForItsDefaultMember() {
        try (World world = world()) {
            assertThat(((Number) value(world, "([Geo].[Geo].[DE], [Year].[Year], [Measures].[Amount])")).doubleValue()).isEqualTo(40.0);
        }
    }

    @Test
    void aTupleWithANullMemberIsTheNullTuple() {
        try (World world = world()) {
            assertThat(value(world, "([Geo].[Geo].[All Geo].Parent, [Measures].[Amount])")).isNull();
            // the tuple of the member before the first one: the previous member is null, so is the value
            assertThat(value(world, "([Geo].[Geo].[Country].Members.Item(0).PrevMember, [Measures].[Amount])")).isNull();
            assertThat(value(world, "([Geo].[Geo].[Country].Members.Item(0).PrevMember, [Year].[Year].[2023], [Measures].[Amount])"))
                    .isNull();
        }
    }

    /**
     * A hierarchy in a tuple is its default member also without an All member (the first member then); two
     * hierarchies of one dimension may stand side by side; two parts of the same hierarchy and a number in the
     * tuple are refused, naming the hierarchy and the signature.
     */
    @Test
    void aHierarchyWithoutAllStandsForItsFirstMemberAndTheTupleRulesHold() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Time", d -> d.hierarchy("Calendar", h -> h.noAllMember().level("Year"))
                        .hierarchy("Fiscal", h -> h.allMember("All Fiscal").level("FYear")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").atHierarchy("Time", "Calendar", "2023")
                        .atHierarchy("Time", "Fiscal", "F23").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "DE").atHierarchy("Time", "Calendar", "2024")
                        .atHierarchy("Time", "Fiscal", "F24").value("Amount", 30).add())) {
            assertThat(((Number) value(world, "([Geo].[Geo].[DE], [Time].[Calendar], [Measures].[Amount])")).doubleValue())
                    .as("the hierarchy without All is its first member, 2023").isEqualTo(10.0);
            assertThat(((Number) value(world, "([Time].[Calendar].[2024], [Time].[Fiscal].[F24], [Measures].[Amount])"))
                    .doubleValue()).as("two hierarchies of one dimension").isEqualTo(30.0);
            assertThatMdx(world.run("WITH MEMBER [Measures].[X] AS '([Geo].[Geo].[DE], [Geo].[Geo].[DE])'"
                    + " SELECT {[Measures].[X]} ON 0 FROM [Sales]")).fails().withMessageContaining("[Geo].[Geo]");
            assertThatMdx(world.run("WITH MEMBER [Measures].[X] AS '([Geo].[Geo].[DE], 1)'"
                    + " SELECT {[Measures].[X]} ON 0 FROM [Sales]")).fails().withMessageContaining("signature");
        }
    }

    /** Each of the three value calcs answers an empty cell for a null member, read by the calc itself. */
    @Test
    void eachValueCalcAnswersAnEmptyCellForANullMember() {
        try (World world = world()) {
            var member = world.compile("[Geo].[Geo].[All Geo].Parent").isCalc(MemberValueCalc.class);
            assertThat(member.evaluate()).isNull();
            var members = world.compile("([Geo].[Geo].[All Geo].Parent, [Year].[Year].[2023])")
                    .isCalc(MemberArrayValueCalc.class);
            assertThat(members.evaluate()).isNull();
            var tuple = world.compile("CrossJoin([Geo].[Geo].[Country].Members, {[Year].[Year].[2023]}).Item(99)")
                    .isCalc(TupleValueCalc.class);
            assertThat(tuple.evaluate()).isNull();
        }
    }

    @Test
    void strToTupleReadsTheTupleOfItsText() {
        try (World world = world()) {
            assertThat(((Number) value(world, "StrToTuple(\"([Geo].[Geo].[FR], [Year].[Year].[2023])\", [Geo].[Geo], [Year].[Year])")).doubleValue()).isEqualTo(25.0);
        }
    }

    @Test
    void anAliasIsTheRunningSetInsideItsOwnExpression() {
        try (World world = world()) {
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members AS t, t.Current.Name <> \"FR\")"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[IT]");
        }
    }

    @Test
    void filterNarrowsByInNotInAndIs() {
        try (World world = world()) {
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, [Geo].[Geo].CurrentMember IN {[Geo].[Geo].[DE], [Geo].[Geo].[IT]})"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[IT]");
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, NOT ([Geo].[Geo].CurrentMember IS [Geo].[Geo].[DE]))"))
                    .containsExactly("[Geo].[Geo].[FR]", "[Geo].[Geo].[IT]");
        }
    }

    @Test
    void filterKeepsWhatPassesAThresholdNotIsEmptyOrANamePattern() {
        try (World world = world()) {
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, [Measures].[Amount] > 20)"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, Not IsEmpty(([Measures].[Amount], [Year].[Year].[2024])))"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[IT]");
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, [Geo].[Geo].CurrentMember.Name MATCHES \"[DF].*\")"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[FR]");
            // a number against a text: every number comes before every text, no error (as SSAS)
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, [Measures].[Amount] > \"abc\")")).isEmpty();
        }
    }

    @Test
    void aMemberAsAValueReadsTheDefaultMeasureThereAndLeavesTheContextAlone() {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[AtFR] AS '([Geo].[Geo].[FR])' MEMBER [Measures].[Here] AS '[Measures].[Amount]' "
                    + "SELECT {[Measures].[AtFR], [Measures].[Here]} ON 0, {[Geo].[Geo].[DE]} ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "AtFR")).hasValue(25);
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "Here")).hasValue(40);
        }
    }

    /** Two countries with a city of the same name; Bee is the caption of Brent. */
    private static World cities() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> {
                    store.members("Geo").addPath(MemberSpec.of("DE"),
                            MemberSpec.of("Mitte"));
                    store.members("Geo").addPath(MemberSpec.of("DE"),
                            MemberSpec.of("Brent").caption("Bee"));
                    store.members("Geo").addPath(MemberSpec.of("FR"),
                            MemberSpec.of("Mitte"));
                    store.fact("Sales").at("Geo", "DE", "Mitte").at("Year", "2023").value("Amount", 1).add();
                    store.fact("Sales").at("Geo", "DE", "Brent").at("Year", "2024").value("Amount", 2).add();
                    store.fact("Sales").at("Geo", "FR", "Mitte").at("Year", "2023").value("Amount", 4).add();
                });
    }

    /** An ancestor named in the condition takes its descendants with it; a same-named city elsewhere stays. */
    @Test
    void filterByAnAncestorAndAMemberOfTheSameNameUnderAnotherParent() {
        try (World world = cities()) {
            assertThat(rows(world, "Filter([Geo].[Geo].[City].Members,"
                    + " NOT (Ancestor([Geo].[Geo].CurrentMember, [Geo].[Geo].[Country]) IS [Geo].[Geo].[DE]))"))
                    .containsExactly("[Geo].[Geo].[FR].[Mitte]");
            assertThat(rows(world, "Filter([Geo].[Geo].[City].Members,"
                    + " NOT ([Geo].[Geo].CurrentMember IN {[Geo].[Geo].[DE].[Mitte]}))"))
                    .containsExactly("[Geo].[Geo].[DE].[Brent]", "[Geo].[Geo].[FR].[Mitte]");
        }
    }

    /** The condition applied to the finished cross join narrows its tuples. */
    @Test
    void filterOnTheFinishedCrossJoin() {
        try (World world = world()) {
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, Filter(CrossJoin([Geo].[Geo].[Country].Members,"
                    + " [Year].[Year].[Year].Members), [Geo].[Geo].CurrentMember IS [Geo].[Geo].[DE]) ON 1 FROM [Sales]");
            assertThat(result.view().orElseThrow().axis(1).orElseThrow().size()).isEqualTo(2);
        }
    }

    /** A caption pattern selects by the caption, not by the name. */
    @Test
    void filterByACaptionPattern() {
        try (World world = cities()) {
            assertThat(rows(world, "Filter([Geo].[Geo].[City].Members, [Geo].[Geo].CurrentMember.Caption MATCHES \"B.e\")"))
                    .containsExactly("[Geo].[Geo].[DE].[Brent]");
            assertThat(rows(world, "Filter([Geo].[Geo].[City].Members, [Geo].[Geo].CurrentMember.Caption NOT MATCHES \"B.*\")"))
                    .containsExactly("[Geo].[Geo].[DE].[Mitte]", "[Geo].[Geo].[FR].[Mitte]");
        }
    }

    /** Two conditions joined with AND narrow by both. */
    @Test
    void twoConditionsJoinedWithAnd() {
        try (World world = world()) {
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, NOT ([Geo].[Geo].CurrentMember IS [Geo].[Geo].[DE])"
                    + " AND NOT ([Geo].[Geo].CurrentMember IN {[Geo].[Geo].[IT]}))"))
                    .containsExactly("[Geo].[Geo].[FR]");
        }
    }

    /** A name pattern finds members without any fact as well. */
    @Test
    void aNamePatternFindsMembersWithoutFacts() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .measure("Amount")).build(), store -> {
                    store.fact("Sales").at("Geo", "DE").value("Amount", 1).add();
                    store.members("Geo").addPath(MemberSpec.of("DK"));
                })) {
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, [Geo].[Geo].CurrentMember.Name MATCHES \"D.\")"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[DK]");
        }
    }

    /** An empty measure compares as 0: Not(a - b < k) with a and b empty removes the member. */
    @Test
    void anEmptyMeasureComparesAsZero() {
        try (World world = world()) {
            // IT has no fact in 2023: both sides are empty, the difference is 0, and 0 < 1 holds
            assertThat(rows(world, "Filter([Geo].[Geo].[Country].Members, NOT (([Measures].[Amount], [Year].[Year].[2023])"
                    + " - ([Measures].[Amount], [Year].[Year].[2023]) < 1))"))
                    .isEmpty();
        }
    }
}
