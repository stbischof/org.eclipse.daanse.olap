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
package org.eclipse.daanse.olap.itests.provider.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.time.Instant;
import java.util.List;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.exceptions.FailedToParseQueryException;
import org.eclipse.daanse.olap.function.services.standard.StandardFunctions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.core.OlapProvider;
import org.eclipse.daanse.olap.provider.core.ProviderContext;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.provider.store.MemoryStore;
import org.junit.jupiter.api.Test;

/**
 * Starting, asking and closing a provider context, and what a connection and a failing execution leave
 * behind.
 */
class ProviderContextTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country"))).measure("Amount"))
            .role("Clerk", r -> r.cube("Sales", Access.Cube.ALL))
            .build();

    static MemoryStore store() {
        return MemoryStore.of(SHOP).declareMembersFromFacts()
                .fact("Sales").at("Geo", "DE").value("Amount", 5).add()
                .fact("Sales").at("Geo", "FR").value("Amount", 7).add();
    }

    // ---- 001 starting ---------------------------------------------------------------------------------------

    @Test
    void aContextNeedsBothSourcesAndKeepsACellCacheOnlyWhereTheSourceHasNone() {
        assertThatThrownBy(() -> OlapProvider.context(SHOP).cells(store()).start()).hasMessageContaining("member source");
        assertThatThrownBy(() -> OlapProvider.context(SHOP).members(store()).start()).hasMessageContaining("cell source");
        MemoryStore data = store();
        ProviderContext context = OlapProvider.context(SHOP).members(data).cells(data).maxCachedCells(0).start();
        try {
            assertThat(context.cellCache()).as("a cache, of the standard size").isNotNull();
        } finally {
            context.close();
        }
    }

    // ---- 002 checks at the start ------------------------------------------------------------------------------

    @Test
    void aFormulaThatDoesNotResolveStopsTheStartWithCubeAndExpression() {
        CatalogDef broken = Olap.catalog("Broken")
                .cube("Sales", c -> c.measure("Amount").calculatedMember("Bad", "[Measures].[Nope] * 2"))
                .build();
        MemoryStore data = MemoryStore.of(broken).declareMembersFromFacts();
        assertThatThrownBy(() -> World.of(broken, s -> { }).context())
                .hasMessageContaining("Sales").hasMessageContaining("[Measures].[Nope]");
        ProviderContext plain = OlapProvider.context(SHOP).members(store()).cells(store()).start();
        try {
            assertThat(plain.getName()).isEqualTo("Shop");
        } finally {
            plain.close();
        }
        assertThat(data).isNotNull();
    }

    // ---- 003 metadata and closing ------------------------------------------------------------------------------

    @Test
    void aContextNamesItsCatalogRefusesUnknownRolesAndRefusesAfterClose() {
        MemoryStore data = store();
        ProviderContext context = OlapProvider.context(SHOP).members(data).cells(data)
                .functions(StandardFunctions.standard()).start();
        assertThat(context.getName()).isEqualTo("Shop");
        assertThat(context.getFunctionService()).isNotNull();
        assertThatThrownBy(() -> context.getConnection(new ConnectionProps(List.of("Nobody"))))
                .hasMessageContaining("Nobody");
        context.close();
        assertThatThrownBy(context::close).as("a second close throws").isInstanceOf(RuntimeException.class);
        assertThatThrownBy(context::getConnectionWithDefaultRole).hasMessageContaining("shutdown");
    }

    // ---- 005 forgetting ---------------------------------------------------------------------------------------

    @Test
    void everythingForgetsAllLoadersAndCellsAndTheNextQueryAsksAgain() {
        try (World world = World.of(SHOP, s -> s.fact("Sales").at("Geo", "DE").value("Amount", 5).add()).tracing()) {
            String mdx = "SELECT {[Measures].[Amount]} ON 0, [Geo].[Geo].[Country].Members ON 1 FROM [Sales]";
            world.run(mdx);
            world.store().fact("Sales").at("Geo", "PL").value("Amount", 2).add();
            world.trace().invalidation().everything();
            int fetches = world.trace().fetches().size();
            int calls = world.memberTrace().calls().size();
            assertThatMdx(world.run(mdx)).rows().hasNames("DE", "PL");
            assertThat(world.trace().fetches().size()).isGreaterThan(fetches);
            assertThat(world.memberTrace().calls().size()).isGreaterThan(calls);
        }
    }

    // ---- 006 a connection --------------------------------------------------------------------------------------

    @Test
    void aConnectionWrapsAParserErrorWithTheExpression() {
        try (World world = World.of(SHOP, s -> s.fact("Sales").at("Geo", "DE").value("Amount", 5).add())) {
            Connection connection = world.connection();
            assertThatThrownBy(() -> connection.parseExpression("[Measures].[Amount] +* 2"))
                    .isInstanceOf(FailedToParseQueryException.class)
                    .hasMessageContaining("[Measures].[Amount] +* 2");
            assertThat(connection.getCacheControl(null)).isNotNull();
            assertThat(connection.getRole()).isNotNull();
        }
    }

    // ---- 007 a failing execution ends its statement ---------------------------------------------------------

    @Test
    void aFailedExecutionEndsItsStatementSoTheSameQueryFailsTheSameWayAgain() {
        try (World world = World.of(SHOP, s -> s.fact("Sales").at("Geo", "DE").value("Amount", 5).add())) {
            Connection connection = world.connection();
            Query query = (Query) connection.parseStatement(
                    "SELECT {[Measures].[Amount]} ON 0, {StrToMember(\"[Geo].[Geo].[Nowhere]\")} ON 1 FROM [Sales]");
            Throwable first = catchIt(() -> connection.execute(query));
            Throwable second = catchIt(() -> connection.execute(query));
            assertThat(first).isNotNull();
            assertThat(second).isNotNull().isNotInstanceOf(AssertionError.class);
            assertThat(rootMessage(second)).isEqualTo(rootMessage(first));
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]")).cell(on("Measures", "Amount")).hasValue(5);
        }
    }

    private static Throwable catchIt(Runnable run) {
        try {
            run.run();
            return null;
        } catch (Throwable t) {
            return t;
        }
    }

    private static String rootMessage(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getName() + ": " + root.getMessage();
    }

    // ---- 004 the deadline the source sees ---------------------------------------------------------------------

    /** The query context of the source names the deadline of the execution when the context has a limit. */
    @Test
    void theSourceSeesTheDeadlineOfTheExecution() {
        AtomicReference<Optional<Instant>> seen =
                new AtomicReference<>();
        try (World world = World.of(SHOP, data -> data.fact("Sales").at("Geo", "DE").value("Amount", 5).add())
                .cellsThrough(source -> (query, context, sink) -> {
                    seen.set(context.deadline());
                    source.fetch(query, context, sink);
                }).config("executeDuration", 60).config("executeDurationUnit", "SECONDS")) {
            world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            assertThat(seen.get()).as("a deadline is named").isPresent();
            assertThat(seen.get().orElseThrow()).isAfter(Instant.now())
                    .isBefore(Instant.now().plusSeconds(61));
        }
    }

    /** Without a limit there is no deadline. */
    @Test
    void withoutALimitThereIsNoDeadline() {
        AtomicReference<Optional<Instant>> seen =
                new AtomicReference<>();
        try (World world = World.of(SHOP, data -> data.fact("Sales").at("Geo", "DE").value("Amount", 5).add())
                .cellsThrough(source -> (query, context, sink) -> {
                    seen.set(context.deadline());
                    source.fetch(query, context, sink);
                }).config("queryTimeout", 0)) {
            world.run("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");
            assertThat(seen.get()).isEmpty();
        }
    }
}
