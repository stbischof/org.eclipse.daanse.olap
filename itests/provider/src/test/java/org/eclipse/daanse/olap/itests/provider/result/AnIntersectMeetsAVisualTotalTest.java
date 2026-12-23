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
package org.eclipse.daanse.olap.itests.provider.result;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The pattern a live server itself sends: a plain set of rows crossed against a visual-totals set, the
 * shape {@code Intersect(DrilldownLevel(...), [XL_Row_Dim_0])} names.
 *
 * <p>The two sides are matched by the member a position <em>shows</em>: North the plain member and North
 * the visual total that shows it are the same match, though they are not the same member -- the visual
 * total is one of its own, with a value the plain member never had. Nothing else brings the two sides
 * together: a provider gives no member a name or hash another member shares, so meeting only happens
 * through {@link org.eclipse.daanse.olap.api.element.Member#shows()}.
 *
 * <pre>
 * Geo              Amount
 * └─ All Geo         30
 *    └─ North        30
 *       ├─ A         10
 *       └─ B         20
 * </pre>
 */
class AnIntersectMeetsAVisualTotalTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Test", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Region").level("City")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Test").at("Geo", "North", "A").value("Amount", 10).add()
                    .fact("Test").at("Geo", "North", "B").value("Amount", 20).add()));

    private static final String MDX = "WITH"
            + " SET [Rows] AS '{[Geo].[North], [Geo].[North].[A], [Geo].[North].[B]}'"
            + " SET [Totals] AS 'VisualTotals({[Geo].[North], [Geo].[North].[A], [Geo].[North].[B]})'"
            + " SELECT {[Measures].[Amount]} ON 0, Intersect([Rows], [Totals]) ON 1 FROM [Test]";

    @Test
    void theRowANonVisualSetNamesMeetsTheVisualTotalThatShowsIt(World world) {
        QueryOutcome run = world.run(MDX);

        assertThatMdx(run).rows().hasNames("North", "A", "B");
        assertThatMdx(run).cell("North", "Amount").hasValue(30);
        assertThatMdx(run).cell("A", "Amount").hasValue(10);
        assertThatMdx(run).cell("B", "Amount").hasValue(20);
    }
}
