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
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A role names where a hierarchy stands for it (SSAS: the DefaultMember of a dimension permission's attribute
 * permission): a query that names nothing of the hierarchy stands at that member, not at the all member
 * and not at the aggregate of the roots the role sees (that rule holds only where the role names none). A role cannot stand
 * at a member it does not see; that is an error that names the role.
 *
 * <pre>
 * Geo        Amount
 *   DE         30   (Berlin 10, Jena 20)
 *   FR          5
 *   US          7
 * </pre>
 */
class ARoleNamesItsDefaultMemberTest {

    private static CatalogDef shop(String defaultOfPartial) {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                        .measure("Amount"))
                .role("Everything", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                        .hierarchy("[Geo]", Access.Hierarchy.ALL, h -> h.defaultMember("[Geo].[Geo].[FR]"))))
                .role("Partial", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                        .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h
                                .member("[Geo].[DE]", Access.Member.ALL)
                                .member("[Geo].[FR]", Access.Member.ALL)
                                .defaultMember(defaultOfPartial))))
                .role("Also France", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                        .hierarchy("[Geo]", Access.Hierarchy.ALL, h -> h.defaultMember("[Geo].[Geo].[FR]"))))
                .unionRole("Agreeing", "Everything", "Also France")
                .unionRole("Disagreeing", "Everything", "Partial")
                .build();
    }

    private static World world(String defaultOfPartial) {
        return World.of(shop(defaultOfPartial), store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").value("Amount", 20).add()
                .fact("Sales").at("Geo", "FR", "Paris").value("Amount", 5).add()
                .fact("Sales").at("Geo", "US", "Boston").value("Amount", 7).add());
    }

    private static final String AMOUNT = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    @Test
    void aRoleThatSeesEverythingStandsAtTheMemberItNames() {
        try (World world = world("[Geo].[Geo].[DE]")) {
            assertThatMdx(world.run(AMOUNT)).cell(on("Measures", "Amount")).hasValue(42);
            assertThatMdx(world.run(AMOUNT, "Everything")).cell(on("Measures", "Amount")).hasValue(5);
            assertThatMdx(world.run("WITH MEMBER [Measures].[Where] AS [Geo].[Geo].DefaultMember.UniqueName "
                    + "SELECT {[Measures].[Where]} ON 0 FROM [Sales]", "Everything"))
                    .cell(on("Measures", "Where")).hasValue("[Geo].[Geo].[FR]");
        }
    }

    @Test
    void aRoleThatSeesSeveralRootsStandsAtTheOneItNamesNotAtTheirAggregate() {
        try (World world = world("[Geo].[Geo].[DE]")) {
            assertThatMdx(world.run(AMOUNT, "Partial")).cell(on("Measures", "Amount")).hasValue(30);
        }
    }

    /**
     * A union stands where the roles that name a member agree, and nowhere special where they disagree -- whichever
     * role came first would otherwise decide.
     */
    @Test
    void aUnionStandsWhereItsRolesAgree() {
        try (World world = world("[Geo].[Geo].[DE]")) {
            assertThatMdx(world.run(AMOUNT, "Agreeing")).cell(on("Measures", "Amount")).hasValue(5);
            assertThatMdx(world.run(AMOUNT, "Disagreeing")).cell(on("Measures", "Amount")).hasValue(42);
        }
    }

    @Test
    void aRoleCannotStandAtAMemberItDoesNotSee() {
        assertThatThrownBy(() -> {
            try (World world = world("[Geo].[Geo].[US]")) {
                world.run(AMOUNT, "Partial");
            }
        }).hasStackTraceContaining("Partial").hasStackTraceContaining("[Geo].[Geo].[US]");
    }
}
