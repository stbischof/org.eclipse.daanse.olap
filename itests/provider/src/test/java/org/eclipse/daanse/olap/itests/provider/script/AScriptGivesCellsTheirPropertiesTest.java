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
package org.eclipse.daanse.olap.itests.provider.script;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef.CellProperty;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.junit.jupiter.api.Test;

/**
 * A cube's script gives cells their format and language and holds commands under a condition (Analysis Services'
 * Format_String(This), Language(This), IF … END IF; Headcount "1,666", the euro "€ 6 535 215,47").
 */
class AScriptGivesCellsTheirPropertiesTest {

    private static World formatted() {
        return World.of(Olap.catalog("Plan")
                .cube("Plan", c -> c
                        .dimension("Period", d -> d.hierarchy(h -> h.allMember("All Periods").level("Year")))
                        .measure("Quota", m -> m.formatString("#,##0.00"))
                        .measure("Sales", m -> m.formatString("#,##0.00"))
                        .measure("Units", m -> m.formatString("#,##0.00"))
                        .script(s -> s
                                .scope(List.of("[Measures].[Quota]"), b -> b.assign(CellProperty.FORMAT_STRING,
                                        "\"#,#\""))
                                .scope(List.of("[Measures].[Sales]"), b -> b.assign(CellProperty.LANGUAGE, "1031"))
                                .when("IsEmpty(([Measures].[Quota], [Period].[Period].[2014]))", t -> t.assign(
                                        List.of("[Measures].[Units]"), CellProperty.FORMAT_STRING, "\"0.0\""))
                                .when("IsEmpty(([Measures].[Quota], [Period].[Period].[2013]))", t -> t.assign(
                                        List.of("[Measures].[Units]"), CellProperty.FORMAT_STRING, "\"0\""))))
                .build(), store -> store.fact("Plan").at("Period", "2013").value("Quota", 1234.5)
                        .value("Sales", 1234.5).value("Units", 1234.5).add()
                        .members("Period").addPath(MemberSpec.of("2014")));
    }

    private static String formatted(World world, String measure) {
        return world.run("SELECT {[Measures].[" + measure + "]} ON 0 FROM [Plan] WHERE [Period].[Period].[2013]")
                .view().orElseThrow().cell(Coord.of(0)).orElseThrow().formattedValue();
    }

    @Test
    void theScriptsFormatComesBeforeTheMeasures() {
        try (World world = formatted()) {
            assertThat(formatted(world, "Quota")).isEqualTo("1,235");
        }
    }

    @Test
    void aCellIsFormattedInTheLanguageTheScriptGivesIt() {
        try (World world = formatted()) {
            // German: a dot groups the thousands, a comma separates the decimals
            assertThat(formatted(world, "Sales")).isEqualTo("1.234,50");
        }
    }

    @Test
    void aCommandHoldsWhereItsConditionHolds() {
        try (World world = formatted()) {
            // 2014 has no quota: the first condition holds; 2013 has one: the second does not
            assertThat(formatted(world, "Units")).isEqualTo("1234.5");
        }
    }
}
