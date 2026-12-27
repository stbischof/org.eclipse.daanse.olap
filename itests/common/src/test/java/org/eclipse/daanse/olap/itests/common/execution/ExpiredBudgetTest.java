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
package org.eclipse.daanse.olap.itests.common.execution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import java.time.Duration;

import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.EventAssert;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * A query whose budget has run out ends with the timeout message, and it ends at once rather than after a wait.
 *
 * <pre>
 * Store        Amount
 * DE / Berlin     10
 * DE / Jena       20
 * FR / Paris      40
 * </pre>
 */
class ExpiredBudgetTest {

    private static final String CITIES =
            "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[City].Members ON 1 FROM [Sales]";

    private static World shop() {
        return World.of(Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Store", d -> d.hierarchy(h -> h.level("Country").level("City")))
                        .measure("Amount"))
                .build(), store -> store
                        .fact("Sales").at("Store", "DE", "Berlin").value("Amount", 10).add()
                        .fact("Sales").at("Store", "DE", "Jena").value("Amount", 20).add()
                        .fact("Sales").at("Store", "FR", "Paris").value("Amount", 40).add());
    }

    /** A budget so small that it is spent before the first cell is asked for. */
    private static World alreadySpent(World world) {
        return world.config("executeDuration", 1).config("executeDurationUnit", "NANOSECONDS");
    }

    @Nested
    class WhenTheBudgetOfAQueryHasRunOut {

        /** The budget holds where the cells are asked for in the condition of a Filter. */
        @Test
        void aFilterConditionEndsByTimeoutToo() {
            try (World world = alreadySpent(shop())) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0,"
                        + " Filter([Store].[Store].[City].Members, [Measures].[Amount] > 15) ON 1 FROM [Sales]"))
                        .failed().timedOut().withMessageContaining("Query timeout of");
            }
        }

        /** And inside a Generate that nests a Filter. */
        @Test
        void aNestedGenerateEndsByTimeoutToo() {
            try (World world = alreadySpent(shop())) {
                assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, Generate([Store].[Store].[Country].Members,"
                        + " Filter([Store].[Store].CurrentMember.Children, [Measures].[Amount] > 15)) ON 1 FROM [Sales]"))
                        .failed().timedOut().withMessageContaining("Query timeout of");
            }
        }

        @Test
        void theQueryEndsByTimeoutAndSaysHowLongItHad() {
            try (World world = alreadySpent(shop())) {
                assertThatMdx(world.run(CITIES)).failed().timedOut()
                        .withMessageContaining("Query timeout of");
            }
        }

        @Test
        void itEndsAtOnceAndNobodyWaitsForTheBudget() {
            try (World world = alreadySpent(shop())) {
                QueryOutcome outcome = world.run(CITIES);

                assertThat(outcome.succeeded()).describedAs(outcome.describeFailure()).isFalse();
                assertThat(outcome.duration()).describedAs("the time the query took before it gave up")
                        .isLessThan(Duration.ofSeconds(5));
            }
        }

        @Test
        void theContextAnnouncesTheEndOfTheQueryAsATimeout() {
            try (World world = alreadySpent(shop()).recordingEvents()) {
                EventAssert.assertThatEventsOf(world, CITIES).startedAndEndedTheQueryInThatOrder()
                        .endedTheQueryAs(Execution.State.TIMEOUT);
            }
        }
    }

    @Nested
    class WhenTheBudgetIsBigEnough {

        @Test
        void theSameQueryAnswersItsValues() {
            try (World world = shop().config("executeDuration", 30).config("executeDurationUnit", "MINUTES")) {
                assertThatMdx(world.run(CITIES)).values(10, 20, 40);
            }
        }
    }

    @Nested
    class WhenNoBudgetIsSetAtAll {

        @Test
        void theQueryRunsToItsEnd() {
            try (World world = shop()) {
                assertThatMdx(world.run(CITIES)).values(10, 20, 40);
            }
        }
    }
}
