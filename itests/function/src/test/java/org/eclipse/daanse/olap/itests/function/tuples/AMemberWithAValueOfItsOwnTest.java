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
package org.eclipse.daanse.olap.itests.function.tuples;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A member the source gives a value of its own (a level's value column, Analysis Services' ValueColumn) answers
 * MEMBER_VALUE and .MemberValue with that value, typed as given; a member without one answers its name: a discount of
 * 0.02 where the name reads "2%".
 *
 * <pre>
 * Discount: 2% (value 0.02), none        Sold
 * 2% 10, none 20
 * </pre>
 */
class AMemberWithAValueOfItsOwnTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop").cube("Sales", c -> c
            .dimension("Discount", d -> d.hierarchy(h -> h.allMember("All Discounts").level("Discount")))
            .measure("Sold")).build(), store -> {
                store.members("Discount").addPath(MemberSpec.of("2%").value(0.02));
                store.members("Discount").addPath(MemberSpec.of("none"));
                store.fact("Sales").at("Discount", "2%").value("Sold", 10).add();
                store.fact("Sales").at("Discount", "none").value("Sold", 20).add();
            }));

    @Test
    void theValueIsTheOneTheSourceGives(World world) {
        var result = world.run("WITH MEMBER [Measures].[V] AS [Discount].[Discount].CurrentMember.MemberValue"
                + " MEMBER [Measures].[P] AS [Discount].[Discount].CurrentMember.Properties(\"MEMBER_VALUE\")"
                + " SELECT {[Measures].[V], [Measures].[P]} ON 0,"
                + " {[Discount].[Discount].[2%], [Discount].[Discount].[none]} ON 1 FROM [Sales]");
        assertThatMdx(result).cell(on("Discount", "2%"), on("Measures", "V")).hasValue(0.02);
        assertThatMdx(result).cell(on("Discount", "2%"), on("Measures", "P")).hasValue(0.02);
        assertThatMdx(result).cell(on("Discount", "none"), on("Measures", "V")).hasValue("none");
    }
}
