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
package org.eclipse.daanse.olap.itests.provider.ragged;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.HideMember;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * A level hides a member that repeats the name of its parent or has no name; a city is named by its visible ancestors.
 */
class AMemberALevelHidesIsSkippedTest {

    static final World SHOP = World.of(Olap.catalog("Shop")
            .description("A shop that sells in Jena, Haifa and Vatican City; Israel has no states, the state of the"
                    + " Vatican has no name.")
            .cube("Sales", c -> c.description("What the shop sold, by place.")
                    .dimension("Geo", d -> d.description("Country, state and city; a state named like its country is"
                            + " hidden.").hierarchy(h -> h.allMember("All Geo")
                    .level("Country")
                    .level("State", l -> l.hideMemberIf(HideMember.IF_PARENTS_NAME))
                    .level("City")))
                    .dimension("Place", d -> d.description("Country, state and city; a state without a name is hidden.")
                            .hierarchy(h -> h.allMember("All Place")
                            .level("Country")
                            .level("State", l -> l.hideMemberIf(HideMember.IF_BLANK_NAME))
                            .level("City")))
                    .measure("Amount", m -> m.description("The amount sold in a city.")))
            .build(), store -> store
                    .fact("Sales").at("Geo", "Germany", "Thuringia", "Jena").at("Place", "Germany", "Thuringia", "Jena")
                    .value("Amount", 10).add()
                    .fact("Sales").at("Geo", "Israel", "Israel", "Haifa").at("Place", "Israel", "Israel", "Haifa")
                    .value("Amount", 20).add()
                    .fact("Sales").at("Geo", "Vatican", "Vatican", "Vatican City")
                            .at("Place", "Vatican", "", "Vatican City")
                    .value("Amount", 40).add());

    @AfterAll
    static void close() {
        SHOP.close();
    }

    private static List<Member> rows(String set) {
        Result result = SHOP.connection().execute(SHOP.connection().parseQuery(
                "SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]"));
        return result.getAxes()[1].getPositions().stream().map(position -> position.get(0)).toList();
    }

    @Test
    void aStateWithTheCountrysNameIsSkipped() {
        assertThat(rows("[Geo].[Geo].[Israel].Children")).extracting(Member::getUniqueName)
                .containsExactly("[Geo].[Geo].[Israel].[Haifa]");
        assertThat(rows("[Geo].[Geo].[Germany].Children")).extracting(Member::getName).containsExactly("Thuringia");
    }

    @Test
    void aStateWithoutANameIsSkipped() {
        assertThat(rows("[Place].[Place].[Vatican].Children")).extracting(Member::getUniqueName)
                .containsExactly("[Place].[Place].[Vatican].[Vatican City]");
    }

    @Test
    void theCityKnowsItsVisibleParent() {
        assertThat(rows("{[Geo].[Geo].[Israel].[Haifa].Parent}")).extracting(Member::getName)
                .containsExactly("Israel");
    }
}
