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
package org.eclipse.daanse.olap.itests.provider.ragged;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.findings.FindingException;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.HideMember;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A ragged hierarchy: members whose step the data does not take are hidden, by a blank name or by
 * repeating the parent's name, or a source places a member a level deeper.
 *
 * <pre>
 * Geo (All Geo) > Country > Region > City            Amount
 *   DE > North > Jena 10, Erfurt 5
 *   DE > ""    > Berlin 7        (blank region: hidden)
 *   VA > VA    > Rome 3          (region named like its country: hidden)
 *   US > "  "  > (no city, facts on the blank region) 4
 * </pre>
 */
class RaggedHierarchyTest {

    static final CatalogDef GEO = Olap.catalog("Geo")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").ragged()
                            .level("Country")
                            .level("Region", l -> l.hideMemberIf(HideMember.IF_BLANK_NAME))
                            .level("City", l -> l.hideMemberIf(HideMember.IF_BLANK_NAME))))
                    .dimension("Place", d -> d.hierarchy(h -> h.allMember("All Place").ragged()
                            .level("Country").level("Region", l -> l.hideMemberIf(HideMember.IF_PARENTS_NAME)).level("City")))
                    .measure("Amount"))
            .build();

    static World geo() {
        return World.of(GEO, store -> store
                .fact("Sales").at("Geo", "DE", "North", "Jena").at("Place", "DE", "North", "Jena").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "North", "Erfurt").at("Place", "DE", "North", "Erfurt").value("Amount", 5).add()
                .fact("Sales").at("Geo", "DE", "", "Berlin").at("Place", "DE", "DE", "Berlin").value("Amount", 7).add()
                .fact("Sales").at("Geo", "VA", "", "Rome").at("Place", "VA", "VA", "Rome").value("Amount", 3).add()
                .fact("Sales").at("Geo", "US", "  ", "").at("Place", "US", "US", "Boston").value("Amount", 4).add());
    }

    static List<String> rows(World world, String set) {
        return world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]").view().orElseThrow()
                .axis(1).orElseThrow().uniqueNames();
    }

    // ---- 001 the model ------------------------------------------------------------------------------------------

    @Test
    void raggedComesWithAHideRuleEachLevelCarriesAndNotWithParentChild() {
        try (World world = geo()) {
            Hierarchy geo = world.cube("Sales").getHierarchies().stream().filter(h -> h.getName().equals("Geo")).findFirst().orElseThrow();
            assertThat(geo.isRagged()).isTrue();
            assertThat(geo.getLevels().stream().map(l -> l.getHideMemberCondition().name()).toList()).containsExactly("NEVER", "NEVER", "IF_BLANK_NAME", "IF_BLANK_NAME");
        }
        assertThatThrownBy(() -> Olap.catalog("Bad").cube("Sales", c -> c.dimension("Org", d -> d.hierarchy(h -> h.parentChild().ragged().level("E")))
                .measure("Amount")).build()).isInstanceOf(FindingException.class).hasMessageContaining("Org");
    }

    // ---- 002 a member placed a level deeper ----------------------------------------------------------------------

    @Test
    void aMemberPlacedDeeperByTheSourceSitsOnThatLevelUnderItsParent() {
        CatalogDef catalog = Olap.catalog("Deep")
                .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("Region").level("City")))
                        .measure("Amount"))
                .build();
        try (World world = World.of(catalog, store -> {
            store.members("Geo").addPath(MemberSpec.of("VA"), MemberSpec.of("Rome").onLevel("City"));
            store.fact("Sales").at("Geo", "VA", "Rome").value("Amount", 3).add();
        })) {
            Member rome = world.member("[Geo].[Geo].[VA].[Rome]");
            assertThat(rome.getLevel().getName()).isEqualTo("City");
            assertThat(rome.getParentMember().getName()).isEqualTo("VA");
            assertThat(rome.getHierarchy().isRagged()).isTrue();
        }
        try (World world = World.of(catalog, store -> store.members("Geo").addPath(MemberSpec.of("VA"), MemberSpec.of("Rome").onLevel("Town")))) {
            MdxAssert.that(world, "SELECT [Geo].[Geo].[VA].Children ON 0 FROM [Sales]")
                    .fails().withMessageContaining("Rome").withMessageContaining("Town");
        }
    }

    // ---- 003 values under hidden members -----------------------------------------------------------------------

    @Test
    void everyVisibleAncestorHoldsTheFactsBelowItIncludingTheHiddenOnes() {
        try (World world = geo()) {
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].Members ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "Amount")).hasValue(22);
            assertThatMdx(result).cell(on("Geo", "Berlin"), on("Measures", "Amount")).hasValue(7);
            assertThatMdx(result).cell(on("Geo", "US"), on("Measures", "Amount")).hasValue(4);   // a parent turned leaf keeps the hidden child's facts
            assertThatMdx(result).cell(on("Geo", "All Geo"), on("Measures", "Amount")).hasValue(29);
        }
    }

    // ---- 004 Hierarchize -----------------------------------------------------------------------------------------

    @Test
    void hierarchizePutsAMemberUnderAHiddenAncestorRightBehindItsVisibleAncestor() {
        try (World world = geo()) {
            assertThat(rows(world, "Hierarchize({[Geo].[Geo].[DE].[Berlin], [Geo].[Geo].[US], [Geo].[Geo].[DE].[North].[Jena], [Geo].[Geo].[DE]})"))
                    .containsExactly("[Geo].[Geo].[DE]", "[Geo].[Geo].[DE].[North].[Jena]", "[Geo].[Geo].[DE].[Berlin]", "[Geo].[Geo].[US]");
        }
    }

    // ---- 005 names under hidden ancestors -------------------------------------------------------------------------

    @Test
    void aMemberUnderHiddenAncestorsIsNamedByItsVisibleOnesAndFoundAgainByThatName() {
        try (World world = geo()) {
            Member berlin = world.member("[Geo].[Geo].[DE].[Berlin]");
            assertThat(berlin.getUniqueName()).isEqualTo("[Geo].[Geo].[DE].[Berlin]");
            Member again = world.reader().getMemberByUniqueName(Util.parseIdentifier(berlin.getUniqueName()), true);
            assertThat(again).isEqualTo(berlin);
            assertThat(world.member("[Place].[Place].[VA].[Rome]").getUniqueName()).isEqualTo("[Place].[Place].[VA].[Rome]");
        }
    }

    // ---- 007 NON EMPTY over the hidden form and the plain form --------------------------------------------------

    @Test
    void nonEmptyCrossJoinGivesTheSameCitiesOverTheHiddenAndThePlainForm() {
        try (World world = geo()) {
            List<String> hidden = rows(world, "NON EMPTY [Geo].[Geo].[City].Members").stream().map(n -> n.substring(n.lastIndexOf('.') + 1)).toList();
            List<String> named = rows(world, "NON EMPTY [Place].[Place].[City].Members").stream().map(n -> n.substring(n.lastIndexOf('.') + 1)).toList();
            assertThat(hidden).containsExactly("[Jena]", "[Erfurt]", "[Berlin]", "[Rome]");
            assertThat(named).containsExactly("[Jena]", "[Erfurt]", "[Berlin]", "[Rome]", "[Boston]");
        }
    }

    /**
     * The blank city of the lowest level is hidden: NON EMPTY CrossJoin with a second hierarchy keeps the visible
     * cities with facts, and US, whose only fact sits at the hidden city, does not show.
     */
    @Test
    void nonEmptyCrossJoinKeepsTheVisibleCitiesWithFactsOnly() {
        try (World world = geo()) {
            assertThat(rows(world, "NON EMPTY CrossJoin([Geo].[Geo].[City].Members, [Place].[Place].[Country].Members)"))
                    .containsExactly("[Geo].[Geo].[DE].[North].[Jena] / [Place].[Place].[DE]",
                            "[Geo].[Geo].[DE].[North].[Erfurt] / [Place].[Place].[DE]",
                            "[Geo].[Geo].[DE].[Berlin] / [Place].[Place].[DE]",
                            "[Geo].[Geo].[VA].[Rome] / [Place].[Place].[VA]");
        }
    }

    // ---- 008 the hide rules ----------------------------------------------------------------------------------

    @Test
    void hiddenMembersAreInNoListTheirChildrenTakeTheirPlaceAndTheTotalStays() {
        try (World world = geo()) {
            assertThat(rows(world, "[Geo].[Geo].[Region].Members")).as("blank and blank-like names hidden").containsExactly("[Geo].[Geo].[DE].[North]");
            assertThat(rows(world, "[Geo].[Geo].[DE].Children")).containsExactly("[Geo].[Geo].[DE].[North]", "[Geo].[Geo].[DE].[Berlin]");
            assertThat(rows(world, "[Place].[Place].[Region].Members")).as("a region named like its country hidden").containsExactly("[Place].[Place].[DE].[North]");
            assertThat(rows(world, "[Place].[Place].[VA].Children")).containsExactly("[Place].[Place].[VA].[Rome]");
            Level city = world.member("[Geo].[Geo].[DE].[Berlin]").getLevel();
            assertThat(city.getName()).isEqualTo("City");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]")).cell(on("Measures", "Amount")).hasValue(29);
        }
    }
}
