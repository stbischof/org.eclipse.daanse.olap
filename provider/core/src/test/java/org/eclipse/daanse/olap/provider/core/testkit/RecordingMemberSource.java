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
package org.eclipse.daanse.olap.provider.core.testkit;

import java.util.ArrayList;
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
 * A member source that writes down every call the runtime makes, what it was about and which members
 * came back, as in {@code RecordingMemberSource.around(store).leavingNamePathsToTheRuntime()}.
 *
 * <p>Leaving an answer to the runtime is what a small source does: the runtime then walks the levels
 * itself, and the calls it makes on the way are the contract a test reads here.
 */
public final class RecordingMemberSource implements MemberSource, Invalidation.Aware {

    /** What the runtime asks a member source for. */
    public enum Ask {
        ROOTS, CHILDREN, LEVEL_MEMBERS, NAME_PATH, RANGE, NEIGHBOUR, CARDINALITY
    }

    /**
     * One call as the runtime made it.
     *
     * @param number    counted from 1 over the life of this source
     * @param ask       what the runtime asked for
     * @param about     the hierarchy, the level or the members the call was about
     * @param delivered the members that came back, empty when the answer was left to the runtime
     */
    public record Call(int number, Ask ask, String about, List<String> delivered) {

        public Call {
            delivered = List.copyOf(delivered);
        }

        /** The call in one line, as {@code "#1 CHILDREN of [DE] answered [Berlin, Jena]"}. */
        public String describe() {
            return "#" + number + " " + ask + " of " + about + " answered " + delivered;
        }
    }

    private final MemberSource source;
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private List<String> namePathLevels = List.of();
    private boolean ownNamePaths = true;
    private volatile Invalidation invalidation;

    private RecordingMemberSource(MemberSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    /** Writes down what is asked and takes the members from {@code source}. */
    public static RecordingMemberSource around(MemberSource source) {
        return new RecordingMemberSource(source);
    }

    /** Answers no name path itself, so that the runtime walks the names down level by level. */
    public RecordingMemberSource leavingNamePathsToTheRuntime() {
        this.ownNamePaths = false;
        return this;
    }

    /**
     * Answers a name path itself, walking these levels from the top, the way a source with an index of
     * its own does; the runtime then asks once instead of once per level.
     */
    public RecordingMemberSource answeringNamePathsAlong(String... levels) {
        this.namePathLevels = List.of(levels);
        return this;
    }

    @Override
    public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
        List<MemberSpec> answer = source.roots(hierarchy, hint, context);
        return written(Ask.ROOTS, SourceText.of(hierarchy), names(answer), answer);
    }

    @Override
    public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint,
            QueryContext context) {
        Map<MemberRef, List<MemberSpec>> answer = source.children(parents, hint, context);
        List<String> delivered = answer.values().stream().flatMap(List::stream).map(MemberSpec::effectiveName)
                .toList();
        return written(Ask.CHILDREN, SourceText.of(parents), delivered, answer);
    }

    @Override
    public Optional<List<PlacedMember>> levelMembers(LevelRef level, ContextHint hint, QueryContext context) {
        Optional<List<PlacedMember>> answer = source.levelMembers(level, hint, context);
        return written(Ask.LEVEL_MEMBERS, SourceText.of(level), placed(answer.orElse(List.of())), answer);
    }

    @Override
    public Optional<PlacedMember> byNamePath(HierarchyRef hierarchy, List<String> namePath, QueryContext context) {
        Optional<PlacedMember> answer = Optional.empty();
        if (ownNamePaths) {
            answer = namePathLevels.isEmpty() ? source.byNamePath(hierarchy, namePath, context)
                    : alongLevels(hierarchy, namePath, context);
        }
        return written(Ask.NAME_PATH, SourceText.of(hierarchy) + " " + namePath,
                placed(answer.map(List::of).orElse(List.of())), answer);
    }

    /** Walks the names down over the members of the source itself, without the runtime seeing the steps. */
    private Optional<PlacedMember> alongLevels(HierarchyRef hierarchy, List<String> namePath,
            QueryContext context) {
        List<Object> parentKeyPath = new ArrayList<>();
        List<MemberSpec> candidates = source.roots(hierarchy, ContextHint.NONE, context);
        MemberSpec found = null;
        for (int depth = 0; depth < namePath.size(); depth++) {
            String name = namePath.get(depth);
            Optional<MemberSpec> match = candidates.stream().filter(spec -> spec.effectiveName().equals(name))
                    .findFirst();
            if (match.isEmpty() || depth >= namePathLevels.size()) {
                return Optional.empty();
            }
            if (found != null) {
                parentKeyPath.add(found.key());
            }
            found = match.get();
            if (depth + 1 < namePath.size()) {
                List<Object> keyPath = new ArrayList<>(parentKeyPath);
                keyPath.add(found.key());
                MemberRef parent = new MemberRef(hierarchy.level(namePathLevels.get(depth)), keyPath);
                candidates = source.children(List.of(parent), ContextHint.NONE, context)
                        .getOrDefault(parent, List.of());
            }
        }
        return Optional.of(new PlacedMember(parentKeyPath, found));
    }

    @Override
    public Optional<List<PlacedMember>> range(MemberRef from, MemberRef to, QueryContext context) {
        Optional<List<PlacedMember>> answer = source.range(from, to, context);
        return written(Ask.RANGE, SourceText.of(List.of(from, to)), placed(answer.orElse(List.of())), answer);
    }

    @Override
    public Optional<Optional<PlacedMember>> lead(MemberRef member, int places, QueryContext context) {
        Optional<Optional<PlacedMember>> answer = source.lead(member, places, context);
        List<PlacedMember> found = answer.flatMap(inner -> inner.map(List::of)).orElse(List.of());
        return written(Ask.NEIGHBOUR, SourceText.of(member) + " plus " + places, placed(found), answer);
    }

    @Override
    public OptionalLong levelCardinality(LevelRef level) {
        OptionalLong answer = source.levelCardinality(level);
        return written(Ask.CARDINALITY, SourceText.of(level), List.of(), answer);
    }

    /** Every call that has finished, in the order it was made. */
    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** The calls after the first {@code done} ones, in order. */
    public List<Call> callsSince(int done) {
        List<Call> all = calls();
        return List.copyOf(all.subList(Math.min(done, all.size()), all.size()));
    }

    /** The calls of this kind, in the order they were made. */
    public List<Call> calls(Ask ask) {
        return calls().stream().filter(call -> call.ask() == ask).toList();
    }

    /** Every call in one line each, for a message that shows what really happened. */
    public String describe() {
        List<Call> all = calls();
        if (all.isEmpty()) {
            return "  no call for members";
        }
        StringBuilder out = new StringBuilder();
        all.forEach(call -> out.append("  ").append(call.describe()).append('\n'));
        return out.toString();
    }

    /** What the runtime bound this source with, to say that the members it delivered changed. */
    public Invalidation invalidation() {
        Invalidation bound = invalidation;
        if (bound == null) {
            throw new IllegalStateException("The runtime has not bound this source; start the probe first");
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

    private static List<String> names(List<MemberSpec> members) {
        return members.stream().map(MemberSpec::effectiveName).toList();
    }

    private static List<String> placed(List<PlacedMember> members) {
        return members.stream().map(placed -> placed.member().effectiveName()).toList();
    }

    private <T> T written(Ask ask, String about, List<String> delivered, T answer) {
        synchronized (calls) {
            calls.add(new Call(calls.size() + 1, ask, about, delivered));
        }
        return answer;
    }
}
