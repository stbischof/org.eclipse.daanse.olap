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
package org.eclipse.daanse.olap.itests.function.time;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A time function called wrongly ends the query with a message, not a raw exception.
 *
 * <pre>
 * Sales: Time (Year/Quarter/Month, no week) and Geo (two levels)        Plain: one hierarchy, no time dimension
 * </pre>
 */
class ATimeFunctionCalledWronglyTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.time().hierarchy(h -> h.noAllMember().level("Year", l -> l.kind(LevelKind.TIME_YEARS))
                            .level("Quarter", l -> l.kind(LevelKind.TIME_QUARTERS)).level("Month", l -> l.kind(LevelKind.TIME_MONTHS))))
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                    .measure("X"))
            .cube("Plain", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H"))).measure("Y"))
            .build(), store -> store
                    .fact("Sales").at("Time", 2025, "Q1", "M1").at("Geo", "DE", "Jena").value("X", 1).add()
                    .fact("Plain").at("H", "a").value("Y", 1).add()));

    private static String over(String cube, String set) {
        return "SELECT {" + set + "} ON 0 FROM [" + cube + "]";
    }

    /**
     * Without a time dimension, a function that needs one names itself and the missing time dimension, in the
     * words the relational way uses.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Ytd()                       | Cannot use the function 'Ytd', no time dimension is available for this cube.",
            "LastPeriods(2)              | Cannot use the function 'LastPeriods', no time dimension is available for this cube.",
            "ParallelPeriod()            | Cannot use the function 'ParallelPeriod', no time dimension is available for this cube.",
            "OpeningPeriod()             | Cannot use the function 'OpeningPeriod', no time dimension is available for this cube.",
            "ClosingPeriod()             | Cannot use the function 'ClosingPeriod', no time dimension is available for this cube.",
            "Ytd([H].[H].[a])            | By default, a year level was expected. No such level was found in the cube." })
    void withoutATimeDimension(String call, String message, World world) {
        MdxAssert.that(world, over("Plain", call)).fails().withMessageContaining(message);
    }

    /** Level and member from different dimensions name the function and both dimensions. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "PeriodsToDate([Geo].[Geo].[Country], [Time].[Time].[2025].[Q1])              | PeriodsToDate",
            "ParallelPeriod([Geo].[Geo].[Country], 1, [Time].[Time].[2025].[Q1].[M1])     | ParallelPeriod",
            "OpeningPeriod([Geo].[Geo].[City], [Time].[Time].[2025].[Q1])                 | OpeningPeriod" })
    void levelAndMemberFromDifferentDimensions(String call, String function, World world) {
        MdxAssert.that(world, over("Sales", call)).fails().withMessageContaining(function).withMessageContaining("Geo").withMessageContaining("Time");
    }

    /** NULL as the member: no null member is supported, and no ClassCastException. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "OpeningPeriod([Time].[Time].[Month], NULL)",
            "PeriodsToDate([Time].[Time].[Year], NULL)",
            "Ytd(NULL)" })
    void nullAsTheMember(String call, World world) {
        MdxAssert.that(world, over("Sales", call)).fails().withMessageContaining("NULL");
    }

    /** A period level the hierarchy does not have: the function and the level type are named. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { "Wtd() | Wtd", "Wtd([Time].[Time].[2025].[Q1].[M1]) | Wtd" })
    void aPeriodLevelTheHierarchyDoesNotHave(String call, String function, World world) {
        MdxAssert.that(world, over("Sales", call)).fails().withMessageContaining(function).withMessageContaining("week");
    }

    /**
     * A measure over the periods of a member outside a time hierarchy is an error in its own cells, in Analysis Services'
     * words; the query and the measures beside it answer (Count(YTD([Product] ...)) is such a cell on the server). Wide
     * World Importers' script asks Ytd of a date dimension without a year level.
     */
    @Test
    void aMeasureOverTheYearToDateOfAMemberOutsideTimeIsAnErrorCell(World world) {
        var result = world.run("WITH MEMBER [Measures].[N] AS"
                + " Count(Ytd([H].[H].[a])) SELECT {[Measures].[N], [Measures].[Y]} ON 0 FROM [Plain]");
        ResultAssertions.assertThatMdx(result).succeeded()
                .cell(ResultAssertions.on("Measures", "N")).isError()
                .hasErrorContaining("By default, a year level was expected");
        ResultAssertions.assertThatMdx(result)
                .cell(ResultAssertions.on("Measures", "Y")).hasValue(1);
    }

    /** An Xtd argument outside a time hierarchy names the function. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { "Ytd([Geo].[Geo].[DE]) | Ytd", "Qtd([Geo].[Geo].[DE].[Jena]) | Qtd" })
    void anXtdArgumentOutsideATimeHierarchy(String call, String function, World world) {
        MdxAssert.that(world, over("Sales", call)).fails().withMessageContaining(function);
    }
}
