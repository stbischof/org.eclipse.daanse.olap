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
package org.eclipse.daanse.olap.itests.function.navigation;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * CalculatedChild picks the formula under exactly the member it is asked of, not the one of the same name
 * under another parent.
 *
 * <pre>
 * Geo              Amount      Chosen (a formula under each region)
 * All Geo           100
 * ├─ North           30        Aggregate({N1})  = 10
 * │  ├─ N1           10
 * │  └─ N2           20
 * └─ South           70        Aggregate({S1})  = 30
 *    ├─ S1           30
 *    └─ S2           40
 * </pre>
 */
class ACalculatedChildUnderOneParentTest {

    private static final String NORTH = "[Geo].[Geo].[North]";
    private static final String SOUTH = "[Geo].[Geo].[South]";
    private static final String N1 = "[Geo].[Geo].[North].[N1]";
    private static final String S1 = "[Geo].[Geo].[South].[S1]";

    private static final String CHOSEN = "WITH MEMBER " + NORTH + ".[Chosen] AS 'Aggregate({" + N1 + "})'"
            + " MEMBER " + SOUTH + ".[Chosen] AS 'Aggregate({" + S1 + "})' ";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.level("Region").level("City")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "North", "N1").value("Amount", 10).add()
                    .fact("Sales").at("Geo", "North", "N2").value("Amount", 20).add()
                    .fact("Sales").at("Geo", "South", "S1").value("Amount", 30).add()
                    .fact("Sales").at("Geo", "South", "S2").value("Amount", 40).add()));

    @Nested
    class WhenTwoParentsCarryAFormulaOfTheSameName {

        @Test
        void eachParentAnswersWithItsOwn(World world) {
            assertThatMdx(world.run(CHOSEN + "SELECT {[Measures].[Amount]} ON 0, {" + NORTH
                    + ".CalculatedChild(\"Chosen\"), " + SOUTH + ".CalculatedChild(\"Chosen\")} ON 1"
                    + " FROM [Sales]")).values(10, 30);
        }

        @Test
        void theAnswerCarriesTheUniqueNameOfThatParent(World world) {
            assertThatMdx(world.run(CHOSEN + "SELECT " + NORTH + ".CalculatedChild(\"Chosen\") ON 0"
                    + " FROM [Sales]")).succeeded().columns().hasUniqueNames(NORTH + ".[Chosen]");
        }
    }

    @Nested
    class WhenNoFormulaOfThatNameSitsUnderTheMember {

        @Test
        void theAnswerIsTheNullMember(World world) {
            assertThatMdx(world.run(CHOSEN + "MEMBER [Measures].[Who] AS '" + NORTH
                    + ".CalculatedChild(\"Nowhere\").Name' SELECT {[Measures].[Who]} ON 0 FROM [Sales]"))
                    .cell(on("Measures", "Who")).isEmpty();
        }

        @Test
        void aMemberWithoutAChildLevelAnswersTheSameWay(World world) {
            assertThatMdx(world.run(CHOSEN + "MEMBER [Measures].[Who] AS '" + N1
                    + ".CalculatedChild(\"Chosen\").Name' SELECT {[Measures].[Who]} ON 0 FROM [Sales]"))
                    .succeeded().cell(on("Measures", "Who")).isEmpty();
        }

        @Test
        void theNullMemberAnswersWithoutAnError(World world) {
            assertThatMdx(world.run(CHOSEN + "MEMBER [Measures].[Who] AS '[Geo].[Geo].[All Geo].Parent"
                    + ".CalculatedChild(\"Chosen\").Name' SELECT {[Measures].[Who]} ON 0 FROM [Sales]"))
                    .succeeded().cell(on("Measures", "Who")).isEmpty();
        }
    }

    @Nested
    class WhenAShareIsMeasuredAgainstTheFormulaOfTheOwnParent {

        @Test
        void everyCityIsDividedByTheSubtotalOfItsOwnRegion(World world) {
            assertThatMdx(world.run(CHOSEN + "MEMBER [Measures].[Share] AS '[Measures].[Amount] /"
                    + " ([Measures].[Amount], [Geo].[Geo].CurrentMember.Parent.CalculatedChild(\"Chosen\"))'"
                    + " SELECT {[Measures].[Share]} ON 0, {" + N1 + ", " + S1 + ", "
                    + "[Geo].[Geo].[South].[S2]} ON 1 FROM [Sales]")).values(1, 1, 40.0 / 30.0);
        }
    }
}
