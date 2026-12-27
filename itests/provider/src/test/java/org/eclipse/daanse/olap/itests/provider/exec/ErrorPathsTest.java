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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.List;

import org.eclipse.daanse.olap.api.execution.QueryCanceledException;
import org.eclipse.daanse.olap.api.execution.QueryTimeoutException;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.query.component.QueryImpl;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Where an error goes: into one cell, or out of the query with a message that names its reason.
 */
class ErrorPathsTest {

    private static World world() {
        return World.of(Olap.catalog("Shop").cube("Sales", c -> c
                .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country"))).measure("Amount")).build(),
                store -> store.fact("Sales").at("Geo", "DE").value("Amount", 10).add());
    }

    @Test
    void anErrorInOneCellStaysInThatCell() {
        try (World world = world()) {
            var result = world.run("WITH MEMBER [Measures].[Bad] AS '[Geo].[Geo].CurrentMember.Properties(\"Nope\")' "
                    + "SELECT {[Measures].[Amount], [Measures].[Bad]} ON 0 FROM [Sales]");
            assertThatMdx(result).cell(on("Measures", "Amount")).hasValue(10);
            assertThatMdx(result).cell(on("Measures", "Bad")).isError();
        }
    }

    @Test
    void aQueryThatCannotBeResolvedSaysWhyInItsOuterMessage() {
        try (World world = world()) {
            assertThatThrownBy(() -> world.connection().createStatement().executeQuery(
                    "SELECT {[Measures].[Nothing]} ON 0 FROM [Sales]")).hasMessageContaining("Nothing").hasCauseInstanceOf(RuntimeException.class);
        }
    }

    /** The outer message names the reason with its names; the reason stays attached as the cause. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "a comment inside a name      ; SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE [/*x*/Geo].[Geo].[DE] ; MDX object '[/*x*/Geo].[Geo].[DE]' not found in cube 'Sales'",
            "two members of one hierarchy ; SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE ([Geo].[Geo].[DE], [Geo].[Geo].[DE]) ; Tuple contains more than one member of hierarchy '[Geo].[Geo]'" })
    void eachReasonAQueryCannotBeResolvedStandsInItsOuterMessage(String kind, String mdx, String reason) {
        try (World world = world()) {
            assertThatThrownBy(() -> world.connection().createStatement().executeQuery(mdx))
                    .hasMessageContaining(reason).hasCauseInstanceOf(RuntimeException.class);
        }
    }

    @Test
    void anAxisTheQueryDoesNotHaveIsNamedAsMissing() {
        try (World world = world()) {
            Query query = world.connection().parseQuery("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            assertThatThrownBy(() -> ((QueryImpl) query).setAxisShowEmptyCells(3, true)).hasMessageContaining("Axis 3 does not exist");
        }
    }

    /** A function Stop(kind) that throws a cancel or a timeout of the api or of the common kind. */
    private static World stopping() {
        return World.of(Olap.catalog("Shop")
                .function("Stop", ValueKind.NUMERIC,
                        List.of(ValueKind.STRING), args -> {
                            throw switch ((String) args[0]) {
                            case "api-cancel" -> new QueryCanceledException("Query canceled");
                            case "api-timeout" -> new QueryTimeoutException("Query timeout after 1s");
                            case "common-cancel" -> new org.eclipse.daanse.olap.exceptions.QueryCanceledException();
                            default -> new org.eclipse.daanse.olap.exceptions.QueryTimeoutException("Query timeout of 1 seconds reached");
                            };
                        })
                .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                        .measure("Amount")).build(),
                store -> store.fact("Sales").at("Geo", "DE").value("Amount", 10).add());
    }

    /**
     * A cancel and a timeout end the query whichever of the two kinds is thrown: no cell swallows them,
     * and the outer message says canceled, or names the time that ran out.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({ "api-cancel, Query canceled", "common-cancel, Query canceled",
            "api-timeout, Query timeout after 1s", "common-timeout, Query timeout of 1 seconds reached" })
    void aCancelAndATimeoutEndTheQueryWhicheverKindTheyAre(String kind, String message) {
        try (World world = stopping()) {
            var statement = world.connection().createStatement();
            try {
                assertThatThrownBy(() -> statement.executeQuery(
                        "WITH MEMBER [Measures].[X] AS 'Stop(\"" + kind + "\")' SELECT {[Measures].[X]} ON 0 FROM [Sales]"))
                        .hasMessage(message);
            } finally {
                statement.close();
            }
        }
    }

    /** A failure of the engine while the query runs has an outer message of its own, naming the reason. */
    @Test
    void anEngineFailureWhileTheQueryRunsSaysSoAndWhy() {
        try (World world = world().config("resultLimit", 1)) {
            assertThatThrownBy(() -> world.connection().createStatement().executeQuery(
                    "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE], [Geo].[Geo].[All Geo]} ON 1 FROM [Sales]"))
                    .hasMessageStartingWith("daanse gave exception while executing query: ")
                    .hasMessageContaining("1");
        }
    }

    /** A limit on the size of a result reaches the caller as the limit, not as some wrapper around it. */
    @Test
    void aResultLimitReachesTheCallerAsTheLimit() {
        try (World world = world().config("resultLimit", 1)) {
            assertThatMdx(world.run(
                    "SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE], [Geo].[Geo].[All Geo]} ON 1 FROM [Sales]"))
                    .fails().withCauseNamed("ResourceLimitExceededException");
        }
    }
}
