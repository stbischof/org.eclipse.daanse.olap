/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.cache.ExpCacheDescriptor;
import org.eclipse.daanse.olap.api.calc.compiler.ParameterSlot;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.execution.QueryTiming;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.CellReader;

/**
 * An evaluator with a real context stack at the head of a {@link FakeExecutionChain}; it records
 * every call that changes its state or reads a cell, for example
 * {@code Fake.evaluator().context(geo.member("A")).build().getContext(geo)}.
 */
public final class FakeEvaluator implements Evaluator {

    private record State(Map<Hierarchy, Member> context, boolean nonEmpty, boolean nativeEnabled,
            boolean evalAxes, int iterationLength) {
    }

    private final FakeExecutionChain chain;
    private final CallLog log;
    private final Map<Hierarchy, Member> context;
    private final List<State> savepoints = new ArrayList<>();
    private final Map<Hierarchy, Member> previous = new LinkedHashMap<>();
    private LocalDateTime queryStartTime;
    private Locale connectionLocale;
    private boolean nonEmpty;
    private boolean nativeEnabled;
    private boolean evalAxes;
    private int iterationLength = 1;

    FakeEvaluator(FakeExecutionChain chain, CallLog log, Map<Hierarchy, Member> context) {
        this.chain = chain;
        this.log = log;
        this.context = new LinkedHashMap<>(context);
    }

    /**
     * @return every recorded call of this evaluator and the evaluators pushed from it, oldest first,
     *         such as {@code setContext([Geo].[Geo].[A])}
     */
    public List<String> calls() {
        return log.calls();
    }

    /**
     * @return the chain behind this evaluator
     */
    public FakeExecutionChain chain() {
        return chain;
    }

    private UnsupportedOperationException refused(String method) {
        return Refusing.refused(Evaluator.class, method, "FakeEvaluator");
    }

    private State state() {
        return new State(new LinkedHashMap<>(context), nonEmpty, nativeEnabled, evalAxes, iterationLength);
    }

    private FakeEvaluator child() {
        FakeEvaluator child = new FakeEvaluator(chain, log, context);
        child.nonEmpty = nonEmpty;
        child.nativeEnabled = nativeEnabled;
        child.evalAxes = evalAxes;
        child.iterationLength = iterationLength;
        return child;
    }

    @Override
    public Cube getCube() {
        return chain.cube().orElseThrow(() -> refused("getCube, as no cube was given to the chain,"));
    }

    @Override
    public Query getQuery() {
        return chain.query();
    }

    /** The moment the query started, for calcs that read the clock through it (CurrentDateMember, CurrentDateString). */
    public FakeEvaluator queryStartTime(LocalDateTime value) {
        this.queryStartTime = value;
        return this;
    }

    /** The locale of the connection, for calcs that format through it. */
    public FakeEvaluator connectionLocale(Locale value) {
        this.connectionLocale = value;
        return this;
    }

    @Override
    public LocalDateTime getQueryStartTime() {
        if (queryStartTime == null) {
            throw refused("getQueryStartTime, as no start time was given,");
        }
        return queryStartTime;
    }

    @Override
    public int savepoint() {
        log.add("savepoint");
        savepoints.add(state());
        return savepoints.size() - 1;
    }

    @Override
    public Evaluator push() {
        log.add("push");
        return child();
    }

    @Override
    public void restore(int savepoint) {
        log.add("restore", savepoint);
        if (savepoint >= savepoints.size()) {
            // Already at that depth: the real evaluator pops down to a depth, so restoring twice to the
            // same savepoint is a no-op the second time, and callers do exactly that.
            return;
        }
        State state = savepoints.get(savepoint);
        context.clear();
        context.putAll(state.context());
        nonEmpty = state.nonEmpty();
        nativeEnabled = state.nativeEnabled();
        evalAxes = state.evalAxes();
        iterationLength = state.iterationLength();
        savepoints.subList(savepoint, savepoints.size()).clear();
    }

    @Override
    public Member setContext(Member member) {
        log.add("setContext", member);
        Member previous = getContext(member.getHierarchy());
        context.put(member.getHierarchy(), member);
        return previous;
    }

    @Override
    public void setContext(Member member, boolean safe) {
        log.add("setContext", member, safe);
        context.put(member.getHierarchy(), member);
    }

    @Override
    public void setContext(List<Member> memberList) {
        log.add("setContext", memberList);
        memberList.forEach(m -> context.put(m.getHierarchy(), m));
    }

    @Override
    public void setContext(List<Member> memberList, boolean safe) {
        log.add("setContext", memberList, safe);
        memberList.forEach(m -> context.put(m.getHierarchy(), m));
    }

    @Override
    public void setContext(Member[] members) {
        log.add("setContext", (Object) members);
        for (Member m : members) {
            context.put(m.getHierarchy(), m);
        }
    }

    @Override
    public void setContext(Member[] members, boolean safe) {
        log.add("setContext", members, safe);
        for (Member m : members) {
            context.put(m.getHierarchy(), m);
        }
    }

    @Override
    public Member getContext(Hierarchy hierarchy) {
        Member member = context.get(hierarchy);
        return member == null ? hierarchy.getDefaultMember() : member;
    }

    @Override
    public Object evaluateCurrent() {
        log.add("evaluateCurrent");
        return cellReader().get(this).toLegacyValue();
    }

    private CellReader cellReader() {
        return chain.cellReader().orElseThrow(() -> refused("evaluateCurrent, as no cell reader was given,"));
    }

    @Override
    public String getFormatString() {
        throw refused("getFormatString");
    }

    @Override
    public String format(Object o) {
        throw refused("format");
    }

    @Override
    public String format(Object o, String formatString) {
        throw refused("format");
    }

    @Override
    public Locale getConnectionLocale() {
        if (connectionLocale == null) {
            throw refused("getConnectionLocale, as no locale was given,");
        }
        return connectionLocale;
    }

    @Override
    public Object getProperty(String name, Object defaultValue) {
        log.add("getProperty", name);
        if (chain.properties().containsKey(name)) {
            return chain.properties().get(name);
        }
        throw refused("getProperty(" + name + "), which was not declared,");
    }

    @Override
    public CatalogReader getCatalogReader() {
        return chain.catalogReader()
                .orElseThrow(() -> refused("getCatalogReader, as no catalog reader was given to the chain,"));
    }

    @Override
    public Object getCachedResult(ExpCacheDescriptor key) {
        throw refused("getCachedResult");
    }

    @Override
    public boolean isNonEmpty() {
        return nonEmpty;
    }

    @Override
    public void setNonEmpty(boolean nonEmpty) {
        log.add("setNonEmpty", nonEmpty);
        this.nonEmpty = nonEmpty;
    }

    @Override
    public RuntimeException newEvalException(Object context, String s) {
        return new IllegalStateException(s);
    }

    @Override
    public SetEvaluator getSetEvaluator(Expression exp, boolean create) {
        throw refused("getSetEvaluator");
    }

    @Override
    public NamedSetEvaluator getNamedSetEvaluator(NamedSet namedSet, boolean create) {
        throw refused("getNamedSetEvaluator");
    }

    @Override
    public Member[] getMembers() {
        return context.values().toArray(new Member[0]);
    }

    @Override
    public Member[] getNonAllMembers() {
        return context.values().stream().filter(m -> !m.isAll()).toArray(Member[]::new);
    }

    @Override
    public int getMissCount() {
        return chain.cellReader().map(CellReader::getMissCount).orElse(0);
    }

    @Override
    public Object getParameterValue(ParameterSlot slot) {
        throw refused("getParameterValue");
    }

    @Override
    public int getIterationLength() {
        return iterationLength;
    }

    @Override
    public void setIterationLength(int length) {
        log.add("setIterationLength", length);
        this.iterationLength = length;
    }

    @Override
    public boolean isEvalAxes() {
        return evalAxes;
    }

    @Override
    public void setEvalAxes(boolean evalAxes) {
        log.add("setEvalAxes", evalAxes);
        this.evalAxes = evalAxes;
    }

    @Override
    public Evaluator pushAggregation(List<List<Member>> list) {
        log.add("pushAggregation", list);
        FakeEvaluator child = child();
        if (!list.isEmpty()) {
            for (Member member : list.get(0)) {
                Member all = member.getHierarchy().getAllMember();
                if (all != null) {
                    child.context.put(member.getHierarchy(), all);
                }
            }
        }
        return child;
    }

    @Override
    public Cube getMeasureCube() {
        return getCube();
    }

    @Override
    public boolean mightReturnNullForUnrelatedDimension() {
        return false;
    }

    @Override
    public boolean needToReturnNullForUnrelatedDimension(Member[] members) {
        return false;
    }

    @Override
    public boolean nativeEnabled() {
        return nativeEnabled;
    }

    @Override
    public void setNativeEnabled(boolean nativeEnabled) {
        log.add("setNativeEnabled", nativeEnabled);
        this.nativeEnabled = nativeEnabled;
    }

    @Override
    public boolean currentIsEmpty() {
        return evaluateCurrent() == null;
    }

    /**
     * The context before the calculated member being expanded replaced it, for tests of calcs that ask
     * for it ($AggregateChildren). Nothing is set until the test says so, and the calc then falls back to
     * the hierarchy's default member, as the real one does when no such member exists.
     */
    public FakeEvaluator previousContext(Member member) {
        previous.put(member.getHierarchy(), member);
        return this;
    }

    @Override
    public Member getPreviousContext(Hierarchy hierarchy) {
        log.add("getPreviousContext", hierarchy);
        return previous.get(hierarchy);
    }

    @Override
    public QueryTiming getTiming() {
        throw refused("getTiming");
    }

    @Override
    public List<Member> getSlicerMembers() {
        return List.of();
    }

    @Override
    public Map<Hierarchy, Set<Member>> getSlicerMembersByHierarchy() {
        return Map.of();
    }

    @Override
    public String toString() {
        return "FakeEvaluator" + context.values();
    }
}
