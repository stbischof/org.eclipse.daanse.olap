/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.provider.parentchild;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A parent-child hierarchy names its levels by a template where it has one (Analysis Services'
 * NamingTemplate): each entry names the level at its place, the last one every level past them, its {@code *}
 * the level's number in two digits, (All) counted as 01: {@code Employee Level 02} below (All), and in a
 * hierarchy without an All member {@code Team Level 01} at the top (MDSCHEMA_LEVELS).
 */
class ParentChildLevelsNamedByATemplateTest {

    private static World world(boolean all, String... template) {
        return World.of(Olap.catalog("HR")
                .dimension("Org", d -> d.hierarchy(h -> {
                    if (all) {
                        h.allMember("All Org");
                    } else {
                        h.noAllMember();
                    }
                    h.level("Employee").parentChild().levelNames(template);
                }))
                .cube("Pay", c -> c.dimension("Org").measure("Salary"))
                .build(), store -> store
                        .fact("Pay").at("Org", "Ann").value("Salary", 100).add()
                        .fact("Pay").at("Org", "Ann", "Bob").value("Salary", 50).add()
                        .fact("Pay").at("Org", "Ann", "Bob", "Cid").value("Salary", 20).add());
    }

    private static List<String> levels(World world) {
        Hierarchy org = world.cube("Pay").getHierarchies().stream().filter(h -> h.getName().equals("Org")).findFirst()
                .orElseThrow();
        return org.getLevels().stream().filter(l -> !l.isAll()).map(Level::getName).toList();
    }

    @Test
    void oneEntryNamesEveryLevelBelowTheAllLevelByItsNumber() {
        try (World world = world(true, "Employee Level *")) {
            assertThat(levels(world)).containsExactly("Employee Level 02", "Employee Level 03", "Employee Level 04");
            assertThat(world.member("[Org].[Org].[Ann].[Bob]").getLevel().getName()).isEqualTo("Employee Level 03");
        }
    }

    @Test
    void withoutAnAllLevelTheTopIsLevelOne() {
        try (World world = world(false, "Team Level *")) {
            assertThat(levels(world)).containsExactly("Team Level 01", "Team Level 02",
                    "Team Level 03");
            assertThat(world.member("[Org].[Org].[Team Level 01].[Ann]").getName()).isEqualTo("Ann");
        }
    }

    @Test
    void eachEntryNamesTheLevelAtItsPlaceTheLastOneTheRest() {
        try (World world = world(true, "(All)", "Chief", "Staff *")) {
            assertThat(levels(world)).containsExactly("Chief", "Staff 03", "Staff 04");
        }
    }
}
