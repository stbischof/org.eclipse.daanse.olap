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
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Dimensions reaches a hierarchy of the cube by its place or by its name.
 *
 * <pre>
 * Sales
 * ├── [Measures].[Amount]              place 0
 * ├── [Store].[Store]                  place 1
 * │   └── All Store                    Amount=30
 * │       ├── Berlin                   Amount=10
 * │       ├── Jena                     Amount=20
 * │       └── Lyon                     no facts
 * ├── [Store].[ByKind]                 place 2
 * │   └── All Kinds  └── Shop
 * ├── [Period].[Period]                place 3
 * │   └── All Period └── 2024
 * └── [Kind].[Kind]                    place 4, hidden from the role Blind
 *     └── All Kind   └── Food
 * </pre>
 */
class DimensionsByIndexOrNameTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d
                            .hierarchy(h -> h.allMember("All Store").level("City"))
                            .hierarchy("ByKind", h -> h.allMember("All Kinds").level("Sort")))
                    .dimension("Period", d -> d.hierarchy(h -> h.allMember("All Period").level("Year")))
                    .dimension("Kind", d -> d.hierarchy(h -> h.allMember("All Kind").level("Kind")))
                    .measure("Amount"))
            .role("Blind", r -> r.cube("Sales", Access.Cube.ALL,
                    g -> g.hierarchy("[Kind].[Kind]", Access.Hierarchy.NONE)))
            .build(), store -> {
                store.members("Store").add("Lyon");
                store.fact("Sales").at("Store", "Berlin").atHierarchy("Store", "ByKind", "Shop")
                        .at("Period", "2024").at("Kind", "Food").value("Amount", 10).add();
                store.fact("Sales").at("Store", "Jena").atHierarchy("Store", "ByKind", "Shop")
                        .at("Period", "2024").at("Kind", "Food").value("Amount", 20).add();
            });

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenThePlaceIsGiven {

        @ParameterizedTest(name = "place {0} is {1}")
        @CsvSource({ "0, [Measures]", "1, [Store].[Store]", "2, [Store].[ByKind]", "3, [Period].[Period]",
                "4, [Kind].[Kind]" })
        void theHierarchyAtThatPlaceComesBack(int place, String uniqueName, World world) {
            assertThatExpression(world, "Dimensions(" + place + ").UniqueName").is(uniqueName);
        }

        @ParameterizedTest(name = "place {0} is refused")
        @ValueSource(ints = { -1, 5, 9 })
        void aPlaceOutsideTheCubeNamesTheIndexItWasGiven(int place, World world) {
            assertThatExpression(world, "Dimensions(" + place + ").UniqueName").fails()
                    .withMessageContaining("'" + place + "'").withMessageContaining("out of bounds");
        }
    }

    @Nested
    class WhenTheNameIsGiven {

        @ParameterizedTest(name = "{0} is {1}")
        @CsvSource({ "[ByKind], [Store].[ByKind]", "[Store].[ByKind], [Store].[ByKind]",
                "[Period], [Period].[Period]", "[Measures], [Measures]" })
        void theHierarchyOfThatNameComesBack(String name, String uniqueName, World world) {
            assertThatExpression(world, "Dimensions(\"" + name + "\").UniqueName").is(uniqueName);
        }

        @Test
        void anUnknownNameNamesWhatWasAskedFor(World world) {
            assertThatExpression(world, "Dimensions(\"[Nope]\").UniqueName").fails()
                    .withMessageContaining("[Nope]").withMessageContaining("not found");
        }

        @Test
        void aNameThatIsNoHierarchyIsRefusedAsWell(World world) {
            assertThatExpression(world, "Dimensions(\"[Store]\").UniqueName").fails()
                    .withMessageContaining("not found");
        }
    }

    @Nested
    class WhenTheHierarchyItReachesIsAskedFurther {

        @Test
        void itsNameNeedsNoMemberOfTheQuery(World world) {
            assertThatExpression(world, "Dimensions(1).Name").is("Store");
            assertThatExpression(world, "Dimensions(1).Name").where("[Store].[Store].[Jena]").is("Store");
        }

        @Test
        void itsCurrentMemberFollowsTheQuery(World world) {
            assertThatExpression(world, "Dimensions(1).CurrentMember.UniqueName")
                    .is("[Store].[Store].[All Store]");
            assertThatExpression(world, "Dimensions(1).CurrentMember.UniqueName").where("[Store].[Store].[Jena]")
                    .is("[Store].[Store].[Jena]");
        }
    }

    @Nested
    class WhenARoleHidesAHierarchy {

        /** A hierarchy the role may not see is unknown to Dimensions, by its place and by its name. */
        @Test
        void itIsUnknownToThatRole(World world) {
            assertThatExpression(world, "Dimensions(4).UniqueName", "Blind").fails().withMessageContaining("out of bounds");
            assertThatExpression(world, "Dimensions(\"[Kind].[Kind]\").UniqueName", "Blind").fails()
                    .withMessageContaining("not found");
        }
    }
}
