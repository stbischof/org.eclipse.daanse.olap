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
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.world.ProfileAssert.assertThatProfiling;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

class ProfileProbeTest {

    private static final String FILTERED_CITIES = "WITH SET [Busy] AS"
            + " 'Filter([Store].[Store].[City].Members, [Measures].[Amount] > 15)'"
            + " MEMBER [Measures].[Busy Amount] AS 'Sum([Busy], [Measures].[Amount])'"
            + " SELECT {[Measures].[Amount], [Measures].[Busy Amount]} ON 0, [Busy] ON 1 FROM [Sales]";

    private static final String TOTAL = "SELECT {[Measures].[Amount]} ON 0 FROM [Sales]";

    private final World world = Shop.world();

    @AfterEach
    void close() {
        world.close();
    }

    @Test
    void aProfiledQueryExplainsItsNamedSetsItsAxesAndItsBody() {
        assertThatProfiling(world, FILTERED_CITIES)
                .explains("NamedSet (Busy):", "Axis (COLUMNS):", "Axis (ROWS):", "QueryBody:");
    }

    @Test
    void thePlanOfAnAxisNamesTheExpressionsTheEngineCompiled() {
        assertThatProfiling(world, FILTERED_CITIES)
                .explainsAStepFor("NamedSet (Busy)")
                .planHasNode("NamedSet (Busy)", "FilterCalc")
                .planHasNode("NamedSet (Busy)", "LevelMembersCalc")
                .planHasNodeCount("Axis (ROWS):", 2);
    }

    @Test
    void theTimesNameTheFunctionsThatMeasureThemselves() {
        assertThatProfiling(world, FILTERED_CITIES)
                .timesCallsOf("FilterFunDef")
                .timesCallsOf("SumFunDef");
    }

    @Test
    void aQueryWithoutAMeasuredFunctionIsTimedNowhere() {
        assertThatProfiling(world, TOTAL).timesNothing();
    }

    @Test
    void profilingLeavesTheValuesOfTheQueryAlone() {
        ProfileProbe probe = ProfileProbe.profiling(world, TOTAL);

        assertThatMdx(probe.outcome()).succeeded().values(70);
        assertThatMdx(ProfileProbe.withoutProfiling(world, TOTAL)).succeeded().values(70);
    }

    @Test
    void aStepThatTheEngineNeverExplainedIsReportedWithTheOnesItDid() {
        assertThatThrownBy(() -> assertThatProfiling(world, TOTAL).explainsAStepFor("Axis (PAGES)"))
                .isInstanceOf(AssertionFailedError.class)
                .hasMessageContainingAll("expected a step Axis (PAGES)", "Axis (COLUMNS):", "QueryBody:");
    }

    @Test
    void aNodeThatIsNotInThePlanIsReportedWithThePlanItself() {
        assertThatThrownBy(() -> assertThatProfiling(world, TOTAL).planHasNode("Axis (COLUMNS)", "FilterCalc"))
                .hasMessageContainingAll("expected a node FilterCalc", "SetListCalc");
    }

    @Test
    void aTimingThatIsMissingIsReportedWithTheOnesThatCameIn() {
        assertThatThrownBy(() -> assertThatProfiling(world, FILTERED_CITIES).timesCallsOf("SumFunDef", 999))
                .hasMessageContaining("expected 999 calls of SumFunDef, the times say");
    }

    @Test
    void aQueryThatFailsExplainsNothingAndSaysSo() {
        ProfileProbe probe = ProfileProbe.profiling(world, "SELECT {[Measures].[Nothing]} ON 0 FROM [Sales]");

        assertThat(probe.outcome().succeeded()).isFalse();
        assertThat(probe.plans()).isEmpty();
        assertThat(probe.describe()).isEqualTo("the handler was never called");
    }
}
