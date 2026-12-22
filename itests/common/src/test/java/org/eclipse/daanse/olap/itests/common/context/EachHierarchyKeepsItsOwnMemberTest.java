/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.itests.common.context;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.common.ConfigConstants;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Two hierarchies of one dimension each hold a member of their own, and the current member of one is never a
 * member of the other.
 *
 * <pre>
 * Calendar     w1   w2
 * ├─ j1        10    -
 * └─ j2         -   20
 * </pre>
 */
class EachHierarchyKeepsItsOwnMemberTest {

    static final World SHOP = shop();

    static World shop() {
        return World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Calendar", d -> d
                    .hierarchy("Year", h -> h.noAllMember().level("Year"))
                    .hierarchy("Week", h -> h.allMember("All Weeks").level("Week"))).measure("Amount"))
            .build(), store -> store
                    .fact("Sales").atHierarchy("Calendar", "Year", "j1").atHierarchy("Calendar", "Week", "w1")
                    .value("Amount", 10).add()
                    .fact("Sales").atHierarchy("Calendar", "Year", "j2").atHierarchy("Calendar", "Week", "w2")
                    .value("Amount", 20).add());
    }

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(SHOP);

    static final String PROBES = "WITH MEMBER [Measures].[Year Member] AS "
            + "'[Calendar].[Year].CurrentMember.UniqueName' MEMBER [Measures].[Week Member] AS "
            + "'[Calendar].[Week].CurrentMember.UniqueName' ";

    @Nested
    class WhenOnlyOneHierarchyStandsOnAnAxis {

        /** Mondrian's reading, with auto-exists off: the other hierarchy stays where it is. */
        @Test
        void theOtherOneStaysOnItsAllMember() {
            try (World world = shop()) {
                world.context().putConfigValue(ConfigConstants.AUTO_EXISTS, false);
                var run = world.run(PROBES + "SELECT {[Measures].[Year Member], [Measures].[Week Member]} ON 0, "
                        + "[Calendar].[Year].[Year].Members ON 1 FROM [Sales]");

                assertThatMdx(run).rows().hasNames("j1", "j2");
                assertThatMdx(run).cell("j1", "Year Member").hasText("[Calendar].[Year].[j1]");
                assertThatMdx(run).cell("j2", "Year Member").hasText("[Calendar].[Year].[j2]");
                assertThatMdx(run).cell("j1", "Week Member").hasText("[Calendar].[Week].[All Weeks]");
                assertThatMdx(run).cell("j2", "Week Member").hasText("[Calendar].[Week].[All Weeks]");
            }
        }

        /** Mondrian's reading, with auto-exists off: a hierarchy without an All member stays on its first root. */
        @Test
        void aHierarchyWithoutAnAllMemberStaysOnItsFirstRootMember() {
            try (World world = shop()) {
                world.context().putConfigValue(ConfigConstants.AUTO_EXISTS, false);
                var run = world.run(PROBES + "SELECT {[Measures].[Year Member], [Measures].[Week Member]} ON 0, "
                        + "[Calendar].[Week].[Week].Members ON 1 FROM [Sales]");

                assertThatMdx(run).rows().hasNames("w1", "w2");
                assertThatMdx(run).cell("w1", "Year Member").hasText("[Calendar].[Year].[j1]");
                assertThatMdx(run).cell("w2", "Year Member").hasText("[Calendar].[Year].[j1]");
                assertThatMdx(run).cell("w2", "Week Member").hasText("[Calendar].[Week].[w2]");
            }
        }

        /**
         * Under auto-exists the other hierarchy follows as far as the rows determine it: here each year has one week
         * and each week one year, so each follows the other (7a, q78b).
         */
        @Test
        void underAutoExistsTheOtherOneFollowsWhereTheRowsDetermineIt(World world) {
            var byYear = world.run(PROBES + "SELECT {[Measures].[Year Member], [Measures].[Week Member]} ON 0, "
                    + "[Calendar].[Year].[Year].Members ON 1 FROM [Sales]");
            assertThatMdx(byYear).cell("j1", "Week Member").hasText("[Calendar].[Week].[w1]");
            assertThatMdx(byYear).cell("j2", "Week Member").hasText("[Calendar].[Week].[w2]");
            var byWeek = world.run(PROBES + "SELECT {[Measures].[Year Member], [Measures].[Week Member]} ON 0, "
                    + "[Calendar].[Week].[Week].Members ON 1 FROM [Sales]");
            assertThatMdx(byWeek).cell("w1", "Year Member").hasText("[Calendar].[Year].[j1]");
            assertThatMdx(byWeek).cell("w2", "Year Member").hasText("[Calendar].[Year].[j2]");
        }

        @Test
        void theHierarchyOfACurrentMemberIsAlwaysTheHierarchyItWasAskedOf(World world) {
            var run = world.run("WITH MEMBER [Measures].[Home Of Year] AS "
                    + "'[Calendar].[Year].CurrentMember.Hierarchy.Name' MEMBER [Measures].[Home Of Week] AS "
                    + "'[Calendar].[Week].CurrentMember.Hierarchy.Name' "
                    + "SELECT {[Measures].[Home Of Year], [Measures].[Home Of Week]} ON 0, "
                    + "[Calendar].[Year].[Year].Members ON 1 FROM [Sales]");

            assertThatMdx(run).cell("j1", "Home Of Year").hasText("Year");
            assertThatMdx(run).cell("j1", "Home Of Week").hasText("Week");
            assertThatMdx(run).cell("j2", "Home Of Year").hasText("Year");
            assertThatMdx(run).cell("j2", "Home Of Week").hasText("Week");
        }
    }

    @Nested
    class WhenBothHierarchiesStandOnAxes {

        @Test
        void aCellShowsWhereBothMembersMeetAndIsEmptyWhereTheyShareNoFact(World world) {
            var run = world.run("SELECT [Calendar].[Week].[Week].Members ON 0, "
                    + "[Calendar].[Year].[Year].Members ON 1 FROM [Sales]");

            assertThatMdx(run).cell("j1", "w1").hasValue(10);
            assertThatMdx(run).cell("j1", "w2").isEmpty();
            assertThatMdx(run).cell("j2", "w1").isEmpty();
            assertThatMdx(run).cell("j2", "w2").hasValue(20);
        }
    }
}
