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
package org.eclipse.daanse.olap.function.def.crossjoin;

import java.util.Arrays;
import java.util.HashMap;
import org.eclipse.daanse.olap.api.calc.compiler.CompileRequest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.daanse.olap.api.result.NotLoaded;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.calc.compiler.ExpressionCompiler;
import org.eclipse.daanse.olap.api.calc.tuple.TupleCursor;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIterable;
import org.eclipse.daanse.olap.api.calc.tuple.TupleIteratorCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.TupleCollections;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.evaluator.CompoundSlicerMember;
import org.eclipse.daanse.olap.exceptions.ResultStyleException;
import org.eclipse.daanse.olap.fun.CallChecks;
import org.eclipse.daanse.olap.fun.MemberExtractingVisitor;
import org.eclipse.daanse.olap.fun.TupleExistence;
import org.eclipse.daanse.olap.fun.VanishesWithFacts;
import org.eclipse.daanse.olap.function.core.AbstractFunctionDefinition;
import org.eclipse.daanse.olap.function.def.set.SetFunDef;
import org.eclipse.daanse.olap.function.def.set.SetListCalc;
import org.eclipse.daanse.olap.util.CancellationChecker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CrossJoinFunDef extends AbstractFunctionDefinition {
    private static final Logger LOGGER = LoggerFactory.getLogger(CrossJoinFunDef.class);

    private static int counterTag = 0;

    // used to tell the difference between crossjoin expressions.
    private final int ctag = CrossJoinFunDef.counterTag++;

    public CrossJoinFunDef(FunctionMetaData functionMetaData) {
        super(functionMetaData);
    }

    @Override
    public Type getResultType(Validator validator, Expression[] args) {
        // CROSSJOIN(<Set1>,<Set2>) has type [Hie1] x [Hie2].
        List<MemberType> list = new ArrayList<>();
        for (Expression arg : args) {
            final Type type = arg.getType();
            if (type instanceof SetType) {
                CrossJoinFunDef.addTypes(type, list);
            } else if (getFunctionMetaData().operationAtom().name().equals("*")) {
                // The "*" form of CrossJoin is lenient: args can be either
                // members/tuples or sets.
                CrossJoinFunDef.addTypes(type, list);
            } else if (getFunctionMetaData().operationAtom().name().equals("()")) {
                // The "()" form of CrossJoin is lenient: args can be either
                // members/tuples or sets.
                CrossJoinFunDef.addTypes(type, list);
            } else {
                throw Util.newInternal("arg to crossjoin must be a set");
            }
        }
        final MemberType[] types = list.toArray(MemberType[]::new);
        TupleType.checkHierarchies(types);
        final TupleType tupleType = new TupleType(types);
        return new SetType(tupleType);
    }

    /**
     * Adds a type to a list of types. If type is a {@link TupleType}, does so
     * recursively.
     *
     * @param type Type to add to list
     * @param list List of types to add to
     */
    private static void addTypes(final Type type, List<MemberType> list) {
        if (type instanceof SetType setType) {
            CrossJoinFunDef.addTypes(setType.getElementType(), list);
        } else if (type instanceof TupleType tupleType) {
            for (Type elementType : tupleType.elementTypes()) {
                CrossJoinFunDef.addTypes(elementType, list);
            }
        } else if (type instanceof MemberType memberType) {
            list.add(memberType);
        } else {
            throw Util.newInternal("Unexpected type: " + type);
        }
    }

    @Override
    public Calc compileCall(final ResolvedFunCall call, ExpressionCompiler compiler) {
        // a pair of two hierarchies of one dimension exists only where a row carries both (auto-exists)
        return TupleExistence.standingTogether(compileCallStyled(call, compiler), call.getType());
    }

    private Calc compileCallStyled(final ResolvedFunCall call, ExpressionCompiler compiler) {
        // What is the desired return type?
        for (ResultStyle r : compiler.getAcceptableResultStyles()) {
            switch (r) {
            case ITERABLE, ANY:
                // Consumer wants ITERABLE or ANY
                return compileCallIterable(call, compiler);
            case LIST:
                // Consumer wants (immutable) LIST
                return compileCallImmutableList(call, compiler);
            case MUTABLE_LIST:
                // Consumer MUTABLE_LIST
                return compileCallMutableList(call, compiler);
            }
        }
        throw ResultStyleException.generate(ResultStyle.ITERABLE_LIST_MUTABLELIST_ANY,
                compiler.getAcceptableResultStyles());
    }

    ///////////////////////////////////////////////////////////////////////////
    ///////////////////////////////////////////////////////////////////////////
    // Iterable
    ///////////////////////////////////////////////////////////////////////////
    ///////////////////////////////////////////////////////////////////////////

    protected TupleIteratorCalc compileCallIterable(final ResolvedFunCall call, ExpressionCompiler compiler) {
        final Expression[] args = call.getArgs();
        Calc[] calcs = new Calc[args.length];
        for (int i = 0; i < args.length; i++) {
            calcs[i] = toIter(compiler, args[i]);
        }
        return compileCallIterableArray(call, compiler, calcs);
    }

    protected TupleIteratorCalc compileCallIterableArray(final ResolvedFunCall call, ExpressionCompiler compiler,
            Calc[] calcs) {
        TupleIteratorCalc tupleIteratorCalc = compileCallIterableLeaf(call, calcs[0], calcs[1]);

        if (calcs.length == 2) {
            return tupleIteratorCalc;
        } else {
            Calc[] nextClasls = new Calc[calcs.length - 1];
            nextClasls[0] = tupleIteratorCalc;
            for (int i = 1; i < calcs.length - 1; i++) {
                nextClasls[i] = calcs[i + 1];
            }
            return compileCallIterableArray(call, compiler, nextClasls);
        }
    }

    protected TupleIteratorCalc compileCallIterableLeaf(final ResolvedFunCall call, final Calc calc1,
            final Calc calc2) {
        Calc[] calcs = new Calc[] { calc1, calc2 };
        // The Calcs, 1 and 2, can be of type: Member or Member[] and
        // of ResultStyle: ITERABLE, LIST or MUTABLE_LIST, but
        // LIST and MUTABLE_LIST are treated the same; so
        // there are 16 possible combinations - sweet.

        // Check returned calc ResultStyles
        CallChecks.checkIterListResultStyles(calc1);
        CallChecks.checkIterListResultStyles(calc2);

        return new CrossJoinIterCalc(call, calcs, ctag);
    }

    private Calc toIter(ExpressionCompiler compiler, final Expression exp) {
        // Want iterable, immutable list or mutable list in that order
        // It is assumed that an immutable list is easier to get than
        // a mutable list.
        final Type type = exp.getType();
        if (type instanceof SetType) {
            // this can return an TupleIteratorCalc or TupleListCalc
            return compiler.compile(exp, CompileRequest.as(null, ResultStyle.ITERABLE_LIST_MUTABLELIST));
        } else {
            // the validator wraps a member or tuple argument in {} before it gets here (no query
            // reached this branch); should one arrive, it is that set
            return compiler.compile(SetFunDef.wrapAsSet(exp),
                    CompileRequest.as(null, ResultStyle.ITERABLE_LIST_MUTABLELIST));
        }
    }

    ///////////////////////////////////////////////////////////////////////////
    // Immutable List
    ///////////////////////////////////////////////////////////////////////////

    protected TupleListCalc compileCallImmutableList(final ResolvedFunCall call, ExpressionCompiler compiler) {
        final Expression[] args = call.getArgs();
        Calc[] calcs = new Calc[args.length];
        for (int i = 0; i < args.length; i++) {
            calcs[i] = toList(compiler, args[i]);
        }
        return compileCallImmutableListArray(call, compiler, calcs);
    }

    protected TupleListCalc compileCallImmutableListArray(final ResolvedFunCall call, ExpressionCompiler compiler,
            Calc[] calcs) {
        TupleListCalc tupleListCalc = compileCallImmutableListLeaf(call, calcs[0], calcs[1]);

        if (calcs.length == 2) {
            return tupleListCalc;
        } else {
            Calc[] nextClasls = new Calc[calcs.length - 1];
            nextClasls[0] = tupleListCalc;
            for (int i = 1; i < calcs.length - 1; i++) {
                nextClasls[i] = calcs[i + 1];
            }
            return compileCallImmutableListArray(call, compiler, nextClasls);
        }
    }

    protected TupleListCalc compileCallImmutableListLeaf(final ResolvedFunCall call, final Calc calc1,
            final Calc calc2) {
        Calc[] calcs = new Calc[] { calc1, calc2 };
        // The Calcs, 1 and 2, can be of type: Member or Member[] and
        // of ResultStyle: LIST or MUTABLE_LIST.
        // Since we want an immutable list as the result, it does not
        // matter whether the Calc list are of type
        // LIST and MUTABLE_LIST - they are treated the same; so
        // there are 4 possible combinations - even sweeter.

        // Check returned calc ResultStyles
        CallChecks.checkListResultStyles(calc1);
        CallChecks.checkListResultStyles(calc2);

        return new ImmutableListCalc(call, calcs, ctag);
    }

    /**
     * Compiles an expression to list (or mutable list) format. Never returns null.
     *
     * @param compiler Compiler
     * @param exp      Expression
     * @return Compiled expression that yields a list or mutable list
     */
    private TupleListCalc toList(ExpressionCompiler compiler, final Expression exp) {
        // Want immutable list or mutable list in that order
        // It is assumed that an immutable list is easier to get than
        // a mutable list.
        final Type type = exp.getType();
        if (type instanceof SetType) {
            final Calc calc = compiler.compile(exp, CompileRequest.as(null, ResultStyle.LIST_MUTABLELIST));
            if (calc == null) {
                return compiler.compileList(exp);
            }
            return (TupleListCalc) calc;
        } else {
            return new SetListCalc(new SetType(type), new Expression[] { exp }, compiler,
                    ResultStyle.LIST_MUTABLELIST);
        }
    }

    protected TupleListCalc compileCallMutableList(final ResolvedFunCall call, ExpressionCompiler compiler) {
        final Expression[] args = call.getArgs();
        Calc[] calcs = new Calc[args.length];
        for (int i = 0; i < args.length; i++) {
            calcs[i] = toList(compiler, args[i]);
        }
        return compileCallMutableListArray(call, compiler, calcs);
    }

    protected TupleListCalc compileCallMutableListArray(final ResolvedFunCall call, ExpressionCompiler compiler,
            Calc[] calcs) {
        TupleListCalc tupleListCalc = compileCallMutableListLeaf(call, calcs[0], calcs[1]);

        if (calcs.length == 2) {
            return tupleListCalc;
        } else {
            Calc[] nextClasls = new Calc[calcs.length - 1];
            nextClasls[0] = tupleListCalc;
            for (int i = 1; i < calcs.length - 1; i++) {
                nextClasls[i] = calcs[i + 1];
            }
            return compileCallMutableListArray(call, compiler, nextClasls);
        }
    }

    protected TupleListCalc compileCallMutableListLeaf(final ResolvedFunCall call, final Calc calc1, final Calc calc2) {
        Calc[] calcs = new Calc[] { calc1, calc2 };
        // The Calcs, 1 and 2, can be of type: Member or Member[] and
        // of ResultStyle: LIST or MUTABLE_LIST.
        // Since we want an mutable list as the result, it does not
        // matter whether the Calc list are of type
        // LIST and MUTABLE_LIST - they are treated the same,
        // regardless of type, one must materialize the result list; so
        // there are 4 possible combinations - even sweeter.

        // Check returned calc ResultStyles
        CallChecks.checkListResultStyles(calc1);
        CallChecks.checkListResultStyles(calc2);

        return new MutableListCalc(call, calcs, ctag);
    }

    public static TupleList nonEmptyOptimizeList(Evaluator evaluator, TupleList list, ResolvedFunCall call, int ctag) {
        int opSize = evaluator.getCatalogReader().getContext()
                .getConfig().crossJoinOptimizerSize();
        if (list.isEmpty()) {
            return list;
        }

        int size = list.size();

        if (size > opSize && evaluator.isNonEmpty() && measuresVanishWithFacts(evaluator, ctag)) {
            // instead of overflow exception try to further
            // optimize nonempty(crossjoin(a,b)) ==
            // nonempty(crossjoin(nonempty(a),nonempty(b))
            final int missCount = evaluator.getMissCount();

            list = nonEmptyList(evaluator, list, call, ctag);
            size = list.size();
            // list may be empty after nonEmpty optimization
            if (size == 0) {
                return TupleCollections.emptyList(list.getArity());
            }
            final int missCount2 = evaluator.getMissCount();
            final int puntMissCountListSize = 1000;
            if (missCount2 > missCount && size > puntMissCountListSize) {
                // We've hit some cells which are not in the cache. They
                // registered as non-empty, but we won't really know until
                // we've populated the cache. The cartesian product is still
                // huge, so let's quit now, and try again after the cache
                // has been loaded.
                // Return an empty list short circuits higher level
                // evaluation poping one all the way to the top.
                return TupleCollections.emptyList(list.getArity());
            }
        }
        return list;
    }

    public static TupleList mutableCrossJoin(TupleList list1, TupleList list2) {
        return TupleCollections.mutableCrossJoin(list1, list2);
    }

    public static TupleList mutableCrossJoin(List<TupleList> lists) {
        return TupleCollections.mutableCrossJoin(lists);
    }

    /**
     * This is the entry point to the crossjoin non-empty optimizer code.
     *
     *
     * What one wants to determine is for each individual Member of the input
     * parameter list, a 'List-Member', whether across a slice there is any data.
     *
     *
     * But what data?
     *
     *
     * For Members other than those in the list, the 'non-List-Members', one wants
     * to consider all data across the scope of these other Members. For instance,
     * if Time is not a List-Member, then one wants to consider data across All
     * Time. Or, if Customer is not a List-Member, then look at data across All
     * Customers. The theory here, is if there is no data for a particular Member of
     * the list where all other Members not part of the list are span their complete
     * hierarchy, then there is certainly no data for Members of that Hierarchy at a
     * more specific Level (more on this below).
     *
     *
     * When a Member that is a non-List-Member is part of a Hierarchy that has an
     * All Member (hasAll="true"), then its very easy to make sure that the All
     * Member is used during the optimization. If a non-List-Member is part of a
     * Hierarchy that does not have an All Member, then one must, in fact, iterate
     * over all top-level Members of the Hierarchy!!! - otherwise a List-Member
     * might be excluded because the optimization code was not looking everywhere.
     *
     *
     * Concerning default Members for those Hierarchies for the non-List-Members,
     * ignore them. What is wanted is either the All Member or one must iterate
     * across all top-level Members, what happens to be the default Member of the
     * Hierarchy is of no relevant.
     *
     *
     * The Measures Hierarchy has special considerations. First, there is no All
     * Measure. But, certainly one need only involve Measures that are actually in
     * the query... yes and no. For Calculated Measures one must also get all of the
     * non-Calculated Measures that make up each Calculated Measure. Thus, one ends
     * up iterating across all Calculated and non-Calculated Measures that are
     * explicitly mentioned in the query as well as all Calculated and
     * non-Calculated Measures that are used to define the Calculated Measures in
     * the query. Why all of these? because this represents the total scope of
     * possible Measures that might yield a non-null value for the List-Members and
     * that is what we what to find. It might be a super set, but thats ok; we just
     * do not want to miss anything.
     *
     *
     * For other Members, the default Member is used, but for Measures one should
     * look for that data for all Measures associated with the query, not just one
     * Measure. For a dense dataset this may not be a problem or even apparent, but
     * for a sparse dataset, the first Measure may, in fact, have not data but other
     * Measures associated with the query might. Hence, the solution here is to
     * identify all Measures associated with the query and then for each Member of
     * the list, determine if there is any data iterating across all Measures until
     * non-null data is found or the end of the Measures is reached.
     *
     *
     * This is a non-optimistic implementation. This means that an element of the
     * input parameter List is only not included in the returned result List if for
     * no combination of Measures, non-All Members (for Hierarchies that have no All
     * Members) and evaluator default Members did the element evaluate to non-null.
     *
     * @param evaluator Evaluator
     * @param list      List of members or tuples
     * @param call      Calling ResolvedFunCall used to determine what Measures to
     *                  use
     * @return List of elements from the input parameter list that have evaluated to
     *         non-null.
     */
    /**
     * The tuples a native evaluator gives, checked against the cells when it said they are more than asked for: the
     * same per-tuple check the interpreter makes, over the short native list instead of the whole crossing.
     */
    public static TupleList nativeList(NativeEvaluator nativeEvaluator,
            Evaluator evaluator, ResolvedFunCall call, int ctag) {
        Object answer = nativeEvaluator.execute(ResultStyle.LIST);
        if (answer == null) {
            // the source declined the read when it built it: the caller evaluates the crossing itself
            return null;
        }
        TupleList list = TupleCollections.materialize(
                (TupleIterable) answer, false);
        return nativeEvaluator.complete() ? list : nonEmptyList(evaluator, list, call, ctag);
    }

    /**
     * Whether the facts can stand in for the cells under the axis's NON EMPTY: the check below reads the facts of the
     * stored measures, NON EMPTY reads the cells, and the two agree only when every measure of the query is empty
     * without facts. A constant measure has a value where there are none, and SSAS keeps those tuples (WITH MEMBER F AS
     * 1 ... NON EMPTY CrossJoin(Categories, {2004}) keeps all four); then the cross join goes on whole and the cells
     * decide. NonEmptyCrossJoin is another matter: the check is what that function means.
     */
    private static boolean measuresVanishWithFacts(Evaluator evaluator, int ctag) {
        final String key = "VANISHES_WITH_FACTS-" + ctag;
        Boolean vanishes = (Boolean) evaluator.getQuery().getEvalCache(key);
        if (vanishes == null) {
            vanishes = VanishesWithFacts.ofCells(evaluator.getQuery(), evaluator.getMembers()[0]);
            evaluator.getQuery().putEvalCache(key, vanishes);
        }
        return vanishes;
    }

    public static TupleList nonEmptyList(Evaluator evaluator, TupleList list, ResolvedFunCall call, int ctag) {
        if (list.isEmpty()) {
            return list;
        }

        TupleList result = TupleCollections.createList(list.getArity(), (list.size() + 2) >> 1);

        // Get all of the Measures
        final Query query = evaluator.getQuery();

        final String measureSetKey = "MEASURE_SET-" + ctag;
        Set<Member> measureSet = Util.cast((Set) query.getEvalCache(measureSetKey));

        final String memberSetKey = "MEMBER_SET-" + ctag;
        Set<Member> memberSet = Util.cast((Set) query.getEvalCache(memberSetKey));
        final String navigatedKey = "NAVIGATED_WITHOUT_ALL-" + ctag;
        Set<Hierarchy> navigatedWithoutAll = Util.cast((Set) query.getEvalCache(navigatedKey));
        // If not in query cache, then create and place into cache.
        // This information is used for each iteration so it makes
        // sense to create and cache it.
        if (measureSet == null || memberSet == null || navigatedWithoutAll == null) {
            measureSet = new HashSet<>();
            memberSet = new HashSet<>();
            navigatedWithoutAll = new HashSet<>();
            // the measures of the cells decide, as on the native side (VanishesWithFacts.ofCells); a formula the query
            // defines but shows nowhere does not take the place of the cells' measure (WITH MEMBER F1 AS [Warehouse
            // Cost] beside a crossing over weeks and store sizes read Warehouse Cost and dropped tuples with sales).
            // A query that shows no measure is checked at the context's measure.
            Set<Member> cellMeasures = VanishesWithFacts.cellMeasures(query);
            Set<Member> queryMeasureSet = cellMeasures != null ? cellMeasures : query.getMeasuresMembers();
            MeasureVisitor measureVisitor = new MeasureVisitor(measureSet, call);

            // MemberExtractingVisitor will collect the dimension members
            // referenced within the measures in the query.
            // One or more measures may conflict with the members in the tuple,
            // overriding the context of the tuple member when determining
            // non-emptiness.
            MemberExtractingVisitor memVisitor = new MemberExtractingVisitor(memberSet, call, false,
                    navigatedWithoutAll);

            // only a measure a cell shows overrides the tuple's members: one the query names but shows nowhere
            // (a formula used by no axis) has no cell to be read in, and its members ([Time].[Weekly] day 33.7)
            // dropped every quarter but the one holding that day
            // the hierarchies each measure of the cells fixes: a member other than All narrows the check, so it
            // redirects only where every one of them reads it -- Max([USA].[WA].Children, ...) beside Sales Count moved
            // the check of Sales Count to WA and dropped the store sizes with sales elsewhere. An All member (a
            // navigated hierarchy, PrevMember of the year) only widens it and stays for all.
            List<Set<Hierarchy>> fixedByEach = new ArrayList<>();
            for (Member m : queryMeasureSet) {
                if (m.isCalculated()) {
                    Expression exp = m.getExpression();
                    exp.accept(measureVisitor);
                    if (cellMeasures == null || cellMeasures.contains(m)) {
                        // only the parts that decide whether the cell is empty: the denominator of
                        // [Unit Sales] / ([Unit Sales], [Store].[All Stores]) fixes a store the row's emptiness
                        // does not depend on
                        Set<Member> fixed = new HashSet<>();
                        MemberExtractingVisitor own = new MemberExtractingVisitor(fixed, call, false);
                        for (Expression part : VanishesWithFacts.decidingParts(m)) {
                            part.accept(memVisitor);
                            part.accept(own);
                        }
                        Set<Hierarchy> hierarchies = new HashSet<>();
                        fixed.forEach(member -> hierarchies.add(member.getHierarchy()));
                        fixedByEach.add(hierarchies);
                    }
                } else {
                    measureSet.add(m);
                    fixedByEach.add(Set.of());
                }
            }
            if (cellMeasures != null) {
                memberSet.removeIf(member -> !member.isAll() && fixedByEach.stream()
                        .anyMatch(hierarchies -> !hierarchies.contains(member.getHierarchy())));
            }
            Formula[] formula = query.getFormulas();
            if (formula != null) {
                for (Formula f : formula) {
                    if (Util.containsValidMeasure(f.getExpression())) {
                        // short circuit if VM is present.
                        return list;
                    }
                    if (cellMeasures == null) {
                        // with the cells' measures known, their formulas were walked above
                        f.accept(measureVisitor);
                    }
                }
            }
            query.putEvalCache(measureSetKey, measureSet);
            query.putEvalCache(memberSetKey, memberSet);
            query.putEvalCache(navigatedKey, navigatedWithoutAll);
        }

        // the members the check puts in place depend on the hierarchies the list holds: a crossjoin checks each of its
        // arguments on its own (nonEmptyOptimizeList), and the pay types of HR were checked with the context made for
        // the quarters -- Time, the first argument, left at its default year instead of read over all years
        StringBuilder listHierarchies = new StringBuilder();
        for (Member member : list.get(0)) {
            listHierarchies.append('|').append(member.getHierarchy().getUniqueName());
        }
        final String allMemberListKey = "ALL_MEMBER_LIST-" + ctag + listHierarchies;
        List<Member> allMemberList = Util.cast((List) query.getEvalCache(allMemberListKey));

        final String nonAllMembersKey = "NON_ALL_MEMBERS-" + ctag + listHierarchies;
        Member[][] nonAllMembers = (Member[][]) query.getEvalCache(nonAllMembersKey);
        if (nonAllMembers == null) {
            //
            // Get all of the All Members and those Hierarchies that
            // do not have All Members.
            //
            Member[] evalMembers = evaluator.getMembers().clone();

            List<Member> listMembers = list.get(0);

            // Remove listMembers from evalMembers and independentSlicerMembers
            for (Member lm : listMembers) {
                Hierarchy h = lm.getHierarchy();
                for (int i = 0; i < evalMembers.length; i++) {
                    Member em = evalMembers[i];
                    if ((em != null) && h.equals(em.getHierarchy())) {
                        evalMembers[i] = null;
                    }
                }
            }

            Map<Hierarchy, Set<Member>> mapOfSlicerMembers = evaluator.getSlicerMembersByHierarchy();
            //if (evaluator instanceof RolapEvaluator rev) {
            //    mapOfSlicerMembers = evaluator.getSlicerMembersByHierarchy();
            //}

            // Now we have the non-List-Members, but some of them may not be
            // All Members (default Member need not be the All Member) and
            // for some Hierarchies there may not be an All Member.
            // So we create an array of Objects some elements of which are
            // All Members and others elements will be an array of all top-level
            // Members when there is not an All Member.
            CatalogReader schemaReader = evaluator.getCatalogReader();
            allMemberList = new ArrayList<>();
            List<Member[]> nonAllMemberList = new ArrayList<>();

            Member em;
            boolean isSlicerMember;
            for (Member evalMember : evalMembers) {
                em = evalMember;
                if (em == null) {
                    // Above we might have removed some by setting them
                    // to null. These are the CrossJoin axes.
                    continue;
                }
                if (em.isMeasure()) {
                    continue;
                }

                isSlicerMember = false;
                if (mapOfSlicerMembers != null) {
                    Set<Member> members = mapOfSlicerMembers.get(em.getHierarchy());
                    if (members != null) {
                        // The one member that stands for a slicer holding a set belongs to the slicer
                        // as much as a plain one does, although it is none of the members it covers.
                        isSlicerMember = members.contains(em)
                                || em instanceof CompoundSlicerMember;
                    }
                }

                //
                // Which context members are replaced by the "All" member:
                //
                // on slicer? | calculated? | replace with All?
                // -----------------------------------------------
                // Y | Y | Y always
                // Y | N | N
                // N | Y | N
                // N | N | N -- the cell's context stands; in a hierarchy without All: Y, its roots
                // -----------------------------------------------
                //
                // The last row is not replaced by All: a NonEmptyCrossJoin in a cell under a member of an axis would
                // then count the pairs of every member. Analysis Services reads the cell's context -- a count of a
                // NonEmptyCrossJoin on the calendar years gives each year its own count -- and so does a native read,
                // so the two ways of one query agree. A hierarchy without All keeps its roots: its context member is
                // mostly the default the query never chose, and without attribute relationships (auto-exists) a
                // crossjoin member of the same dimension cannot overwrite it as Analysis Services would -- Country DE
                // stayed under a crossjoin over the regions and lost the French one.
                if (!(isSlicerMember && em.isCalculated())
                        && (isSlicerMember || em.isCalculated() || em.getHierarchy().hasAll())) {
                    // If the slicer contains multiple members from this one's
                    // hierarchy, add them to nonAllMemberList
                    if (isSlicerMember) {
                        Set<Member> hierarchySlicerMembers = mapOfSlicerMembers.get(em.getHierarchy());
                        if (hierarchySlicerMembers.size() > 1) {
                            nonAllMemberList.add(hierarchySlicerMembers.toArray(Member[]::new));
                        }
                    }
                    continue;
                }

                // If the member is not the All member;
                // or if it is a slicer member,
                // replace with the "all" member.
                if (isSlicerMember || !em.isAll()) {
                    Hierarchy h = em.getHierarchy();
                    final List<Member> rootMemberList = schemaReader.getHierarchyRootMembers(h);
                    if (h.hasAll()) {
                        // The Hierarchy has an All member
                        boolean found = false;
                        for (Member m : rootMemberList) {
                            if (m.isAll()) {
                                allMemberList.add(m);
                                found = true;
                                break;
                            }
                        }
                        if (!found) {
                            CrossJoinFunDef.LOGGER.warn("CrossJoinFunDef.nonEmptyListNEW: ERROR");
                        }
                    } else {
                        // The Hierarchy does NOT have an All member
                        Member[] rootMembers = rootMemberList.toArray(Member[]::new);
                        nonAllMemberList.add(rootMembers);
                    }
                }
            }
            nonAllMembers = nonAllMemberList.toArray(Member[][]::new);

            query.putEvalCache(allMemberListKey, allMemberList);
            query.putEvalCache(nonAllMembersKey, nonAllMembers);
        }

        //
        // Determine if there is any data.
        //
        // Put all of the All Members into Evaluator
        final int savepoint = evaluator.savepoint();
        try {
            evaluator.setContext(allMemberList);
            // Iterate over elements of the input list. If for any
            // combination of
            // Measure and non-All Members evaluation is non-null, then
            // add it to the result List.
            final TupleCursor cursor = list.tupleCursor();
            int currentIteration = 0;
            Execution execution = CancellationChecker.executionOf(evaluator);
            // a calculated measure that fixes one member of a hierarchy is read there: the check goes to that member,
            // as the cell will (Analysis Services decides by the cell); where the measures name several members of one
            // hierarchy, the check stays at its All member. No calc is evaluated here -- doing so cost 400 times the
            // work.
            final Map<Hierarchy, Member> redirect = new HashMap<>();
            for (Member member : memberSet) {
                redirect.merge(member.getHierarchy(), member,
                        (one, other) -> one.equals(other) ? one : one.getHierarchy().getAllMember());
            }
            // a measure that navigates a hierarchy without an All member (PeriodsToDate over a Time without one)
            // is checked over the hierarchy's top-level members, as one with an All member is checked at All above
            Member[][] checked = nonAllMembers;
            if (!navigatedWithoutAll.isEmpty()) {
                List<Member[]> widened = new ArrayList<>(Arrays.asList(nonAllMembers));
                for (Hierarchy hierarchy : navigatedWithoutAll) {
                    widened.add(evaluator.getCatalogReader().getHierarchyRootMembers(hierarchy)
                            .toArray(Member[]::new));
                }
                checked = widened.toArray(Member[][]::new);
            }
            // arrays, not the set and the map: walked for every tuple
            final Member[] redirected = redirect.values().toArray(Member[]::new);
            final Member[] measures = measureSet.toArray(Member[]::new);
            final int arity = list.getArity();
            while (cursor.forward()) {
                cursor.setContext(evaluator);
                // NonEmptyCrossJoin too: Analysis Services checks the tuple's own facts there, but clients send
                // NONEMPTYCROSSJOIN with measures that redirect to All and rely on the redirect
                for (Member member : redirected) {
                    evaluator.setContext(member);
                }
                // Check if the MDX query was canceled.
                // Throws an exception in case of timeout is exceeded
                // see MONDRIAN-2425
                CancellationChecker.checkCancelOrTimeout(currentIteration++, execution);
                if (tupleContainsCalcs(cursor, arity)
                        || CrossJoinFunDef.checkData(checked, checked.length - 1, measures, evaluator) != NOTHING) {
                    result.addCurrent(cursor);
                }
            }
            return result;
        } finally {
            evaluator.restore(savepoint);
        }
    }

    private static boolean tupleContainsCalcs(TupleCursor cursor, int arity) {
        // a loop over the members in place, not a stream and no list: asked for every tuple of a NON EMPTY crossjoin
        //
        for (int i = 0; i < arity; i++) {
            if (cursor.member(i).isCalculated()) {
                return true;
            }
        }
        return false;
    }

    /** What {@link #checkData} saw: nothing, only cells not loaded yet, or a value. */
    private static final int NOTHING = 0, NOT_LOADED = 1, VALUE = 2;

    /**
     * Whether some combination of the members of {@code nonAllMembers} and the measures holds a value:
     * {@link #VALUE} as soon as one does -- the other measures and combinations are not read;
     * {@link #NOT_LOADED} when only cells that are not loaded yet were met, every one of them read so that
     * the pass books them all; {@link #NOTHING} when every cell was empty. A cell not loaded counts as found:
     * the next pass decides.
     */
    private static int checkData(Member[][] nonAllMembers, int cnt, Member[] measures, Evaluator evaluator) {
        if (cnt >= 0) {
            int seen = NOTHING;
            for (Member m : nonAllMembers[cnt]) {
                evaluator.setContext(m);
                int found = CrossJoinFunDef.checkData(nonAllMembers, cnt - 1, measures, evaluator);
                if (found == VALUE) {
                    return VALUE;
                }
                seen = Math.max(seen, found);
            }
            return seen;
        }
        if (measures.length == 0) {
            // no measures found, use standard algorithm
            return seen(evaluator.evaluateCurrent());
        }
        int seen = NOTHING;
        for (Member measure : measures) {
            evaluator.setContext(measure);
            int found = seen(evaluator.evaluateCurrent());
            if (found == VALUE) {
                return VALUE;
            }
            seen = Math.max(seen, found);
        }
        return seen;
    }

    private static int seen(Object value) {
        if (value == null || value instanceof Throwable) {
            return NOTHING;
        }
        return value instanceof NotLoaded ? NOT_LOADED : VALUE;
    }

    public int getCtag() {
        return ctag;
    }

}
