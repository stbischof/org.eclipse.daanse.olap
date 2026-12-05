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

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.daanse.olap.api.calc.profile.ProfileHandler;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.execution.QueryTiming;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultView;

/**
 * A query run with profiling switched on, keeping the plan the engine explains for every axis and for the query
 * body together with the times it measured, as in {@code ProfileProbe.profiling(world, mdx).titles()}.
 *
 * <p>A plan is the title the engine gives the step and, under it, the compiled expressions one per line. The
 * times are what {@code QueryTiming} wrote down while that step ran; they only appear for the functions that
 * measure themselves.
 */
public final class ProfileProbe implements ProfileHandler {

    private static final Pattern TIMED = Pattern.compile("^(.*?) invoked (\\d+) times", Pattern.MULTILINE);

    /**
     * One step the engine explained.
     *
     * @param title the step, such as {@code "Axis (COLUMNS):"}
     * @param nodes the compiled expressions of the step, outermost first, one per line
     * @param times how often each measured function ran during the step
     */
    public record Plan(String title, List<String> nodes, Map<String, Integer> times) {

        public Plan {
            nodes = List.copyOf(nodes);
            times = Map.copyOf(times);
        }

        /** Whether one of the nodes names this expression, such as {@code "Sum"}. */
        public boolean hasNode(String name) {
            return nodes.stream().anyMatch(node -> node.contains(name));
        }

        /** The plan as the engine wrote it. */
        public String describe() {
            return title + "\n" + String.join("\n", nodes);
        }
    }

    private final List<Plan> plans = new ArrayList<>();
    private QueryOutcome outcome;

    private ProfileProbe() {
    }

    /** Runs the query on a statement that profiles, and keeps what the engine explained. */
    public static ProfileProbe profiling(World world, String mdx) {
        Objects.requireNonNull(world, "world");
        return profiling(world.connection(), mdx);
    }

    /** Runs the query on a statement of this connection that profiles. */
    public static ProfileProbe profiling(Connection connection, String mdx) {
        ProfileProbe probe = new ProfileProbe();
        probe.outcome = probe.execute(connection, Objects.requireNonNull(mdx, "mdx"));
        return probe;
    }

    /** Runs the query without profiling, for the comparison that profiling changes no value. */
    public static QueryOutcome withoutProfiling(World world, String mdx) {
        return MdxRun.on(world.connection()).mdx(mdx).execute();
    }

    private QueryOutcome execute(Connection connection, String mdx) {
        long start = System.nanoTime();
        Statement statement = connection.createStatement();
        CellSet cellSet = null;
        try {
            statement.enableProfiling(this);
            cellSet = statement.executeQuery(mdx);
            return QueryOutcome.succeeded(mdx, ResultView.of(cellSet), Duration.ofNanos(System.nanoTime() - start),
                    OptionalInt.empty(), OptionalInt.empty());
        } catch (RuntimeException failure) {
            return QueryOutcome.failed(mdx, failure, Duration.ofNanos(System.nanoTime() - start));
        } finally {
            closeQuietly(cellSet, statement);
        }
    }

    private static void closeQuietly(CellSet cellSet, Statement statement) {
        try {
            if (cellSet != null) {
                cellSet.close();
            }
            statement.close();
        } catch (RuntimeException closingFailed) {
            // the probe keeps what it saw, whatever closing says
        }
    }

    @Override
    public void explain(String plan, QueryTiming timing) {
        List<String> lines = new ArrayList<>(List.of(plan.split("\\R")));
        String title = lines.isEmpty() ? "" : lines.remove(0).trim();
        lines.removeIf(String::isBlank);
        synchronized (plans) {
            plans.add(new Plan(title, lines, times(timing)));
        }
    }

    private static Map<String, Integer> times(QueryTiming timing) {
        Map<String, Integer> times = new LinkedHashMap<>();
        if (timing == null) {
            return times;
        }
        Matcher matcher = TIMED.matcher(timing.toString());
        while (matcher.find()) {
            times.merge(matcher.group(1).trim(), Integer.parseInt(matcher.group(2)), Integer::sum);
        }
        return times;
    }

    /** The result or the failure of the profiled run. */
    public QueryOutcome outcome() {
        return outcome;
    }

    /** Every step the engine explained, in the order it explained them. */
    public List<Plan> plans() {
        synchronized (plans) {
            return List.copyOf(plans);
        }
    }

    /** The titles of the steps, such as {@code ["Axis (FILTER):", "Axis (COLUMNS):", "QueryBody:"]}. */
    public List<String> titles() {
        return plans().stream().map(Plan::title).toList();
    }

    /** The step whose title starts with this text, such as {@code "Axis (COLUMNS)"}. */
    public Optional<Plan> planFor(String title) {
        return plans().stream().filter(plan -> plan.title().startsWith(title)).findFirst();
    }

    /** How often each measured function ran, over all steps together. */
    public Map<String, Integer> times() {
        Map<String, Integer> all = new LinkedHashMap<>();
        plans().forEach(plan -> plan.times().forEach((name, count) -> all.merge(name, count, Math::max)));
        return all;
    }

    /** Every step and its nodes, one per line, for a message that shows what came in. */
    public String describe() {
        if (plans().isEmpty()) {
            return "the handler was never called";
        }
        StringBuilder out = new StringBuilder();
        plans().forEach(plan -> out.append(plan.describe()).append('\n'));
        return out.append("times: ").append(times()).toString();
    }

    @Override
    public String toString() {
        return describe();
    }
}
