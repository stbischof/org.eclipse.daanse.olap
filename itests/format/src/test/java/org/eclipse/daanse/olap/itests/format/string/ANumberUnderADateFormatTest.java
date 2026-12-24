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
package org.eclipse.daanse.olap.itests.format.string;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.Locale;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A number shown under a date FORMAT_STRING is read as VB's serial date: the days since 1899-12-30, the fraction the
 * time of day. A text under a date or text format stays as it is. The function {@code Format()} keeps its own rule:
 * a number under a date pattern gives the pattern back. Both as a real SSAS answers.
 */
class ANumberUnderADateFormatTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Jena").value("Amount", 1).add()));

    private static QueryOutcome shown(World world, String expression, String formatString) {
        return world.run("WITH MEMBER [Measures].[X] AS '" + expression + "', FORMAT_STRING = '" + formatString
                + "' SELECT {[Measures].[X]} ON 0 FROM [Sales]", Locale.US);
    }

    @Test
    void aWholeNumberIsADayCountedFrom1899December30(World world) {
        assertThatMdx(shown(world, "38001", "mmm")).cell("[Measures].[X]").isFormattedAs("Jan");
        assertThatMdx(shown(world, "38001", "yyyy-mm-dd")).cell("[Measures].[X]").isFormattedAs("2004-01-15");
        assertThatMdx(shown(world, "5", "mmm")).cell("[Measures].[X]").isFormattedAs("Jan");
    }

    @Test
    void theFractionIsTheTimeOfDay(World world) {
        assertThatMdx(shown(world, "38001.75", "yyyy-mm-dd hh:nn")).cell("[Measures].[X]")
                .isFormattedAs("2004-01-15 18:00");
        // a day before the epoch: the fraction still counts forward from that day's midnight
        assertThatMdx(shown(world, "-1.25", "yyyy-mm-dd hh:nn")).cell("[Measures].[X]").isFormattedAs("1899-12-29 06:00");
    }

    @Test
    void aTextStaysAsItIs(World world) {
        assertThatMdx(shown(world, "\"abc\"", "mmm")).cell("[Measures].[X]").isFormattedAs("abc");
        assertThatMdx(shown(world, "\"abc\"", "@@@@@")).cell("[Measures].[X]").isFormattedAs("abc");
        // SSAS, two servers: no placeholder, flag or literal of the format reaches a text
        for (String format : new String[] { "!@@@@@", "@ d", "@ x", "d", "0.00" }) {
            assertThatMdx(shown(world, "\"abc\"", format)).cell("[Measures].[X]").isFormattedAs("abc");
        }
    }

    @Test
    void theFormatFunctionGivesADatePatternBackForANumber(World world) {
        assertThatMdx(shown(world, "Format(38001, \"mmm\")", "")).cell("[Measures].[X]").isFormattedAs("mmm");
    }
}
