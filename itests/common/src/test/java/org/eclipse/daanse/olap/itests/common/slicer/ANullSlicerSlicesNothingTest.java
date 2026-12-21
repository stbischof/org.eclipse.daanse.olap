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
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * {@code WHERE null} slices nothing: SSAS answers with its axes and an empty cell, no error (both public servers).
 * Daanse refused the query ("Function does not support NULL member parameter").
 */
class ANullSlicerSlicesNothingTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Part", d -> d.hierarchy(h -> h.level("Group")))
                    .measure("Amount"))
            .build(), store -> store.fact("Sales").at("Part", "A").value("Amount", 3).add()));

    @Test
    void theCellIsEmptyAndTheQueryRuns(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE null")).succeeded()
                .cell(on("Measures", "Amount")).isEmpty();
    }
}
