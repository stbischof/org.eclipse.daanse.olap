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
package org.eclipse.daanse.olap.itests.function.compiler;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** What the compiler's rules mean for a query: a text where a truth value is wanted, IIf over sets, a growing formula. */
class CompilerOverMdxTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("A", d -> d.hierarchy(h -> h.allMember("All A").level("A")))
                    .dimension("B", d -> d.hierarchy(h -> h.allMember("All B").level("B")))
                    .measure("X").measure("K")
                    .calculatedMember("Text", "\"x\"", m -> m.hierarchy("[Measures]")))
            .build(), store -> {
                store.fact("Sales").at("A", "a1").at("B", "b1").value("X", 10).value("K", 3).add()
                        .fact("Sales").at("A", "a2").at("B", "b2").value("X", 20).value("K", 4).add();
            }));

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    @Test
    void aTextWhereATruthValueIsWantedFailsWithCannotConvert(World world) {
        // a literal text finds no signature at resolution; a text value reaching a truth position at runtime is
        // refused by type, and the failure reaches the statement
        MdxAssert.that(world, asked("IIf(\"x\", 1, 2)")).fails().withMessageContaining("IIf");
        // at runtime the refusal by type is the cell's error, with the class, the value and the target in its words; at
        // compile time (a folded constant) it reaches the statement
        assertThatMdx(world.run(asked("IIf([Measures].[Text], 1, 2)"))).cell(on("Measures", "Asked")).hasErrorContaining("Cannot convert java.lang.String 'x' to Boolean");
        assertThatMdx(world.run(asked("[Measures].[Text] + 1"))).cell(on("Measures", "Asked")).hasErrorContaining("Cannot convert java.lang.String 'x' to Double");
    }

    @Test
    void iifOverSetsFeedsACrossJoin(World world) {
        var chosen = world.run("SELECT {[Measures].[X]} ON 0, CrossJoin(IIf(1 = 1, {[A].[A].[a1], [A].[A].[a2]}, {[A].[A].[a1]}), {[B].[B].[b1], [B].[B].[b2]}) ON 1 FROM [Sales]");
        assertThatMdx(chosen).rows().hasSize(4);
        var other = world.run("SELECT {[Measures].[X]} ON 0, CrossJoin(IIf(1 = 0, {[A].[A].[a1], [A].[A].[a2]}, {[A].[A].[a1]}), {[B].[B].[b1], [B].[B].[b2]}) ON 1 FROM [Sales]");
        assertThatMdx(other).rows().hasSize(2);
        // one branch a list, the other only iterable (Filter), in both directions
        var mixed = world.run("SELECT {[Measures].[X]} ON 0, CrossJoin(IIf(1 = 1, {[A].[A].[a1]}, Filter([A].[A].[A].Members, 1 = 1)), [B].[B].[B].Members) ON 1 FROM [Sales]");
        assertThatMdx(mixed).rows().hasSize(2);
        var mixedBack = world.run("SELECT {[Measures].[X]} ON 0, CrossJoin(IIf(1 = 0, {[A].[A].[a1]}, Filter([A].[A].[A].Members, 1 = 1)), [B].[B].[B].Members) ON 1 FROM [Sales]");
        assertThatMdx(mixedBack).rows().hasSize(4);
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, CrossJoin([B].[B].[B].Members, IIf(1 = 1, [A].[A].[A].Members, {})) ON 1 FROM [Sales]")).rows().hasSize(4);
    }

    @Test
    void aFormulaGrowingByCancellingTermsKeepsItsValueAndStaysLinear(World world) {
        StringBuilder formula = new StringBuilder("[Measures].[X]");
        long[] nanos = new long[4];
        int[] stages = { 10, 20, 40, 80 };
        for (int s = 0; s < stages.length; s++) {
            while (formula.length() < 100_000 && countPairs(formula) < stages[s]) {
                formula.append(" + [Measures].[K] - [Measures].[K]");
            }
            long start = System.nanoTime();
            assertThatMdx(world.run(asked(formula.toString()))).cell(on("Measures", "Asked")).hasValue(30);
            nanos[s] = System.nanoTime() - start;
        }
        // 80 pairs take no more than 20 times what 10 pairs take (linear, with room for noise)
        Assertions.assertTrue(nanos[3] <= 20 * Math.max(nanos[0], 1_000_000), "10 pairs: " + nanos[0] + " ns, 80 pairs: " + nanos[3] + " ns");
    }

    private static int countPairs(CharSequence formula) {
        int n = 0, i = 0;
        String pair = "- [Measures].[K]";
        while ((i = formula.toString().indexOf(pair, i)) >= 0) {
            n++;
            i += pair.length();
        }
        return n;
    }
}
