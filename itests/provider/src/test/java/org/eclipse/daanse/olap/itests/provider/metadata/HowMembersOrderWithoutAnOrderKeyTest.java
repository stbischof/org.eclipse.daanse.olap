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
package org.eclipse.daanse.olap.itests.provider.metadata;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.AxisAssert;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Where a level states no order key, the order of its members is the order of the keys they are built
 * from -- not the alphabet of their names. Whole numbers are the case that tells the two apart: as keys
 * 9 comes before 10, as text "10" comes before "9".
 *
 * <pre>
 * Wave      Amount
 *    9           9
 *   10          10
 *  100         100
 * </pre>
 */
class HowMembersOrderWithoutAnOrderKeyTest {

    private static final String WAVES = "[Wave].[Wave].[Wave].Members";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    // no order key anywhere: the keys themselves have to carry the order
                    .dimension("Wave", d -> d.hierarchy(h -> h.level("Wave",
                            l -> l.keyKind(ValueKind.INTEGER))))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Wave", 9).value("Amount", 9).add()
                    .fact("Sales").at("Wave", 10).value("Amount", 10).add()
                    .fact("Sales").at("Wave", 100).value("Amount", 100).add()));

    private static AxisAssert rowsOf(String setExpression) {
        return assertThatMdx(olap.world().run("SELECT {[Measures].[Amount]} ON COLUMNS, " + setExpression
                + " ON ROWS FROM [Sales]")).succeeded().rows();
    }

    @Test
    void orderingByTheOrderKeyOfALevelThatHasNoneFallsBackOnTheKeysThemselves() {
        rowsOf("Order(" + WAVES + ", [Wave].[Wave].CurrentMember.OrderKey, BASC)").hasNames("9", "10", "100");
    }

    @Test
    void theSameHoldsWhenTheOrderIsAskedForBackwards() {
        rowsOf("Order(" + WAVES + ", [Wave].[Wave].CurrentMember.OrderKey, BDESC)")
                .hasNames("100", "10", "9");
    }
}
