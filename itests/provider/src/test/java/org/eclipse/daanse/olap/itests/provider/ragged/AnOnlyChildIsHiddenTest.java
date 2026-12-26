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
package org.eclipse.daanse.olap.itests.provider.ragged;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.HideMember;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * The two hide rules of Analysis Services for an only child (HideMemberIf OnlyChildWithParentName,
 * OnlyChildWithNoName): a member is hidden where it is its parent's only child and repeats the parent's
 * name, or has none. A member with the same name or none among siblings stays -- it is a step the data does take.
 *
 * <pre>
 * Place > Country > Region (only child with parent's name hidden) > City
 *   VA > VA > Rome          (only child, parent's name: hidden)
 *   DE > DE > Berlin, DE > North > Jena   (named like the parent, but not alone: shown)
 * Spot  > Country > Region (only child with no name hidden) > City
 *   US > "" > Boston        (only child, no name: hidden)
 *   FR > "" > Paris, FR > South > Nice    (no name, but not alone: shown)
 * </pre>
 */
class AnOnlyChildIsHiddenTest {

    static final CatalogDef GEO = Olap.catalog("Geo")
            .cube("Sales", c -> c
                    .dimension("Place", d -> d.hierarchy(h -> h.allMember("All Place").ragged().level("Country")
                            .level("Region", l -> l.hideMemberIf(HideMember.ONLY_CHILD_WITH_PARENT_NAME)).level("City")))
                    .dimension("Spot", d -> d.hierarchy(h -> h.allMember("All Spot").ragged().level("Country")
                            .level("Region", l -> l.hideMemberIf(HideMember.ONLY_CHILD_WITH_NO_NAME)).level("City")))
                    .measure("Amount"))
            .build();

    static World geo() {
        return World.of(GEO, store -> store
                .fact("Sales").at("Place", "VA", "VA", "Rome").at("Spot", "US", "", "Boston").value("Amount", 3).add()
                .fact("Sales").at("Place", "DE", "DE", "Berlin").at("Spot", "FR", "", "Paris").value("Amount", 7).add()
                .fact("Sales").at("Place", "DE", "North", "Jena").at("Spot", "FR", "South", "Nice").value("Amount", 10)
                .add());
    }

    static List<String> rows(World world, String set) {
        return world.run("SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]").view().orElseThrow()
                .axis(1).orElseThrow().uniqueNames();
    }

    @Test
    void anOnlyChildWithItsParentsNameIsHiddenAndANamesakeAmongSiblingsIsNot() {
        try (World world = geo()) {
            assertThat(rows(world, "[Place].[Place].[VA].Children")).containsExactly("[Place].[Place].[VA].[Rome]");
            assertThat(rows(world, "[Place].[Place].[DE].Children"))
                    .containsExactly("[Place].[Place].[DE].[DE]", "[Place].[Place].[DE].[North]");
        }
    }

    @Test
    void anOnlyChildWithNoNameIsHiddenAndANamelessOneAmongSiblingsIsNot() {
        try (World world = geo()) {
            assertThat(rows(world, "[Spot].[Spot].[US].Children")).containsExactly("[Spot].[Spot].[US].[Boston]");
            assertThat(rows(world, "[Spot].[Spot].[FR].Children")).hasSize(2);
        }
    }
}
