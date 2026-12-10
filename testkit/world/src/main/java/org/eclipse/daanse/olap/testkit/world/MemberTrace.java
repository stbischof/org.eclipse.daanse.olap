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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.Invalidation;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;

/**
 * A member source around another that writes down every call the engine makes: what it asked for, about which
 * hierarchy, level or members, and how many members came back, for example
 * {@code World.of(catalog, filling).tracing().memberTrace().calls()}.
 */
public final class MemberTrace implements MemberSource, Invalidation.Aware {

    /** What the engine asks a member source for. */
    public enum Ask {
        ROOTS, CHILDREN, LEVEL_MEMBERS, NAME_PATH, RANGE, NEIGHBOUR
    }

    /**
     * One call as the engine made it.
     *
     * @param number    counted from 1 over the life of the trace
     * @param ask       what the engine asked for
     * @param about     the hierarchy, the level or the members the call was about
     * @param delivered how many members the source handed back, {@code -1} when it left the answer to the runtime
     */
    public record Call(int number, Ask ask, String about, int delivered) {

        /** The call in one line, as {@code "#1 ROOTS of [Store].[Store]: 2 members"}. */
        public String describe() {
            return "#" + number + " " + ask + " of " + about + ": "
                    + (delivered < 0 ? "worked out by the runtime" : delivered + " members");
        }
    }

    private final MemberSource source;
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile Invalidation invalidation;

    private MemberTrace(MemberSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    /** A trace of the calls made to {@code source}. */
    public static MemberTrace around(MemberSource source) {
        return new MemberTrace(source);
    }

    /** Every call made so far, finished ones only. */
    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** The calls made after the first {@code done} ones, in order. */
    public List<Call> callsSince(int done) {
        List<Call> all = calls();
        return List.copyOf(all.subList(Math.min(done, all.size()), all.size()));
    }

    /** Every call in one line each. */
    public String describe() {
        List<Call> all = calls();
        if (all.isEmpty()) {
            return "no call for members";
        }
        StringBuilder out = new StringBuilder();
        all.forEach(call -> out.append("  ").append(call.describe()).append('\n'));
        return out.toString();
    }

    /** As {@link LoadTrace#invalidation()}. */
    public Invalidation invalidation() {
        Invalidation bound = invalidation;
        if (bound == null) {
            throw new IllegalStateException("The runtime has not bound this trace; start the world first");
        }
        return bound;
    }

    @Override
    public void bind(Invalidation value) {
        this.invalidation = value;
        if (source instanceof Invalidation.Aware aware) {
            aware.bind(value);
        }
    }

    @Override
    public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
        List<MemberSpec> answer = source.roots(hierarchy, hint, context);
        return written(Ask.ROOTS, LoadTrace.hierarchy(hierarchy), answer.size(), answer);
    }

    @Override
    public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint,
            QueryContext context) {
        Map<MemberRef, List<MemberSpec>> answer = source.children(parents, hint, context);
        int delivered = answer.values().stream().mapToInt(List::size).sum();
        return written(Ask.CHILDREN, LoadTrace.members(parents), delivered, answer);
    }

    @Override
    public Optional<List<PlacedMember>> levelMembers(LevelRef level, ContextHint hint, QueryContext context) {
        Optional<List<PlacedMember>> answer = source.levelMembers(level, hint, context);
        return written(Ask.LEVEL_MEMBERS, LoadTrace.level(level), answer.map(List::size).orElse(-1), answer);
    }

    @Override
    public Optional<PlacedMember> byNamePath(HierarchyRef hierarchy, List<String> namePath, QueryContext context) {
        Optional<PlacedMember> answer = source.byNamePath(hierarchy, namePath, context);
        return written(Ask.NAME_PATH, LoadTrace.hierarchy(hierarchy) + " " + namePath,
                answer.isPresent() ? 1 : -1, answer);
    }

    @Override
    public Optional<List<PlacedMember>> range(MemberRef from, MemberRef to, QueryContext context) {
        Optional<List<PlacedMember>> answer = source.range(from, to, context);
        return written(Ask.RANGE, LoadTrace.members(List.of(from, to)), answer.map(List::size).orElse(-1), answer);
    }

    @Override
    public Optional<Optional<PlacedMember>> lead(MemberRef member, int places, QueryContext context) {
        Optional<Optional<PlacedMember>> answer = source.lead(member, places, context);
        return written(Ask.NEIGHBOUR, LoadTrace.members(List.of(member)) + " plus " + places,
                answer.map(found -> found.isPresent() ? 1 : 0).orElse(-1), answer);
    }

    @Override
    public OptionalLong levelCardinality(LevelRef level) {
        return source.levelCardinality(level);
    }

    @Override
    public OptionalLong memberCount(LevelRef level) {
        return source.memberCount(level);
    }

    @Override
    public Optional<List<PlacedMember>> levelMembersCalled(LevelRef level, String text, boolean caption,
            QueryContext context) {
        Optional<List<PlacedMember>> answer = source.levelMembersCalled(level, text, caption, context);
        return written(Ask.LEVEL_MEMBERS, LoadTrace.level(level) + " called " + text,
                answer.map(List::size).orElse(-1), answer);
    }

    private <T> T written(Ask ask, String about, int delivered, T answer) {
        synchronized (calls) {
            calls.add(new Call(calls.size() + 1, ask, about, delivered));
        }
        return answer;
    }
}
