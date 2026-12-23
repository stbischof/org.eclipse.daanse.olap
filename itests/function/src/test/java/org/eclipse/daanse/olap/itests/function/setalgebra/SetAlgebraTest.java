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
package org.eclipse.daanse.olap.itests.function.setalgebra;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.io.File;
import java.util.jar.JarFile;

import org.eclipse.daanse.olap.function.def.set.extract.ExtractResolver;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.MdxAssert;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Union, Except, Intersect, Distinct, Unorder and Extract, and a set literal that mixes its parts.
 *
 * <pre>
 * A: a1 (1), a2 (2), a3 (3)        B: b1, b2        Q: q1 > {q1a, q1b}, q2 > {q2a}
 * </pre>
 */
class SetAlgebraTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("A", d -> d.hierarchy(h -> h.allMember("All A").level("A")))
                    .dimension("B", d -> d.hierarchy(h -> h.allMember("All B").level("B")))
                    .dimension("Q", d -> d.hierarchy(h -> h.allMember("All Q").level("Parent").level("Child")))
                    .measure("X"))
            .build(), store -> {
                store.members("Q").add("q2", "q2a");
                int x = 1;
                for (String a : new String[] { "a1", "a2", "a3" }) {
                    store.fact("Sales").at("A", a).at("B", x % 2 == 1 ? "b1" : "b2").at("Q", "q1", x % 2 == 1 ? "q1a" : "q1b").value("X", x++).add();
                }
            }));

    private static final String A1 = "[A].[A].[a1]", A2 = "[A].[A].[a2]", A3 = "[A].[A].[a3]";
    private static final String B1 = "[B].[B].[b1]", B2 = "[B].[B].[b2]";

    private static String rows(String set) {
        return "SELECT {[Measures].[X]} ON 0, " + set + " ON 1 FROM [Sales]";
    }

    private static void names(World world, String set, String... expected) {
        if (expected.length == 0) {
            assertThatMdx(world.run(rows(set))).rows().isEmpty();
        } else {
            assertThatMdx(world.run(rows(set))).rows().hasNames(expected);
        }
    }

    /** Union: each element at its first occurrence without ALL, every element with ALL, in order. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Union({A2, A1}, {A1, A3})                     ; a2,a1,a3",
            "Union({A2, A1}, {A1, A3}, DISTINCT)           ; a2,a1,a3",
            "Union({A2, A1}, {A1, A3}, distinct)           ; a2,a1,a3",
            "Union({A1, A1, A2}, {A2})                     ; a1,a2",
            "Union({A2, A1}, {A1, A3}, ALL)                ; a2,a1,a1,a3",
            "Union({}, {A1, A3})                           ; a1,a3",
            "Union({A1, A3}, {})                           ; a1,a3",
            "Union(Head({A1, A2, A3}, 1), Tail({A1, A2, A3}, 1)) ; a1,a3" })
    void union(String call, String expected, World world) {
        names(world, call.replace("A1", A1).replace("A2", A2).replace("A3", A3), expected.split(","));
    }

    /** Union over tuples, and over two empty literals. */
    @Test
    void unionOfTuplesAndOfNothing(World world) {
        assertThatMdx(world.run(rows("Union(CrossJoin({" + A1 + "}, {" + B1 + ", " + B2 + "}), CrossJoin({" + A1 + ", " + A2 + "}, {" + B1 + "}))"))).rows().hasSize(3);
        assertThatMdx(world.run(rows("Union(CrossJoin({" + A1 + "}, {" + B1 + "}), CrossJoin({" + A1 + "}, {" + B1 + "}), ALL)"))).rows().hasSize(2);
        names(world, "Union({}, {})");
    }

    /** Except: what is in A and not in B, in A's order; without ALL doubles go, with ALL they stay. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Except({A3, A1, A2}, {A1})                    ; a3,a2",
            "Except({A3, A1, A2}, TopCount({A3, A1, A2}, 1, [Measures].[X])) ; a1,a2",
            "Except({A1, A1, A2}, {A3})                    ; a1,a2",
            "Except({A1, A1, A2}, {A3}, ALL)               ; a1,a1,a2",
            "Except({}, {A1})                              ; ''",
            "Except({A1, A2}, {})                          ; a1,a2" })
    void except(String call, String expected, World world) {
        names(world, call.replace("A1", A1).replace("A2", A2).replace("A3", A3), expected.isEmpty() ? new String[0] : expected.split(","));
    }

    /** Except over tuples of two hierarchies. */
    @Test
    void exceptOverTuples(World world) {
        assertThatMdx(world.run(rows("Except(CrossJoin({" + A1 + ", " + A2 + "}, {" + B1 + "}), CrossJoin({" + A2 + "}, {" + B1 + "}))"))).rows().hasSize(1);
    }

    /** Intersect: the common elements once in A's order; with ALL every occurrence in A; a tuple is common when every member is. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Intersect({A3, A1, A2}, {A2, A3})             ; a3,a2",
            "Intersect({A1, A1, A2}, {A1})                 ; a1",
            "Intersect({A1, A1, A2}, {A1}, ALL)            ; a1,a1",
            "Intersect({A1, A2}, {A1, A1, A1}, ALL)        ; a1",
            "Intersect({}, {A1})                           ; ''",
            "Intersect({A1}, {})                           ; ''" })
    void intersect(String call, String expected, World world) {
        names(world, call.replace("A1", A1).replace("A2", A2).replace("A3", A3), expected.isEmpty() ? new String[0] : expected.split(","));
    }

    @Test
    void intersectOverTuples(World world) {
        assertThatMdx(world.run(rows("Intersect(CrossJoin({" + A1 + ", " + A2 + "}, {" + B1 + "}), CrossJoin({" + A1 + "}, {" + B1 + ", " + B2 + "}))"))).rows().hasSize(1);
        assertThatMdx(world.run(rows("Intersect(CrossJoin({" + A1 + "}, {" + B1 + "}), CrossJoin({" + A1 + "}, {" + B2 + "}))"))).rows().isEmpty();
    }

    /** Distinct keeps the first occurrence in place; Unorder leaves an Order alone; Extract projects in argument order. */
    @Test
    void distinctUnorderAndExtract(World world) {
        names(world, "Distinct({" + A2 + ", " + A1 + ", " + A2 + ", " + A3 + ", " + A1 + "})", "a2", "a1", "a3");
        assertThatMdx(world.run(rows("Distinct(CrossJoin({" + A1 + ", " + A1 + "}, {" + B1 + "}))"))).rows().hasSize(1);
        names(world, "Unorder(Order({" + A1 + ", " + A2 + ", " + A3 + "}, [Measures].[X], DESC))", "a3", "a2", "a1");
        var extracted = world.run(rows("Extract(CrossJoin({" + A1 + ", " + A2 + "}, {" + B1 + ", " + B2 + "}), [B].[B], [A].[A])"));
        assertThatMdx(extracted).rows().hasSize(4);
        names(world, "Extract(CrossJoin({" + A1 + ", " + A2 + "}, {" + B1 + ", " + B2 + "}), [B].[B])", "b1", "b2");
        MdxAssert.that(world, rows("Extract(CrossJoin({" + A1 + "}, {" + B1 + "}), [Q].[Q])")).fails().withMessageContaining("Q");
        MdxAssert.that(world, rows("Extract(CrossJoin({" + A1 + "}, {" + B1 + "}), [A].[A], [A].[A])")).fails().withMessageContaining("A");
    }

    /** A set literal mixing members, sets and a level is flat, in writing order; a null member falls out everywhere. */
    @Test
    void aSetLiteralThatMixes(World world) {
        names(world, "{" + A2 + ", {" + A1 + ", " + A3 + "}, [A].[A].[A]}", "a2", "a1", "a3", "a1", "a2", "a3");   // a level is its members; a literal keeps duplicates
        names(world, "{[Q].[Q].[q1].Children, [Q].[Q].[q2]}", "q1a", "q1b", "q2");
        names(world, "{" + A3 + ".NextMember}");
        names(world, "{" + A3 + ".NextMember, {}}");
        assertThatMdx(world.run(rows("CrossJoin({" + A3 + ".NextMember}, {" + B1 + "})"))).rows().isEmpty();
        assertThatMdx(world.run(rows("Generate({" + A1 + "}, CrossJoin({" + A3 + ".NextMember}, {" + B1 + "}))"))).rows().isEmpty();
    }

    /** Incompatible hierarchies: a message naming the hierarchy, never a raw exception. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "CrossJoin({A1}, {A2})                          ; A",
            "CrossJoin({A1}, CrossJoin({B1}, {A2}))         ; A",
            "{A1, B1}                                       ; B",
            "{(A1, B1), (B2, A2)}                           ; A",
            "Union({A1}, {B1})                              ; hierarch",
            "Union({A1}, 5)                                 ; Union",
            "AddCalculatedMembers(CrossJoin({A1}, {B1}))    ; AddCalculatedMembers" })
    void incompatibleHierarchies(String call, String message, World world) {
        MdxAssert.that(world, rows(call.replace("A1", A1).replace("A2", A2).replace("B1", B1).replace("B2", B2))).fails().withMessageContaining(message);
    }

    /** Extract is registered under OSGi like every other resolver: its component description is in the jar. */
    @Test
    void extractIsRegisteredUnderOsgi() throws Exception {
        var source = ExtractResolver.class.getProtectionDomain().getCodeSource();
        Assumptions.assumeTrue(source != null && source.getLocation().getPath().endsWith(".jar"), "the function module is on the class path as a jar");
        try (var jar = new JarFile(new File(source.getLocation().toURI()))) {
            Assertions.assertNotNull(jar.getEntry("OSGI-INF/org.eclipse.daanse.olap.function.def.set.extract.ExtractResolver.xml"),
                    "component description of ExtractResolver, beside the one of UnionResolver");
            Assertions.assertNotNull(jar.getEntry("OSGI-INF/org.eclipse.daanse.olap.function.def.union.UnionResolver.xml"));
        }
    }
}
