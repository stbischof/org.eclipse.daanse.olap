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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.function.drill;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * DrilldownLevel, DrilldownLevelTop/Bottom, DrilldownMember and ToggleDrillState: where the children go,
 * what stays, and what a role hides.
 *
 * <pre>
 * Geo: Region > City > Shop        North > A (a1 10, a2 20), B (b1 5)      South > C (c1 40), D (d1 30), E (no shop)
 * amounts: A 30, B 5, C 40, D 30, E 0 (empty)     North 35, South 70
 * P: p1, p2 (second hierarchy for tuples)        role NoB hides [Geo].[Geo].[North].[B]
 * </pre>
 */
class DrillFunctionsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Region").level("City").level("Shop")))
                    .dimension("P", d -> d.hierarchy(h -> h.allMember("All P").level("P")))
                    .measure("Amount")
                    .calculatedMember("Twice", "[Geo].[Geo].[North].[A] * 2", m -> m.hierarchy("[Geo].[Geo]").parent("[Geo].[Geo].[North]")))
            .role("NoB", r -> r.catalog(Access.Catalog.CUSTOM).cube("Sales", Access.Cube.ALL, g -> g
                    .hierarchy("[Geo].[Geo]", Access.Hierarchy.CUSTOM, a -> a.rollup(Access.Rollup.PARTIAL)
                            .member("[Geo].[Geo].[All Geo]", Access.Member.ALL).member("[Geo].[Geo].[North].[B]", Access.Member.NONE))))
            .build(), store -> {
                store.fact("Sales").at("Geo", "North", "A", "a1").at("P", "p1").value("Amount", 10).add()
                        .fact("Sales").at("Geo", "North", "A", "a2").at("P", "p2").value("Amount", 20).add()
                        .fact("Sales").at("Geo", "North", "B", "b1").at("P", "p1").value("Amount", 5).add()
                        .fact("Sales").at("Geo", "South", "C", "c1").at("P", "p1").value("Amount", 40).add()
                        .fact("Sales").at("Geo", "South", "D", "d1").at("P", "p2").value("Amount", 30).add();
                store.members("Geo").add("South", "E");
            }));

    private static final String NORTH = "[Geo].[Geo].[North]", SOUTH = "[Geo].[Geo].[South]";
    private static final String A = "[Geo].[Geo].[North].[A]", B = "[Geo].[Geo].[North].[B]", C = "[Geo].[Geo].[South].[C]",
            D = "[Geo].[Geo].[South].[D]", E = "[Geo].[Geo].[South].[E]", A1 = "[Geo].[Geo].[North].[A].[a1]";
    private static final String P1 = "[P].[P].[p1]", P2 = "[P].[P].[p2]";

    private static String rows(String set) {
        return "SELECT {[Measures].[Amount]} ON 0, " + set + " ON 1 FROM [Sales]";
    }

    private static void names(World world, String set, String... expected) {
        if (expected.length == 0) {
            assertThatMdx(world.run(rows(set))).rows().isEmpty();
        } else {
            assertThatMdx(world.run(rows(set))).rows().hasNames(expected);
        }
    }

    private static void namesAs(World world, String role, String set, String... expected) {
        assertThatMdx(world.run(rows(set), role)).rows().hasNames(expected);
    }

    // ---- 001 DrilldownLevel: children follow their parent -------------------------------------------------

    @Test
    void childrenFollowTheirParentNotTheEnd(World world) {
        names(world, "DrilldownLevel({" + NORTH + ", " + SOUTH + "})", "North", "A", "B", "South", "C", "D", "E");
        // a member already followed by a descendant is not drilled again; one that comes after its descendant is
        // without a level the deepest level in the set is drilled: A, not the regions
        names(world, "DrilldownLevel({" + NORTH + ", " + A + ", " + SOUTH + "})", "North", "A", "a1", "a2", "South");
        // a member standing after its descendant is drilled (at the named level, since the deepest level is A's)
        names(world, "DrilldownLevel({" + A + ", " + NORTH + "}, [Geo].[Geo].[Region])", "A", "North", "A", "B");
        names(world, "DrilldownLevel(DrilldownLevel({" + NORTH + ", " + SOUTH + "}))", "North", "A", "a1", "a2", "B", "b1", "South", "C", "c1", "D", "d1", "E");
    }

    // ---- 002 DrilldownLevel with a level, INCLUDE_CALC_MEMBERS, a tuple set -----------------------------------

    @Test
    void aLevelNamesTheDepthAndCalcMembersFollowTheRealOnes(World world) {
        names(world, "DrilldownLevel({" + NORTH + ", " + A + ", " + SOUTH + "}, [Geo].[Geo].[City])", "North", "A", "a1", "a2", "South");
        names(world, "DrilldownLevel({" + NORTH + ", " + A + "}, [Geo].[Geo].[Region])", "North", "A");   // North is followed by its child: not drilled
        names(world, "DrilldownLevel({" + NORTH + ", " + A1 + "})", "North", "a1");
        names(world, "DrilldownLevel({" + NORTH + "}, , INCLUDE_CALC_MEMBERS)", "North", "A", "B", "Twice");
        names(world, "DrilldownLevel({" + NORTH + "}, INCLUDE_CALC_MEMBERS)", "North", "A", "B", "Twice");
        names(world, "DrilldownLevel({" + NORTH + "}, [Geo].[Geo].[Region], INCLUDE_CALC_MEMBERS)", "North", "A", "B", "Twice");
        names(world, "DrilldownLevel({" + NORTH + "}, , , INCLUDE_CALC_MEMBERS)", "North", "A", "B", "Twice");
        names(world, "DrilldownLevel({" + NORTH + "})", "North", "A", "B");
        MdxAssert.that(world, rows("DrilldownLevel({" + NORTH + "}, , SOMETHING)")).fails().withMessageContaining("SOMETHING");
        assertThatMdx(world.run(rows("DrilldownLevel(CrossJoin({" + NORTH + "}, {" + P1 + "}))"))).rows().hasSize(3);
        assertThatMdx(world.run(rows("DrilldownLevel(CrossJoin({" + NORTH + "}, {" + P1 + "}))"))).rows().hasUniqueNames(
                NORTH + " / " + P1, A + " / " + P1, B + " / " + P1);
    }

    // ---- 003 DrilldownLevel with an index -----------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "0  ; 3", "1  ; 1", "2  ; 1", "-1 ; 1", "NULL ; 1" })
    void anIndexDrillsOnePositionOfATuple(String index, int rows, World world) {
        String set = "DrilldownLevel(CrossJoin({" + NORTH + "}, {" + P1 + "}), , " + index + ")";
        assertThatMdx(world.run(rows(set))).rows().hasSize(rows);
    }

    @Test
    void theChildTuplesFollowTheirTupleAndLeavesStay(World world) {
        String set = "DrilldownLevel({(" + NORTH + ", " + P1 + "), (" + A1 + ", " + P2 + ")}, , 0)";
        assertThatMdx(world.run(rows(set))).rows().hasUniqueNames(
                NORTH + " / " + P1, A + " / " + P1, B + " / " + P1, A1 + " / " + P2);
        String second = "DrilldownLevel({(" + P1 + ", " + NORTH + ")}, , 1)";
        assertThatMdx(world.run(rows(second))).rows().hasUniqueNames(
                P1 + " / " + NORTH, P1 + " / " + A, P1 + " / " + B);
        String calc = "DrilldownLevel({(" + NORTH + ", " + P1 + ")}, , 0, INCLUDE_CALC_MEMBERS)";
        assertThatMdx(world.run(rows(calc))).rows().hasSize(4);
    }

    // ---- 004 DrilldownLevelTop and DrilldownLevelBottom --------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "DrilldownLevelTop({<N>, <S>}, 1)                                   ; North,A,South,C",
            "DrilldownLevelTop({<N>, <S>}, 1, , [Measures].[Amount])            ; North,A,South,C",
            "DrilldownLevelBottom({<N>, <S>}, 1)                                ; North,B,South,E",
            "DrilldownLevelBottom({<N>, <S>}, 1, , [Measures].[Amount])         ; North,B,South,E",
            "DrilldownLevelTop({<N>, <S>}, 1, , - [Measures].[Amount])          ; North,B,South,D",
            "DrilldownLevelTop({<N>, <S>}, 2)                                   ; North,A,B,South,C,D",
            "DrilldownLevelTop({<N>, <S>}, 9)                                   ; North,A,B,South,C,D,E",
            "DrilldownLevelTop({<N>, <S>}, 0)                                   ; North,South",
            "DrilldownLevelTop({<N>, <S>}, -1)                                  ; North,South",
            "DrilldownLevelTop({<N>, <S>}, NULL)                                ; North,South",
            "DrilldownLevelTop({<N>, <A>, <S>}, 1, [Geo].[Geo].[City])          ; North,A,a2,South",
            "DrilldownLevelTop({<N>, <A>, <S>}, 1, [Geo].[Geo].[Region])        ; North,A,A,South,C" })
    void topAndBottomTakeNChildrenByValue(String call, String expected, World world) {
        // E has no fact: an empty value sorts below every number, so Bottom takes E and Top of the negated
        // expression takes D (an empty stays empty under the negation)
        names(world, call.replace("<N>", NORTH).replace("<S>", SOUTH).replace("<A>", A), expected.split(","));
    }

    @Test
    void aLevelOfAnotherHierarchyIsRefused(World world) {
        MdxAssert.that(world, rows("DrilldownLevelTop({" + NORTH + "}, 1, [P].[P].[P])")).fails().withMessageContaining("P");
    }

    // ---- 006 DrilldownMember ------------------------------------------------------------------------------------------

    @Test
    void drilldownMemberDrillsTheNamedOnesWhereTheyStand(World world) {
        names(world, "DrilldownMember({" + NORTH + ", " + SOUTH + "}, {" + SOUTH + "})", "North", "South", "C", "D", "E");
        names(world, "DrilldownMember({" + NORTH + ", " + SOUTH + "}, {" + NORTH + ", " + SOUTH + "})", "North", "A", "B", "South", "C", "D", "E");
        names(world, "DrilldownMember({" + NORTH + ", " + SOUTH + "}, {" + NORTH + ", " + A + "}, RECURSIVE)", "North", "A", "a1", "a2", "B", "South");
        names(world, "DrilldownMember({" + NORTH + "}, {" + NORTH + ", " + A + "})", "North", "A", "B");
        names(world, "DrilldownMember({" + A1 + "}, {" + A1 + "})", "a1");
        names(world, "DrilldownMember({" + NORTH + "}, {})", "North");
        assertThatMdx(world.run(rows("DrilldownMember(CrossJoin({" + NORTH + "}, {" + P1 + ", " + P2 + "}), {" + NORTH + "})"))).rows().hasUniqueNames(
                NORTH + " / " + P1, A + " / " + P1, B + " / " + P1,
                NORTH + " / " + P2, A + " / " + P2, B + " / " + P2);
        MdxAssert.that(world, rows("DrilldownMember({" + NORTH + "}, {" + NORTH + "}, SOMETHING)")).fails().withMessageContaining("SOMETHING");
    }

    // ---- 007 the members of a level below the top ----------------------------------------------------------------------

    @Test
    void aLevelsMembersStayWhenOneIsDrilled(World world) {
        names(world, "DrilldownMember([Geo].[Geo].[Region].Members, {" + NORTH + "})", "North", "A", "B", "South");
        names(world, "DrilldownMember([Geo].[Geo].[City].Members, {" + C + "})", "A", "B", "C", "c1", "D", "E");
    }

    // ---- 009/010 ToggleDrillState ------------------------------------------------------------------------------------------

    @Test
    void toggleOpensAMemberInPlace(World world) {
        names(world, "ToggleDrillState({" + NORTH + ", " + SOUTH + "}, {" + NORTH + "})", "North", "A", "B", "South");
        names(world, "ToggleDrillState([Geo].[Geo].[Region].Members, {" + SOUTH + "})", "North", "South", "C", "D", "E");
        names(world, "ToggleDrillState([Geo].[Geo].[City].Members, {" + A + "})", "A", "a1", "a2", "B", "C", "D", "E");
        // a member of the toggle set that is not in the first set has no effect, also when the opening adds it
        names(world, "ToggleDrillState({" + NORTH + ", " + SOUTH + "}, {" + NORTH + ", " + A + "})", "North", "A", "B", "South");
        names(world, "ToggleDrillState({" + NORTH + "}, {" + A + "})", "North");
        names(world, "ToggleDrillState({" + A1 + "}, {" + A1 + "})", "a1");
    }

    @Test
    void toggleClosesAMemberAndRemovesWhatFollowsIt(World world) {
        names(world, "ToggleDrillState({" + NORTH + ", " + A + ", " + A1 + ", " + B + ", " + SOUTH + "}, {" + NORTH + "})", "North", "South");
        names(world, "ToggleDrillState({" + SOUTH + ", " + NORTH + ", " + A + ", " + B + "}, {" + NORTH + "})", "South", "North");
        names(world, "ToggleDrillState({" + NORTH + ", " + A + ", " + SOUTH + ", " + C + "}, {" + NORTH + ", " + SOUTH + "})", "North", "South");
        // only the tuple directly after decides: a descendant further down does not close the member
        names(world, "ToggleDrillState({" + NORTH + ", " + SOUTH + ", " + A + "}, {" + NORTH + "})", "North", "A", "B", "South", "A");
    }

    @Test
    void toggleOnATupleSetReplacesOnePosition(World world) {
        assertThatMdx(world.run(rows("ToggleDrillState({(" + NORTH + ", " + P1 + "), (" + SOUTH + ", " + P2 + ")}, {" + NORTH + "})"))).rows().hasUniqueNames(
                NORTH + " / " + P1, A + " / " + P1, B + " / " + P1, SOUTH + " / " + P2);
        assertThatMdx(world.run(rows("ToggleDrillState({(" + P1 + ", " + NORTH + ")}, {" + NORTH + "})"))).rows().hasUniqueNames(
                P1 + " / " + NORTH, P1 + " / " + A, P1 + " / " + B);
        assertThatMdx(world.run(rows("ToggleDrillState({(" + NORTH + ", " + P1 + ")}, {})"))).rows().hasUniqueNames(NORTH + " / " + P1);
    }

    @Test
    void recursiveIsRefusedAtResolution(World world) {
        MdxAssert.that(world, rows("ToggleDrillState({" + NORTH + "}, {" + NORTH + "}, RECURSIVE)")).fails().withMessageContaining("RECURSIVE");
    }

    // ---- 013 a role hides a child ------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "DrilldownLevel({NORTH})                       ; North,A",
            "DrilldownMember({NORTH}, {NORTH})             ; North,A",
            "ToggleDrillState({NORTH}, {NORTH})            ; North,A",
            "DrilldownLevelTop({NORTH}, 5)                 ; North,A",
            "DrilldownLevelBottom({NORTH}, 1)              ; North,A" })
    void aRoleSeesOnlyItsChildren(String call, String expected, World world) {
        namesAs(world, "NoB", call.replace("NORTH", NORTH), expected.split(","));
    }
}
