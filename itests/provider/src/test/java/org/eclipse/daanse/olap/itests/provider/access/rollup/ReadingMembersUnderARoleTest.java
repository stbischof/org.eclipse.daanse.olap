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
package org.eclipse.daanse.olap.itests.provider.access.rollup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The reader of a connection with a role answers parent and children for every member it hands out, and says
 * how far the role reaches into each of them.
 *
 * <pre>
 * Area                  Line             Amount
 * All Area              All Line
 * ├─ North   granted    ├─ Hammer  granted   1
 * │  ├─ Ashby  locked   ├─ Saw               2
 * │  └─ Barrow          └─ Kite              4
 * └─ South
 *    └─ Crewe
 * </pre>
 */
class ReadingMembersUnderARoleTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Area", d -> d.hierarchy(h -> h.level("Region").level("Town")))
                    .dimension("Line", d -> d.hierarchy(h -> h.level("Item")))
                    .measure("Amount"))
            .role("Partial", r -> r.catalog(Access.Catalog.NONE).cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Area]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Area].[North]", Access.Member.ALL)
                            .member("[Area].[North].[Ashby]", Access.Member.NONE))
                    .hierarchy("[Line]", Access.Hierarchy.CUSTOM, h -> h
                            .rollup(Access.Rollup.PARTIAL)
                            .member("[Line].[Hammer]", Access.Member.ALL))))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Area", "North", "Ashby").at("Line", "Hammer").value("Amount", 1).add()
                .fact("Sales").at("Area", "North", "Barrow").at("Line", "Saw").value("Amount", 2).add()
                .fact("Sales").at("Area", "South", "Crewe").at("Line", "Kite").value("Amount", 4).add());
    }

    static List<Member> visibleMembers(CatalogReader reader) {
        List<Member> found = new ArrayList<>();
        for (Cube cube : reader.getCubes()) {
            for (Dimension dimension : reader.getCubeDimensions(cube)) {
                for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                    collect(reader, reader.getHierarchyRootMembers(hierarchy), found);
                }
            }
        }
        return found;
    }

    static void collect(CatalogReader reader, List<Member> members, List<Member> found) {
        for (Member member : members) {
            found.add(member);
            collect(reader, reader.getMemberChildren(member), found);
        }
    }

    static Member namedInAll(CatalogReader reader, String name) {
        return visibleMembers(reader).stream().filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
    }

    @Nested
    class WhenTheRoleRestrictsBothHierarchies {

        @Test
        void everyMemberItHandsOutHasAChildrenListOfItsOwn() {
            try (World world = shop()) {
                CatalogReader reader = world.reader("Partial");

                assertThat(visibleMembers(reader)).isNotEmpty()
                        .allSatisfy(member -> assertThat(reader.getMemberChildren(member)).isNotNull());
            }
        }

        @Test
        void aRootHasNoParentMemberWhileEveryOtherMemberHasAVisibleOne() {
            try (World world = shop()) {
                CatalogReader reader = world.reader("Partial");
                List<Member> visible = visibleMembers(reader);

                assertThat(reader.getMemberParent(namedInAll(reader, "All Area"))).isNull();
                assertThat(reader.getMemberParent(namedInAll(reader, "Barrow"))).isNotNull();
                assertThat(visible).allSatisfy(member -> {
                    Member parent = reader.getMemberParent(member);
                    assertThat(parent == null || visible.contains(parent)).isTrue();
                });
            }
        }

        @Test
       void theChildrenWithDetailsSayHowFarTheRoleReachesIntoEachOfThem() {
            try (World world = shop()) {
                CatalogReader reader = world.reader("Partial");

                assertThat(accessByName(reader, "All Area")).containsEntry("North", AccessMember.CUSTOM);
                assertThat(accessByName(reader, "North")).containsEntry("Barrow", AccessMember.ALL);
            }
        }
    }

    private static Map<String, AccessMember> accessByName(CatalogReader reader, String parent) {
        Map<String, AccessMember> byName = new LinkedHashMap<>();
        reader.getMemberChildrenWithDetails(namedInAll(reader, parent), null)
                .forEach((member, access) -> byName.put(member.getName(), access));
        return byName;
    }
}
