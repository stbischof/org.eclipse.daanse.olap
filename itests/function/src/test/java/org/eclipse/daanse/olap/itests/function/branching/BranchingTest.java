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
package org.eclipse.daanse.olap.itests.function.branching;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.Expect;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * IIf, CASE and CoalesceEmpty over MDX.
 *
 * <pre>
 * H: h1 5, h2 10, h3 20, h4 40 (X); Units 1 each; threshold 15        A: a1 = h1 + h2 (15), a2 = h3 + h4 (60)   B: b1 carries all facts, b2 none
 * Time: 2024 with facts, 2025 without
 * </pre>
 */
class BranchingTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .dimension("A", d -> d.hierarchy(h -> h.allMember("All A").level("A")))
                    .dimension("B", d -> d.hierarchy(h -> h.allMember("All B").level("B")))
                    .dimension("Time", d -> d.hierarchy(h -> h.allMember("All Time").level("Year")))
                    .measure("X").measure("Units")
                    .calculatedMember("Ratio", "[Measures].[X] / [Measures].[Units]", m -> m.hierarchy("[Measures]"))
                    .calculatedMember("AtB2", "([Measures].[X], [B].[B].[b2])", m -> m.hierarchy("[Measures]")))
            .build(), store -> {
                store.members("B").add("b2");
                store.members("Time").add(2025);
                int[] x = { 5, 10, 20, 40 };
                for (int i = 0; i < 4; i++) {
                    store.fact("Sales").at("H", "h" + (i + 1)).at("A", i < 2 ? "a1" : "a2").at("B", "b1").at("Time", 2024)
                            .value("X", x[i]).value("Units", 1).add();
                }
            }));

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static String perH(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0, [H].[H].[H].Members ON 1 FROM [Sales]";
    }

    /** IIf by overload: the chosen branch per cell; a NULL in the chosen branch is an empty cell, elsewhere nothing. */
    @Test
    void iifByOverload(World world) {
        var number = world.run(perH("IIf([Measures].[X] > 15, [Measures].[X], NULL)"));
        assertThatMdx(number).cell(on("H", "h1"), on("Measures", "Asked")).isEmpty();
        assertThatMdx(number).cell(on("H", "h3"), on("Measures", "Asked")).hasValue(20);

        var text = world.run(perH("IIf([Measures].[X] > 15, \"high\", NULL)"));
        assertThatMdx(text).cell(on("H", "h1"), on("Measures", "Asked")).isEmpty();
        assertThatMdx(text).cell(on("H", "h4"), on("Measures", "Asked")).hasValue("high");

        var truth = world.run(perH("IIf([Measures].[X] > 15, 1 = 1, 1 = 0)"));
        assertThatMdx(truth).cell(on("H", "h1"), on("Measures", "Asked")).hasValue(false);
        assertThatMdx(truth).cell(on("H", "h4"), on("Measures", "Asked")).hasValue(true);

        // the type stays numeric / textual: arithmetic and concatenation resolve on it
        assertThatMdx(world.run(asked("IIf(1 = 1, 2, NULL) + 1"))).cell(on("Measures", "Asked")).hasValue(3);
        assertThatMdx(world.run(asked("IIf(1 = 1, \"a\", NULL) || \"b\""))).cell(on("Measures", "Asked")).hasValue("ab");
    }

    /** IIf in FORMAT_STRING: every cell chooses its own format, also for an infinite value. */
    @Test
    void iifInTheFormatString(World world) {
        // the format is an expression, not a quoted text: quoted it would be the pattern "IIf(...)" itself
        String mdx = "WITH MEMBER [Measures].[Shown] AS '[Measures].[X]', FORMAT_STRING = IIf([Measures].[X] > 15, \"#,##0.00\", \"0\") "
                + "MEMBER [Measures].[Inf] AS '[Measures].[X] / ([Measures].[Units], [B].[B].[b2])', FORMAT_STRING = IIf(1 = 1, \"0.0\", \"0\") "
                + "SELECT {[Measures].[Shown], [Measures].[Inf]} ON 0, {[H].[H].[h1], [H].[H].[h4]} ON 1 FROM [Sales]";
        var result = world.run(mdx);

        assertThatMdx(result).cell(on("H", "h1"), on("Measures", "Shown")).matches(Expect.formatted("5"));
        assertThatMdx(result).cell(on("H", "h4"), on("Measures", "Shown")).matches(Expect.formatted("40.00"));
        assertThatMdx(result).cell(on("H", "h4"), on("Measures", "Inf")).matches(Expect.formatted("Infinity"));
    }

    /** Only the chosen branch is evaluated: an error cell (Mod by nought) in the other branch, clause or argument is harmless. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "IIf(1 = 1, 1, Mod(1, 0))                                   ; 1",
            "IIf(1 = 0, Mod(1, 0), 2)                                   ; 2",
            "CASE WHEN 1 = 1 THEN 1 WHEN Mod(1, 0) = 1 THEN 2 END          ; 1",
            "CASE WHEN 1 = 0 THEN Mod(1, 0) ELSE 3 END                   ; 3",
            "CoalesceEmpty(4, Mod(1, 0))                                 ; 4" })
    void onlyTheChosenBranchIsEvaluated(String call, double expected, World world) {
        assertThatMdx(world.run(asked(call))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    /** A filter with OR over two measures asks for all its cells within the limit of evaluation passes. */
    @Test
    void aFilterWithOrLoadsItsCellsInOnePass(World world) {
        try (World tight = World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                        .measure("M1").measure("M2").measure("M3").measure("M4").measure("M5"))
                .build(), store -> {
                    for (int i = 1; i <= 4; i++) {
                        store.fact("Sales").at("H", "h" + i).value("M1", i).value("M2", 2 * i).value("M3", 3 * i).value("M4", 4 * i).value("M5", 5 * i).add();
                    }
                }).config("maxEvalDepth", 3)) {
            assertThatMdx(tight.run("SELECT {[Measures].[M1]} ON 0, Filter([H].[H].[H].Members, [Measures].[M1] > 3 OR [Measures].[M2] > 6 OR [Measures].[M3] > 9 "
                    + "OR [Measures].[M4] > 12 OR [Measures].[M5] > 15) ON 1 FROM [Sales]")).rows().hasNames("h4");
        }
    }

    /** IIf whose branches mix tuples and members counts as a tuple; the cell shows the chosen branch in its own context. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "IIf([Measures].[X] > 15, ([A].[A].[a1], [B].[B].[b1]), [A].[A].[a2])                 ; 15",
            "IIf([Measures].[X] > 15, [A].[A].[a2], ([A].[A].[a1], [B].[B].[b1]))                 ; 60",
            "IIf([Measures].[X] > 15, ([Measures].[Units], [A].[A].[a1]), [A].[A].[a2])           ; 2",
            "IIf([Measures].[X] > 15, [A].[A].[a1], ([Measures].[Units], [A].[A].[a2]))           ; 15",
            "IIf([Measures].[X] > 15, ([A].[A].[a1], [B].[B].[b1]), ([B].[B].[b1], [A].[A].[a2])) ; 15",
            "IIf([Measures].[X] < 15, ([A].[A].[a1]), ([A].[A].[a2], [B].[B].[b1], [H].[H].[h3]))  ; 20" })
    void iifOverTuplesAndMembers(String formula, double expected, World world) {
        // X at All = 75 > 15: the first branch is chosen; a1 reads 15, a2 60, (Units, a1) 2; the last row chooses its second branch, (a2, b1, h3) = 20
        assertThatMdx(world.run("WITH MEMBER [H].[H].[Pick] AS '" + formula + "' SELECT {[Measures].[X]} ON 0, {[H].[H].[Pick]} ON 1 FROM [Sales]"))
                .cell(on("H", "Pick"), on("Measures", "X")).hasValue(expected);
    }

    /** IIf over members, levels, hierarchies, dimensions and sets, with the functions that follow. */
    @Test
    void iifOverElements(World world) {
        assertThatMdx(world.run(asked("IIf(1 = 1, [A].[A].[a1], [A].[A].[a2]).Name"))).cell(on("Measures", "Asked")).hasValue("a1");
        assertThatMdx(world.run(asked("IIf(1 = 0, [A].[A].[A], [H].[H].[H]).Name"))).cell(on("Measures", "Asked")).hasValue("H");
        assertThatMdx(world.run(asked("IIf(1 = 1, [A].[A], [B].[B]).CurrentMember.Name"))).cell(on("Measures", "Asked")).hasValue("All A");
        assertThatMdx(world.run(asked("IIf(1 = 1, [A], [B]).Name"))).cell(on("Measures", "Asked")).hasValue("A");
        // a hierarchy beside another dimension: the call is a dimension (no common type, the call had no type at all)
        assertThatMdx(world.run(asked("IIf(1 = 1, [A].[A], [Measures]).Name"))).cell(on("Measures", "Asked"))
                .hasValue("A");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, IIf(1 = 1, {[H].[H].[h4], [H].[H].[h1]}, {[H].[H].[h2]}) ON 1 FROM [Sales]")).rows().hasNames("h4", "h1");
        // one branch a list, the other only iterable, in both directions
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, IIf(1 = 1, {[H].[H].[h1]}, Filter([H].[H].[H].Members, [Measures].[X] > 15)) ON 1 FROM [Sales]")).rows().hasNames("h1");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, IIf(1 = 0, {[H].[H].[h1]}, Filter([H].[H].[H].Members, [Measures].[X] > 15)) ON 1 FROM [Sales]")).rows().hasNames("h3", "h4");
        assertThatMdx(world.run(asked("Count(CrossJoin(IIf(1 = 1, {[H].[H].[h1]}, {}), {[A].[A].[a1]}))"))).cell(on("Measures", "Asked")).hasValue(1);
    }

    /** A number as the condition: not nought is true, empty is false; in Filter likewise. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = { "IIf(0.5, 1, 2) ; 1", "IIf(-1, 1, 2) ; 1", "IIf(0, 1, 2) ; 2", "IIf(0.5 * 1, 1, 2) ; 1",
            "IIf([Measures].[AtB2] + 0, 1, 2) ; 2", "IIf([Measures].[X] + 0, 1, 2) ; 1", "CASE WHEN 0.5 THEN 1 ELSE 2 END ; 1" })
    void aNumberAsTheCondition(String call, double expected, World world) {
        assertThatMdx(world.run(asked(call))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    @Test
    void aNumberAsTheConditionInFilter(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter([H].[H].[H].Members, IIf([Measures].[X] - 5, 1 = 1, 0)) ON 1 FROM [Sales]")).rows().hasNames("h2", "h3", "h4");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter([H].[H].[H].Members, 0) ON 1 FROM [Sales]")).rows().isEmpty();
    }

    /** CASE WHEN and CASE value WHEN: the first hit, ELSE, nothing without ELSE; 1 = 1.0; an empty value as 0. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "CASE WHEN 1 = 0 THEN 1 WHEN 1 = 1 THEN 2 WHEN 1 = 1 THEN 3 END ; 2",
            "CASE WHEN 1 = 0 THEN 1 ELSE 9 END                              ; 9",
            "CASE 2 WHEN 1 THEN 1 WHEN 2 THEN 2 ELSE 9 END                  ; 2",
            "CASE 1 WHEN 1.0 THEN 7 ELSE 9 END                              ; 7",
            "CASE [Measures].[AtB2] + 0 WHEN 0 THEN 7 ELSE 9 END           ; 7",
            "CASE 0 WHEN [Measures].[AtB2] + 0 THEN 7 ELSE 9 END           ; 7",
            "CASE \"a\" WHEN \"b\" THEN 1 WHEN \"a\" THEN 2 END           ; 2" })
    void caseForms(String call, double expected, World world) {
        assertThatMdx(world.run(asked(call))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    @Test
    void caseWithoutAHitAndWithoutElseIsEmpty(World world) {
        assertThatMdx(world.run(asked("CASE WHEN 1 = 0 THEN 1 END"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("CASE 3 WHEN 1 THEN 1 END"))).cell(on("Measures", "Asked")).isEmpty();
    }

    /** A member or tuple as a CASE branch: its cell value where a scalar is wanted. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "CASE WHEN 1 = 1 THEN [A].[A].[a1] ELSE [A].[A].[a2] END                  ; 15",
            "CASE WHEN 1 = 1 THEN [Measures].[Units] ELSE [Measures].[X] END          ; 4",
            "CASE WHEN 1 = 1 THEN ([Measures].[X], [A].[A].[a1]) ELSE [A].[A].[a2] END ; 15" })
    void caseWithMemberBranchesAsAScalar(String call, double expected, World world) {
        assertThatMdx(world.run(asked(call))).cell(on("Measures", "Asked")).hasValue(expected);
    }

    /** On an axis CASE gives the member itself, also when ELSE is built by navigation. */
    @Test
    void caseOnAnAxisGivesTheMember(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, {CASE WHEN 1 = 0 THEN [A].[A].[a1] ELSE [A].[A].[a1].NextMember END} ON 1 FROM [Sales]")).rows().hasNames("a2");
    }

    /** Without ELSE and without a hit, a CASE with a date or a member result is an empty cell, not a compile error. */
    @ParameterizedTest
    @ValueSource(strings = { "CASE WHEN 1 = 0 THEN 1 END", "CASE WHEN 1 = 0 THEN \"a\" END",
            "CASE WHEN 1 = 0 THEN ([Measures].[X], [A].[A].[a1]) END" })
    void caseWithoutElseAndWithoutAHit(String call, World world) {
        assertThatMdx(world.run(asked(call))).cell(on("Measures", "Asked")).isEmpty();
    }

    /**
     * Branches of different scalar kinds give the value of the branch taken, as SSAS answers CASE WHEN 1 = 1 THEN 1
     * ELSE "a" END with 1 and the other way round with "a".
     */
    @Test
    void caseWithBranchesOfDifferentKinds(World world) {
        assertThatMdx(world.run(asked("CASE WHEN 1 = 1 THEN 1 ELSE \"a\" END"))).cell(on("Measures", "Asked")).hasValue(1);
        assertThatMdx(world.run(asked("CASE WHEN 1 = 0 THEN 1 ELSE \"a\" END"))).cell(on("Measures", "Asked"))
                .hasValue("a");
    }

    /** CASE that does not resolve: a value of another type, a non-logical condition, and the empty forms. */
    @ParameterizedTest
    @ValueSource(strings = {
            "CASE 1 WHEN \"a\" THEN 1 END",
            "CASE WHEN \"a\" THEN 1 END",
            "CASE END", "CASE 1 END", "CASE ELSE 1 END" })
    void caseThatDoesNotResolve(String call, World world) {
        // with its message: a bare failure passed for CASE ELSE 1 END, which threw ArrayIndexOutOfBoundsException
        MdxAssert.that(world, asked(call)).fails().withMessageContaining("No function matches signature");
    }

    /** CoalesceEmpty: the first non-empty value in order; all empty stays empty; a nought is not empty. */
    @Test
    void coalesceEmpty(World world) {
        String empty = "([Measures].[X], [B].[B].[b2])";
        assertThatMdx(world.run(asked("CoalesceEmpty(" + empty + ", " + empty + ", " + empty + ", " + empty + ", 7)"))).cell(on("Measures", "Asked")).hasValue(7);
        assertThatMdx(world.run(asked("CoalesceEmpty(" + empty + ", " + empty + ")"))).cell(on("Measures", "Asked")).isEmpty();
        assertThatMdx(world.run(asked("CoalesceEmpty(" + empty + ", 0)"))).cell(on("Measures", "Asked")).hasValue(0);
        assertThatMdx(world.run(asked("CoalesceEmpty(([Measures].[Units], [B].[B].[b2]), [Measures].[X])"))).cell(on("Measures", "Asked")).hasValue(75);
        assertThatMdx(world.run(asked("CoalesceEmpty(\"\", \"x\")"))).cell(on("Measures", "Asked")).hasValue("");
        MdxAssert.that(world, asked("CoalesceEmpty(1, \"a\")")).fails().withMessageContaining("CoalesceEmpty");
        MdxAssert.that(world, asked("CoalesceEmpty()")).fails().withMessageContaining("CoalesceEmpty");
        var ratio = world.run("WITH MEMBER [Measures].[Safe] AS 'CoalesceEmpty([Measures].[Ratio], 0)' SELECT {[Measures].[Safe]} ON 0, [Time].[Time].[Year].Members ON 1 FROM [Sales]");
        assertThatMdx(ratio).cell(on("Time", "2025"), on("Measures", "Safe")).hasValue(0);
        assertThatMdx(ratio).cell(on("Time", "2024"), on("Measures", "Safe")).hasValue(18.75);
    }
    /**
     * A tuple with the null member in it -- the PrevMember of the first member -- is the empty cell, also as
     * a branch of IIf beside a number or a measure (beside a member IIf takes its tuple form): Analysis
     * Services answers {@code IIf(x < 0, 1, ([Year].CurrentMember.PrevMember, x))} with an empty cell for the
     * first year, Mondrian passes the null tuple on as empty.
     */
    @Test
    void aTupleWithTheNullMemberIsAnEmptyBranch(World world) {
        var result = world.run("WITH MEMBER [Measures].[Asked] AS"
                + " 'IIf(1 < 0, 1, ([H].[H].CurrentMember.PrevMember, [Measures].[X]))'"
                + " SELECT {[Measures].[Asked]} ON 0, {[H].[H].[h1], [H].[H].[h2]} ON 1 FROM [Sales]");
        assertThatMdx(result).cell(on("H", "h1"), on("Measures", "Asked")).isEmpty();
        assertThatMdx(result).cell(on("H", "h2"), on("Measures", "Asked")).hasValue(5);
        var besideAMeasure = world.run("WITH MEMBER [Measures].[Asked] AS"
                + " 'IIf(1 < 0, [Measures].[Units], ([H].[H].CurrentMember.PrevMember, [Measures].[X]))'"
                + " SELECT {[Measures].[Asked]} ON 0, {[H].[H].[h1], [H].[H].[h2]} ON 1 FROM [Sales]");
        assertThatMdx(besideAMeasure).cell(on("H", "h1"), on("Measures", "Asked")).isEmpty();
        assertThatMdx(besideAMeasure).cell(on("H", "h2"), on("Measures", "Asked")).hasValue(5);
    }
}
