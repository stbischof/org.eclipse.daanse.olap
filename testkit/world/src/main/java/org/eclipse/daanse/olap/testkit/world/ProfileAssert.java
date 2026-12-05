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

import java.util.List;
import java.util.Objects;

import org.eclipse.daanse.olap.testkit.world.ProfileProbe.Plan;
import org.opentest4j.AssertionFailedError;

/**
 * Checks on the plans and the times a profiled query explained, as in
 * {@code assertThatProfiling(world, mdx).explains("Axis (ROWS):").planHasNode("Axis (ROWS)", "Filter")}.
 *
 * <p>Every check that fails shows what was asked for and every step that did come in, plan and times, so the
 * query does not have to be run again to see what the engine explained.
 */
public final class ProfileAssert {

    private final ProfileProbe probe;

    private ProfileAssert(ProfileProbe probe) {
        this.probe = Objects.requireNonNull(probe, "probe");
    }

    /** Runs the query with profiling on and checks what the engine explained. */
    public static ProfileAssert assertThatProfiling(World world, String mdx) {
        return new ProfileAssert(ProfileProbe.profiling(world, mdx));
    }

    /** Checks what this probe kept, for a query that was run before. */
    public static ProfileAssert assertThatProfiling(ProfileProbe probe) {
        return new ProfileAssert(probe);
    }

    /** The probe itself, for the outcome of the query or for a check of its own. */
    public ProfileProbe probe() {
        return probe;
    }

    /** Fails unless the engine explained exactly these steps, in this order. */
    public ProfileAssert explains(String... titles) {
        if (!probe.titles().equals(List.of(titles))) {
            throw failure("the steps " + List.of(titles) + ", the engine explained " + probe.titles());
        }
        return this;
    }

    /** Fails unless a step whose title starts with this text came in. */
    public ProfileAssert explainsAStepFor(String title) {
        plan(title);
        return this;
    }

    /** Fails unless the plan of that step names this expression, such as {@code "Filter"}. */
    public ProfileAssert planHasNode(String title, String node) {
        Plan plan = plan(title);
        if (!plan.hasNode(node)) {
            throw failure("a node " + node + " in the plan of " + plan.title());
        }
        return this;
    }

    /** Fails unless the plan of that step has this many expressions. */
    public ProfileAssert planHasNodeCount(String title, int expected) {
        Plan plan = plan(title);
        if (plan.nodes().size() != expected) {
            throw failure(expected + " nodes in the plan of " + plan.title() + ", it has " + plan.nodes().size());
        }
        return this;
    }

    /** Fails unless the times name this function, such as {@code "SumFunDef"}. */
    public ProfileAssert timesCallsOf(String function) {
        if (!probe.times().containsKey(function)) {
            throw failure("a timing entry for " + function + ", the times name " + probe.times().keySet());
        }
        return this;
    }

    /** Fails unless the times say this function ran that often. */
    public ProfileAssert timesCallsOf(String function, int expected) {
        timesCallsOf(function);
        int actual = probe.times().get(function);
        if (actual != expected) {
            throw failure(expected + " calls of " + function + ", the times say " + actual);
        }
        return this;
    }

    /** Fails unless nothing at all was timed, as for a query without a measured function. */
    public ProfileAssert timesNothing() {
        if (!probe.times().isEmpty()) {
            throw failure("no timing entry, the times name " + probe.times().keySet());
        }
        return this;
    }

    private Plan plan(String title) {
        return probe.planFor(title).orElseThrow(() -> failure("a step " + title + ", the engine explained "
                + probe.titles()));
    }

    private AssertionFailedError failure(String expected) {
        return new AssertionFailedError("expected " + expected + "\nwhat the engine explained:\n"
                + probe.describe());
    }
}
