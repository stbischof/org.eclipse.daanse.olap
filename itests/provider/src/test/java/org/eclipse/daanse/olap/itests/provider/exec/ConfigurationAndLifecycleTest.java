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
package org.eclipse.daanse.olap.itests.provider.exec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.common.ExecutionConfig;
import org.eclipse.daanse.olap.common.MapContextConfig;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * How a context reads its configuration, and what an ended context still answers.
 */
class ConfigurationAndLifecycleTest {

    private static MapContextConfig config(String key, Object value) {
        Map<String, Object> map = new HashMap<>();
        map.put(key, value);
        return new MapContextConfig(() -> map);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = ';', value = { "true; true", "TRUE; true", " false ; false", "yes; false", "1; false", "''; false" })
    void aBooleanIsReadOnlyFromTrueOrFalseElseItsDefault(String text, boolean expected) {
        assertThat(config("caseSensitive", text).caseSensitive()).isEqualTo(expected);
    }

    @Test
    void numbersConvertTextsTrimAndNothingIsCutOrBlank() {
        assertThat(new MapContextConfig(() -> null).resultLimit()).isZero();
        assertThat(config("resultLimit", 7L).resultLimit()).isEqualTo(7);
        assertThat(config("resultLimit", " 9 ").resultLimit()).isEqualTo(9);
        assertThat(config("resultLimit", "nine").resultLimit()).isZero();
        assertThat(config("resultLimit", Long.MAX_VALUE).resultLimit()).as("not cut to some other number").isZero();
        assertThat(config("nullMemberRepresentation", "  ").nullMemberRepresentation()).isEqualTo("#null");
        assertThat(config("executeDurationUnit", "SECONDS").executeDurationUnit()).isEqualTo(TimeUnit.SECONDS);
        assertThat(config("executeDurationUnit", TimeUnit.MINUTES).executeDurationUnit()).isEqualTo(TimeUnit.MINUTES);
    }

    @Test
    void outsideAnExecutionTheDefaultsApply() {
        assertThat(ExecutionConfig.current()).isSameAs(ExecutionConfig.DEFAULTS);
    }

    /** A function asks the static configuration while the query runs; it gets the context's. */
    private static World probing() {
        return World.of(Olap.catalog("Shop")
                .function("CaseProbe", ValueKind.NUMERIC, List.of(),
                        args -> ExecutionConfig.current().caseSensitive() ? 1.0 : 0.0)
                .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("City"))).measure("Amount"))
                .build(), store -> store.fact("Sales").at("Store", "Berlin").value("Amount", 1).add());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void withinAnExecutionTheConfigurationOfTheContextApplies(boolean caseSensitive) {
        try (World world = probing().config("caseSensitive", caseSensitive)) {
            var result = world.run("WITH MEMBER [Measures].[P] AS 'CaseProbe()' SELECT {[Measures].[P]} ON 0 FROM [Sales]");
            ResultAssertions.assertThatMdx(result)
                    .cell(ResultAssertions.on("Measures", "P"))
                    .hasNumber(caseSensitive ? 1.0 : 0.0);
            var lowerCase = world.run("SELECT {[Store].[Store].[berlin]} ON 0 FROM [Sales]");
            assertThat(lowerCase.succeeded()).as("a name in other case under caseSensitive=" + caseSensitive)
                    .isEqualTo(!caseSensitive);
        }
        assertThat(ExecutionConfig.current()).isSameAs(ExecutionConfig.DEFAULTS);
    }

    @Test
    @SuppressWarnings({ "rawtypes", "unchecked" })
    void anEndedContextRefusesNewConnectionsAndStatements() {
        World world = World.of(Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount")).build(), store -> { });
        Context<?> context = world.context();
        world.close();
        assertThatThrownBy(() -> ((Context) context).addConnection(null)).hasMessageContaining("shut");
        assertThatThrownBy(() -> context.addStatement(null)).hasMessageContaining("shut");
    }

    @Test
    void theKeywordsAreAFixedListInTheirSpelling() {
        assertThat(Context.KEYWORD_LIST).contains("DrillThrough", "Descendants", "Hierarchy_Unique_Name");
        assertThatThrownBy(() -> Context.KEYWORD_LIST.add("New")).isInstanceOf(UnsupportedOperationException.class);
    }
}
