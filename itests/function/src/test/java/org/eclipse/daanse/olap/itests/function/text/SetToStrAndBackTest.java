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
package org.eclipse.daanse.olap.itests.function.text;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A set written as text and read back is the same set in the same order, a ] in a member's name doubled
 * in the unique name included; the empty set is {}; StrToSet and StrToTuple take the text and one or more
 * hierarchies, and refuse anything else with a message.
 */
class SetToStrAndBackTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("H")))
                    .dimension("Q", d -> d.hierarchy(h -> h.allMember("All Q").level("Q")))
                    .measure("X"))
            .build(), store -> store
                    .fact("Sales").at("H", "a").at("Q", "q1").value("X", 1).add()
                    .fact("Sales").at("H", "b]c").at("Q", "q2").value("X", 2).add()
                    .fact("Sales").at("H", "d").at("Q", "q1").value("X", 4).add()));

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    /** Written and read back: the same members in the same order, the ] doubled in the unique name. */
    @Test
    void writtenAndReadBack(World world) {
        assertThatMdx(world.run(asked("SetToStr({[H].[H].[d], [H].[H].[b]]c], [H].[H].[a]})"))).cell(on("Measures", "Asked"))
                .hasValue("{[H].[H].[d], [H].[H].[b]]c], [H].[H].[a]}");
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, StrToSet(SetToStr({[H].[H].[d], [H].[H].[b]]c], [H].[H].[a]}), [H].[H]) ON 1 FROM [Sales]"))
                .rows().hasNames("d", "b]c", "a");
        assertThatMdx(world.run(asked("SetToStr({})"))).cell(on("Measures", "Asked")).hasValue("{}");
    }

    /** Tuples: the text and the hierarchies, in order. */
    @Test
    void tuplesWithTheirHierarchies(World world) {
        var tuples = world.run("SELECT {[Measures].[X]} ON 0, StrToSet(\"{([H].[H].[a], [Q].[Q].[q1]), ([H].[H].[d], [Q].[Q].[q1])}\", [H].[H], [Q].[Q]) ON 1 FROM [Sales]");
        assertThatMdx(tuples).rows().hasSize(2);
        assertThatMdx(tuples).cell(on("H", "a"), on("Q", "q1"), on("Measures", "X")).hasValue(1);
        assertThatMdx(tuples).cell(on("H", "d"), on("Q", "q1"), on("Measures", "X")).hasValue(4);
        assertThatMdx(world.run(asked("TupleToStr(StrToTuple(\"([H].[H].[a], [Q].[Q].[q2])\", [H].[H], [Q].[Q]))"))).cell(on("Measures", "Asked"))
                .hasValue("([H].[H].[a], [Q].[Q].[q2])");
    }

    /** A first argument that is no text, or a further one that is no hierarchy, is refused with a message. */
    @Test
    void refusedWithAMessage(World world) {
        MdxAssert.that(world, "SELECT {[Measures].[X]} ON 0, StrToSet(5, [H].[H]) ON 1 FROM [Sales]").fails().withMessageContaining("StrToSet");
        MdxAssert.that(world, "SELECT {[Measures].[X]} ON 0, StrToSet(\"{[H].[H].[a]}\", 5) ON 1 FROM [Sales]").fails().withMessageContaining("StrToSet");
        MdxAssert.that(world, asked("TupleToStr(StrToTuple(\"([H].[H].[a])\", 5))")).fails().withMessageContaining("StrToTuple");
    }
}
