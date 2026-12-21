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
package org.eclipse.daanse.olap.function.def.nonemptycrossjoin;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.evaluator.CompoundSlicerMember;
import org.eclipse.daanse.olap.fun.VanishesWithFacts;
import org.eclipse.daanse.olap.function.def.crossjoin.CrossJoinFunDef;



public class NonEmptyCrossJoinCalc extends AbstractNestedTupleListCalc{
    private ResolvedFunCall call;
    private int ctag;
    
    public NonEmptyCrossJoinCalc(Type type, TupleListCalc listCalc1, TupleListCalc listCalc2, boolean mutable,
            final ResolvedFunCall call, int ctag) {
        super(type, new Calc[] {listCalc1, listCalc2}, mutable);
        this.call = call;
        this.ctag = ctag;
    }

    /**
     * Each tuple once, at its first place: Analysis Services answers NonEmptyCrossJoin({Boats, Boats}, {2003}) with one
     * row and keeps the order the sets give (Garden before Boats when they are named so); CrossJoin under NON EMPTY
     * keeps both rows.
     */
    private static TupleList distinct(TupleList list) {
        Set<List<Member>> seen = new HashSet<>(list.size());
        TupleList result = list.copyList(list.size());
        for (List<Member> tuple : list) {
            if (seen.add(tuple)) {
                result.add(tuple);
            }
        }
        return result.size() == list.size() ? list : result;
    }

    /** Whether the context holds a member other than the All member of a hierarchy the crossing sets. */
    private boolean fixesAHierarchyOfTheCrossing(Evaluator evaluator) {
        for (Member member : evaluator.getMembers()) {
            if (!member.isAll() && !member.isMeasure()
                    && getType().getElementType().usesHierarchy(member.getHierarchy(), true)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public TupleList evaluateInternal(Evaluator evaluator) {
        // A query with an axis of no positions has no cells, and a tuple is non-empty only where a cell is: Analysis
        // Services answers SELECT {} ON 0, NonEmptyCrossJoin(..) ON 1 with no rows, as NON EMPTY does
        if (evaluator.getQuery() != null
                && VanishesWithFacts.hasAnAxisWithoutPositions(evaluator.getQuery())) {
            return TupleCollections.emptyList(
                    getType().getArity());
        }
        CatalogReader schemaReader = evaluator.getCatalogReader();

        // Evaluate the arguments in non empty mode, but remove from
        // the slicer any members that will be overridden by args to
        // the NonEmptyCrossjoin function. For example, in
        //
        //   SELECT NonEmptyCrossJoin(
        //       [Store].[USA].Children,
        //       [Product].[Beer].Children)
        //    FROM [Sales]
        //    WHERE [Store].[Mexico]
        //
        // we want all beers, not just those sold in Mexico.
        final int savepoint = evaluator.savepoint();
        final TupleListCalc listCalc1 = getChildCalc(0, TupleListCalc.class);
        final TupleListCalc listCalc2 = getChildCalc(1, TupleListCalc.class);
        try {
            evaluator.setNonEmpty(true);
            for (Member member
                : evaluator.getSlicerMembers())
            {
                // a hierarchy without an All member has none to set; its members come with every tuple anyway, and the
                // native read leaves it out, so the slicer member stays
                if (getType().getElementType().usesHierarchy(
                        member.getHierarchy(), true)
                    && member.getHierarchy().getAllMember() != null)
                {
                    evaluator.setContext(
                        member.getHierarchy().getAllMember());
                } else if (member.isCalculated() && (member.getHierarchy().hasAll() || !member.isMeasure())
                        && !(member instanceof CompoundSlicerMember)) {
                    // the function leaves a calculated slicer member out, as the check of the facts below does
                    // (Analysis Services): read under it, [Store].[USA].Children kept the one state with facts in the
                    // warehouse [C] AS Aggregate({...}) names, the check then found facts in all three. A hierarchy
                    // without All takes its hidden one, as the check takes every root there: a time hierarchy kept [C]
                    // AS Aggregate({the last month}), and the native reads of the arguments lost the pairs with facts
                    // in other months only. A calculated measure stays: the measures have no All, and the native reads
                    // need the measure
                    evaluator.setContext(member.getHierarchy().getAllMember());
                }
            }

            NativeEvaluator nativeEvaluator =
                schemaReader.getNativeSetEvaluator(
                    call.getFunDef(), call.getArgs(), evaluator, this);
            if (nativeEvaluator != null) {
                if (!nativeEvaluator.complete()) {
                    // checked in the context the interpreter checks in: non-empty, the slicer opened
                    TupleList checked = CrossJoinFunDef.nativeList(
                            nativeEvaluator, evaluator, call, ctag);
                    if (checked != null) {
                        return checked;
                    }
                } else {
                    // the native read keeps the context it was offered in; a declined read leaves this one for the
                    // interpreter below
                    Object answer = nativeEvaluator.execute(ResultStyle.LIST);
                    if (answer != null) {
                        evaluator.restore(savepoint);
                        return TupleCollections.materialize(
                                (TupleIterable) answer, false);
                    }
                }
            }

            // a set read non-empty keeps the members with facts in the context; where the crossing sets a hierarchy
            // the context fixes (the default year of a time without All), those are not the members with facts beside
            // the other set: Filter(Store Country.Members, NOT (Count < 0)) read under 1997 kept the one country with
            // facts in 1997 and lost the two beside 1998.Q4. There the sets are read as the sets they are
            final boolean nonEmptyArgs = !fixesAHierarchyOfTheCrossing(evaluator);
            evaluator.setNonEmpty(nonEmptyArgs);
            final TupleList list1 = listCalc1.evaluate(evaluator);
            if (list1.isEmpty()) {
                evaluator.restore(savepoint);
                return list1;
            }
            final TupleList list2 = listCalc2.evaluate(evaluator);
            evaluator.setNonEmpty(true);
            TupleList result = CrossJoinFunDef.mutableCrossJoin(list1, list2);

            // remove any remaining empty crossings from the result
            result = CrossJoinFunDef.nonEmptyList(evaluator, result, call, ctag);
            return distinct(result);
        } finally {
            evaluator.restore(savepoint);
        }
    }

    @Override
    public boolean dependsOn(Hierarchy hierarchy) {
        final TupleListCalc listCalc1 = getChildCalc(0, TupleListCalc.class);
        final TupleListCalc listCalc2 = getChildCalc(1, TupleListCalc.class);
        if (super.dependsOn(hierarchy)) {
            return true;
        }
        // Member calculations generate members, which mask the actual
        // expression from the inherited context.
        if (listCalc1.getType().usesHierarchy(hierarchy, true)) {
            return false;
        }
        if (listCalc2.getType().usesHierarchy(hierarchy, true)) {
            return false;
        }
        // The implicit value expression, executed to figure out
        // whether a given tuple is empty, depends upon all dimensions.
        return true;
    }

}
