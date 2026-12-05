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
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The spread of the quizzes over the error kinds: no kind above its share of all pairs, each in enough worlds, a
 * directed kind with its counter questions, a two-way kind with its answers in both ways; read from the worlds'
 * sources, judged as a report or enforced.
 */
class QuizSpreadTest {

    /**
     * {@code pairs} answers and {@code counters} counters of a kind, spread over {@code worlds} worlds; the answers of
     * a two-way kind go its first way, then its second, {@code firstWay} of them the first.
     */
    private static List<QuizSpread.Declared> declared(ErrorKind kind, int pairs, int counters, int worlds,
            int firstWay) {
        List<QuizSpread.Declared> declared = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            String way = kind.directions().isEmpty() ? null : kind.directions().get(i < firstWay ? 0 : 1);
            declared.add(new QuizSpread.Declared("a.World" + (i % worlds) + "Test", "a", kind, Quiz.Correct.FALSE,
                    false, way));
        }
        for (int i = 0; i < counters; i++) {
            declared.add(new QuizSpread.Declared("a.World" + ((pairs + i) % worlds) + "Test", "a", kind,
                    Quiz.Correct.TRUE, true, null));
        }
        return declared;
    }

    private static List<QuizSpread.Declared> declared(ErrorKind kind, int pairs, int counters, int worlds) {
        return declared(kind, pairs, counters, worlds, pairs / 2);
    }

    private static List<QuizSpread.Kind> balanced() {
        List<QuizSpread.Declared> all = new ArrayList<>();
        all.addAll(declared(ErrorKind.WRONG_LEVEL, 20, 0, 10));
        all.addAll(declared(ErrorKind.WRONG_HIERARCHY, 20, 0, 10));
        all.addAll(declared(ErrorKind.MISSING_ORDER, 21, 7, 10));
        all.addAll(declared(ErrorKind.UNASKED_YEAR, 12, 3, 10));
        all.addAll(declared(ErrorKind.WRONG_MEASURE, 20, 0, 10));
        return QuizSpread.kinds(all);
    }

    @Test
    void aBalancedSpreadBreaksNothing() {
        assertThat(balanced()).extracting(QuizSpread.Kind::kind, QuizSpread.Kind::pairs, QuizSpread.Kind::counters,
                QuizSpread.Kind::worlds).first().isEqualTo(tuple(ErrorKind.MISSING_ORDER, 21, 7, 10));
        assertThat(QuizSpread.violations(balanced(), 0.25, 10)).isEmpty();
    }

    @Test
    void aKindAboveItsShareOfAllPairsBreaksTheSpread() {
        List<QuizSpread.Declared> all = new ArrayList<>(declared(ErrorKind.WRONG_LEVEL, 30, 0, 10));
        all.addAll(declared(ErrorKind.MISSING_ORDER, 10, 4, 10));

        assertThat(QuizSpread.violations(QuizSpread.kinds(all), 0.25, 10))
                .as("a quarter itself is within the share").containsExactly(
                        "wrong-level: 30 of 40 pairs (75 %), more than 25 %");
    }

    @Test
    void aDirectedKindNeedsItsCounterQuestionsAndNoOtherKindDoes() {
        List<QuizSpread.Declared> all = new ArrayList<>();
        all.addAll(declared(ErrorKind.MISSING_FILTER, 30, 9, 10));
        all.addAll(declared(ErrorKind.WRONG_ORDER, 8, 2, 10));
        all.addAll(declared(ErrorKind.MEASURE_IN_WHERE, 8, 3, 10));
        all.addAll(declared(ErrorKind.WRONG_LEVEL, 30, 0, 10));
        all.addAll(declared(ErrorKind.WRONG_COUNT, 30, 0, 10));
        all.addAll(declared(ErrorKind.AXES_SWAPPED, 30, 0, 3));

        assertThat(QuizSpread.violations(QuizSpread.kinds(all), 1.0, 10)).as("in the order of the kinds")
                .containsExactly("axes-swapped: in 3 worlds, fewer than 10",
                        "wrong-order: 2 counter questions to 8 pairs, fewer than 3 (a handful)",
                        "missing-filter: 9 counter questions to 30 pairs, fewer than 10 (a third)");
    }

    @Test
    void aTwoWayKindGoesBothWaysAndNamesItsWay() {
        List<QuizSpread.Declared> all = new ArrayList<>();
        all.addAll(declared(ErrorKind.WRONG_LEVEL, 30, 0, 10, 20));
        all.addAll(declared(ErrorKind.WRONG_AGGREGATION, 30, 0, 10, 21));
        all.addAll(declared(ErrorKind.WRONG_PERIOD, 9, 0, 10, 3));
        all.add(new QuizSpread.Declared("a.World9Test", "a", ErrorKind.WRONG_PERIOD, Quiz.Correct.FALSE, false, null));

        List<QuizSpread.Kind> kinds = QuizSpread.kinds(all);

        assertThat(QuizSpread.violations(kinds, 1.0, 10)).as("two thirds themselves are within the rule")
                .containsExactly("wrong-aggregation: 21 of 30 answers go sum, more than two thirds",
                        "wrong-period: 1 of 10 answers name no direction");
        assertThat(QuizSpread.table(kinds)).contains("coarser 20, finer 10").contains("earlier 3, later 6, - 1");
    }

    @Test
    void aReportLetsTheViolationsPassAndEnforcingFailsOnThem() {
        List<String> violations = List.of("wrong-level: in 3 worlds, fewer than 10");

        assertThatCode(() -> QuizSpread.judge(violations, QuizSpread.REPORT)).doesNotThrowAnyException();
        assertThatCode(() -> QuizSpread.judge(List.of(), QuizSpread.ENFORCE)).doesNotThrowAnyException();
        assertThatThrownBy(() -> QuizSpread.judge(violations, QuizSpread.ENFORCE)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("wrong-level: in 3 worlds, fewer than 10");
        assertThatThrownBy(() -> QuizSpread.judge(violations, "strict")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("report or enforce");
    }

    @Test
    void theSourcesAreScannedForAnswersAndCounters(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("a/b"));
        Files.writeString(dir.resolve("a/b/TheCitiesTest.java"), """
                class TheCitiesTest {
                    void cities() {
                        open.execute(Ask.of(shortQuestion, longQuestion, mdx)
                                .counter(ErrorKind.CHILDREN_FOR_DESCENDANTS)
                                .wrong(ErrorKind.WRONG_LEVEL, states, "One level up.")
                                .acceptable( ErrorKind.UNASKED_YEAR, inOneYear, "No year was asked."));
                    }
                }
                """);
        Files.writeString(dir.resolve("a/TheStatesTest.java"), """
                class TheStatesTest {
                    void states() {
                        open.execute(Ask.of(shortQuestion, longQuestion, mdx).wrong(ErrorKind.WRONG_LEVEL,
                                cities, "One level down (the cities).").toward("finer")
                                .wrong(ErrorKind.WRONG_MEASURE, other, "Another measure."));
                    }
                }
                """);
        Files.writeString(dir.resolve("a/Helper.java"), ".wrong(ErrorKind.WRONG_MEASURE, x, \"y\")");

        List<QuizSpread.Declared> declared = QuizSpread.scan(dir);

        assertThat(declared).extracting(QuizSpread.Declared::world, QuizSpread.Declared::area,
                QuizSpread.Declared::kind, QuizSpread.Declared::correct, QuizSpread.Declared::counter,
                QuizSpread.Declared::direction)
                .as("a way belongs to the answer before it").containsExactlyInAnyOrder(
                        tuple("a.TheStatesTest", "a", ErrorKind.WRONG_LEVEL, Quiz.Correct.FALSE, false, "finer"),
                        tuple("a.TheStatesTest", "a", ErrorKind.WRONG_MEASURE, Quiz.Correct.FALSE, false, null),
                        tuple("a.b.TheCitiesTest", "a.b", ErrorKind.WRONG_LEVEL, Quiz.Correct.FALSE, false, null),
                        tuple("a.b.TheCitiesTest", "a.b", ErrorKind.UNASKED_YEAR, Quiz.Correct.ACCEPTABLE, false,
                                null),
                        tuple("a.b.TheCitiesTest", "a.b", ErrorKind.CHILDREN_FOR_DESCENDANTS, Quiz.Correct.TRUE,
                                true, null));
        assertThat(QuizSpread.table(QuizSpread.kinds(declared))).contains("wrong-level").contains("all");
    }
}
