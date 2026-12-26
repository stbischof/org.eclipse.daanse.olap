/*
* Copyright (c) 2024 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*
* Contributors:
*   SmartCity Jena - initial
*   Stefan Bischof (bipolis.org) - initial
*/
package org.eclipse.daanse.olap.calc.base.aggregate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.access.AccessHierarchy;
import org.eclipse.daanse.olap.api.access.RollupPolicy;
import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterator;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedUnknownCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.calc.base.util.HierarchyDependsChecker;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.evaluator.EvaluatorImpl;
import org.eclipse.daanse.olap.fun.DaanseEvaluationException;
import org.eclipse.daanse.olap.function.core.AbstractAggregateFunDef;
import org.eclipse.daanse.olap.api.relational.RelationalContext;

public class AggregateCalc  extends AbstractNestedUnknownCalc {
    private static final String TIMING_NAME = "AggregateFunDef";
    private final TupleListCalc tupleListCalc;
    private final Calc<?> calc;
    private final Member member;

    public AggregateCalc(
        Type type, TupleListCalc tupleListCalc, Calc<?> calc, Member member)
    {
        super(type, new Calc[]{tupleListCalc, calc});
        this.tupleListCalc = tupleListCalc;
        this.calc = calc;
        this.member = member;
    }

    public AggregateCalc(Type type, TupleListCalc tupleListCalc, Calc<?> calc) {
        this(type, tupleListCalc, calc, null);
    }

    @Override
    public Object evaluateInternal(Evaluator evaluator) {
        evaluator.getTiming().markStart(TIMING_NAME);
        final int savepoint = evaluator.savepoint();
        try {
            TupleList list = AbstractAggregateFunDef.evaluateCurrentList(tupleListCalc, evaluator);
            if (expandsASlicerMember(evaluator)) {
                list = withoutCoveredTuples(evaluator, list);
            }
            if (member != null) {
                evaluator.setContext(member);
            }
            return aggregate(calc, evaluator, list);
        } finally {
            evaluator.restore(savepoint);
            evaluator.getTiming().markEnd(TIMING_NAME);
        }
    }

    /**
     * Computes an expression for each element of a list, and aggregates
     * the result according to the evaluation context's current aggregation
     * strategy.
     *
     * @param calc Compiled expression to evaluate a scalar
     * @param evaluator Evaluation context
     * @param tupleList List of members or tuples
     * @return Aggregated result
 */
    public static Object aggregate(
        Calc<?> calc,
        Evaluator evaluator,
        TupleList tupleList)
    {
        Aggregator aggregator =
            (Aggregator) evaluator.getProperty(
            		StandardProperty.AGGREGATION_TYPE.getName(), null);
        if (aggregator == null) {
            throw new DaanseEvaluationException("Could not find an aggregator in the current evaluation context");
        }
        Aggregator rollup = aggregator.getRollup();
        if (rollup == null) {
            throw new DaanseEvaluationException(new StringBuilder("Don't know how to rollup aggregator '")
                    .append(aggregator)
                    .append("'")
                    .toString());
        }
        if (!"distinct-count".equals(aggregator.getName())
            && !"avg".equals(aggregator.getName()))
        {
            final int savepoint = evaluator.savepoint();
            try {
                evaluator.setNonEmpty(false);
                return rollup.aggregate(
                    evaluator, tupleList, calc);
            } finally {
                evaluator.restore(savepoint);
            }
        }

        // All that follows is logic for distinct count. It's not like the
        // other aggregators.
        if (tupleList.isEmpty()) {
            // Aggregate({}) is NULL — Java null.
            return null;
        }

        // Optimize the list
        // E.g.
        // List consists of:
        //  (Gender.[All Gender], [Product].[All Products]),
        //  (Gender.[F], [Product].[Drink]),
        //  (Gender.[M], [Product].[Food])
        // Can be optimized to:
        //  (Gender.[All Gender], [Product].[All Products])
        //
        // Similar optimization can also be done for list of members.

        Context<?> context = evaluator.getCatalogReader().getContext();
        // maxConstraints exists because most databases cap the length of an IN list.
        // A database that does not needs no list optimization at all.
        // Only a relational provider has an IN list to keep short.
        boolean unlimitedIn = !(context instanceof RelationalContext<?> relational)
                || relational.getDialect().supportsUnlimitedValueList();
        int maxConstraints = context.getConfig().maxConstraints();
        boolean tupleSizeWithinInListSize =
            tupleList.size() <= maxConstraints;
        if (unlimitedIn || tupleSizeWithinInListSize) {
            // If the DBMS does not have an upper limit on IN list
            // predicate size, then don't attempt any list
            // optimization, since the current algorithm is
            // very slow.  May want to revisit this if someone
            // improves the algorithm.
        } else {
            tupleList = optimizeTupleList(evaluator, tupleList, true);
        }

        // Can't aggregate distinct-count values in the same way
        // which is used for other types of aggregations. To evaluate a
        // distinct-count across multiple members, we need to gather
        // the members together, then evaluate the collection of
        // members all at once. To do this, we postpone evaluation,
        // and create a lambda function containing the members.
        Evaluator evaluator2 =
            evaluator.pushAggregation(tupleList);
        // cancel nonEmpty context
        evaluator2.setNonEmpty(false);
        return evaluator2.evaluateCurrent();
    }

    /**
     * Whether the aggregate is the formula of a calculated member that stands in the slicer. Analysis
     * Services reads such a member as the facts its set covers, and the same member on an axis as the sum of
     * its set: Aggregate({Boats, Sail Boats}) slices as Boats, and shows as Boats plus Sail Boats on
     * rows; Aggregate({Sail Boats, Sail Boats}) is twice Sail Boats in both places.
     */
    private static boolean expandsASlicerMember(Evaluator evaluator) {
        if (!(evaluator instanceof EvaluatorImpl impl)) {
            return false;
        }
        Member expanding = impl.getExpanding();
        return expanding != null && expanding.isCalculated() && evaluator.getSlicerMembers().contains(expanding);
    }

    /**
     * A calculated member in the slicer counts the facts its set covers: a tuple that another tuple of the
     * set covers -- every member at or below the other's member in its hierarchy, the two not equal -- adds
     * no fact and is left out; a tuple named twice still counts twice, as Analysis Services answers (see
     * {@link #expandsASlicerMember}). The native slicer read forms the union and leaves a duplicate to this
     * calc, so both ways answer alike.
     *
     * <p>Calculated members neither cover nor are covered. Under a role that limits a hierarchy the list
     * stays as named, as for the other shortenings here: what the role lets the wider member total is not the
     * narrower member's facts. Only ancestors that the set names at the same place are looked up, so a set
     * without overlap costs one walk up each member.
     */
    static TupleList withoutCoveredTuples(Evaluator evaluator, TupleList tupleList) {
        if (tupleList.size() < 2) {
            return tupleList;
        }
        int arity = tupleList.getArity();
        for (int i = 0; i < arity; i++) {
            Member any = tupleList.get(0).get(i);
            if (evaluator.getCatalogReader().getRole().getAccess(any.getHierarchy())
                    == AccessHierarchy.CUSTOM) {
                return tupleList;
            }
        }
        List<Set<Member>> named = new ArrayList<>(arity);
        for (int i = 0; i < arity; i++) {
            named.add(new HashSet<>(tupleList.slice(i)));
        }
        Set<List<Member>> tuples = new HashSet<>();
        if (arity > 1) {
            for (List<Member> tuple : tupleList) {
                tuples.add(List.copyOf(tuple));
            }
        }
        TupleList kept = null;
        int index = 0;
        for (List<Member> tuple : tupleList) {
            boolean covered = isCovered(tuple, named, tuples);
            if (covered && kept == null) {
                kept = TupleCollections.createList(arity);
                for (int j = 0; j < index; j++) {
                    kept.add(tupleList.get(j));
                }
            } else if (!covered && kept != null) {
                kept.add(tuple);
            }
            index++;
        }
        return kept == null ? tupleList : kept;
    }

    /** The most combinations of ancestors one tuple is checked against; a wider tuple stays as named. */
    private static final int MAX_COVERING_COMBINATIONS = 4096;

    private static boolean isCovered(List<Member> tuple, List<Set<Member>> named, Set<List<Member>> tuples) {
        int arity = tuple.size();
        List<List<Member>> chains = new ArrayList<>(arity);
        long combinations = 1;
        for (int i = 0; i < arity; i++) {
            Member member = tuple.get(i);
            List<Member> chain = new ArrayList<>(2);
            chain.add(member);
            if (!member.isCalculated()) {
                for (Member up = member.getParentMember(); up != null; up = up.getParentMember()) {
                    if (!up.isCalculated() && named.get(i).contains(up)) {
                        if (arity == 1) {
                            return true;
                        }
                        chain.add(up);
                    }
                }
            }
            chains.add(chain);
            combinations *= chain.size();
        }
        if (combinations == 1 || combinations > MAX_COVERING_COMBINATIONS) {
            return false;
        }
        int[] at = new int[arity];
        while (true) {
            int i = 0;
            while (i < arity && ++at[i] == chains.get(i).size()) {
                at[i] = 0;
                i++;
            }
            if (i == arity) {
                return false;
            }
            List<Member> wider = new ArrayList<>(arity);
            for (int j = 0; j < arity; j++) {
                wider.add(chains.get(j).get(at[j]));
            }
            if (tuples.contains(wider)) {
                return true;
            }
        }
    }

    /**
     * Analyzes a list of tuples and determines if the list can
     * be safely optimized. If a member of the tuple list is on
     * a hierarchy for which a rollup policy of PARTIAL is set,
     * it is not safe to optimize that list.
 */
    private static boolean canOptimize(
        Evaluator evaluator,
        TupleList tupleList)
    {
        // Only a stored measure says which dimensions it varies by; a calculated one (or none) leaves the tuples
        // as they are. Asked of the measure, not of the cube it is stored in, which a catalog that groups its
        // measures some other way than by cube does not have.
        if (!(evaluator.getMembers()[0] instanceof Measure measure) || measure.isCalculated()) {
            return false;
        }
        // If members of this hierarchy are controlled by a role which
        // enforces a rollup policy of partial, we cannot safely
        // optimize the tuples list as it might end up rolling up to
        // the parent while not all children are actually accessible.
        if (!tupleList.isEmpty()) {
            for (Member member : tupleList.get(0)) {
                final RollupPolicy policy =
                    evaluator.getCatalogReader().getRole()
                        .getAccessDetails(member.getHierarchy())
                        .getRollupPolicy();
                if (policy == RollupPolicy.PARTIAL) {
                    return false;
                }
                // Under a role that limits the hierarchy the children are counted as the role sees them: a role that
                // hides Jena sees two children of DE, and naming those two must not become DE, whose total holds Jena.
                // Counting without the role would need a reader outside the statement, which the relational art cannot
                // give, so the list stays as named.
                if (evaluator.getCatalogReader().getRole().getAccess(member.getHierarchy())
                        == AccessHierarchy.CUSTOM) {
                    return false;
                }
            }
        }
        return true;
    }

    public static TupleList optimizeTupleList(
        Evaluator evaluator, TupleList tupleList, boolean checkSize)
    {
        if (!canOptimize(evaluator, tupleList)) {
            return tupleList;
        }

        // FIXME: We remove overlapping tuple entries only to pass
        // AggregationOnDistinctCountMeasuresTest
        // .testOptimizeListWithTuplesOfLength3 on Access. Without
        // the optimization, we generate a statement 7000
        // characters long and Access gives "Query is too complex".
        // The optimization is expensive, so we only want to do it
        // if the DBMS can't execute the query otherwise.
        if (false) {
            tupleList = removeOverlappingTupleEntries(tupleList);
        }
        tupleList =
            optimizeChildren(
                tupleList,
                evaluator.getCatalogReader(),
                evaluator.getMembers()[0] instanceof Measure measure ? measure : null);
        if (checkSize) {
            checkIfAggregationSizeIsTooLarge(tupleList,
                evaluator.getCatalogReader().getContext().getConfig().maxConstraints());
        }
        return tupleList;
    }

    /**
     * In case of distinct count aggregation if a tuple which is a super
     * set of other tuples in the set exists then the child tuples can be
     * ignored.
     *
     *   For example. A list consisting of:
     *  (Gender.[All Gender], [Product].[All Products]),
     *  (Gender.[F], [Product].[Drink]),
     *  (Gender.[M], [Product].[Food])
     * Can be optimized to:
     *  (Gender.[All Gender], [Product].[All Products])
     *
     * @param list List of tuples
 */
    private static TupleList removeOverlappingTupleEntries(
        TupleList list)
    {
        TupleList trimmedList = list.copyList(list.size());
        Member[] tuple1 = new Member[list.getArity()];
        Member[] tuple2 = new Member[list.getArity()];
        final TupleCursor cursor1 = list.tupleCursor();
        while (cursor1.forward()) {
            cursor1.currentToArray(tuple1, 0);
            if (trimmedList.isEmpty()) {
                trimmedList.addTuple(tuple1);
            } else {
                boolean ignore = false;
                final TupleIterator iterator = trimmedList.tupleIterator();
                while (iterator.forward()) {
                    iterator.currentToArray(tuple2, 0);
                    if (isSuperSet(tuple1, tuple2)) {
                        iterator.remove();
                    } else if (isSuperSet(tuple2, tuple1)
                        || isEqual(tuple1, tuple2))
                    {
                        ignore = true;
                        break;
                    }
                }
                if (!ignore) {
                    trimmedList.addTuple(tuple1);
                }
            }
        }
        return trimmedList;
    }

    /**
     * Returns whether tuple1 is a superset of tuple2.
     *
     * @param tuple1 First tuple
     * @param tuple2 Second tuple
     * @return boolean Whether tuple1 is a superset of tuple2
 */
    public static boolean isSuperSet(Member[] tuple1, Member[] tuple2) {
        int parentLevelCount = 0;
        for (int i = 0; i < tuple1.length; i++) {
            Member member1 = tuple1[i];
            Member member2 = tuple2[i];

            if (!member2.isChildOrEqualTo(member1)) {
                return false;
            }
            if (member1.getLevel().getDepth()
                < member2.getLevel().getDepth())
            {
                parentLevelCount++;
            }
        }
        return parentLevelCount > 0;
    }

    private static void checkIfAggregationSizeIsTooLarge(List list, int maxConstraints) {
        if (list.size() > maxConstraints) {
            throw new DaanseEvaluationException(new StringBuilder("Aggregation is not supported over a list").
                append(" with more than ").append(maxConstraints).append(" predicates").
                append(" (see property ").append("MaxConstraints").append(")").toString());
        }
    }

    @Override
    public boolean dependsOn(Hierarchy hierarchy) {
        if (hierarchy.getDimension().isMeasures()) {
            return true;
        }
        return HierarchyDependsChecker.checkAnyDependsButFirst(getChildCalcs(), hierarchy);
    }

    /**
     * In distinct Count aggregation, if tuple list is a result
     * m.children * n.children then it can be optimized to m * n
     *
     *
     * E.g.
     * List consist of:
     *  (Gender.[F], [Store].[USA]),
     *  (Gender.[F], [Store].[USA].[OR]),
     *  (Gender.[F], [Store].[USA].[CA]),
     *  (Gender.[F], [Store].[USA].[WA]),
     *  (Gender.[F], [Store].[CANADA])
     *  (Gender.[M], [Store].[USA]),
     *  (Gender.[M], [Store].[USA].[OR]),
     *  (Gender.[M], [Store].[USA].[CA]),
     *  (Gender.[M], [Store].[USA].[WA]),
     *  (Gender.[M], [Store].[CANADA])
     * Can be optimized to:
     *  (Gender.[All Gender], [Store].[USA])
     *  (Gender.[All Gender], [Store].[CANADA])
     *
     *
     * @param tuples Tuples
     * @param reader Schema reader
     * @param measure the measure in context; it says which dimensions it varies by
     * @return xxxx
 */
    public static TupleList optimizeChildren(TupleList tuples, CatalogReader reader, Measure measure)
    {
        Map<Member, Integer>[] membersOccurencesInTuple =
            membersVersusOccurencesInTuple(tuples);
        int tupleLength = tuples.getArity();

        //noinspection unchecked
        Set<Member>[] sets = new Set[tupleLength];
        boolean optimized = false;
        for (int i = 0; i < tupleLength; i++) {
            if (Util.areOccurencesEqual(membersOccurencesInTuple[i].values())) {
                Set<Member> members = membersOccurencesInTuple[i].keySet();
                int originalSize = members.size();
                sets[i] =
                    optimizeMemberSet(
                        new LinkedHashSet<>(members),
                        reader,
                        measure);
                if (sets[i].size() != originalSize) {
                    optimized = true;
                }
            } else {
                sets[i] =
                    new LinkedHashSet<>(
                        membersOccurencesInTuple[i].keySet());
            }
        }
        if (optimized && namesEveryTupleOnce(tuples, membersOccurencesInTuple)) {
            return crossProd(sets);
        }
        return tuples;
    }

    /**
     * Whether the list holds every tuple its own members can form, each of them once.
     *
     * <p>Equal occurrences at a place are not enough to tell: {@code {(X, M), (Y, N)}} has every member
     * once at both places and is still not a cross product. Shortening such a list would name tuples
     * nobody asked for -- {@code (X, N)} here -- and a total over it would read facts that lie outside it.
     * A tuple named twice fails this too, because a total counts it twice and the cross product would not.
     *
     * @param tuples     the list as it was given
     * @param perPosition the members at each place, from {@link #membersVersusOccurencesInTuple}
     * @return whether the list and the cross product of its members name the same tuples
     */
    private static boolean namesEveryTupleOnce(TupleList tuples, Map<Member, Integer>[] perPosition) {
        long product = 1;
        for (Map<Member, Integer> atPosition : perPosition) {
            product *= atPosition.size();
            if (product > tuples.size()) {
                return false;
            }
        }
        return product == tuples.size() && new HashSet<>(tuples).size() == tuples.size();
    }

    /**
     * Finds member occurrences in tuple and generates a map of Members
     * versus their occurrences in tuples.
     *
     * @param tupleList List of tuples
     * @return Map of the number of occurrences of each member in a tuple
 */
    public static Map<Member, Integer>[] membersVersusOccurencesInTuple(
        TupleList tupleList)
    {
        int tupleLength = tupleList.getArity();
        //noinspection unchecked
        Map<Member, Integer>[] counters = new Map[tupleLength];
        for (int i = 0; i < counters.length; i++) {
            counters[i] = new LinkedHashMap<>();
        }
        for (List<Member> tuple : tupleList) {
            for (int i = 0; i < tuple.size(); i++) {
                Member member = tuple.get(i);
                Map<Member, Integer> map = counters[i];
                if (map.containsKey(member)) {
                    Integer count = map.get(member);
                    map.put(member, ++count);
                } else {
                    map.put(member, 1);
                }
            }
        }
        return counters;
    }

    private static Set<Member> optimizeMemberSet(
        Set<Member> members,
        CatalogReader reader,
        Measure measure)
    {
        boolean didOptimize;
        Set<Member> membersToBeOptimized = new LinkedHashSet<>();
        Set<Member> optimizedMembers = new LinkedHashSet<>();
        while (!members.isEmpty()) {
            Iterator<Member> iterator = members.iterator();
            Member first = iterator.next();
            if (first.isAll()) {
                optimizedMembers.clear();
                optimizedMembers.add(first);
                return optimizedMembers;
            }
            membersToBeOptimized.add(first);
            iterator.remove();

            Member firstParentMember = first.getParentMember();
            while (iterator.hasNext()) {
                Member current =  iterator.next();
                if (current.isAll()) {
                    optimizedMembers.clear();
                    optimizedMembers.add(current);
                    return optimizedMembers;
                }

                Member currentParentMember = current.getParentMember();
                if (firstParentMember == null
                    && currentParentMember == null
                    || (firstParentMember != null
                    && firstParentMember.equals(currentParentMember)))
                {
                    membersToBeOptimized.add(current);
                    iterator.remove();
                }
            }

            int childCountOfParent = -1;
            if (firstParentMember != null) {
                childCountOfParent =
                    getChildCount(firstParentMember, reader);
            }
            if (childCountOfParent != -1
                && membersToBeOptimized.size() == childCountOfParent
                && firstParentMember != null && canOptimize(firstParentMember, measure))
            {
                optimizedMembers.add(firstParentMember);
                didOptimize = true;
            } else {
                optimizedMembers.addAll(membersToBeOptimized);
                didOptimize = false;
            }
            membersToBeOptimized.clear();

            if (members.isEmpty() && didOptimize) {
                Set<Member> temp = members;
                members = optimizedMembers;
                optimizedMembers = temp;
            }
        }
        return optimizedMembers;
    }

    /**
     * Returns whether tuples are equal. They must have the same length.
     *
     * @param tuple1 First tuple
     * @param tuple2 Second tuple
     * @return whether tuples are equal
 */
    private static boolean isEqual(Member[] tuple1, Member[] tuple2) {
        for (int i = 0; i < tuple1.length; i++) {
            if (!tuple1[i].getUniqueName().equals(
                    tuple2[i].getUniqueName()))
            {
                return false;
            }
        }
        return true;
    }

    /**
     * A list of all the children of an All member may become that All member only where the measure varies by
     * the dimension at all: where it does not, the All member would read as "everything" of a dimension the
     * measure says nothing about. Asked of the measure, not of the cube it is stored in.
     */
    private static boolean canOptimize(
        Member parentMember,
        Measure measure)
    {
        return measure == null
            || measure.varies(parentMember.getDimension())
            || !parentMember.isAll();
    }

    private static TupleList crossProd(Set<Member>[] sets) {
        final List<TupleList> tupleLists = new ArrayList<>();
        for (Set<Member> set : sets) {
            tupleLists.add(
                new UnaryTupleList(
                    new ArrayList<>(set)));
        }
        if (tupleLists.size() == 1) {
            return tupleLists.get(0);
        }
        return TupleCollections.mutableCrossJoin(tupleLists);
    }

    private static int getChildCount(
        Member parentMember,
        CatalogReader reader)
    {
        int childrenCountFromCache =
            reader.getChildrenCountFromCache(parentMember);
        if (childrenCountFromCache != -1) {
            return childrenCountFromCache;
        }
        return reader.getMemberChildren(parentMember).size();
    }
}
