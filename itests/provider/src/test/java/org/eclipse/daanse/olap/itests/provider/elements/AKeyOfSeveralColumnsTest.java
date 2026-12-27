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
package org.eclipse.daanse.olap.itests.provider.elements;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.util.List;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A member whose key has several parts -- a city by its name and its state -- is one member per key, though
 * two share a name. Analysis Services names it by its key, [Customer].[City].&[Portland]&[OR], parts in the
 * order of the key, and finds it so; a name alone finds the first of that name.
 */
class AKeyOfSeveralColumnsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop").cube("Sales", c -> c
            .dimension("City", d -> d.hierarchy(h -> h.allMember("All Cities").level("City")))
            .measure("Sold")).build(), store -> {
                store.members("City").addPath(MemberSpec.of(List.of("Portland", "OR"), "Portland"));
                store.members("City").addPath(MemberSpec.of(List.of("Portland", "ME"), "Portland"));
                store.members("City").addPath(MemberSpec.of(List.of("Salem", "OR"), "Salem"));
                store.fact("Sales").at("City", List.of("Portland", "OR")).value("Sold", 10).add();
                store.fact("Sales").at("City", List.of("Portland", "ME")).value("Sold", 20).add();
                store.fact("Sales").at("City", List.of("Salem", "OR")).value("Sold", 40).add();
            }));

    @Test
    void twoMembersOfOneNameAreTwo(World world) {
        var result = world.run("SELECT {[Measures].[Sold]} ON 0, [City].[City].[City].Members ON 1 FROM [Sales]");
        assertThatMdx(result).rows().hasUniqueNames("[City].[City].&[Portland]&[OR]",
                "[City].[City].&[Portland]&[ME]", "[City].[City].&[Salem]&[OR]");
        assertThatMdx(result).rows().hasNames("Portland", "Portland", "Salem");
        assertThatMdx(result).values(10, 20, 40);
    }

    @Test
    void theKeyFindsTheMember(World world) {
        var result = world.run("SELECT {[Measures].[Sold]} ON 0,"
                + " {[City].[City].&[Portland]&[ME], [City].[City].[City].&[Salem]&[OR]} ON 1 FROM [Sales]");
        assertThatMdx(result).rows().hasUniqueNames("[City].[City].&[Portland]&[ME]", "[City].[City].&[Salem]&[OR]");
        assertThatMdx(result).values(20, 40);
    }

    @Test
    void theUniqueNameFindsTheMemberAgain(World world) {
        var result = world.run("WITH MEMBER [Measures].[Back] AS"
                + " ([Measures].[Sold], StrToMember([City].[City].CurrentMember.UniqueName))"
                + " SELECT {[Measures].[Back]} ON 0, [City].[City].[City].Members ON 1 FROM [Sales]");
        assertThatMdx(result).values(10, 20, 40);
    }

    @Test
    void aNameFindsTheFirstOfThatName(World world) {
        var result = world.run("SELECT {[Measures].[Sold]} ON 0, {[City].[City].[Portland]} ON 1 FROM [Sales]");
        assertThatMdx(result).rows().hasUniqueNames("[City].[City].&[Portland]&[OR]");
        assertThatMdx(result).values(10);
    }

    /**
     * Below a parent a member keyed by several parts keeps its name path: the fiscal quarter FQ1 2011 holds
     * July 2010 and July 2011, two months, keyed by year and number.
     */
    @Test
    void belowAParentAKeyOfSeveralPartsKeepsItsNamePath() {
        try (World fiscal = World.of(Olap.catalog("Plan").cube("Plan", c -> c
                .dimension("Date", d -> d.hierarchy("Fiscal", h -> h.allMember("All Periods").level("Quarter")
                        .level("Month")))
                .measure("Quota")).build(), store -> {
                    store.members("Date", "Fiscal").addPath(MemberSpec.of("FQ1 2011"),
                            MemberSpec.of(List.of(2010, 7), "July 2010"));
                    store.members("Date", "Fiscal").addPath(MemberSpec.of("FQ1 2011"),
                            MemberSpec.of(List.of(2011, 7), "July 2011"));
                    store.fact("Plan").atHierarchy("Date", "Fiscal", "FQ1 2011", List.of(2010, 7)).value("Quota", 3)
                            .add();
                    store.fact("Plan").atHierarchy("Date", "Fiscal", "FQ1 2011", List.of(2011, 7)).value("Quota", 4)
                            .add();
                })) {
            var result = fiscal.run("SELECT {[Measures].[Quota]} ON 0, [Date].[Fiscal].[FQ1 2011].Children ON 1"
                    + " FROM [Plan]");
            assertThatMdx(result).rows().hasUniqueNames("[Date].[Fiscal].[FQ1 2011].[July 2010]",
                    "[Date].[Fiscal].[FQ1 2011].[July 2011]");
            assertThatMdx(result).values(3, 4);
        }
    }

    @Test
    void theAllMemberSumsEveryKey(World world) {
        var result = world.run("SELECT {[Measures].[Sold]} ON 0 FROM [Sales]");
        assertThatMdx(result).values(70);
    }
}
