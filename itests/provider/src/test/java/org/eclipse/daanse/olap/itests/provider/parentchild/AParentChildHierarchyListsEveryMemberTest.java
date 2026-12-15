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

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A parent-child hierarchy shows a level per depth, and its Members list every member of every depth in the order of
 * the hierarchy, not only those of the first depth.
 *
 * <pre>
 * Ann
 *   Bob
 *     Cid
 *   Dan
 * Eve
 * </pre>
 */
class AParentChildHierarchyListsEveryMemberTest {

    static final World HR = World.of(Olap.catalog("HR")
            .cube("Pay", c -> c.dimension("Org",
                    d -> d.hierarchy(h -> h.allMember("All Org").level("Employee").parentChild()))
                    .measure("Salary"))
            .build(), store -> store
                    .fact("Pay").at("Org", "Ann").value("Salary", 100).add()
                    .fact("Pay").at("Org", "Ann", "Bob").value("Salary", 50).add()
                    .fact("Pay").at("Org", "Ann", "Bob", "Cid").value("Salary", 20).add()
                    .fact("Pay").at("Org", "Ann", "Dan").value("Salary", 30).add()
                    .fact("Pay").at("Org", "Eve").value("Salary", 70).add());

    @AfterAll
    static void close() {
        HR.close();
    }

    private static List<String> rows(String set) {
        return HR.run("SELECT {[Measures].[Salary]} ON 0, " + set + " ON 1 FROM [Pay]").view().orElseThrow()
                .axis(1).orElseThrow().uniqueNames();
    }

    @Test
    void theMembersOfTheHierarchyAreEveryDepth() {
        assertThat(rows("[Org].[Org].Members")).containsExactly("[Org].[Org].[All Org]", "[Org].[Org].[Ann]",
                "[Org].[Org].[Ann].[Bob]", "[Org].[Org].[Ann].[Bob].[Cid]", "[Org].[Org].[Ann].[Dan]",
                "[Org].[Org].[Eve]");
    }

    @Test
    void aMemberByItsPlaceInThatList() {
        assertThat(rows("{[Org].[Org].Members.Item(3)}")).containsExactly("[Org].[Org].[Ann].[Bob].[Cid]");
    }
}
