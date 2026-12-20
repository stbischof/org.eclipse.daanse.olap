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
package org.eclipse.daanse.olap.itests.provider.virtualcube;

import static org.eclipse.daanse.olap.testkit.result.Expect.empty;
import static org.eclipse.daanse.olap.testkit.result.Expect.expect;
import static org.eclipse.daanse.olap.testkit.result.Expect.value;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** A virtual cube joins the measures of several cubes on the dimensions they share. */
class VirtualCubeTest {

    /**
     * Returns ignore the dimension they do not know, complaints do not.
     *
     * <pre>
     * cube         dims               facts
     * Sales        Product, Channel   Tea/Web 10, Tea/Shop 5, Mug/Web 7   (Sold)
     * Returns      Product            Tea 2                              (Returned), ignores unrelated dimensions
     * Complaints   Product            Tea 1                              (Complained)
     * Net = Sales + Returns + Complaints;  Kept = Sold - Returned
     * </pre>
     */
    @Nested
    class WhenAMeasureMeetsADimensionItsCubeDoesNotHave {

        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
                .dimension("Product", d -> d.hierarchy(h -> h.level("Product")))
                .dimension("Channel", d -> d.hierarchy(h -> h.level("Channel")))
                .cube("Sales", c -> c.dimension("Product").dimension("Channel").measure("Sold"))
                .cube("Returns", c -> c.dimension("Product").measure("Returned"))
                .cube("Complaints", c -> c.dimension("Product").measure("Complained"))
                .virtualCube("Net", v -> v
                        .cube("Sales", false).cube("Returns", true).cube("Complaints", false)
                        .dimension("Product").dimension("Channel")
                        .measure("Sales", "Sold").measure("Returns", "Returned")
                        .measure("Complaints", "Complained")
                        .calculatedMember("Kept", "[Measures].[Sold] - [Measures].[Returned]"))
                .build(), store -> store
                        .fact("Sales").at("Product", "Tea").at("Channel", "Web").value("Sold", 10).add()
                        .fact("Sales").at("Product", "Tea").at("Channel", "Shop").value("Sold", 5).add()
                        .fact("Sales").at("Product", "Mug").at("Channel", "Web").value("Sold", 7).add()
                        .fact("Returns").at("Product", "Tea").value("Returned", 2).add()
                        .fact("Complaints").at("Product", "Tea").value("Complained", 1).add()));

        @Test
        void measuresOfDifferentCubesMeetOnTheSharedDimension(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Sold], [Measures].[Returned], [Measures].[Kept]} ON 0, "
                    + "[Product].[Product].[Product].Members ON 1 FROM [Net]")).matches(expect()
                            .at("Tea", "Sold", value(15))
                            .at("Tea", "Returned", value(2))
                            .at("Tea", "Kept", value(13))
                            .at("Mug", "Sold", value(7))
                            .at("Mug", "Returned", empty()));
        }

        @Test
        void aMeasureThatIgnoresTheDimensionKeepsItsValueAndOneThatDoesNotIsEmpty(World world) {
            QueryOutcome run = world.run("SELECT {[Measures].[Sold], [Measures].[Returned],"
                    + " [Measures].[Complained]} ON 0 FROM [Net] WHERE ([Channel].[Web], [Product].[Tea])");

            assertThatMdx(run).cell(on("Measures", "Sold")).hasValue(10);
            assertThatMdx(run).cell(on("Measures", "Returned")).hasValue(2);
            assertThatMdx(run).cell(on("Measures", "Complained")).isEmpty();
        }
    }

    /**
     * Neither hierarchy has an All member, so each stands at its first member A by default.
     *
     * <pre>
     * cube   dims   facts
     * C1     D1     A 42, B 21   measure M1
     * C2     D2     A 9,  B 7    measure M2
     * V = C1 + C2 over D1 and D2
     * </pre>
     */
    @Nested
    class WhenTheOtherCubesHierarchyHasNoAllMember {

        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Two")
                .dimension("D1", d -> d.hierarchy(h -> h.noAllMember().level("L")))
                .dimension("D2", d -> d.hierarchy(h -> h.noAllMember().level("L")))
                .cube("C1", c -> c.dimension("D1").measure("M1"))
                .cube("C2", c -> c.dimension("D2").measure("M2"))
                .virtualCube("V", v -> v.cube("C1", false).cube("C2", false).dimension("D1").dimension("D2")
                        .measure("C1", "M1").measure("C2", "M2"))
                .build(), store -> store
                        .fact("C1").at("D1", "A").value("M1", 42).add()
                        .fact("C1").at("D1", "B").value("M1", 21).add()
                        .fact("C2").at("D2", "A").value("M2", 9).add()
                        .fact("C2").at("D2", "B").value("M2", 7).add()));

        @Test
        void aMeasureShowsOnlyWhereTheHierarchyItsCubeDoesNotHaveStandsAtItsDefaultMember(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[M1], [Measures].[M2]} ON 0, [D1].[D1].Members ON 1 FROM [V]"))
                    .matches(expect()
                            .at("A", "M1", value(42))
                            .at("B", "M1", value(21))
                            .at("A", "M2", value(9))
                            .at("B", "M2", empty()));
        }
    }

    /**
     * A formula the virtual cube takes over names a calculated measure of its base cube it does not take over itself;
     * it resolves against the base cube's member and keeps it out of sight.
     *
     * <pre>
     * cube   measures                       facts
     * Sales  Sold, Doubled = Sold * 2       Tea 10
     * View   Sold, Quadrupled = Doubled * 2 (Doubled is not taken over)
     * </pre>
     */
    @Nested
    class WhenATakenOverFormulaNamesACalculatedMeasureOfTheBaseCube {

        @RegisterExtension
        static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Borrow")
                .dimension("Product", d -> d.hierarchy(h -> h.level("Product")))
                .cube("Sales", c -> c.dimension("Product").measure("Sold")
                        .calculatedMember("Doubled", "[Measures].[Sold] * 2"))
                .virtualCube("View", v -> v.cube("Sales", false).dimension("Product").measure("Sales", "Sold")
                        .calculatedMember("Quadrupled", "[Measures].[Doubled] * 2"))
                .build(), store -> store
                        .fact("Sales").at("Product", "Tea").value("Sold", 10).add()));

        @Test
        void theFormulaResolvesAgainstTheBaseCubesMember(World world) {
            QueryOutcome run = world.run("SELECT {[Measures].[Sold], [Measures].[Quadrupled]} ON 0 FROM [View]");

            assertThatMdx(run).cell(on("Measures", "Sold")).hasValue(10);
            assertThatMdx(run).cell(on("Measures", "Quadrupled")).hasValue(40);
        }
    }
}
