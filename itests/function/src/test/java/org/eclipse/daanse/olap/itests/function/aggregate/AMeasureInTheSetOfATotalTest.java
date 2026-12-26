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
package org.eclipse.daanse.olap.itests.function.aggregate;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A measure in the tuples of a total's set wins over the measure of the context.
 *
 * <pre>
 * Geo (All Geo) > Country: DE (Amount 10, Units 1), FR (Amount 20, Units 2)
 * </pre>
 */
class AMeasureInTheSetOfATotalTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "Sum({([Geo].[Geo].[DE], [Measures].[Units]), ([Geo].[Geo].[FR], [Measures].[Units])}); 3",
            "Aggregate({([Geo].[Geo].[DE], [Measures].[Units]), ([Geo].[Geo].[FR], [Measures].[Units])}); 3",
            "Max({([Geo].[Geo].[DE], [Measures].[Units]), ([Geo].[Geo].[FR], [Measures].[Units])}); 2",
            "Sum({[Geo].[Geo].[DE], [Geo].[Geo].[FR]}); 30" })
    void theMeasureOfTheSetWinsOverTheMeasureOfTheContext(String total, double expected) {
        try (World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                .measure("Amount").measure("Units")).build(), store -> store
                        .fact("Sales").at("Geo", "DE").value("Amount", 10).value("Units", 1).add()
                        .fact("Sales").at("Geo", "FR").value("Amount", 20).value("Units", 2).add())) {
            var result = world.run("WITH MEMBER [Geo].[Geo].[T] AS '" + total + "' "
                    + "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[T]} ON 1 FROM [Sales]");
            assertThatMdx(result).cell(on("Geo", "T"), on("Measures", "Amount")).hasNumber(expected);
        }
    }
}
