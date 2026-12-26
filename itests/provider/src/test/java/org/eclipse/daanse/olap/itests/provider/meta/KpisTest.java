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

import java.util.List;

import org.eclipse.daanse.olap.api.element.KPI;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * KPIs of a cube: what the cube hands out, what the KPI functions evaluate, and what fails.
 *
 * <pre>
 * Sales: Geo (All Geo) > Country DE, FR;  Amount (DE 10, FR 20), Target (DE 12, FR 15)
 *   Revenue: value Amount, goal Target, status IIf(Amount >= Target, 1, -1), trend 0, weight 2
 *   Share:   value Amount / 30, parent Revenue, display folder A\B
 * </pre>
 */
class KpisTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop").cube("Sales", c -> c
            .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
            .measure("Amount").measure("Target")
            .kpi("Revenue", k -> k.value("[Measures].[Amount]").goal("[Measures].[Target]")
                    .status("IIf([Measures].[Amount] >= [Measures].[Target], 1, -1)").trend("0").weight("2")
                    .caption("Umsatz").description("what came in"))
            .kpi("Share", k -> k.value("[Measures].[Amount] / 30").parent("Revenue").displayFolder("A\\B")))
            .build();

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE").value("Amount", 10).value("Target", 12).add()
                .fact("Sales").at("Geo", "FR").value("Amount", 20).value("Target", 15).add());
    }

    private static KPI kpi(World world, String name) {
        List<? extends KPI> kpis = world.cube("Sales").getKPIs();
        return kpis.stream().filter(kpi -> kpi.getName().equals(name)).findFirst().orElseThrow();
    }

    // ---- 001 / 002 / 006 what the cube hands out ------------------------------------------------------

    @Test
    void theCubeHandsOutEachKpiWithItsFieldsParentAndFolder() {
        try (World world = shop()) {
            KPI share = kpi(world, "Share");
            // a formula in a KPI field is published as a hidden measure and the field names it: on the wire KPI_VALUE
            // carries a member's unique name (both arts do this)
            assertThat(share.getValue()).isEqualTo("[Measures].[$KPI Share Value]");
            assertThat(share.getParentKpi()).isSameAs(kpi(world, "Revenue"));
            assertThat(share.getDisplayFolder()).isEqualTo("A\\B");
            assertThat(share.getGoal()).isNull();
            KPI revenue = kpi(world, "Revenue");
            assertThat(revenue.getCaption()).isEqualTo("Umsatz");
            assertThat(revenue.getDescription()).isEqualTo("what came in");
        }
    }

    @Test
    void theKpiFunctionsEvaluateTheirFieldsInTheContextOfTheQuery() {
        try (World world = shop()) {
            var result = world.run("WITH MEMBER [Measures].[V] AS 'KPIValue(\"Revenue\")' "
                    + "MEMBER [Measures].[G] AS 'KPIGoal(\"Revenue\")' MEMBER [Measures].[S] AS 'KPIStatus(\"Revenue\")' "
                    + "MEMBER [Measures].[W] AS 'KPIWeight(\"Revenue\")' "
                    + "SELECT {[Measures].[V], [Measures].[G], [Measures].[S], [Measures].[W]} ON 0, "
                    + "[Geo].[Geo].[Country].Members ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "V")).hasValue(10);
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "G")).hasValue(12);
            assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "S")).hasValue(-1);
            assertThatMdx(result).cell(on("Geo", "FR"), on("Measures", "S")).hasValue(1);
            assertThatMdx(result).cell(on("Geo", "FR"), on("Measures", "W")).hasValue(2);
        }
    }

    // ---- 003 a cycle of parents -------------------------------------------------------------------

    @Test
    void aCycleOfParentsFailsTheStartNamingIt() {
        // the description is refused when it is built, naming the ring
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount")
                .kpi("A", k -> k.value("[Measures].[Amount]").parent("B"))
                .kpi("B", k -> k.value("[Measures].[Amount]").parent("A"))).build())
                .hasMessageContaining("cube Sales").hasMessageContaining("A, B").hasMessageContaining("ring");
    }

    // ---- 005 finding a KPI -------------------------------------------------------------------------


    /** A KPI of a virtual cube whose value adds measures of two source cubes, read in the context of the query. */
    @Test
    void aKpiOfAVirtualCubeAddsTheMeasuresOfBothSources() {
        CatalogDef catalog = Olap.catalog("Shop")
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .cube("Sales", c -> c.dimension("Geo").measure("Amount"))
                .cube("Stock", c -> c.dimension("Geo").measure("Units"))
                .virtualCube("Both", v -> v.cube("Sales").cube("Stock").dimension("Geo")
                        .measure("Sales", "Amount").measure("Stock", "Units")
                        .calculatedMember("Total", "[Measures].[Amount] + [Measures].[Units]")
                        .kpi("Combined", k -> k.value("[Measures].[Total]").trend("[Measures].[Units] - 1")))
                .build();
        try (World world = World.of(catalog, store -> store
                .fact("Sales").at("Geo", "DE").value("Amount", 10).add()
                .fact("Sales").at("Geo", "FR").value("Amount", 20).add()
                .fact("Stock").at("Geo", "DE").value("Units", 3).add())) {
            KPI combined = world.cube("Both").getKPIs().stream().filter(k -> k.getName().equals("Combined"))
                    .findFirst().orElseThrow();
            assertThat(combined.getValue()).isEqualTo("[Measures].[Total]");
            var result = assertThatMdx(world.run("WITH MEMBER [Measures].[V] AS 'KPIValue(\"Combined\")'"
                    + " MEMBER [Measures].[T] AS 'KPITrend(\"Combined\")'"
                    + " SELECT {[Measures].[V], [Measures].[T]} ON 0, {[Geo].[Geo].[DE], [Geo].[Geo].[FR]} ON 1 FROM [Both]"));
            result.cell(on("Geo", "DE"), on("Measures", "V")).hasValue(13);
            result.cell(on("Geo", "FR"), on("Measures", "V")).hasValue(20);
            result.cell(on("Geo", "DE"), on("Measures", "T")).hasValue(2);
        }
    }

    /**
     * The same over two uses of one dimension without an all member: D1 of C1 and D2 of C2 each stand at their first
     * member A, unrelated to each other, so KPIValue adds A of both sources: 42 + 42.
     */
    @Test
    void aKpiOverTwoUsesOfOneDimensionWithoutAllAddsTheFirstMemberOfBoth() {
        CatalogDef catalog = Olap.catalog("Two")
                .dimension("D", d -> d.hierarchy(h -> h.noAllMember().level("L")))
                .cube("C1", c -> c.dimension("D1", "D").measure("M1"))
                .cube("C2", c -> c.dimension("D2", "D").measure("M2"))
                .virtualCube("V", v -> v.cube("C1").cube("C2").dimension("D1", "D").dimension("D2", "D")
                        .measure("C1", "M1").measure("C2", "M2")
                        .calculatedMember("Total", "[Measures].[M1] + [Measures].[M2]")
                        .calculatedMember("Lead", "[Measures].[M1] - [Measures].[M2]")
                        .kpi("Both", k -> k.value("[Measures].[Total]").trend("[Measures].[Lead]")))
                .build();
        try (World world = World.of(catalog, store -> store
                .fact("C1").at("D1", "A").value("M1", 42).add().fact("C1").at("D1", "B").value("M1", 21).add()
                .fact("C2").at("D2", "A").value("M2", 42).add().fact("C2").at("D2", "B").value("M2", 21).add())) {
            KPI both = world.cube("V").getKPIs().stream().filter(k -> k.getName().equals("Both")).findFirst().orElseThrow();
            assertThat(both.getValue()).isEqualTo("[Measures].[Total]");
            assertThat(both.getTrend()).isEqualTo("[Measures].[Lead]");
            var result = assertThatMdx(world.run("WITH MEMBER [Measures].[V] AS 'KPIValue(\"Both\")'"
                    + " MEMBER [Measures].[T] AS 'KPITrend(\"Both\")' SELECT {[Measures].[V], [Measures].[T]} ON 0 FROM [V]"));
            result.cell(on("Measures", "V")).hasValue(84);
            result.cell(on("Measures", "T")).hasValue(0);
        }
    }
}
