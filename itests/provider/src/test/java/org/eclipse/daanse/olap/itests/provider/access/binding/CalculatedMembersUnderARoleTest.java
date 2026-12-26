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
package org.eclipse.daanse.olap.itests.provider.access.binding;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The reader of a connection with a role lists the calculated members of the hierarchies that role may see,
 * and a reader without access control lists them all again.
 *
 * <pre>
 * Sales                        Other
 * ├─ Measures: Amount          └─ Measures: Bonus
 * │  ├─ Double                    └─ Extra
 * │  ├─ Triple
 * │  └─ Half
 * ├─ Area:  Both Towns   the role may see this hierarchy
 * └─ Line:  Both Items   the role may not
 * </pre>
 */
class CalculatedMembersUnderARoleTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Area", d -> d.hierarchy(h -> h.level("Town")))
                    .dimension("Line", d -> d.hierarchy(h -> h.level("Item")))
                    .measure("Amount")
                    .calculatedMember("Double", "[Measures].[Amount] * 2")
                    .calculatedMember("Triple", "[Measures].[Amount] * 3")
                    .calculatedMember("Half", "[Measures].[Amount] / 2")
                    .calculatedMember("Both Towns", "1", m -> m.hierarchy("[Area]"))
                    .calculatedMember("Both Items", "1", m -> m.hierarchy("[Line]")))
            .cube("Other", c -> c.measure("Bonus").calculatedMember("Extra", "[Measures].[Bonus] * 2"))
            .role("Tenant", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Line]", Access.Hierarchy.NONE)))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Area", "Ashby").at("Line", "Hammer").value("Amount", 1).add()
                .fact("Other").value("Bonus", 9).add());
    }

    static Hierarchy hierarchy(World world, String mdx) {
        OlapElement element = world.reader().lookupCompound(world.cube("Sales"),
                Util.parseIdentifier(mdx), true,
                DataType.HIERARCHY);
        return (Hierarchy) element;
    }

    @Nested
    class WhenTheRoleLocksOneOfTheHierarchies {

        @Test
       void theCalculatedMembersOfTheLockedHierarchyAreNotListed() {
            try (World world = shop()) {
                Hierarchy line = hierarchy(world, "[Line]");

                assertThat(world.reader("Tenant").getCalculatedMembers(line)).isEmpty();
            }
        }

        @Test
        void theCalculatedMembersOfAnAllowedHierarchyAreListed() {
            try (World world = shop()) {
                Hierarchy area = hierarchy(world, "[Area]");

                assertThat(world.reader("Tenant").getCalculatedMembers(area))
                        .extracting(Member::getName).containsExactly("Both Towns");
            }
        }

        @Test
       void theWholeListLeavesOutTheLockedHierarchyAndTheOtherCube() {
            try (World world = shop()) {
                assertThat(world.reader("Tenant").getCalculatedMembers()).extracting(Member::getName)
                        .containsExactlyInAnyOrder("Double", "Triple", "Half", "Both Towns");
            }
        }

        @Test
       void theListPerLevelLeavesOutTheLockedHierarchyToo() {
            try (World world = shop()) {
                Hierarchy line = hierarchy(world, "[Line]");

                assertThat(world.reader("Tenant").getCalculatedMembers(line.getLevels().getFirst())).isEmpty();
            }
        }

        @Test
        void aReaderWithoutAccessControlListsTheLockedOnesAgain() {
            try (World world = shop()) {
                CatalogReader everything = world.reader("Tenant").withoutAccessControl();

                assertThat(everything.getCalculatedMembers(hierarchy(world, "[Line]")))
                        .extracting(Member::getName).containsExactly("Both Items");
            }
        }
    }
}
