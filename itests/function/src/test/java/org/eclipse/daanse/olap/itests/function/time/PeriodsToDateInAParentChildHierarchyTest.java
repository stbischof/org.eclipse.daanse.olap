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

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * PeriodsToDate over the top of a parent-child hierarchy runs on the depth of the member, from the first member of that
 * depth to the member itself, as Analysis Services answers. The first child of A is the leaf B: the chain of first
 * children ends there above depth 3, and following it read the children of a leaf.
 *
 * <pre>
 * Staff: A > B (leaf), A > C > D, A > C > E
 * </pre>
 */
class PeriodsToDateInAParentChildHierarchyTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Ops")
            .cube("Work", c -> c
                    .dimension("Staff", d -> d.hierarchy(h -> h.parentChild().level("Staff")))
                    .measure("Hours"))
            .build(), store -> store
                    .fact("Work").at("Staff", "A", "B").value("Hours", 1).add()
                    .fact("Work").at("Staff", "A", "C", "D").value("Hours", 2).add()
                    .fact("Work").at("Staff", "A", "C", "E").value("Hours", 4).add()));

    @Test
    void theRangeRunsOnTheMembersDepthFromItsFirstMember(World world) {
        var result = world.run("WITH MEMBER [Measures].[Before] AS"
                + " 'Count(PeriodsToDate([Staff].[Staff].Levels(0), [Staff].[Staff].CurrentMember))'"
                + " SELECT {[Measures].[Before]} ON 0,"
                + " Filter([Staff].[Staff].Members, [Staff].[Staff].CurrentMember.Level.Ordinal = 3) ON 1 FROM [Work]");
        assertThatMdx(result).cell(on("Staff", "D"), on("Measures", "Before")).hasValue(1);
        assertThatMdx(result).cell(on("Staff", "E"), on("Measures", "Before")).hasValue(2);
    }
}
