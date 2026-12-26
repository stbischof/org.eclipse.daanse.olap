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
package org.eclipse.daanse.olap.itests.provider.access;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.Expect.empty;
import static org.eclipse.daanse.olap.testkit.result.Expect.expect;
import static org.eclipse.daanse.olap.testkit.result.Expect.value;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;
import java.util.Optional;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.RoleBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.ElementInfo;
import org.eclipse.daanse.olap.metadata.model.Grants;
import org.eclipse.daanse.olap.metadata.model.RoleDef;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A role sees what it was granted; the roles Full, Partial and Hidden see DE without Jena and differ in what the
 * cells above Jena show.
 *
 * <pre>
 * Store            Amount   (Channel: Web for every fact; cube Secret with measure Bonus)
 * └─ All Store       70
 *    ├─ DE           30
 *    │  ├─ Berlin    10
 *    │  └─ Jena      20
 *    └─ FR           40
 *       └─ Paris     40
 * </pre>
 */
class RoleTest {

    static final String ALL_STORES = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].Members ON 1 FROM [Sales]";

    static void seesGermanyWithoutJena(RoleBuilder role, Access.Rollup rollup) {
        role.cube("Sales", Access.Cube.ALL, c -> c.hierarchy("[Store]", Access.Hierarchy.CUSTOM, h -> h
                .rollup(rollup)
                .member("[Store].[DE]", Access.Member.ALL)
                .member("[Store].[DE].[Jena]", Access.Member.NONE)));
    }

    static final RoleDef TENANT = new RoleDef("tenant-7", Access.Catalog.NONE,
            List.of(new Grants.CubeGrant("Sales", Access.Cube.ALL, List.of(), List.of(new Grants.HierarchyGrant(
                    "[Store]", Access.Hierarchy.CUSTOM, null, null, Access.Rollup.PARTIAL,
                    List.of(new Grants.MemberGrant("[Store].[FR]", Access.Member.ALL)))))),
            List.of(), ElementInfo.DEFAULT);

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                    .dimension("Channel", d -> d.hierarchy(h -> h.level("Channel")))
                    .measure("Amount"))
            .cube("Secret", c -> c.measure("Bonus"))
            .role("Full", r -> seesGermanyWithoutJena(r, Access.Rollup.FULL))
            .role("Partial", r -> seesGermanyWithoutJena(r, Access.Rollup.PARTIAL))
            .role("Hidden", r -> seesGermanyWithoutJena(r, Access.Rollup.HIDDEN))
            .role("Cities", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Store]", Access.Hierarchy.CUSTOM, h -> h.topLevel("[Store].[City]"))))
            .role("Countries", r -> r.catalog(Access.Catalog.ALL).cube("Sales", Access.Cube.CUSTOM, c -> c
                    .dimension("[Store]", Access.Cube.ALL)
                    .hierarchy("[Store]", Access.Hierarchy.CUSTOM, h -> h
                            .topLevel("[Store].[Country]").bottomLevel("[Store].[Country]")
                            .member("[Store].[DE]", Access.Member.ALL)
                            .member("[Store].[FR]", Access.Member.NONE))))
            .role("StoreOnly", r -> r.cube("Sales", Access.Cube.CUSTOM, c -> c
                    .dimension("[Store]", Access.Cube.ALL).dimension("[Measures]", Access.Cube.ALL)))
            .role("NoChannel", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .dimension("[Channel]", Access.Cube.NONE)))
            .role("French", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Store]", Access.Hierarchy.CUSTOM, h -> h
                            .member("[Store].[FR]", Access.Member.ALL))))
            .unionRole("Both", "Partial", "French")
            .build(), store -> store
                    .fact("Sales").at("Store", "DE", "Berlin").at("Channel", "Web").value("Amount", 10).add()
                    .fact("Sales").at("Store", "DE", "Jena").at("Channel", "Web").value("Amount", 20).add()
                    .fact("Sales").at("Store", "FR", "Paris").at("Channel", "Web").value("Amount", 40).add())
            .access(name -> name.equals("tenant-7") ? Optional.of(TENANT) : Optional.empty()));

    @Nested
    class WhenARoleSeesGermanyWithoutJena {

        @Test
        void theAxisShowsOnlyTheGrantedMembers(World world) {
            assertThatMdx(world.run(ALL_STORES, "Full")).rows().hasNames("All Store", "DE", "Berlin");
        }

        @Test
        void aHiddenMemberCannotBeNamed(World world) {
            assertThatMdx(world.run("SELECT {[Store].[DE].[Jena]} ON 0 FROM [Sales]", "Full"))
                    .failed().withMessageContaining("Jena");
        }

        @Test
        void aCubeWithoutGrantCannotBeQueriedAndTheReaderListsOnlyTheGrantedOnes(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Bonus]} ON 0 FROM [Secret]", "Full")).failed()
                    .withMessageContaining("Secret");
            Assertions.assertThat(world.reader("Full").getCubes())
                    .extracting(Cube::getName).containsExactly("Sales");
            Assertions.assertThat(world.reader().getCubes())
                    .extracting(Cube::getName).contains("Sales", "Secret");
        }

        @Test
        void fullRollupShowsTheWholeValueAboveWhatIsHidden(World world) {
            assertThatMdx(world.run(ALL_STORES, "Full")).matches(expect()
                    .at("All Store", "Amount", value(70))
                    .at("DE", "Amount", value(30))
                    .at("Berlin", "Amount", value(10)));
        }

        @Test
        void partialRollupShowsOnlyWhatTheRoleSees(World world) {
            QueryOutcome run = world.run(ALL_STORES, "Partial");

            assertThatMdx(run).rows().hasNames("All Store", "DE", "Berlin");
            assertThatMdx(run).values(10, 10, 10);
        }

        @Test
        void hiddenRollupShowsNothingAboveWhatIsHidden(World world) {
            assertThatMdx(world.run(ALL_STORES, "Hidden")).matches(expect()
                    .at("All Store", "Amount", empty())
                    .at("DE", "Amount", empty())
                    .at("Berlin", "Amount", value(10)));
        }
    }

    @Nested
    class WhenARoleStartsBelowTheTop {

        @Test
        void theMembersOfTheHierarchyBeginAtTheTopLevelOfTheRole(World world) {
            assertThatMdx(world.run(ALL_STORES, "Cities")).rows().hasNames("Berlin", "Jena", "Paris");
        }

        @Test
        void whatLiesAboveTheTopLevelCannotBeNamed(World world) {
            assertThatMdx(world.run("SELECT {[Store].[Store].[All Store]} ON 0 FROM [Sales]", "Countries"))
                    .failed().withMessageContaining("All Store");
        }

        @Test
        void betweenTopAndBottomLevelOnlyTheGrantedMembersRemain(World world) {
            assertThatMdx(world.run(ALL_STORES, "Countries")).rows().hasNames("DE");
        }
    }

    @Nested
    class WhenARoleHidesADimension {

        @Test
        void theDimensionCannotBeQueried(World world) {
            assertThatMdx(world.run("SELECT [Channel].[Channel].Members ON 0 FROM [Sales]", "NoChannel")).failed()
                    .withMessageContaining("Channel");
        }

        /**
         * Under a custom cube grant only a dimension with a grant of its own can be named. A dimension
         * without one falls back to the catalog grant: with the catalog ALL, as the role Countries has it, it
         * is open; StoreOnly grants nothing on the catalog.
         */
        @Test
        void underACustomCubeOnlyADimensionWithItsOwnGrantCanBeNamed(World world) {
            assertThatMdx(world.run("SELECT [Channel].[Channel].Members ON 0 FROM [Sales]", "StoreOnly")).failed()
                    .withMessageContaining("Channel");
            assertThatMdx(world.run("SELECT [Store].[Store].[Country].Members ON 0 FROM [Sales]", "StoreOnly"))
                    .columns().hasNames("DE", "FR");
            assertThatMdx(world.run("SELECT [Channel].[Channel].Members ON 0 FROM [Sales]", "Countries"))
                    .columns().hasNames("All Channel", "Web");
        }

        @Test
        void theCellsStillHoldEveryFact(World world) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]", "NoChannel"))
                    .cell(on("Measures", "Amount")).hasValue(70);
        }
    }

    @Nested
    class WhenRolesAreCombined {

        @Test
        void aUnionSeesWhatAnyOfItsRolesSees(World world) {
            assertThatMdx(world.run(ALL_STORES, "Both")).rows().hasNames("All Store", "DE", "Berlin", "FR", "Paris");
        }
    }

    @Nested
    class WhenARoleComesFromAnAccessSource {

        @Test
        void theRoleOfTheSourceSeesWhatItGrants(World world) {
            QueryOutcome run = world.run(ALL_STORES, "tenant-7");

            assertThatMdx(run).rows().hasNames("All Store", "FR", "Paris");
            assertThatMdx(run).cell("All Store", "Amount").hasValue(40);
        }

        @Test
        void aRoleNobodyKnowsIsRefusedByName(World world) {
            assertThatThrownBy(() -> world.run(ALL_STORES, "nobody")).hasMessageContaining("nobody");
        }
    }
}
