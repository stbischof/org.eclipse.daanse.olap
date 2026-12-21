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
package org.eclipse.daanse.olap.itests.provider.nativeseam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.calc.base.type.tuplebase.ArrayTupleList;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.world.FakeNativeEvaluator;
import org.eclipse.daanse.olap.testkit.world.NativeAnswers;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

/**
 * What the native seam answers is the set: the function takes it as it is and computes nothing itself. The answers
 * here are sets the engine would never compute -- a tuple without facts under NON EMPTY, one city of several --, so a
 * function that computed the set itself would show it. An answer that can only be walked, as a provider that streams
 * its rows hands it back, is taken the same way.
 *
 * <pre>
 * Sales: Store Country > City (DE Berlin, DE Jena, FR Paris), Channel (Shop, Web);  Amount
 *   Berlin Shop 10 | Jena Web 20 | Paris Shop 40
 * </pre>
 */
class WhatTheSeamAnswersIsTheSetTest {

    static World shop(NativeAnswers seam) {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                        .dimension("Channel", d -> d.hierarchy(h -> h.level("Channel")))
                        .measure("Amount"))
                .build(), store -> store
                        .fact("Sales").at("Store", "DE", "Berlin").at("Channel", "Shop").value("Amount", 10).add()
                        .fact("Sales").at("Store", "DE", "Jena").at("Channel", "Web").value("Amount", 20).add()
                        .fact("Sales").at("Store", "FR", "Paris").at("Channel", "Shop").value("Amount", 40).add())
                .nativeEvaluator(seam);
    }

    /**
     * FR with Web has no fact, FR with Shop has 40: the engine itself would answer DE/Shop, DE/Web and FR/Shop, the
     * seam answers only the two French tuples.
     */
    private static FakeNativeEvaluator french(World world, boolean iterableOnly) {
        ArrayTupleList tuples = new ArrayTupleList(2);
        tuples.add(List.of(world.member("[Store].[Store].[FR]"), world.member("[Channel].[Channel].[Web]")));
        tuples.add(List.of(world.member("[Store].[Store].[FR]"), world.member("[Channel].[Channel].[Shop]")));
        FakeNativeEvaluator answer = FakeNativeEvaluator.returning(tuples);
        return iterableOnly ? answer.asAnIterableOnly() : answer;
    }

    /**
     * The function takes the seam's answer as it is, a list or a set that can only be walked (that one was cast and
     * failed the query with a ClassCastException); NON EMPTY on the axis still drops the French tuple without facts,
     * NonEmptyCrossJoin keeps what the seam answered.
     */
    @ParameterizedTest(name = "{0} as {1}")
    @CsvSource(delimiter = ';', value = {
            "Crossjoin         ; list     ; NON EMPTY Crossjoin([Store].[Store].[Country].Members, [Channel].[Channel].[Channel].Members) ; [Store].[Store].[FR] / [Channel].[Channel].[Shop]",
            "Crossjoin         ; iterable ; NON EMPTY Crossjoin([Store].[Store].[Country].Members, [Channel].[Channel].[Channel].Members) ; [Store].[Store].[FR] / [Channel].[Channel].[Shop]",
            "NonEmptyCrossJoin ; list     ; NonEmptyCrossJoin([Store].[Store].[Country].Members, [Channel].[Channel].[Channel].Members) ; [Store].[Store].[FR] / [Channel].[Channel].[Web] | [Store].[Store].[FR] / [Channel].[Channel].[Shop]",
            "NonEmptyCrossJoin ; iterable ; NonEmptyCrossJoin([Store].[Store].[Country].Members, [Channel].[Channel].[Channel].Members) ; [Store].[Store].[FR] / [Channel].[Channel].[Web] | [Store].[Store].[FR] / [Channel].[Channel].[Shop]" })
    void aCrossjoinTakesTheTuplesTheSeamAnswers(String function, String form, String set, String rows) {
        NativeAnswers seam = NativeAnswers.inTheWay();
        try (World world = shop(seam)) {
            FakeNativeEvaluator answer = french(world, form.trim().equals("iterable"));
            seam.answering(function.trim(), answer);
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, " + set.trim() + " ON 1 FROM [Sales]");
            assertThat(result.failure()).isEmpty();
            assertThatMdx(result).rows().hasUniqueNames(Arrays.stream(rows.split("\\|")).map(String::trim)
                    .toArray(String[]::new));
            assertThat(answer.executions()).isPositive();
        }
    }

    /**
     * A seam that declines when asked -- a source that finds only while building its query that it cannot express the
     * read -- leaves the set to the function: it answers what the engine computes without the seam.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "Crossjoin         ; NON EMPTY Crossjoin([Store].[Store].[Country].Members, [Channel].[Channel].[Channel].Members)",
            "NonEmptyCrossJoin ; NonEmptyCrossJoin([Store].[Store].[Country].Members, [Channel].[Channel].[Channel].Members)",
            "Filter            ; Filter([Store].[Store].[City].Members, [Measures].[Amount] > 15)",
            "TopCount          ; TopCount([Store].[Store].[City].Members, 2, [Measures].[Amount])" })
    void aSeamThatDeclinesWhenAskedLeavesTheSetToTheFunction(String function, String set) {
        String mdx = "SELECT {[Measures].[Amount]} ON 0, " + set.trim() + " ON 1 FROM [Sales]";
        List<String> engine;
        try (World world = shop(NativeAnswers.inTheWay())) {
            engine = rowNames(world.run(mdx));
        }
        NativeAnswers seam = NativeAnswers.inTheWay();
        try (World world = shop(seam)) {
            FakeNativeEvaluator declining = FakeNativeEvaluator.declining();
            seam.answering(function.trim(), declining);
            var result = world.run(mdx);
            assertThat(result.failure()).isEmpty();
            assertThat(rowNames(result)).isNotEmpty().containsExactlyElementsOf(engine);
            assertThat(declining.executions()).isPositive();
        }
    }

    private static List<String> rowNames(QueryOutcome outcome) {
        return outcome.view().orElseThrow().axes().get(1).positions().stream()
                .map(position -> position.members().stream().map(m -> m.uniqueName()).toList().toString()).toList();
    }

    /** TopCount takes the seam's answer as it is, also one that can only be walked. */
    @ParameterizedTest(name = "TopCount as {0}")
    @CsvSource({ "list", "iterable" })
    void topCountTakesTheMembersTheSeamAnswers(String form) {
        NativeAnswers seam = NativeAnswers.inTheWay();
        try (World world = shop(seam)) {
            FakeNativeEvaluator answer = FakeNativeEvaluator.returning(world, "[Store].[Store].[DE].[Berlin]");
            seam.answering("TopCount", form.equals("iterable") ? answer.asAnIterableOnly() : answer);
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, "
                    + "TopCount([Store].[Store].[City].Members, 1, [Measures].[Amount]) ON 1 FROM [Sales]");
            assertThat(result.failure()).isEmpty();
            // the engine itself would answer Paris (40)
            assertThatMdx(result).rows().hasNames("Berlin");
        }
    }

    @ParameterizedTest(name = "Filter as {0}")
    @CsvSource({ "list", "iterable" })
    void aFilterTakesTheMembersTheSeamAnswers(String form) {
        NativeAnswers seam = NativeAnswers.inTheWay();
        try (World world = shop(seam)) {
            // Berlin does not pass the condition; the seam's answer is what passes
            FakeNativeEvaluator answer = FakeNativeEvaluator.returning(world, "[Store].[Store].[DE].[Berlin]");
            seam.answering("Filter", form.equals("iterable") ? answer.asAnIterableOnly() : answer);
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, "
                    + "Filter([Store].[Store].[City].Members, [Measures].[Amount] > 15) ON 1 FROM [Sales]");
            assertThatMdx(result).rows().hasNames("Berlin");
        }
    }

    /**
     * Filter inside Count is compiled as an iterator, not as a list; it asks the seam all the same and counts what
     * the seam answers (Filter as a list and as an iterator).
     */
    @Test
    void aFilterCompiledAsAnIteratorAsksTheSeamToo() {
        NativeAnswers seam = NativeAnswers.inTheWay();
        try (World world = shop(seam)) {
            FakeNativeEvaluator answer = FakeNativeEvaluator.returning(world, "[Store].[Store].[DE].[Berlin]",
                    "[Store].[Store].[DE].[Jena]", "[Store].[Store].[FR].[Paris]").asAnIterableOnly();
            seam.answering("Filter", answer);
            var result = world.run("WITH MEMBER [Measures].[Passing] AS "
                    + "'Count(Filter([Store].[Store].[City].Members, [Measures].[Amount] > 15))' "
                    + "SELECT {[Measures].[Passing]} ON 0 FROM [Sales]");
            assertThatMdx(result).cell(on("Measures", "Passing")).hasValue(3);
            assertThat(answer.executions()).isPositive();
        }
    }

    /** DrilldownLevelTop takes the seam's answer unchanged. */
    @Test
    void drilldownLevelTopTakesTheMembersTheSeamAnswers() {
        NativeAnswers seam = NativeAnswers.inTheWay();
        try (World world = shop(seam)) {
            seam.answering("DrilldownLevelTop", FakeNativeEvaluator.returning(world, "[Store].[Store].[DE]",
                    "[Store].[Store].[DE].[Berlin]"));
            var result = world.run("SELECT {[Measures].[Amount]} ON 0, "
                    + "DrilldownLevelTop({[Store].[Store].[DE]}, 1, , [Measures].[Amount]) ON 1 FROM [Sales]");
            // the engine itself would put Jena (20) under DE, not Berlin (10)
            assertThatMdx(result).rows().hasNames("DE", "Berlin");
        }
    }
}
