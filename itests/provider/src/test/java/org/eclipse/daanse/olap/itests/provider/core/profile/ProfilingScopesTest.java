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
package org.eclipse.daanse.olap.itests.provider.core.profile;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.api.calc.profile.CalculationProfile;
import org.eclipse.daanse.olap.api.calc.profile.ProfileHandler;
import org.eclipse.daanse.olap.api.calc.profile.ProfilingControl;
import org.eclipse.daanse.olap.api.calc.profile.ProfilingPolicy;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.QueryTiming;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.CubeBuilder;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * Which statements are profiled without EXPLAIN: the context's configuration, a cube's tags (over its catalog's) and a
 * connection's policy, the narrower scope winning. The plans go to the sink of the context's
 * profiling control; a statement counts as profiled when its query body arrives there.
 */
class ProfilingScopesTest {

    static final String SALES = "SELECT {[Measures].[Amount]} ON 0, [Store].[Store].[Country].Members ON 1 FROM [Sales]";
    static final String STOCK = "SELECT {[Measures].[Counted]} ON 0 FROM [Stock]";

    /** The plans a sink received, by title. */
    static final class Sink implements ProfileHandler {
        final List<String> titles = new CopyOnWriteArrayList<>();
        final List<CalculationProfile> axes = new CopyOnWriteArrayList<>();

        @Override
        public void explain(String plan, QueryTiming timing) {
        }

        @Override
        public void explain(String title, CalculationProfile profile, QueryTiming timing) {
            titles.add(title);
            if (title.startsWith("Axis (ROWS)") && profile != null) {
                axes.add(profile);
            }
        }

        long statements() {
            return titles.stream().filter("QueryBody:"::equals).count();
        }
    }

    static World shop(Consumer<CubeBuilder> salesTags, String catalogMode) {
        var catalog = Olap.catalog("Shop");
        if (catalogMode != null) {
            catalog.meta("daanse:profile.mode", catalogMode).meta("daanse:profile.sink", "handler");
        }
        CatalogDef def = catalog
                .cube("Sales", c -> {
                    salesTags.accept(c);
                    c.dimension("Store", d -> d.hierarchy(h -> h.level("Country"))).measure("Amount");
                })
                .cube("Stock", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("Country"))).measure("Counted"))
                .build();
        return World.of(def, store -> store.fact("Sales").at("Store", "DE").value("Amount", 10).add()
                .fact("Sales").at("Store", "AT").value("Amount", 5).add()
                .fact("Stock").at("Store", "DE").value("Counted", 7).add());
    }

    static World shop() {
        return shop(c -> { }, null);
    }

    static Sink sinkOf(World world) {
        Sink sink = new Sink();
        world.context().getProfilingControl().setSink(sink);
        return sink;
    }

    static void run(Connection connection, String mdx) {
        connection.execute(connection.parseQuery(mdx));
    }

    @Test
    void withoutAnyScopeNothingIsProfiled() {
        try (World world = shop()) {
            Sink sink = sinkOf(world);
            world.run(SALES);
            assertThat(sink.titles).isEmpty();
        }
    }

    /** The context on: every statement is profiled without EXPLAIN, and its calcs carry their counts. */
    @Test
    void theContextOnProfilesEveryStatementWithItsCounts() {
        try (World world = shop().config("profileMode", "on").config("profileSink", "handler")) {
            Sink sink = sinkOf(world);
            world.run(SALES);
            world.run(SALES);
            assertThat(sink.statements()).isEqualTo(2);
            // decided before the query compiles: the axis is in a hull and counted
            assertThat(sink.axes).allSatisfy(axis -> assertThat(axis.additionalValues().get("callCount"))
                    .isInstanceOf(Long.class).isNotEqualTo(0L));
        }
    }

    @Test
    void theContextSamplingProfilesEverySecondStatement() {
        try (World world = shop().config("profileMode", "sample").config("profileSampleEvery", 2)
                .config("profileSink", "handler")) {
            Sink sink = sinkOf(world);
            for (int i = 0; i < 4; i++) {
                world.run(SALES);
            }
            assertThat(sink.statements()).isEqualTo(2);
        }
    }

    /** A tagged cube is profiled, the other cube of the catalog is not. */
    @Test
    void aTaggedCubeIsProfiledAndTheOtherIsNot() {
        try (World world = shop(c -> c.meta("daanse:profile.mode", "on").meta("daanse:profile.sink", "handler"),
                null)) {
            Sink sink = sinkOf(world);
            world.run(SALES);
            world.run(STOCK);
            assertThat(sink.statements()).isEqualTo(1);
        }
    }

    /** The catalog's tag is the default of its cubes; a cube that says off wins over it. */
    @Test
    void theCubeOffBeatsTheCatalogOn() {
        try (World world = shop(c -> c.meta("daanse:profile.mode", "off"), "on")) {
            Sink sink = sinkOf(world);
            world.run(SALES);
            world.run(STOCK);
            assertThat(sink.statements()).describedAs("only Stock, under the catalog's on").isEqualTo(1);
        }
    }

    /** A connection on is profiled, another is not; off on the connection beats on in the context. */
    @Test
    void aConnectionsPolicyHoldsForItAloneAndBeatsTheContext() {
        try (World world = shop().config("profileMode", "on").config("profileSink", "handler")) {
            Sink sink = sinkOf(world);
            ProfilingControl control = world.context().getProfilingControl();
            Connection quiet = world.context().getConnectionWithDefaultRole();
            Connection other = world.context().getConnectionWithDefaultRole();
            control.set(quiet.getId(), ProfilingPolicy.off());

            run(quiet, SALES);
            assertThat(sink.statements()).describedAs("off on the connection").isZero();
            run(other, SALES);
            assertThat(sink.statements()).describedAs("the context's on").isEqualTo(1);
        }
    }

    @Test
    void aConnectionOnIsProfiledAndItsPolicyEndsWithIt() {
        try (World world = shop()) {
            Sink sink = sinkOf(world);
            ProfilingControl control = world.context().getProfilingControl();
            Connection watched = world.context().getConnectionWithDefaultRole();
            Connection other = world.context().getConnectionWithDefaultRole();
            control.set(watched.getId(), ProfilingPolicy.on(ProfilingPolicy.Sink.HANDLER));

            run(watched, SALES);
            run(other, SALES);
            assertThat(sink.statements()).isEqualTo(1);

            watched.close();
            assertThat(control.policy(watched.getId())).isEqualTo(ProfilingPolicy.UNSET);
        }
    }

    /**
     * A connection profiled into a handler of its own: its plans go there and not to the context's sink, the other
     * connections' plans still to the sink; set again without a handler, the connection's plans go to the sink too. A
     * server trace profiles a session's connection so, to report each plan with the session it ran in.
     */
    @Test
    void aConnectionsOwnHandlerTakesItsPlansInPlaceOfTheSink() {
        try (World world = shop().config("profileMode", "on").config("profileSink", "handler")) {
            Sink sink = sinkOf(world);
            Sink own = new Sink();
            ProfilingControl control = world.context().getProfilingControl();
            Connection traced = world.context().getConnectionWithDefaultRole();
            Connection other = world.context().getConnectionWithDefaultRole();
            control.set(traced.getId(), ProfilingPolicy.on(ProfilingPolicy.Sink.HANDLER), own);

            run(traced, SALES);
            run(other, SALES);
            assertThat(own.statements()).isEqualTo(1);
            assertThat(sink.statements()).isEqualTo(1);

            control.set(traced.getId(), ProfilingPolicy.on(ProfilingPolicy.Sink.HANDLER));
            run(traced, SALES);
            assertThat(own.statements()).isEqualTo(1);
            assertThat(sink.statements()).isEqualTo(2);
        }
    }

    /**
     * The counters sink: every evaluation of every calc of a counted statement is counted under its function, the
     * formula of a calculated member included -- it reaches no handler as a plan -- and the counts add up over
     * statements.
     */
    @Test
    void theCountersSinkCountsTheFormulasOfCalculatedMembersOverStatements() {
        String doubled = "WITH MEMBER [Measures].[Twice] AS [Measures].[Amount] * 2"
                + " SELECT {[Measures].[Twice]} ON 0, [Store].[Store].[Country].Members ON 1 FROM [Sales]";
        try (World world = shop().config("profileMode", "on").config("profileSink", "counters")) {
            Sink sink = sinkOf(world);
            var counters = world.context().getProfilingControl().counters();

            world.run(doubled);
            long once = calls(counters, "*");
            world.run(doubled);

            assertThat(once).as("the formula [Amount] * 2, once per cell").isPositive();
            // the first statement evaluates the formula in two passes (cells not loaded, then loaded), the second in one
            // pass from the cells the context keeps: the second adds its calls to the first's
            assertThat(calls(counters, "*")).as("the counts add up over statements").isGreaterThan(once);
            assertThat(sink.titles).as("no plan is written").isEmpty();
            assertThat(counters.counts()).allSatisfy(count -> assertThat(count.ownNanos()).isLessThanOrEqualTo(count.nanos()));
        }
    }

    /** Detail top: the handler is shown the most expensive calcs of a plan by their own time, without their children. */
    @Test
    void theTopDetailShowsOnlyTheMostExpensiveCalcsOfAPlan() {
        try (World world = shop().config("profileMode", "on").config("profileSink", "handler")
                .config("profileDetail", "top").config("profileTopN", 1)) {
            Sink sink = sinkOf(world);
            world.run(SALES);
            assertThat(sink.axes).isNotEmpty().allSatisfy(axis -> {
                assertThat(axis.childProfiles()).hasSizeLessThanOrEqualTo(1);
                assertThat(axis.childProfiles()).allSatisfy(kept -> assertThat(kept.childProfiles()).isEmpty());
            });
        }
    }

    private static long calls(org.eclipse.daanse.olap.api.calc.profile.ProfileCounters counters, String function) {
        return counters.counts().stream().filter(count -> count.function().equals(function))
                .mapToLong(org.eclipse.daanse.olap.api.calc.profile.ProfileCounters.Count::calls).sum();
    }
}
