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
import static org.eclipse.daanse.olap.testkit.world.MetadataAssert.thatCube;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A unique name spells out the way to an element: the dimension, then the hierarchy, then the level or the
 * members down to it.
 *
 * <pre>
 * Sales
 * ├── [Store]
 * │   ├── [Store].[Store]                      levels: (All), Country, City
 * │   │   └── All Store                        Amount=30
 * │   │       └── DE                           Amount=30
 * │   │           ├── Berlin                   Amount=10
 * │   │           └── Jena                     Amount=20
 * │   └── [Store].[ByKind]
 * │       └── All Kinds  └── Shop              Amount=30
 * └── [Measures].[Amount]
 * </pre>
 */
class UniqueNameOfAnElementTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d
                            .hierarchy(h -> h.allMember("All Store").level("Country").level("City"))
                            .hierarchy("ByKind", h -> h.allMember("All Kinds").level("Sort")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Store", "DE", "Berlin").atHierarchy("Store", "ByKind", "Shop")
                    .value("Amount", 10).add()
                    .fact("Sales").at("Store", "DE", "Jena").atHierarchy("Store", "ByKind", "Shop")
                    .value("Amount", 20).add());

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenTheElementIsADimensionOrAHierarchy {

        @Test
        void theDimensionIsNamedOnItsOwn(World world) {
            thatCube(world, "Sales").dimension("Store").hasUniqueName("[Store]");
        }

        @Test
        void aHierarchyCarriesTheDimensionBeforeItsOwnName(World world) {
            assertThatExpression(world, "[Store].[ByKind].UniqueName").is("[Store].[ByKind]");
        }

        @Test
        void aHierarchyOfTheNameOfItsDimensionSpellsBothOut(World world) {
            assertThatExpression(world, "[Store].[Store].UniqueName").is("[Store].[Store]");
        }

        @Test
        void theHierarchyOfADeepMemberSpellsBothOutAsWell(World world) {
            assertThatExpression(world, "[Store].[Store].[DE].[Berlin].Hierarchy.UniqueName").is("[Store].[Store]");
        }
    }

    @Nested
    class WhenTheElementIsALevel {

        @Test
        void theLevelCarriesItsHierarchyBeforeIt(World world) {
            assertThatExpression(world, "[Store].[Store].[City].UniqueName").is("[Store].[Store].[City]");
        }

        @Test
        void theLevelOfTheAllMemberIsCalledAll(World world) {
            assertThatExpression(world, "[Store].[Store].[All Store].Level.UniqueName").is("[Store].[Store].[(All)]");
        }
    }

    @Nested
    class WhenTheElementIsAMember {

        @Test
        void everyMemberFromTheAllMemberDownIsSpelledOut(World world) {
            assertThatExpression(world, "[Store].[Store].[All Store].UniqueName").is("[Store].[Store].[All Store]");
            assertThatExpression(world, "[Store].[Store].[DE].[Berlin].UniqueName")
                    .is("[Store].[Store].[DE].[Berlin]");
        }

        @Test
        void theMemberBelowAMeasureIsNamedNullInTheMeasures(World world) {
            assertThatExpression(world, "[Measures].[Amount].FirstChild.UniqueName").isNull();
        }
    }
}
