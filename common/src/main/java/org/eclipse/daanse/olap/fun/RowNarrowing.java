/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.fun;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.catalog.DimensionRows;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;

/**
 * Auto-exists as Analysis Services does it: the members read for an axis or a named set are narrowed to those that
 * stand in rows of their dimension with the members of the slicer and the subcube on other hierarchies of the
 * dimension (the subcategories under {@code WHERE [Category].[Boats]} are Boats' own, not all; deep, so that
 * Tail, Head, Order and TopCount see the narrowed set), and the tuples of a finished axis or named set stand in rows
 * too: a member listed explicitly that shares no row with the slicer falls silently, a crossjoin of two hierarchies
 * of one dimension holds the pairs a row carries, an explicit tuple without a row falls. The rows are the
 * dimension's, not the facts: a subcategory without a single sale stays under its category. A named set over the
 * slicer's own hierarchy keeps the members on the slicer member's chain. All members and calculated members are
 * never dropped; a reader that cannot tell (hierarchies over different sources, no plain key) drops nothing.
 * Formulas of cells read the whole level (Evaluator.narrowsByRows is false there); EXISTING narrows them.
 *
 * <p>The reader is asked once per signature -- the levels of the members that must share a row -- with the context
 * members of every alternative read among together: a slicer of several tuples, or an axis of many tuples, is one
 * read per signature, not one per tuple.
 */
public final class RowNarrowing {

    private RowNarrowing() {
    }

    /** The members among {@code members} that stand in rows with the row context, when the evaluator narrows. */
    public static List<Member> narrow(List<Member> members, Evaluator evaluator) {
        if (members.isEmpty() || evaluator == null || !evaluator.narrowsByRows()) {
            return members;
        }
        Map<Dimension, Set<List<Member>>> context = evaluator.rowContext();
        if (context.isEmpty()) {
            return members;
        }
        RowQuestions questions = new RowQuestions(evaluator);
        boolean asked = false;
        for (Member member : members) {
            Set<List<Member>> alternatives = restrictsRows(member) ? context.get(member.getDimension()) : null;
            if (alternatives != null) {
                asked = true;
                for (List<Member> alternative : alternatives) {
                    questions.ask(List.of(member), others(alternative, member.getHierarchy()));
                }
            }
        }
        if (!asked) {
            return members;
        }
        List<Member> kept = new ArrayList<>(members.size());
        for (Member member : members) {
            Set<List<Member>> alternatives = restrictsRows(member) ? context.get(member.getDimension()) : null;
            if (alternatives == null || standsInRows(member, alternatives, questions)) {
                kept.add(member);
            }
        }
        return kept.size() == members.size() ? members : kept;
    }

    private static boolean restrictsRows(Member member) {
        return SharedRows.restrictsRows(member) && member.getDimension() != null;
    }

    /** Whether the member stands in rows with one of the alternatives (a slicer of several tuples is their union). */
    private static boolean standsInRows(Member member, Set<List<Member>> alternatives, RowQuestions questions) {
        for (List<Member> alternative : alternatives) {
            boolean onChain = true;
            for (Member context : alternative) {
                // the slicer's own hierarchy, as a named set reads it: the members on the slicer member's chain
                if (context.getHierarchy().equals(member.getHierarchy()) && !onOneChain(member, context)) {
                    onChain = false;
                    break;
                }
            }
            if (onChain && questions.stand(List.of(member), others(alternative, member.getHierarchy()))) {
                return true;
            }
        }
        return false;
    }

    /** The members of an alternative on other hierarchies than the given ones. */
    private static List<Member> others(List<Member> alternative, Hierarchy... own) {
        List<Member> others = new ArrayList<>(alternative.size());
        for (Member context : alternative) {
            boolean onOwn = false;
            for (Hierarchy hierarchy : own) {
                if (context.getHierarchy().equals(hierarchy)) {
                    onOwn = true;
                    break;
                }
            }
            if (!onOwn) {
                others.add(context);
            }
        }
        return others;
    }

    private static boolean onOneChain(Member a, Member b) {
        return a.equals(b) || MemberNavigation.isAncestorOf(a, b, true) || MemberNavigation.isAncestorOf(b, a, true);
    }

    /**
     * The tuples of an axis or a named set that stand in rows of their dimensions, when auto-exists is on: a tuple
     * falls when its members of two hierarchies of one dimension share no row, or when they share no row with the
     * row context of that dimension (every alternative of the context tried; a context member on a hierarchy the
     * tuple holds says nothing, the tuple's member lies within it). The axis comes back as it is when no tuple can
     * fall: no dimension has two hierarchies between the tuple and the context.
     */
    public static TupleIterable standingInRows(TupleIterable axis, Evaluator evaluator) {
        if (axis == null || evaluator == null || axis.getArity() == 0) {
            return axis;
        }
        return standing(axis, evaluator, evaluator.rowContext());
    }

    /**
     * The tuples of a set formed anywhere, also in the formula of a cell, that stand in rows of their dimensions by
     * themselves, when auto-exists is on: a tuple of members of two hierarchies of one dimension exists only when a
     * row carries them together ({@code Count(CrossJoin([Category].Members, [Subcategory].Members))} is 37, not 148;
     * {@code Count({(Boats, Rakes), (Boats, Motor Boats)})} is 1). The slicer narrows no formula, so no row context
     * takes part here; a set of one hierarchy comes back as it is.
     */
    public static TupleIterable standingTogether(TupleIterable set, Evaluator evaluator) {
        if (set == null || evaluator == null || set.getArity() < 2) {
            return set;
        }
        return standing(set, evaluator, Map.of());
    }

    private static TupleIterable standing(TupleIterable axis, Evaluator evaluator,
            Map<Dimension, Set<List<Member>>> context) {
        if (axis.getArity() == 1 && context.isEmpty()) {
            // one hierarchy and no context: nothing can fall, and the switch is not even asked
            return axis;
        }
        if (!evaluator.getQuery().getConnection().getContext().getConfig().autoExists()) {
            return axis;
        }
        // every tuple holds the hierarchies of the first: whether one can fall is known before the axis is copied,
        // and a slicer on another dimension is the common case
        List<Member> first = first(axis);
        if (first == null) {
            return axis;
        }
        Set<Dimension> involved = involvedDimensions(first, context);
        if (involved.isEmpty()) {
            return axis;
        }
        TupleList list = axis instanceof TupleList l ? l : materialize(axis);
        RowQuestions questions = new RowQuestions(evaluator);
        for (List<Member> tuple : list) {
            for (Dimension dimension : involved) {
                List<Member> own = ownMembers(tuple, dimension);
                if (own.isEmpty()) {
                    continue;
                }
                Set<List<Member>> alternatives = context.get(dimension);
                if (alternatives == null) {
                    questions.ask(own, List.of());
                } else {
                    for (List<Member> alternative : alternatives) {
                        questions.ask(own, others(alternative, hierarchiesOf(own)));
                    }
                }
            }
        }
        TupleList standing = TupleCollections.createList(list.getArity());
        boolean fell = false;
        for (List<Member> tuple : list) {
            if (stands(tuple, involved, context, questions)) {
                standing.add(tuple);
            } else {
                fell = true;
            }
        }
        return fell ? standing : axis;
    }

    private static boolean stands(List<Member> tuple, Set<Dimension> involved, Map<Dimension, Set<List<Member>>> context,
            RowQuestions questions) {
        for (Dimension dimension : involved) {
            List<Member> own = ownMembers(tuple, dimension);
            if (own.isEmpty()) {
                continue;
            }
            Set<List<Member>> alternatives = context.get(dimension);
            if (alternatives == null) {
                if (!questions.stand(own, List.of())) {
                    return false;
                }
                continue;
            }
            boolean inOne = false;
            for (List<Member> alternative : alternatives) {
                if (questions.stand(own, others(alternative, hierarchiesOf(own)))) {
                    inOne = true;
                    break;
                }
            }
            if (!inOne) {
                return false;
            }
        }
        return true;
    }

    /** The dimensions a tuple of these hierarchies can fall on: two hierarchies of it in the tuple, or one and the context. */
    private static Set<Dimension> involvedDimensions(List<Member> first, Map<Dimension, Set<List<Member>>> context) {
        Map<Dimension, Integer> hierarchies = new HashMap<>();
        for (Member member : first) {
            if (member.isMeasure() || member.getDimension() == null) {
                continue;
            }
            hierarchies.merge(member.getDimension(), 1, Integer::sum);
        }
        Set<Dimension> involved = new LinkedHashSet<>();
        for (Map.Entry<Dimension, Integer> entry : hierarchies.entrySet()) {
            if (entry.getValue() > 1 || context.containsKey(entry.getKey())) {
                involved.add(entry.getKey());
            }
        }
        return involved;
    }

    private static List<Member> ownMembers(List<Member> tuple, Dimension dimension) {
        List<Member> own = new ArrayList<>(2);
        for (Member member : tuple) {
            if (restrictsRows(member) && dimension.equals(member.getDimension())) {
                own.add(member);
            }
        }
        return own;
    }

    private static Hierarchy[] hierarchiesOf(List<Member> members) {
        Hierarchy[] hierarchies = new Hierarchy[members.size()];
        for (int i = 0; i < hierarchies.length; i++) {
            hierarchies[i] = members.get(i).getHierarchy();
        }
        return hierarchies;
    }

    private static List<Member> first(TupleIterable axis) {
        if (axis instanceof TupleList list) {
            return list.isEmpty() ? null : list.get(0);
        }
        TupleCursor cursor = axis.tupleCursor();
        return cursor.forward() ? cursor.current() : null;
    }

    private static TupleList materialize(TupleIterable axis) {
        TupleList list = TupleCollections.createList(axis.getArity());
        TupleCursor cursor = axis.tupleCursor();
        while (cursor.forward()) {
            list.addCurrent(cursor);
        }
        return list;
    }

    /**
     * The questions to the reader of one narrowing, bundled by signature: the levels of the members that must share
     * a row, the own members' levels first (read open) and the context members' levels after them (read among the
     * context members of every question of the signature). Asked all first, read once per signature when the first
     * answer is wanted.
     */
    private static final class RowQuestions {

        private final Evaluator evaluator;
        private final Map<List<Level>, Map<Level, Set<Member>>> among = new LinkedHashMap<>();
        private final Map<List<Level>, Optional<DimensionRows>> answers = new HashMap<>();

        RowQuestions(Evaluator evaluator) {
            this.evaluator = evaluator;
        }

        void ask(List<Member> own, List<Member> context) {
            if (own.size() + context.size() < 2) {
                return;
            }
            Map<Level, Set<Member>> read = among.computeIfAbsent(signature(own, context), s -> new LinkedHashMap<>());
            for (Member member : context) {
                read.computeIfAbsent(member.getLevel(), l -> new LinkedHashSet<>()).add(member);
            }
        }

        /** Whether a row carries the own members and the context members; true when the reader cannot tell. */
        boolean stand(List<Member> own, List<Member> context) {
            if (own.size() + context.size() < 2) {
                return true;
            }
            List<Level> signature = signature(own, context);
            Optional<DimensionRows> rows = answers.get(signature);
            if (rows == null) {
                Map<Level, Set<Member>> read = among.getOrDefault(signature, Map.of());
                rows = evaluator.getCatalogReader().rowsOf(evaluator.getCube(), signature, read);
                answers.put(signature, rows);
            }
            if (rows.isEmpty()) {
                return true;
            }
            List<Member> members = new ArrayList<>(own.size() + context.size());
            members.addAll(own);
            members.addAll(context);
            return rows.get().contains(members);
        }

        private static List<Level> signature(List<Member> own, List<Member> context) {
            List<Level> levels = new ArrayList<>(own.size() + context.size());
            for (Member member : own) {
                levels.add(member.getLevel());
            }
            for (Member member : context) {
                levels.add(member.getLevel());
            }
            return levels;
        }
    }

    /**
     * The row context of a query: the members of the slicer tuples and of the subcube that narrow other hierarchies
     * of their dimension, by dimension, one alternative per slicer tuple (a set in the slicer is the union of its
     * tuples). A member narrows when it is stored and no All member; an Aggregate member of the slicer narrows as
     * the members of its set ({@code Aggregate({})} and any other calculated member as nothing). The subcube narrows
     * by the deepest members it keeps in a hierarchy, combined with the slicer's alternatives of the dimension. A
     * slicer tuple of two hierarchies that no row carries stays an alternative: nothing stands in rows with it, and
     * the axes of its dimension come out empty, as Analysis Services answers them.
     *
     * @param slicerTuples the tuples of the slicer axis
     * @param subcube      the members the subcube keeps, by hierarchy
     * @param evaluateSet  evaluates the set expression of an Aggregate member of the slicer
     */
    public static Map<Dimension, Set<List<Member>>> contextOf(List<List<Member>> slicerTuples,
            Map<Hierarchy, ? extends Map<Member, Member>> subcube, Function<Expression, TupleList> evaluateSet) {
        Map<Dimension, Set<List<Member>>> context = new LinkedHashMap<>();
        for (List<Member> tuple : slicerTuples) {
            // per dimension, per hierarchy: the members this tuple narrows by
            Map<Dimension, Map<Hierarchy, Set<Member>>> narrowing = new LinkedHashMap<>();
            for (Member member : tuple) {
                if (member.isMeasure() || member.getDimension() == null) {
                    continue;
                }
                Set<Member> by = new LinkedHashSet<>();
                if (SharedRows.restrictsRows(member)) {
                    by.add(member);
                } else if (member.isCalculated() && isAggregate(member.getExpression())) {
                    TupleList set = evaluateSet.apply(((ResolvedFunCall) member.getExpression()).getArg(0));
                    for (List<Member> aggregated : set) {
                        for (Member m : aggregated) {
                            if (SharedRows.restrictsRows(m) && m.getDimension().equals(member.getDimension())) {
                                by.add(m);
                            }
                        }
                    }
                    if (by.isEmpty()) {
                        continue;
                    }
                } else {
                    continue;
                }
                for (Member m : by) {
                    narrowing.computeIfAbsent(member.getDimension(), d -> new LinkedHashMap<>())
                            .computeIfAbsent(m.getHierarchy(), h -> new LinkedHashSet<>()).add(m);
                }
            }
            for (Map.Entry<Dimension, Map<Hierarchy, Set<Member>>> entry : narrowing.entrySet()) {
                context.computeIfAbsent(entry.getKey(), d -> new LinkedHashSet<>())
                        .addAll(combinations(new ArrayList<>(entry.getValue().values())));
            }
        }
        for (Map.Entry<Hierarchy, ? extends Map<Member, Member>> entry : subcube.entrySet()) {
            Hierarchy hierarchy = entry.getKey();
            if (hierarchy.getDimension() == null || hierarchy.getDimension().isMeasures()) {
                continue;
            }
            Set<Member> deepest = deepest(entry.getValue().keySet());
            if (deepest.isEmpty()) {
                continue;
            }
            Set<List<Member>> alternatives = context.get(hierarchy.getDimension());
            if (alternatives == null || alternatives.isEmpty()) {
                Set<List<Member>> own = new LinkedHashSet<>();
                deepest.forEach(m -> own.add(List.of(m)));
                context.put(hierarchy.getDimension(), own);
            } else if (alternatives.stream().flatMap(List::stream).noneMatch(m -> m.getHierarchy().equals(hierarchy))) {
                // the slicer and the subcube narrow the dimension together: every combination of both
                Set<List<Member>> combined = new LinkedHashSet<>();
                for (List<Member> alternative : alternatives) {
                    for (Member m : deepest) {
                        List<Member> with = new ArrayList<>(alternative);
                        with.add(m);
                        combined.add(List.copyOf(with));
                    }
                }
                context.put(hierarchy.getDimension(), combined);
            }
            // a hierarchy the slicer already narrows by lies within the subcube: the slicer's member says it
        }
        return context.isEmpty() ? Map.of() : context;
    }

    /** The stored members of the set without a stored descendant in it: what the subcube narrows by. */
    private static Set<Member> deepest(Set<Member> kept) {
        List<Member> stored = kept.stream().filter(SharedRows::restrictsRows).toList();
        Set<Member> deepest = new LinkedHashSet<>();
        for (Member member : stored) {
            boolean hasDescendant = false;
            for (Member other : stored) {
                if (other != member && MemberNavigation.isAncestorOf(member, other, true)) {
                    hasDescendant = true;
                    break;
                }
            }
            if (!hasDescendant) {
                deepest.add(member);
            }
        }
        return deepest;
    }

    /** One member of every hierarchy's set: the alternatives a slicer tuple of several hierarchies stands for. */
    private static Set<List<Member>> combinations(List<Set<Member>> byHierarchy) {
        Set<List<Member>> result = new LinkedHashSet<>();
        result.add(List.of());
        for (Set<Member> members : byHierarchy) {
            Set<List<Member>> next = new LinkedHashSet<>();
            for (List<Member> prefix : result) {
                for (Member member : members) {
                    List<Member> with = new ArrayList<>(prefix);
                    with.add(member);
                    next.add(List.copyOf(with));
                }
            }
            result = next;
        }
        return result;
    }

    private static boolean isAggregate(Expression expression) {
        return expression instanceof ResolvedFunCall call
                && "Aggregate".equalsIgnoreCase(call.getFunDef().getFunctionMetaData().operationAtom().name());
    }
}
