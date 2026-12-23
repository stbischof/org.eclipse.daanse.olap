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
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/**
 * A dimension stands for its hierarchy only where it has exactly one; a dimension with several asks for the
 * hierarchy to be named.
 */
class ADimensionWithSeveralHierarchiesTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Calendar", d -> d
                    .hierarchy("Month", h -> h.level("Month"))
                    .hierarchy("Weekday", h -> h.level("Weekday")))
                    .dimension("Store", d -> d.hierarchy(h -> h.noAllMember().level("City")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").atHierarchy("Calendar", "Month", "m1").atHierarchy("Calendar", "Weekday", "mo")
                    .at("Store", "Berlin").value("Amount", 1).add()
                    .fact("Sales").atHierarchy("Calendar", "Month", "m2").atHierarchy("Calendar", "Weekday", "tu")
                    .at("Store", "Jena").value("Amount", 2).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    @ParameterizedTest
    @ValueSource(strings = { "SELECT {[Measures].[Amount]} ON 0, [Calendar].Members ON 1 FROM [Sales]",
            "SELECT {[Measures].[Amount]} ON 0, {[Calendar].DefaultMember} ON 1 FROM [Sales]",
            "SELECT {[Measures].[Amount]} ON 0, {[Calendar].CurrentMember} ON 1 FROM [Sales]",
            "SELECT {[Measures].[Amount]} ON 0, Ascendants([Calendar]) ON 1 FROM [Sales]" })
    void aDimensionWithTwoHierarchiesAsksForTheHierarchy(String mdx) {
        MdxAssert.that(SHOP, mdx).fails().withMessageContaining("therefore the hierarchy must be explicitly specified");
    }

    @Test
    void aDimensionWithOneHierarchyStandsForIt() {
        assertThatMdx(SHOP.run("SELECT {[Measures].[Amount]} ON 0, [Store].Members ON 1 FROM [Sales]")).rows()
                .hasNames("Berlin", "Jena");
        assertThatMdx(SHOP.run("WITH MEMBER [Measures].[Here] AS '[Store].CurrentMember.Name'"
                + " SELECT {[Measures].[Here]} ON 0 FROM [Sales]")).cell(on("Measures", "Here")).hasValue("Berlin");
        assertThatMdx(SHOP.run("WITH MEMBER [Measures].[First] AS 'Dimensions(0).Name'"
                + " SELECT {[Measures].[First]} ON 0 FROM [Sales]")).cell(on("Measures", "First")).hasValue("Measures");
    }
}
