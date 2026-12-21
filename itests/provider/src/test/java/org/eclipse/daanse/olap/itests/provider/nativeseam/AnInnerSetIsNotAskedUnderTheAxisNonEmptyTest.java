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
package org.eclipse.daanse.olap.itests.provider.nativeseam;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.evaluator.NativeEvaluatorFactory;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * NON EMPTY belongs to the axis and applies to what the axis set gives, not to the sets inside it. A function
 * whose answer depends on how many members its set has, or where they stand, asks for that set without the
 * axis's NON EMPTY: otherwise a native top count inside it, read under NON EMPTY, drops the empty members
 * before the outer function counts them. In Analysis Services
 * {@code NON EMPTY BottomCount(TopCount(Categories, 10, Sales), 1, Sales)} is empty when the bottom one is a
 * category without sales, which NON EMPTY then removes.
 */
class AnInnerSetIsNotAskedUnderTheAxisNonEmptyTest {

    /** What the seam was asked: the function and whether the evaluator stood under NON EMPTY. */
    record Ask(String function, boolean nonEmpty) {
    }

    /** Answers nothing, writes down every ask with the evaluator's NON EMPTY. */
    static final class Recording extends NativeEvaluatorFactory {
        final List<Ask> asks = new CopyOnWriteArrayList<>();

        Recording() {
            setEnabled(true);
        }

        @Override
        public NativeEvaluator createEvaluator(Evaluator evaluator, FunctionDefinition fun, Expression[] args,
                boolean enableNativeFilter) {
            asks.add(new Ask(fun.getFunctionMetaData().operationAtom().name(), evaluator.isNonEmpty()));
            return null;
        }

        /** Per ask of the function, whether the evaluator stood under NON EMPTY. */
        List<Boolean> nonEmptyOf(String function) {
            return asks.stream().filter(ask -> ask.function().equalsIgnoreCase(function)).map(Ask::nonEmpty).toList();
        }
    }

    static World shop(Recording seam) {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                        .measure("Amount"))
                .build(), store -> {
                    store.fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                            .fact("Sales").at("Store", "DE", "Jena").value("Amount", 20).add()
                            .fact("Sales").at("Store", "FR", "Paris").value("Amount", 40).add();
                    // a city without facts: what NON EMPTY removes, and what an inner count must still see
                    store.members("Store").add("FR", "Lyon");
                })
                .nativeEvaluator(seam);
    }

    @Test
    void aBottomCountAsksForItsSetWithoutTheAxisNonEmpty() {
        Recording seam = new Recording();
        try (World world = shop(seam)) {
            world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY BottomCount(TopCount([Store].[Store].[City].Members,"
                    + " 4, [Measures].[Amount]), 1, [Measures].[Amount]) ON 1 FROM [Sales]");
        }
        // the outer one is asked under the axis's NON EMPTY (once per pass over the axis), the inner one is not
        assertThat(seam.nonEmptyOf("BottomCount")).isNotEmpty().containsOnly(true);
        assertThat(seam.nonEmptyOf("TopCount")).isNotEmpty().containsOnly(false);
    }

    @Test
    void aTopCountAsksForItsSetWithoutTheAxisNonEmpty() {
        Recording seam = new Recording();
        try (World world = shop(seam)) {
            world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY TopCount(Filter([Store].[Store].[City].Members,"
                    + " [Measures].[Amount] > 0), 2, [Measures].[Amount]) ON 1 FROM [Sales]");
        }
        assertThat(seam.nonEmptyOf("TopCount")).isNotEmpty().containsOnly(true);
        assertThat(seam.nonEmptyOf("Filter")).isNotEmpty().containsOnly(false);
    }

    /** TopPercent and TopSum read their set and its values as TopCount does, without the axis's NON EMPTY. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "TopPercent", "TopSum", "BottomPercent", "BottomSum" })
    void aPercentOrASumAsksForItsSetWithoutTheAxisNonEmpty(String function) {
        Recording seam = new Recording();
        try (World world = shop(seam)) {
            world.run("SELECT {[Measures].[Amount]} ON 0, NON EMPTY " + function + "(Filter([Store].[Store].[City].Members,"
                    + " [Measures].[Amount] > 0), 50, [Measures].[Amount]) ON 1 FROM [Sales]");
        }
        assertThat(seam.nonEmptyOf("Filter")).isNotEmpty().containsOnly(false);
    }

    @Test
    void aRankAsksForItsSetWithoutTheAxisNonEmpty() {
        Recording seam = new Recording();
        try (World world = shop(seam)) {
            world.run("WITH MEMBER [Measures].[R] AS Rank([Store].[Store].CurrentMember,"
                    + " TopCount([Store].[Store].[City].Members, 4, [Measures].[Amount]))"
                    + " SELECT {[Measures].[R]} ON 0,"
                    + " NON EMPTY Order([Store].[Store].[City].Members, [Measures].[R], BASC) ON 1 FROM [Sales]");
        }
        assertThat(seam.nonEmptyOf("TopCount")).isNotEmpty().containsOnly(false);
    }
}
