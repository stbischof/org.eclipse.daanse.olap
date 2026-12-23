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
package org.eclipse.daanse.olap.itests.function.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * StrToTuple as SSAS has it: {@code StrToTuple(Tuple_Specification [, CONSTRAINED])} -- the text alone names the
 * tuple; Mondrian's form with the hierarchies stays.
 */
class AStringReadAsATupleTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade").cube("Sales", c -> c
            .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
            .dimension("Kind", d -> d.hierarchy(h -> h.level("Kind")))
            .measure("Amount")).build(), store -> {
                store.fact("Sales").at("Geo", "DE", "Jena").at("Kind", "A").value("Amount", 10).add();
                store.fact("Sales").at("Geo", "FR", "Lille").at("Kind", "B").value("Amount", 5).add();
            }));

    private static String valueOf(String tuple) {
        return "SELECT {[Measures].[Amount]} ON 0, {" + tuple + "} ON 1 FROM [Sales]";
    }

    private static Object cell(World world, String tuple) {
        var outcome = world.run(valueOf(tuple));
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.failure().orElse(null)))
                .cell(Coord.of(0, 0)).orElseThrow().value();
    }

    @Test
    void theStringAloneNamesTheTuple(World world) {
        assertThat(cell(world, "StrToTuple(\"([Geo].[Geo].[DE], [Kind].[Kind].[A])\")")).isEqualTo(10.0);
        assertThat(cell(world, "StrToTuple(\"[Geo].[Geo].[FR]\")")).isEqualTo(5.0);
    }

    @Test
    void constrainedAdmitsMemberNamesAndRefusesFunctions(World world) {
        assertThat(cell(world, "StrToTuple(\"([Geo].[Geo].[DE], [Kind].[Kind].[A])\", CONSTRAINED)")).isEqualTo(10.0);
        var outcome = world.run(valueOf("StrToTuple(\"([Geo].[Geo].[DE].Parent, [Kind].[Kind].[A])\", CONSTRAINED)"));
        assertThat(outcome.failure()).get().extracting(Throwable::toString).asString()
                .contains("The restrictions imposed by the CONSTRAINED flag in the STRTOTUPLE function were violated");
    }

    @Test
    void theFormWithHierarchiesStays(World world) {
        assertThat(cell(world, "StrToTuple(\"([Geo].[Geo].[FR], [Kind].[Kind].[B])\", [Geo].[Geo], [Kind].[Kind])"))
                .isEqualTo(5.0);
    }
}
