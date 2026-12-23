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
package org.eclipse.daanse.olap.itests.function.properties;

import static org.eclipse.daanse.olap.itests.function.properties.MdxChecks.assertThatExpression;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Name answers what an element is called, never its caption and never its full path.
 *
 * <pre>
 * Sales
 * ├── [Store]
 * │   ├── [Store].[Store]                      no name of its own
 * │   │   └── All Store                        Amount=30
 * │   │       ├── Berlin caption "Capital"     Amount=10
 * │   │       └── Jena                         Amount=20
 * │   │       level City caption "Town"
 * │   └── [Store].[ByKind]
 * │       └── All Kinds  └── Shop              Amount=30
 * └── [Measures].[Amount], [Measures].[Double] = Amount * 2
 * </pre>
 */
class NameOfAnElementTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d
                            .hierarchy(h -> h.allMember("All Store")
                                    .level("City", l -> l.caption("Town")))
                            .hierarchy("ByKind", h -> h.allMember("All Kinds").level("Sort")))
                    .measure("Amount")
                    .calculatedMember("Double", "[Measures].[Amount] * 2"))
            .build(), store -> {
                store.members("Store").addPath(MemberSpec.of("Berlin").caption("Capital"));
                store.members("Store").add("Jena");
                store.members("Store", "ByKind").add("Shop");
                store.fact("Sales").at("Store", "Berlin").atHierarchy("Store", "ByKind", "Shop")
                        .value("Amount", 10).add();
                store.fact("Sales").at("Store", "Jena").atHierarchy("Store", "ByKind", "Shop")
                        .value("Amount", 20).add();
            });

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenTheElementCarriesACaption {

        @Test
        void theNameComesBackAndNotTheCaption(World world) {
            assertThatExpression(world, "[Store].[Store].[Berlin].Name").is("Berlin");
            assertThatExpression(world, "[Store].[Store].[City].Name").is("City");
        }
    }

    @Nested
    class WhenTheDimensionHoldsMoreThanOneHierarchy {

        @Test
        void theDimensionAnswersItsOwnName(World world) {
            assertThatExpression(world, "[Store].Name").is("Store");
        }

        @Test
        void theSecondHierarchyAnswersItsOwnName(World world) {
            assertThatExpression(world, "[Store].[ByKind].Name").is("ByKind");
        }

        @Test
        void theHierarchyWithoutANameOfItsOwnAnswersTheNameOfTheDimension(World world) {
            assertThatExpression(world, "[Store].[Store].Name").is("Store");
        }
    }

    @Nested
    class WhenTheMemberIsWorkedOutByAFormula {

        @Test
        void theNameOfTheFormulaComesBack(World world) {
            assertThatExpression(world, "[Measures].[Double].Name").is("Double");
        }
    }

    @Nested
    class WhenTheMemberIsTheOneAboveTheAllMember {

        @Test
        void itIsCalledNull(World world) {
            assertThatExpression(world, "[Store].[Store].[All Store].Parent.Name").isNull();
        }
    }
}
