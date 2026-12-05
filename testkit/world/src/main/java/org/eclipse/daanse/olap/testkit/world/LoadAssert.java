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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultAssert;
import org.eclipse.daanse.olap.testkit.result.ResultAssertions;
import org.opentest4j.AssertionFailedError;

/**
 * Checks on what one run of a query fetched from the cell source of a traced world and asked its member
 * source, and on a second run of the same query, for example
 * {@code assertThatLoading(world, mdx).tookFetches(1).fetchedMeasures("Amount").servedFromCacheOnSecondRun()}.
 */
public final class LoadAssert {

    private final LoadTrace trace;
    private final MemberTrace members;
    private final Supplier<QueryOutcome> run;
    private final LoadTrace.Load load;
    private final List<MemberTrace.Call> calls;

    private LoadAssert(LoadTrace trace, MemberTrace members, Supplier<QueryOutcome> run) {
        this.trace = Objects.requireNonNull(trace, "trace");
        this.members = members;
        this.run = run;
        int asked = members == null ? 0 : members.calls().size();
        this.load = trace.during(run);
        this.calls = members == null ? List.of() : members.callsSince(asked);
    }

    /** Runs the query once over the traced world and checks what that run fetched and asked for. */
    public static LoadAssert assertThatLoading(World world, String mdx) {
        return new LoadAssert(world.trace(), world.memberTrace(), () -> world.run(mdx));
    }

    /** Runs {@code run} once and checks what it fetched through the trace. */
    public static LoadAssert assertThatLoading(LoadTrace trace, Supplier<QueryOutcome> run) {
        return new LoadAssert(trace, null, run);
    }

    /** What the run fetched. */
    public LoadTrace.Load load() {
        return load;
    }

    /** The checks on the result of the run. */
    public ResultAssert result() {
        return ResultAssertions.assertThatMdx(load.outcome());
    }

    /** The source was asked exactly this many times. */
    public LoadAssert tookFetches(int expected) {
        if (load.fetches().size() != expected) {
            fail("expected " + expected + " fetches, the run made " + load.fetches().size(), expected,
                    load.fetches().size());
        }
        return this;
    }

    /** The run fetched nothing: every cell was known before. */
    public LoadAssert fetchedNothing() {
        return tookFetches(0);
    }

    /** The measures asked for over all fetches, each once, in the order they were first asked for. */
    public LoadAssert fetchedMeasures(String... expected) {
        List<String> actual = List.copyOf(load.fetches().stream().flatMap(f -> f.measures().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new)));
        if (!actual.equals(List.of(expected))) {
            fail("expected the measures " + List.of(expected) + " to be fetched, they were " + actual,
                    List.of(expected), actual);
        }
        return this;
    }

    /** The levels fetch number {@code number} (from 1) grouped by, as {@code "[Store].[Store].[City]"}. */
    public LoadAssert fetchGroupedBy(int number, String... levels) {
        LoadTrace.Fetch fetch = fetch(number);
        if (!fetch.levels().equals(List.of(levels))) {
            fail("expected fetch " + number + " grouped by " + List.of(levels) + ", it was " + fetch.levels(),
                    List.of(levels), fetch.levels());
        }
        return this;
    }

    /**
     * The filter of fetch number {@code number} (from 1) written out, as
     * {@code "[Store].[Store] in [DE, FR]"} or {@code "all"}.
     */
    public LoadAssert fetchFilteredBy(int number, String filter) {
        LoadTrace.Fetch fetch = fetch(number);
        if (!fetch.filter().equals(filter)) {
            fail("expected fetch " + number + " filtered by " + filter + ", it was " + fetch.filter(), filter,
                    fetch.filter());
        }
        return this;
    }

    /** The source handed back this many cells over all fetches. */
    public LoadAssert deliveredCells(int expected) {
        int actual = load.fetches().stream().mapToInt(LoadTrace.Fetch::delivered).sum();
        if (actual != expected) {
            fail("expected " + expected + " delivered cells, the source handed back " + actual, expected, actual);
        }
        return this;
    }

    /** The cell cache answered at least one cell of the run. */
    public LoadAssert hitTheCellCache() {
        if (load.cacheHits() <= 0) {
            fail("expected cells from the cell cache, there were " + load.cacheHits() + " hits", "hits > 0",
                    load.cacheHits());
        }
        return this;
    }

    // ---- what the run asked the member source for -----------------------------------------------

    /** What the run asked the member source for, in order. */
    public List<MemberTrace.Call> memberCalls() {
        return calls;
    }

    /** The member source was asked for the members of a top level this many times. */
    public LoadAssert askedForRoots(int expected) {
        return asked(MemberTrace.Ask.ROOTS, expected);
    }

    /** The member source was asked for the children of members this many times. */
    public LoadAssert askedForChildren(int expected) {
        return asked(MemberTrace.Ask.CHILDREN, expected);
    }

    /** The member source was asked for a whole level this many times. */
    public LoadAssert askedForLevelMembers(int expected) {
        return asked(MemberTrace.Ask.LEVEL_MEMBERS, expected);
    }

    /** The member source was asked where a name path leads this many times. */
    public LoadAssert askedForNamePath(int expected) {
        return asked(MemberTrace.Ask.NAME_PATH, expected);
    }

    /** The member source was asked for a slice of a level this many times. */
    public LoadAssert askedForRange(int expected) {
        return asked(MemberTrace.Ask.RANGE, expected);
    }

    /** The member source was asked for the member a number of places away this many times. */
    public LoadAssert askedForNeighbour(int expected) {
        return asked(MemberTrace.Ask.NEIGHBOUR, expected);
    }

    /** The run asked the member source nothing: every member it needed was known before. */
    public LoadAssert askedForNoMembers() {
        if (!calls.isEmpty()) {
            fail("expected no call for members, the run made " + calls.size(), 0, calls.size());
        }
        return this;
    }

    private LoadAssert asked(MemberTrace.Ask ask, int expected) {
        long actual = calls.stream().filter(call -> call.ask() == ask).count();
        if (actual != expected) {
            fail("expected " + expected + " calls for " + ask + ", the run made " + actual, expected, actual);
        }
        return this;
    }

    /** Runs the query again; the checks that follow look at the second run. */
    public LoadAssert secondRun() {
        return new LoadAssert(trace, members, run);
    }

    /** A second run of the query fetches nothing and takes its cells from the cell cache. */
    public LoadAssert servedFromCacheOnSecondRun() {
        return secondRun().fetchedNothing().hitTheCellCache();
    }

    private LoadTrace.Fetch fetch(int number) {
        if (number < 1 || number > load.fetches().size()) {
            fail("no fetch " + number + ", the run made " + load.fetches().size(), number, load.fetches().size());
        }
        return load.fetches().get(number - 1);
    }

    private void fail(String message, Object expected, Object actual) {
        String asked = calls.isEmpty() ? "" : "\n" + calls.stream().map(MemberTrace.Call::describe)
                .collect(Collectors.joining("\n  ", "  ", ""));
        throw new AssertionFailedError(message + "\n" + load.describe() + asked + "\nof " + load.outcome().mdx(),
                expected, actual);
    }
}
