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
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A hierarchy asked for a member caption stands for its current member, which without a query context is
 * its default member.
 *
 * <pre>
 * Sales
 * ├── [Period].[Period]                      no all member, default 2024
 * │   ├── 2024 caption "Year 2024"           Amount=10
 * │   └── 2025                               Amount=20
 * ├── [Period].[Weekly]
 * │   └── All Weeks                          Amount=30
 * │       └── W1                             Amount=30
 * ├── [Store].[Store]
 * │   └── All Store                          Amount=30
 * │       ├── Berlin                         Amount=10
 * │       └── Jena                           Amount=20
 * └── [Measures].[Amount]
 * </pre>
 */
class CaptionOfTheCurrentMemberTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Period", d -> d
                            .hierarchy(h -> h.noAllMember().level("Year"))
                            .hierarchy("Weekly", h -> h.allMember("All Weeks").level("Week")))
                    .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("City")))
                    .measure("Amount"))
            .build(), store -> {
                store.members("Period").addPath(MemberSpec.of("2024").caption("Year 2024"));
                store.members("Period").add("2025");
                store.members("Period", "Weekly").add("W1");
                store.fact("Sales").at("Period", "2024").atHierarchy("Period", "Weekly", "W1")
                        .at("Store", "Berlin").value("Amount", 10).add();
                store.fact("Sales").at("Period", "2025").atHierarchy("Period", "Weekly", "W1")
                        .at("Store", "Jena").value("Amount", 20).add();
            });

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    @Nested
    class WhenTheHierarchyHasNoAllMember {

        @Test
        void theCaptionOfTheTopMemberComesBack(World world) {
            assertThatExpression(world, "[Period].[Period].Member_Caption").is("Year 2024");
        }

        @Test
        void theCurrentMemberSpelledOutAnswersTheSame(World world) {
            assertThatExpression(world, "[Period].[Period].CurrentMember.Member_Caption").is("Year 2024");
        }

        @Test
        void theSlicerMovesTheMemberItStandsFor(World world) {
            assertThatExpression(world, "[Period].[Period].Member_Caption")
                    .where("[Period].[Period].[2025]").is("2025");
        }
    }

    @Nested
    class WhenTheHierarchyHasAnAllMember {

        @Test
        void theCaptionOfTheAllMemberComesBack(World world) {
            assertThatExpression(world, "[Period].[Weekly].Member_Caption").is("All Weeks");
        }
    }

    @Nested
    class WhenTheDimensionHasOneHierarchy {

        @Test
        void theDimensionStandsForThatHierarchy(World world) {
            assertThatExpression(world, "[Store].Member_Caption").is("All Store");
        }
    }

    @Nested
    class WhenTheDimensionHasTwoHierarchies {

        /**
         * A dimension with two hierarchies stands for neither: the query is refused in the words of SSAS, naming the
         * hierarchies to choose from (Mondrian 3 in SSAS naming and Mondrian 4 refuse too).
         */
        @Test
        void theDimensionIsRefusedNamingItsHierarchies(World world) {
            MdxAssert.that(world,
                    "WITH MEMBER [Measures].[C] AS '[Period].Member_Caption' SELECT {[Measures].[C]} ON 0 FROM [Sales]")
                    .fails().withMessageContaining("The 'Period' dimension contains more than one hierarchy,"
                            + " therefore the hierarchy must be explicitly specified")
                    .withMessageContaining("[Period].[Period]");
        }
    }

    @Nested
    class WhenTheCaptionIsAskedForAsAProperty {

        @Test
        void theHierarchyAnswersTheCaptionOfItsCurrentMember(World world) {
            assertThatExpression(world, "[Period].[Period].Properties(\"MEMBER_CAPTION\")").is("Year 2024");
        }

        @Test
        void theCurrentMemberAnswersItsCaption(World world) {
            assertThatExpression(world, "[Period].[Weekly].CurrentMember.Properties(\"MEMBER_CAPTION\")")
                    .is("All Weeks");
        }
    }
}
