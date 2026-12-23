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
package org.eclipse.daanse.olap.itests.function.tuples;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Root(Dimension) is the tuple of the root member of each hierarchy of the dimension -- its All member, its default
 * member where it has none -- and Root() that of every hierarchy of the cube but the measures; a tuple among the
 * members of a tuple is spread into them ((Root([Geo]), [Measures].[Sold])). Member.MemberValue is the member's
 * MEMBER_VALUE, as Analysis Services answers.
 *
 * <pre>
 * Geo (All): DE, FR        Scenario (no All): Actual, Budget        Sold
 * DE Actual 10, FR Actual 20, DE Budget 5
 * </pre>
 */
class RootAndSpreadTuplesTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop").cube("Sales", c -> c
            .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
            .dimension("Scenario", d -> d.hierarchy(h -> h.noAllMember().level("Scenario")))
            .measure("Sold")).build(), store -> {
                store.fact("Sales").at("Geo", "DE").at("Scenario", "Actual").value("Sold", 10).add();
                store.fact("Sales").at("Geo", "FR").at("Scenario", "Actual").value("Sold", 20).add();
                store.fact("Sales").at("Geo", "DE").at("Scenario", "Budget").value("Sold", 5).add();
            }));

    @Test
    void aShareOfTheRootOfADimension(World world) {
        var result = world.run("WITH MEMBER [Measures].[Share] AS [Measures].[Sold] / (Root([Geo]), [Measures].[Sold])"
                + " SELECT {[Measures].[Share]} ON 0, {[Geo].[Geo].[DE]} ON 1 FROM [Sales]");
        assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "Share")).hasValue(10d / 30d);
    }

    @Test
    void theRootOfAHierarchyWithoutAllIsItsDefaultMember(World world) {
        var result = world.run("WITH MEMBER [Measures].[R] AS Root([Scenario]).Item(0).Name"
                + " MEMBER [Measures].[G] AS Root().Item(0).Name MEMBER [Measures].[S] AS Root().Item(1).Name"
                + " SELECT {[Measures].[R], [Measures].[G], [Measures].[S]} ON 0 FROM [Sales]");
        assertThatMdx(result).cell(on("Measures", "R")).hasValue("Actual");
        assertThatMdx(result).cell(on("Measures", "G")).hasValue("All Geo");
        assertThatMdx(result).cell(on("Measures", "S")).hasValue("Actual");
    }

    @Test
    void aTupleInATupleIsSpreadIntoItsMembers(World world) {
        var result = world.run("WITH MEMBER [Measures].[T] AS (([Geo].[Geo].[DE], [Scenario].[Scenario].[Budget]),"
                + " [Measures].[Sold]) SELECT {[Measures].[T]} ON 0 FROM [Sales]");
        assertThatMdx(result).cell(on("Measures", "T")).hasValue(5);
    }

    @Test
    void theMemberValueIsTheMemberValueProperty(World world) {
        var result = world.run("WITH MEMBER [Measures].[V] AS [Geo].[Geo].CurrentMember.MemberValue"
                + " SELECT {[Measures].[V]} ON 0, {[Geo].[Geo].[DE]} ON 1 FROM [Sales]");
        assertThatMdx(result).cell(on("Geo", "DE"), on("Measures", "V")).hasValue("DE");
    }

    /** A tuple counts its members, as SSAS counts Root([Product]); a set still counts its tuples. */
    @Test
    void aTupleCountsItsMembers(World world) {
        var result = world.run("WITH MEMBER [Measures].[R] AS Root().Count"
                + " MEMBER [Measures].[T] AS ([Geo].[Geo].[DE], [Scenario].[Scenario].[Budget]).Count"
                + " MEMBER [Measures].[S] AS {[Geo].[Geo].[DE], [Geo].[Geo].[FR]}.Count"
                + " SELECT {[Measures].[R], [Measures].[T], [Measures].[S]} ON 0 FROM [Sales]");
        assertThatMdx(result).cell(on("Measures", "R")).hasValue(2);
        assertThatMdx(result).cell(on("Measures", "T")).hasValue(2);
        assertThatMdx(result).cell(on("Measures", "S")).hasValue(2);
    }
}
