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
package org.eclipse.daanse.olap.itests.function.member;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * ValidMeasure lifts a stored measure of a virtual cube out of the dimensions its base cube does not reach. A
 * calculated measure stands for no base measure, so ValidMeasure over it is refused, and the query fails with a
 * message that names the function and the measure.
 *
 * <pre>
 * Sales   (Geo)        Amount: Jena 20
 * Returns (Geo, Line)  Refund: Jena L2 6
 * Both    virtual over Sales and Returns
 * </pre>
 */
class AValidMeasureOfAFormulaIsRefusedTest {

    static final World TRADE = World.of(Olap.catalog("Trade")
            .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
            .cube("Sales", c -> c.dimension("Geo").measure("Amount"))
            .cube("Returns", c -> c.dimension("Geo")
                    .dimension("Line", d -> d.hierarchy(h -> h.level("Item")))
                    .measure("Refund"))
            .virtualCube("Both", c -> c.cube("Sales").cube("Returns")
                    .measure("Sales", "Amount").measure("Returns", "Refund"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add()
                    .fact("Returns").at("Geo", "DE", "Jena").at("Line", "L2").value("Refund", 6).add());

    @AfterAll
    static void close() {
        TRADE.close();
    }

    @Test
    void aFormulaIsNoBaseMeasure() {
        assertThatMdx(TRADE.run("WITH MEMBER [Measures].[Calc] AS '[Measures].[Amount]'"
                + " MEMBER [Measures].[Lifted] AS 'ValidMeasure([Measures].[Calc])'"
                + " SELECT {[Measures].[Lifted]} ON 0 FROM [Both] WHERE [Line].[Line].[L2]"))
                .fails().withMessageContaining("ValidMeasure cannot be used with the measure '[Measures].[Calc]'");
    }
}
