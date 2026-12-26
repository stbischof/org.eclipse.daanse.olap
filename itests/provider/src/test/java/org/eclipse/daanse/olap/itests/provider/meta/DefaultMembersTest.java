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
package org.eclipse.daanse.olap.itests.provider.meta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.function.UnaryOperator;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.HierarchyBuilder;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.result.MemberRef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Which member a hierarchy stands on when a query does not name it, and which measure a cell is read at.
 *
 * <pre>
 * Sales: Geo (All Geo) > Country DE, FR;  Amount, Units
 *   DE: Amount 10, Units 1;  FR: Amount 20, Units 2
 * </pre>
 */
class DefaultMembersTest {

    private static World world(UnaryOperator<HierarchyBuilder> geo, String defaultMeasure) {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> {
            c.dimension("Geo", d -> d.hierarchy(h -> geo.apply(h.allMember("All Geo")).level("Country")))
                    .measure("Amount").measure("Units");
            if (defaultMeasure != null) {
                c.defaultMeasure(defaultMeasure);
            }
        }).build();
        return World.of(catalog, store -> store
                .fact("Sales").at("Geo", "DE").value("Amount", 10).value("Units", 1).add()
                .fact("Sales").at("Geo", "FR").value("Amount", 20).value("Units", 2).add());
    }

    // ---- 001 a named default member -----------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({ "[Geo].[Geo].[All Geo].[FR]", "[Geo].[Geo].[FR]" })
    void aNamedDefaultMemberStandsWhereTheQueryDoesNotNameTheHierarchy(String path) {
        try (World world = world(h -> h.defaultMember(path), null)) {
            var axis = world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo]} ON 1 FROM [Sales]");
            assertThat(axis.view().orElseThrow().axis(1).orElseThrow().uniqueNames()).containsExactly("[Geo].[Geo].[FR]");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]")).cell(on("Measures", "Amount")).hasValue(20);
        }
    }

    // ---- 002 a default member that is not there ------------------------------------------------------

    @Test
    void aDefaultMemberThatIsNotThereFailsTheStartNamingPathHierarchyAndCube() {
        assertThatThrownBy(() -> {
            try (World world = world(h -> h.defaultMember("[Geo].[Geo].[XX]"), null)) {
                world.run("SELECT FROM [Sales]");
            }
        }).hasMessageContaining("[Geo].[Geo].[XX]").hasMessageContaining("Sales");
    }

    /** A path whose second part is no hierarchy of the dimension names no member either: the start fails the same way. */
    @Test
    void aDefaultMemberUnderANameThatIsNoHierarchyFailsTheStartToo() {
        assertThatThrownBy(() -> {
            try (World world = world(h -> h.defaultMember("[Geo].[Non].[Existent]"), null)) {
                world.run("SELECT FROM [Sales]");
            }
        }).hasMessageContaining("[Geo].[Non].[Existent]").hasMessageContaining("Sales");
    }

    // ---- 003 / 004 hierarchies without an All member ------------------------------------------------

    @Test
    void withoutAnAllMemberTheFirstTopMemberIsTheDefault() {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.noAllMember().level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.noAllMember().level("Year")))
                .measure("Amount")).build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("Geo", "DE").at("Year", "2023").value("Amount", 1).add()
                .fact("Sales").at("Geo", "DE").at("Year", "2024").value("Amount", 2).add()
                .fact("Sales").at("Geo", "FR").at("Year", "2023").value("Amount", 4).add())) {
            assertThatMdx(world.run("SELECT FROM [Sales]")).cell(new MemberRef[0]).hasValue(1);
            var byYear = world.run("SELECT {[Measures].[Amount]} ON 0, [Year].[Year].[Year].Members ON 1 FROM [Sales]");
            assertThatMdx(byYear).cell(on("Year", "2024"), on("Measures", "Amount")).hasValue(2);
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Geo].[Geo].[FR]"))
                    .cell(on("Measures", "Amount")).hasValue(4);
            assertThatMdx(world.run("WITH MEMBER [Measures].[Who] AS '[Geo].[Geo].CurrentMember.UniqueName' "
                    + "SELECT {[Measures].[Who]} ON 0 FROM [Sales]")).cell(on("Measures", "Who")).hasValue("[Geo].[Geo].[DE]");
        }
    }

    // ---- 005 the default measure -------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({ "Units", "units" })
    void theDefaultMeasureIsReadWhereNoMeasureIsNamed(String name) {
        try (World world = world(UnaryOperator.identity(), name)) {
            assertThatMdx(world.run("SELECT FROM [Sales]")).cell(new MemberRef[0]).hasValue(3);
            assertThatMdx(world.run("SELECT NON EMPTY [Geo].[Geo].[Country].Members ON 0 FROM [Sales]"))
                    .cell(on("Geo", "FR")).hasValue(2);
        }
    }

    // ---- 007 a cube without a stored measure ----------------------------------------------------

    @Test
    void aCubeWithoutAStoredMeasureFailsTheStart() {
        // the description is refused when it is built, before any world starts
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .calculatedMember("One", "1")).build()).hasMessageContaining("cube Sales").hasMessageContaining("no measure");
    }

    // ---- 008 the default member under a role ------------------------------------------------

    /**
     * Kind without an All member, roots A 10, B 60, C 5; the first root A is the default. A role that sees A
     * keeps it; a role that hides it and sees B and C stands at the aggregate of the two, worked out as the
     * rollup policy says -- PARTIAL and FULL the sum of what it sees, HIDDEN nothing. The relational art
     * forms the same stand-in.
     */
    static World kinds() {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Kind", d -> d.hierarchy(h -> h.noAllMember().level("Kind"))).measure("Amount"))
                .role("SeesA", r -> grant(r, Access.Rollup.PARTIAL, "A", "B"))
                .role("Partial", r -> grant(r, Access.Rollup.PARTIAL, "B", "C"))
                .role("Full", r -> grant(r, Access.Rollup.FULL, "B", "C"))
                .role("Hidden", r -> grant(r, Access.Rollup.HIDDEN, "B", "C"))
                .role("OnlyC", r -> grant(r, Access.Rollup.PARTIAL, "C"))
                .build();
        return World.of(catalog, store -> store
                .fact("Sales").at("Kind", "A").value("Amount", 10).add()
                .fact("Sales").at("Kind", "B").value("Amount", 60).add()
                .fact("Sales").at("Kind", "C").value("Amount", 5).add());
    }

    private static void grant(RoleBuilder role, Access.Rollup rollup, String... kinds) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Kind]", Access.Hierarchy.CUSTOM, h -> {
            h.rollup(rollup);
            for (String kind : kinds) {
                h.member("[Kind].[" + kind + "]", Access.Member.ALL);
            }
        }));
    }

    @ParameterizedTest
    @CsvSource({ "SeesA, 10", "Partial, 65", "Full, 65", "OnlyC, 5" })
    void underARoleTheDefaultIsWhatTheRoleSeesOfIt(String role, int amount) {
        try (World world = kinds()) {
            assertThatMdx(world.run("SELECT FROM [Sales]", role)).cell(new MemberRef[0])
                    .hasValue(amount);
        }
    }

    @Test
    void hiddenRollupLeavesTheAggregateOfSeveralRootsEmpty() {
        try (World world = kinds()) {
            assertThatMdx(world.run("SELECT FROM [Sales]", "Hidden")).cell(new MemberRef[0])
                    .isEmpty();
        }
    }
}
