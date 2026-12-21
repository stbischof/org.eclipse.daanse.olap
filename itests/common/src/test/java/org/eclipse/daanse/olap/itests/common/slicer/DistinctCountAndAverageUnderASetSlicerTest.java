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
package org.eclipse.daanse.olap.itests.common.slicer;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A measure that counts distinct values or takes a mean reads the facts of the whole slicer set at once.
 *
 * <pre>
 * Period        badges behind it      Badges   scores     Score
 * └─ All        k1 k2 k3 k4              4     2 4 9       5
 *    ├─ P1      k1 (2), k2 (4)           2     2 4         3
 *    ├─ P2      k2 (9), k3               2     9           9
 *    └─ P3      k3, k4                   2     -           -
 * </pre>
 */
class DistinctCountAndAverageUnderASetSlicerTest {

    private static final String P1 = "[Period].[Period].[P1]";
    private static final String P2 = "[Period].[Period].[P2]";
    private static final String P3 = "[Period].[Period].[P3]";
    private static final String MEASURES = "{[Measures].[Badges], [Measures].[Score]}";
    private static final String EARLY = "MEMBER [Period].[Period].[Early] AS 'Aggregate(" + P1 + " : " + P2 + ")'";

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Period", d -> d.time().hierarchy(h -> h.level("Period")))
                    .measure("Badges", m -> m.aggregator(AggregatorDef.Standard.DISTINCT_COUNT)
                            .kind(ValueKind.STRING))
                    .measure("Score", m -> m.aggregator(AggregatorDef.Standard.AVG)))
            .build(), store -> store
                    .fact("Sales").at("Period", "P1").value("Badges", "k1").value("Score", 2).add()
                    .fact("Sales").at("Period", "P1").value("Badges", "k2").value("Score", 4).add()
                    .fact("Sales").at("Period", "P2").value("Badges", "k2").value("Score", 9).add()
                    .fact("Sales").at("Period", "P2").value("Badges", "k3").add()
                    .fact("Sales").at("Period", "P3").value("Badges", "k3").add()
                    .fact("Sales").at("Period", "P3").value("Badges", "k4").add()));

    private static QueryOutcome slicedBy(World world, String slicer) {
        return world.run("SELECT " + MEASURES + " ON 0 FROM [Sales] WHERE " + slicer);
    }

    @Test
    void oneElementAloneCountsItsOwnDistinctValuesAndMeansItsOwnFacts(World world) {
        assertThatMdx(slicedBy(world, "{" + P1 + "}")).succeeded()
                .cell(on("Measures", "Badges")).hasValue(2);
        assertThatMdx(slicedBy(world, "{" + P1 + "}")).cell(on("Measures", "Score")).hasValue(3.0);
    }

    @Test
    void aMeanUnderASetOfPeriodsIsTakenOverAllFactsOfTheWholeSet(World world) {
        assertThatMdx(slicedBy(world, "{" + P1 + ", " + P2 + "}")).succeeded()
                .cell(on("Measures", "Score")).hasValue(5.0);
    }

    @Nested
    class WhenTheSlicerIsAPlainSetOfPeriods {

        @Test
        void aDistinctCountCountsEachValueOfTheWholeSetOnce(World world) {
            assertThatMdx(slicedBy(world, "{" + P1 + ", " + P2 + "}")).succeeded()
                    .cell(on("Measures", "Badges")).hasValue(3);
        }
    }

    @Nested
    class WhenTheSlicerMixesAnAggregateMemberWithAnOrdinaryOne {

        @Test
        void theDistinctCountSpansTheUnionOfBoth(World world) {
            QueryOutcome run = world.run("WITH " + EARLY + " SELECT " + MEASURES + " ON 0 FROM [Sales]"
                    + " WHERE {[Period].[Period].[Early], " + P3 + "}");

            assertThatMdx(run).succeeded().cell(on("Measures", "Badges")).hasValue(4);
        }

        @Test
        void theOrderOfTheTwoElementsChangesNothing(World world) {
            QueryOutcome run = world.run("WITH " + EARLY + " SELECT " + MEASURES + " ON 0 FROM [Sales]"
                    + " WHERE {" + P3 + ", [Period].[Period].[Early]}");

            assertThatMdx(run).succeeded().cell(on("Measures", "Badges")).hasValue(4);
        }

        @Test
        void theMeanSpansTheFactsOfBoth(World world) {
            QueryOutcome run = world.run("WITH " + EARLY + " SELECT " + MEASURES + " ON 0 FROM [Sales]"
                    + " WHERE {[Period].[Period].[Early], " + P3 + "}");

            assertThatMdx(run).succeeded().cell(on("Measures", "Score")).hasValue(5.0);
        }
    }
}
