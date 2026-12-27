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
package org.eclipse.daanse.olap.itests.provider.exec;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.CubeBuilder;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.MemberRef;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A cube with very many hierarchies still answers the total of a query without axes, also across the bit-key
 * boundaries.
 */
class ManyHierarchiesTest {

    @ParameterizedTest
    @ValueSource(ints = { 63, 64, 65, 128 })
    void aQueryWithoutAxesAnswersTheTotal(int hierarchies) {
        var catalog = Olap.catalog("Wide").cube("Sales", c -> {
            CubeBuilder cube = c;
            for (int i = 0; i < hierarchies; i++) {
                String name = "D" + i;
                cube = cube.dimension(name, d -> d.hierarchy(h -> h.allMember("All " + name).level("L")));
            }
            cube.measure("Amount");
        }).build();
        try (World world = World.of(catalog, store -> {
            var fact = store.fact("Sales");
            for (int i = 0; i < hierarchies; i++) {
                fact = fact.at("D" + i, "x");
            }
            fact.value("Amount", 5).add();
            var other = store.fact("Sales");
            for (int i = 0; i < hierarchies; i++) {
                other = other.at("D" + i, "y");
            }
            other.value("Amount", 7).add();
        })) {
            assertThatMdx(world.run("SELECT FROM [Sales]")).cell(new MemberRef[0]).hasValue(12);
        }
    }
}
