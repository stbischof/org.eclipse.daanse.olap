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

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Elements of a catalog: their names, captions and identities.
 *
 * <pre>
 * Sales: Geo (All Geo, All level "(Everything)") > Country > City
 *   DE: Springfield 1, Köln 2, Москва 4;  US: Springfield 8, "a]b" 16, " spaced " 32
 *   Amount; calculated Twice "Doppelt"
 * </pre>
 */
class ElementsTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop").cube("Sales", c -> c
            .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").allLevel("(Everything)").level("Country").level("City")))
            .measure("Amount")
            .calculatedMember("Twice", "[Measures].[Amount] * 2", m -> m.caption("Doppelt")))
            .build();

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Springfield").value("Amount", 1).add()
                .fact("Sales").at("Geo", "DE", "Köln").value("Amount", 2).add()
                .fact("Sales").at("Geo", "DE", "Москва").value("Amount", 4).add()
                .fact("Sales").at("Geo", "US", "Springfield").value("Amount", 8).add()
                .fact("Sales").at("Geo", "US", "a]b").value("Amount", 16).add()
                .fact("Sales").at("Geo", "US", " spaced ").value("Amount", 32).add());
    }

    @Test
    void theAllLevelAndACalculatedMemberCarryTheirOwnNames() {
        try (World world = shop()) {
            var result = world.run("WITH MEMBER [Measures].[L] AS '[Geo].[Geo].Levels(0).Name' "
                    + "MEMBER [Measures].[C] AS '[Measures].[Twice].Caption' SELECT {[Measures].[L], [Measures].[C]} ON 0 FROM [Sales]");
            assertThatMdx(result).cell(on("Measures", "L")).hasValue("(Everything)");
            assertThatMdx(result).cell(on("Measures", "C")).hasValue("Doppelt");
        }
    }

    /**
     * The All member shows the caption the catalog gives it; a member shows the caption its source gives it,
     * and the members still follow their keys, not their captions.
     */
    @Test
    void theAllMemberAndAMemberShowTheCaptionsTheyAreGivenAndKeepTheOrderOfTheirKeys() {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo", "Everywhere").level("Country")))
                .measure("Amount")).build();
        try (World world = World.of(catalog, store -> {
            store.members("Geo").addPath(MemberSpec.of("A", "A").caption("Zulu"))
                    .addPath(MemberSpec.of("B", "B").caption("Alpha"));
            store.fact("Sales").at("Geo", "A").value("Amount", 1).add();
        })) {
            assertThat(world.member("[Geo].[Geo].[All Geo]").getCaption()).isEqualTo("Everywhere");
            assertThat(world.member("[Geo].[Geo].[A]").getCaption()).isEqualTo("Zulu");
            var rows = world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]");
            assertThat(rows.view().orElseThrow().axis(1).orElseThrow().uniqueNames())
                    .containsExactly("[Geo].[Geo].[A]", "[Geo].[Geo].[B]");
        }
    }

    /**
     * The formatter of a level gives the caption of its members; a level without one gives the name. The
     * order behind it (caption value, then name, then key) is MemberBase's.
     */
    @Test
    void theFormatterOfALevelGivesTheCaptionAndWithoutOneTheNameDoes() {
        CatalogDef catalog = Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.level("Country")
                        .level("City", l -> l.memberFormatter(name -> "City of " + name))))
                .measure("Amount")).build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 1).add())) {
            var result = world.run("WITH MEMBER [Measures].[City] AS '[Geo].[Geo].[DE].[Jena].Caption' "
                    + "MEMBER [Measures].[Country] AS '[Geo].[Geo].[DE].Caption' "
                    + "SELECT {[Measures].[City], [Measures].[Country]} ON 0 FROM [Sales]");
            assertThatMdx(result).cell(on("Measures", "City")).hasValue("City of Jena");
            assertThatMdx(result).cell(on("Measures", "Country")).hasValue("DE");
        }
    }

    @Test
    void theSameNameUnderTwoParentsIsTwoMembers() {
        try (World world = shop()) {
            Member de = world.member("[Geo].[Geo].[DE].[Springfield]");
            Member us = world.member("[Geo].[Geo].[US].[Springfield]");
            assertThat(de).isNotEqualTo(us);
            assertThat(de.getUniqueName()).isNotEqualTo(us.getUniqueName());
            var result = world.run("WITH MEMBER [Measures].[N] AS 'Count([Geo].[Geo].[City].Members)' "
                    + "SELECT {[Measures].[Amount], [Measures].[N]} ON 0, {[Geo].[Geo].[DE].[Springfield], [Geo].[Geo].[US].[springfield]} ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Geo", "[Geo].[Geo].[DE].[Springfield]"), on("Measures", "Amount")).hasValue(1);
            assertThatMdx(result).cell(on("Geo", "[Geo].[Geo].[US].[Springfield]"), on("Measures", "Amount")).hasValue(8);
            assertThatMdx(result).cell(on("Geo", "[Geo].[Geo].[US].[Springfield]"), on("Measures", "N")).hasValue(6);
        }
    }

    @Test
    void aMemberAndItsLevelShareTheHierarchyNamedDimensionDotHierarchy() {
        try (World world = shop()) {
            Member city = world.member("[Geo].[Geo].[DE].[Köln]");
            assertThat(city.getHierarchy()).isSameAs(city.getLevel().getHierarchy());
            assertThat(city.getHierarchy().getUniqueName()).isEqualTo("[Geo].[Geo]");
            assertThat(world.member("[Measures].[Amount]").getHierarchy().getUniqueName()).isEqualTo("[Measures]");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "Köln", "Москва", "a]b", " spaced " })
    void aNameKeepsEveryCharacterAndItsUniqueNameDoublesTheClosingBracket(String name) {
        try (World world = shop()) {
            String escaped = name.replace("]", "]]");
            String uniqueName = "[Geo].[Geo].[" + (name.equals("Köln") || name.equals("Москва") ? "DE" : "US") + "].[" + escaped + "]";
            Member member = world.member(uniqueName);
            assertThat(member.getName()).isEqualTo(name);
            assertThat(member.getUniqueName()).isEqualTo(uniqueName);
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]")).cell(on("Measures", "Amount")).hasValue(63);
        }
    }

    @Test
    void theSameDimensionOverTwoConnectionsIsEqualAndHashesAlike() {
        try (World world = shop()) {
            Connection one = world.connection();
            Connection two = world.connection();
            Dimension a = geoOf(one);
            Dimension b = geoOf(two);
            assertThat(a).isEqualTo(b);
            assertThat(a.hashCode()).isEqualTo(b.hashCode());
            Dimension measures = cubeOf(one).getDimensions().stream().filter(d -> d.getName().equals("Measures")).findFirst().orElseThrow();
            assertThat(a).isNotEqualTo(measures);
        }
    }

    private static Cube cubeOf(Connection connection) {
        return connection.getCatalogReader().getCubes().stream().filter(c -> c.getName().equals("Sales")).findFirst().orElseThrow();
    }

    private static Dimension geoOf(Connection connection) {
        return cubeOf(connection).getDimensions().stream().filter(d -> d.getName().equals("Geo")).findFirst().orElseThrow();
    }

    @ParameterizedTest
    @EnumSource(DimensionType.class)
    void aDimensionTypeIsReadBackFromItsValue(DimensionType type) {
        assertThat(DimensionType.fromValue(type.getValue())).isSameAs(type);
    }

    @ParameterizedTest
    @EnumSource(LevelType.class)
    void aLevelTypeIsReadBackFromItsValue(LevelType type) {
        assertThat(LevelType.fromValue(type.getValue())).isSameAs(type);
    }


    /** A dimension the role hides is found by no lookup under that role, the cube's own name lookup included. */
    @Test
    void aDimensionTheRoleHidesIsFoundByNoLookup() {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.level("City")))
                .dimension("Secret", d -> d.hierarchy(h -> h.level("Code")))
                .measure("Amount"))
                .role("Narrow", r -> r.catalog(Access.Catalog.CUSTOM)
                        .cube("Sales", Access.Cube.CUSTOM, g -> g
                                // under a CUSTOM cube a dimension without a grant of its own is hidden
                                .hierarchy("[Geo].[Geo]", Access.Hierarchy.ALL)
                                .hierarchy("[Measures]", Access.Hierarchy.ALL)))
                .build(), store -> store
                        .fact("Sales").at("Geo", "Jena").at("Secret", "x").value("Amount", 1).add())) {
            var reader = world.connection("Narrow").getCatalogReader();
            var cube = world.cube("Sales");
            var secret = Util.parseIdentifier("[Secret]").get(0);
            var geo = Util.parseIdentifier("[Geo]").get(0);

            assertThat(reader.getCubeDimensions(cube)).extracting(d -> d.getName()).doesNotContain("Secret");
            assertThat(cube.lookupChild(reader, secret, MatchType.EXACT)).isNull();
            assertThat(reader.getElementChild(cube, secret)).isNull();
            assertThat(cube.lookupChild(reader, geo, MatchType.EXACT)).isNotNull();
        }
    }

    @Test
    void anUnknownDimensionTypeIsRefusedByName() {
        assertThatThrownBy(() -> DimensionType.fromValue("Shape")).hasMessage("Unknown DimensionType: Shape");
        assertThatThrownBy(() -> DimensionType.fromValue(null)).hasMessage("Unknown DimensionType: null");
    }
}
