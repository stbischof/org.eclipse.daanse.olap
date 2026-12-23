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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.compile;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A CASE whose branches all miss and that has no ELSE gives the null of its type: an empty cell for a value, the
 * null member for a member.
 */
class ACaseWithoutElseTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
            .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 1).add()
                    .fact("Sales").at("Store", "Jena").value("Amount", 2).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @ParameterizedTest
    @ValueSource(strings = { "1", "1.5", "\"text\"", "Now()", "[Measures].[Amount]", "NULL", "1 = 1" })
    void aMissingBranchOfAnyValueTypeIsAnEmptyCell(String branch) {
        assertThatMdx(SHOP.run("WITH MEMBER [Measures].[Missed] AS 'CASE WHEN 1 = 0 THEN " + branch + " END'"
                + " SELECT {[Measures].[Missed]} ON 0 FROM [Sales]")).cell(on("Measures", "Missed")).isEmpty();
    }

    @Test
    void aMissingMemberBranchIsTheNullMember() {
        assertThatMdx(SHOP.run("WITH MEMBER [Measures].[Missed] AS"
                + " 'IIf(CASE WHEN 1 = 0 THEN [Store].[Store].[Berlin] END IS NULL, 1, 0)'"
                + " SELECT {[Measures].[Missed]} ON 0 FROM [Sales]")).cell(on("Measures", "Missed")).hasValue(1);
    }

    @Test
    void aSimpleCaseWithoutAMatchingValueAndWithoutElseIsEmptyToo() {
        assertThatMdx(SHOP.run("WITH MEMBER [Measures].[Missed] AS 'CASE 1 WHEN 2 THEN Now() END'"
                + " SELECT {[Measures].[Missed]} ON 0 FROM [Sales]")).cell(on("Measures", "Missed")).isEmpty();
        assertThatMdx(SHOP.run("WITH MEMBER [Measures].[Missed] AS 'CASE 1 WHEN 2 THEN [Measures].[Amount] END'"
                + " SELECT {[Measures].[Missed]} ON 0 FROM [Sales]")).cell(on("Measures", "Missed")).isEmpty();
    }
}
