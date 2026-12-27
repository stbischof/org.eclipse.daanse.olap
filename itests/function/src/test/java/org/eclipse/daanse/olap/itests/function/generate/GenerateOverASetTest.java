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
package org.eclipse.daanse.olap.itests.function.generate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/** Generate over a set: the set form (004) and the text form (005), checked over MDX. */
class GenerateOverASetTest {

    static World shop() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .measure("Amount")).build(), store -> {
                    store.members("Geo").addPath(MemberSpec.of("DE").caption("Germany"));
                    store.members("Geo").addPath(MemberSpec.of("FR").caption("France"));
                    store.members("Geo").addPath(MemberSpec.of("IT").caption("Italy"));
                    store.fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 10).add()
                            .fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 30).add()
                            .fact("Sales").at("Geo", "FR").at("Year", "2023").value("Amount", 25).add()
                            .fact("Sales").at("Geo", "IT").at("Year", "2024").value("Amount", 5).add();
                });
    }

    private static List<String> rows(World world, String set) {
        var result = world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]");
        return result.view().orElseThrow(() -> new AssertionError(result.failure().orElse(null))).axis(1).orElseThrow()
                .uniqueNames();
    }

    private static Object text(World world, String formula) {
        var result = world.run("WITH MEMBER [Measures].[X] AS '" + formula.replace("'", "''")
                + "' SELECT {[Measures].[X]} ON 0 FROM [Sales]");
        return result.view().orElseThrow(() -> new AssertionError(result.failure().orElse(null)))
                .cell(Coord.of(0)).orElseThrow().value();
    }

    static final String DE = "[Geo].[Geo].[DE]", FR = "[Geo].[Geo].[FR]", IT = "[Geo].[Geo].[IT]";

    @Test
    void thePartsFollowTheOrderOfTheFirstSetAndARepeatFallsAwayWithoutAll() {
        try (World world = shop()) {
            assertThat(rows(world, "Generate({" + DE + ", " + FR + "}, {[Geo].[Geo].CurrentMember, " + IT + "})"))
                    .containsExactly(DE, IT, FR);
            assertThat(rows(world, "Generate({" + DE + ", " + FR + "}, {[Geo].[Geo].CurrentMember, " + IT + "}, ALL)"))
                    .containsExactly(DE, IT, FR, IT);
        }
    }

    @Test
    void aRepeatedTupleFallsAwayToo() {
        try (World world = shop()) {
            assertThat(rows(world, "Generate({" + DE + ", " + FR + "}, {(" + IT + ", [Year].[Year].[2024])})"))
                    .containsExactly(IT + " / [Year].[Year].[2024]");
        }
    }

    @Test
    void aMeasureInTheSecondSetIsWorkedOutForEachElement() {
        try (World world = shop()) {
            // the best year differs per country: 2024 for DE, 2023 for FR
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, Generate({" + DE + ", " + FR + "},"
                    + " CrossJoin({[Geo].[Geo].CurrentMember}, TopCount([Year].[Year].[Year].Members, 1, [Measures].[Amount])))"
                    + " ON 1 FROM [Sales]");
            var rows = result.view().orElseThrow().axis(1).orElseThrow();
            assertThat(rows.size()).isEqualTo(2);
            assertThat(rows.toString()).contains("2024").contains("2023");
        }
    }

    @Test
    void aSingleMemberStandsForASetOfOne() {
        try (World world = shop()) {
            assertThat(rows(world, "Generate(" + DE + ", {[Geo].[Geo].CurrentMember})")).containsExactly(DE);
        }
    }

    /**
     * After Generate walked its set, the context of the caller is the one before: the row's own member, not the
     * last element walked.
     */
    @Test
    void afterTheWalkTheContextOfTheCallerIsTheOneBefore() {
        try (World world = shop()) {
            var run = world.run("WITH MEMBER [Measures].[After] AS"
                    + " 'Generate({" + DE + ", " + FR + ", " + IT + "}, [Geo].[Geo].CurrentMember.Name)"
                    + " || \"/\" || [Geo].[Geo].CurrentMember.Name'"
                    + " MEMBER [Measures].[SetAfter] AS"
                    + " 'IIf(Count(Generate({" + DE + ", " + FR + ", " + IT + "}, {[Geo].[Geo].CurrentMember})) = 3,"
                    + " [Geo].[Geo].CurrentMember.Name, \"wrong count\")'"
                    + " SELECT {[Measures].[After], [Measures].[SetAfter]} ON 0, {" + FR + "} ON 1 FROM [Sales]");
            var view = run.view().orElseThrow(() -> new AssertionError(run.failure().orElse(null)));
            assertThat(view.cell(Coord.of(0, 0)).orElseThrow().value())
                    .isEqualTo("DEFRIT/FR");
            assertThat(view.cell(Coord.of(1, 0)).orElseThrow().value())
                    .isEqualTo("FR");
        }
    }

    @Test
    void theTextsOfTheElementsAreJoinedWithoutOrWithASeparator() {
        try (World world = shop()) {
            assertThat(text(world, "Generate({" + DE + ", " + FR + "}, [Geo].[Geo].CurrentMember.Name)")).isEqualTo("DEFR");
            assertThat(text(world, "Generate({" + DE + ", " + FR + "}, [Geo].[Geo].CurrentMember.Name, \", \")"))
                    .isEqualTo("DE, FR");
        }
    }

    @Test
    void theCaptionIsJoinedAsText() {
        try (World world = shop()) {
            assertThat(text(world, "Generate({" + DE + ", " + IT + "}, [Geo].[Geo].CurrentMember.Caption, \"/\")"))
                    .isEqualTo("Germany/Italy");
        }
    }

    @Test
    void anEmptyTextAddsNothing() {
        try (World world = shop()) {
            assertThat(text(world, "Generate({" + DE + ", " + FR + "}, IIf([Geo].[Geo].CurrentMember IS " + DE
                    + ", \"\", [Geo].[Geo].CurrentMember.Name))")).isEqualTo("FR");
        }
    }
}
