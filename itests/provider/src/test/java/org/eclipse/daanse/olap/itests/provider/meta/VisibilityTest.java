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

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.HideMemberCondition;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Visibility is metadata: a hidden element says so, and is still there to be asked for.
 *
 * <pre>
 * Sales: Geo (All Geo) > Country DE, FR;  Bin hidden (All Bin) > Code;  Time: Year, hierarchy Fiscal hidden,
 *        level Month hidden;  Amount, Secret hidden, calculated Twice hidden
 * Ghost: hidden cube;  Units
 * </pre>
 */
class VisibilityTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .dimension("Bin", d -> d.hidden().hierarchy(h -> h.allMember("All Bin").level("Code")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year").level("Month", l -> l.hidden()))
                            .hierarchy("Fiscal", h -> h.hidden().allMember("All Fiscal").level("FYear")))
                    .measure("Amount").measure("Secret", m -> m.hidden())
                    .calculatedMember("Twice", "[Measures].[Amount] * 2", m -> m.hidden()))
            .cube("Ghost", c -> c.hidden().measure("Units"))
            .build();

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE").at("Bin", "a").at("Time", "2024", "Jan").atHierarchy("Time", "Fiscal", "F24")
                .value("Amount", 10).value("Secret", 1).add()
                .fact("Sales").at("Geo", "FR").at("Bin", "b").at("Time", "2024", "Feb").atHierarchy("Time", "Fiscal", "F24")
                .value("Amount", 20).add()
                .fact("Ghost").value("Units", 5).add());
    }

    private static Dimension dimension(Cube cube, String name) {
        return cube.getDimensions().stream().filter(d -> d.getName().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aHiddenCubeSaysSoAndIsStillQueryableByName() {
        try (World world = shop()) {
            assertThat(world.cube("Sales").isVisible()).isTrue();
            assertThat(world.cube("Ghost").isVisible()).isFalse();
            assertThatMdx(world.run("SELECT {[Measures].[Units]} ON 0 FROM [Ghost]")).cell(on("Measures", "Units")).hasValue(5);
        }
    }

    /** A visible virtual cube over hidden source cubes answers their measures with their values. */
    @Test
    void aVisibleVirtualCubeOverHiddenSourcesAnswersTheirMeasures() {
        CatalogDef catalog = Olap.catalog("Shop")
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .cube("Sales", c -> c.hidden().dimension("Geo").measure("Amount"))
                .cube("Stock", c -> c.hidden().dimension("Geo").measure("Units"))
                .virtualCube("Both", v -> v.cube("Sales").cube("Stock").dimension("Geo")
                        .measure("Sales", "Amount").measure("Stock", "Units"))
                .build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("Geo", "DE").value("Amount", 10).add()
                .fact("Stock").at("Geo", "DE").value("Units", 3).add())) {
            assertThat(world.cube("Sales").isVisible()).isFalse();
            assertThat(world.cube("Stock").isVisible()).isFalse();
            assertThat(world.cube("Both").isVisible()).isTrue();
            var result = assertThatMdx(world.run("SELECT {[Measures].[Amount], [Measures].[Units]} ON 0 FROM [Both]"));
            result.cell(on("Measures", "Amount")).hasValue(10);
            result.cell(on("Measures", "Units")).hasValue(3);
        }
    }

    @Test
    void aHiddenDimensionHierarchyOrLevelSaysSoAndStaysInItsList() {
        try (World world = shop()) {
            Cube sales = world.cube("Sales");
            assertThat(dimension(sales, "Bin").isVisible()).isFalse();
            assertThat(dimension(sales, "Geo").isVisible()).isTrue();
            Dimension time = dimension(sales, "Time");
            assertThat(time.isVisible()).isTrue();
            Hierarchy fiscal = time.getHierarchies().stream().filter(h -> h.getName().equals("Fiscal")).findFirst().orElseThrow();
            Hierarchy calendar = time.getHierarchies().stream().filter(h -> h.getName().equals("Time")).findFirst().orElseThrow();
            assertThat(fiscal.isVisible()).isFalse();
            assertThat(calendar.isVisible()).isTrue();
            assertThat(calendar.getLevels()).extracting(level -> level.getName() + "=" + level.isVisible())
                    .contains("Year=true", "Month=false");
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [Time].[Fiscal].[F24]"))
                    .cell(on("Measures", "Amount")).hasValue(30);
        }
    }

    @Test
    void aHiddenMeasureSaysSoInItsPropertyIsInNoListAndAnswersWhenNamed() {
        try (World world = shop()) {
            Member secret = world.member("Sales", "[Measures].[Secret]");
            assertThat(secret.isVisible()).isFalse();
            // the property is the internal $visible
            assertThat(secret.getPropertyValue(StandardProperty.VISIBLE.getName())).isEqualTo(false);
            assertThat(world.member("Sales", "[Measures].[Amount]").isVisible()).isTrue();
            assertThat(world.member("Sales", "[Measures].[Twice]").isVisible()).isFalse();
            // a hidden measure is in no member list, as Analysis Services lists them; named, it answers
            var all = world.run("SELECT [Measures].Members ON 0 FROM [Sales]");
            assertThat(all.view().orElseThrow().axis(0).orElseThrow().uniqueNames())
                    .as("no implicit fact count, no hidden measure").containsExactly("[Measures].[Amount]");
            assertThatMdx(world.run("SELECT {[Measures].[Secret]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Secret")).hasValue(1);
        }
    }

    @ParameterizedTest
    @CsvSource(value = { "NULL;NEVER", "'';NEVER", "'  ';NEVER", "IF_BLANK_NAME;IF_BLANK_NAME", "IfBlankName;IF_BLANK_NAME",
            "ifblankname;IF_BLANK_NAME", "IfParentsName;IF_PARENTS_NAME", "Never;NEVER" }, delimiter = ';', nullValues = "NULL")
    void aHideRuleIsReadInEitherSpelling(String text, HideMemberCondition expected) {
        assertThat(HideMemberCondition.fromValue(text)).isEqualTo(expected);
    }

    @Test
    void anUnknownHideRuleIsRefusedByName() {
        assertThatThrownBy(() -> HideMemberCondition.fromValue("Sometimes")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown HideMemberCondition: Sometimes");
    }
}
