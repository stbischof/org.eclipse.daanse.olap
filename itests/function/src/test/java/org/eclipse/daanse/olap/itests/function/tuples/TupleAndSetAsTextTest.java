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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** TupleToStr and SetToStr write each form of a member, a tuple and a set as text. */
class TupleAndSetAsTextTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .dimension("Year", d -> d.hierarchy(h -> h.allMember("All Year").level("Year")))
                .dimension("Time", d -> d.hierarchy("Calendar", h -> h.allMember("All Calendar").level("Y"))
                        .hierarchy("Fiscal", h -> h.allMember("All Fiscal").level("F")))
                .measure("Amount")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").at("Year", "2023").atHierarchy("Time", "Calendar", "c1")
                        .atHierarchy("Time", "Fiscal", "f1").value("Amount", 1).add()
                        .fact("Sales").at("Geo", "FR").at("Year", "2024").atHierarchy("Time", "Calendar", "c1")
                        .atHierarchy("Time", "Fiscal", "f1").value("Amount", 2).add());
    }

    private static void writes(World world, String expression, String text) {
        var run = world.run("WITH MEMBER [Measures].[T] AS '" + expression.replace("'", "''")
                + "' SELECT {[Measures].[T]} ON 0 FROM [Sales]");
        assertThatMdx(run).cell(on("Measures", "T")).hasValue(text);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "TupleToStr([Geo].[Geo].[DE])                          ; [Geo].[Geo].[DE]",
            // one member in parentheses is that member, not a 1-tuple - as in SSAS
            "TupleToStr(([Geo].[Geo].[DE]))                        ; [Geo].[Geo].[DE]",
            "TupleToStr(([Geo].[Geo].[DE], [Year].[Year].[2023]))  ; ([Geo].[Geo].[DE], [Year].[Year].[2023])",
            "TupleToStr([Geo].[Geo].[All Geo].Parent)              ; ''",
            "TupleToStr([Geo].[Geo])                               ; [Geo].[Geo].[All Geo]",
            "TupleToStr([Geo])                                     ; [Geo].[Geo].[All Geo]",
            "SetToStr({[Geo].[Geo].[DE], [Geo].[Geo].[FR]})        ; {[Geo].[Geo].[DE], [Geo].[Geo].[FR]}",
            "SetToStr({([Geo].[Geo].[DE], [Year].[Year].[2023]), ([Geo].[Geo].[FR], [Year].[Year].[2024])}) ; {([Geo].[Geo].[DE], [Year].[Year].[2023]), ([Geo].[Geo].[FR], [Year].[Year].[2024])}" })
    void eachFormIsWrittenAsItsText(String expression, String text) {
        try (World world = world()) {
            writes(world, expression.trim(), text.trim());
        }
    }

    @Test
    void aTupleWrittenAndReadBackIsTheSameTuple() {
        try (World world = world()) {
            writes(world, "TupleToStr(StrToTuple(TupleToStr(([Geo].[Geo].[FR], [Year].[Year].[2024])),"
                    + " [Geo].[Geo], [Year].[Year]))", "([Geo].[Geo].[FR], [Year].[Year].[2024])");
        }
    }

    @Test
    void aDimensionOfSeveralHierarchiesAsksForTheHierarchy() {
        try (World world = world()) {
            assertThatMdx(world.run("WITH MEMBER [Measures].[T] AS 'TupleToStr([Time])'"
                    + " SELECT {[Measures].[T]} ON 0 FROM [Sales]")).fails().withMessageContaining("Time");
        }
    }

    /** a member in brackets is a member, written without brackets. */
    @Test
    @Disabled("today TupleToStr((m)) writes ([Geo].[Geo].[DE]), a 1-tuple in brackets")
    void aMemberInBracketsIsWrittenAsTheMember() {
        try (World world = world()) {
            writes(world, "TupleToStr(([Geo].[Geo].[DE]))", "[Geo].[Geo].[DE]");
        }
    }
}
