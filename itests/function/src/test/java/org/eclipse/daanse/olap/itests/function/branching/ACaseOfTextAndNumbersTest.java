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
package org.eclipse.daanse.olap.itests.function.branching;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A CASE whose branches give a text, NULL and a number answers each of them: a growth that is "NA" at the top
 * of a fiscal hierarchy, NULL without a previous period and a ratio otherwise.
 */
class ACaseOfTextAndNumbersTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop").cube("Sales", c -> c
            .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
            .measure("Sold")).build(), store -> {
                store.fact("Sales").at("Geo", "DE").value("Sold", 10).add();
                store.fact("Sales").at("Geo", "FR").value("Sold", 20).add();
            }));

    @Test
    void eachBranchGivesItsOwnKind(World world) {
        var result = world.run("WITH MEMBER [Measures].[C] AS CASE WHEN [Geo].[Geo].CurrentMember.Level.Ordinal = 0"
                + " THEN \"NA\" WHEN [Geo].[Geo].CurrentMember IS [Geo].[Geo].[FR] THEN NULL"
                + " ELSE [Measures].[Sold] / 2 END"
                + " SELECT {[Measures].[C]} ON 0, {[Geo].[Geo].[All Geo], [Geo].[Geo].[DE], [Geo].[Geo].[FR]} ON 1"
                + " FROM [Sales]");
        assertThatMdx(result).cell(on("Geo", "All Geo"), on("Measures", "C")).hasValue("NA");
        assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "C")).hasValue(5);
        assertThatMdx(result).cell(on("Geo", "FR"), on("Measures", "C")).isEmpty();
    }
}
