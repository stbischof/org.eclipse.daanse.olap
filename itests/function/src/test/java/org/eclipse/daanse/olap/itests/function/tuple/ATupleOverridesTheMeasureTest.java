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
package org.eclipse.daanse.olap.itests.function.tuple;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/** A tuple's member known only at run time (the default measure) overrides the coordinate of its hierarchy. */
class ATupleOverridesTheMeasureTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City")))
                    .measure("M1").measure("M2").defaultMeasure("M1"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("M1", 4).value("M2", 8).add()
                    .fact("Sales").at("Store", "Jena").value("M1", 6).value("M2", 12).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @Test
    void theDefaultMeasureInTheTupleWinsOverTheMeasureOnTheAxis() {
        assertThatMdx(SHOP.run("WITH MEMBER [Store].[Store].[Both] AS"
                + " '([Store].[Store].[All Store], Dimensions(0).DefaultMember)'"
                + " SELECT {[Measures].[M2]} ON 0, {[Store].[Store].[Both]} ON 1 FROM [Sales]"))
                .cell(on("Measures", "M2"), on("Store", "Both")).hasValue(10);
    }
}
