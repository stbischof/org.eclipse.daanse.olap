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
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.InfixOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.OperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.ParenthesesOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.PrefixOperationAtom;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.StoredMeasure;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Literal;
import org.eclipse.daanse.olap.api.query.component.MemberExpression;
import org.eclipse.daanse.olap.api.query.component.NamedSetExpression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryAxis;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.evaluator.ScriptedCube;

/**
 * Whether a measure's cell is empty wherever the stored measures it reads have no facts. NON EMPTY keeps a tuple whose
 * cell has a value; a shortcut that looks at the facts instead -- the SQL that joins the fact table, the check a cross
 * join runs before the cells -- gives the same tuples only for such a measure. A constant, a sum with a constant,
 * {@code CoalesceEmpty} with a constant, {@code IIf}, {@code Count} have a value without facts: Analysis Services keeps
 * every category for {@code WITH MEMBER F AS 1 SELECT {F} ON 0, NON EMPTY Categories ON 1}, also those without sales.
 *
 * <p>Decided on the formula, never on a cell: a stored measure vanishes; {@code -x} and {@code (x)} vanish with x;
 * {@code x * y} vanishes when one factor does (an empty factor empties the product), {@code x / y} when the numerator
 * does (a number over an empty denominator is infinite); {@code x + y}, {@code x - y} only when both do (an empty
 * operand beside a number counts as nought), {@code CoalesceEmpty} when all its arguments do (it is empty only where
 * all are); {@code Sum}, {@code Aggregate}, {@code Avg}, {@code Min}, {@code Max} over
 * a set vanish with their value; a tuple of fixed members vanishes with its measure. A navigation in a tuple
 * ({@code CurrentMember.PrevMember}) reads another coordinate, a literal has a value everywhere, and everything not
 * listed is taken to have a value without facts -- the safe side, which only costs the shortcut.
 *
 * <p>A shortcut may read a hierarchy whole -- a native read leaves a hierarchy the measures navigate open
 * and checks every tuple against the cells after it. A navigation along such a hierarchy moves
 * the coordinate inside what is read: the previous period's facts are among the facts of every period, so a measure
 * over the previous period has a value only where the read finds facts. Only there it counts as vanishing.
 */
public final class VanishesWithFacts {

    private VanishesWithFacts() {
    }

    /** Whether every measure vanishes with the facts; none does when there are no measures to say what cells read. */
    public static boolean all(Collection<? extends Member> measures) {
        return all(measures, Set.of());
    }

    private static boolean all(Collection<? extends Member> measures, Set<? extends Hierarchy> readWhole) {
        if (measures.isEmpty()) {
            return false;
        }
        for (Member measure : measures) {
            if (!member(measure, new HashSet<>(), readWhole)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether every measure that stands as a coordinate of the query's cells is empty without facts: the measures on the
     * axes and in the slicer, read where a set or a member goes, not from the conditions, counts and order keys inside
     * them -- a RANK measure in a Filter (Pentaho Analyzer) decides which tuples a set holds, not what a cell shows. A
     * set of measures that names none of them ({@code Measures.Members}, {@code StrToSet}) stands for every measure of
     * the cube; a query that names none reads the context's measure.
     */
    public static boolean ofCells(Query query, Member contextMeasure) {
        return ofCells(query, contextMeasure, Set.of());
    }

    /**
     * {@link #ofCells(Query, Member)} for a shortcut that reads the given hierarchies whole and checks every tuple
     * against the cells after it: a navigation along one of them stays inside the read.
     */
    public static boolean ofCells(Query query, Member contextMeasure, Set<? extends Hierarchy> readWhole) {
        Set<Member> measures = new LinkedHashSet<>();
        Dimension measuresDimension = contextMeasure.getDimension();
        boolean known = true;
        for (QueryAxis axis : query.getAxes()) {
            known &= coordinates(axis.getSet(), measures, new HashSet<>(), measuresDimension);
        }
        QueryAxis slicer = query.getSlicerAxis();
        if (slicer != null) {
            known &= coordinates(slicer.getSet(), measures, new HashSet<>(), measuresDimension);
        }
        if (!known) {
            measures.addAll(query.getCube().getMeasures());
        }
        if (measures.isEmpty()) {
            measures.add(contextMeasure);
        }
        return all(measures, readWhole);
    }

    /**
     * Whether an axis of the query is the empty set literal {@code {}}: the query then has no cells, and nothing in it
     * is non-empty. Read from the text of the axes, so that a crossing evaluated before that axis knows it too.
     */
    public static boolean hasAnAxisWithoutPositions(Query query) {
        for (QueryAxis axis : query.getAxes()) {
            if (emptySet(axis.getSet())) {
                return true;
            }
        }
        return false;
    }

    /**
     * The measures that stand as a coordinate of the query's cells -- on the axes and in the slicer, read as
     * {@link #ofCells(Query, Member)} reads them -- or {@code null} when an axis holds measures it does not name.
     */
    public static Set<Member> cellMeasures(Query query) {
        Set<Member> measures = new LinkedHashSet<>();
        Dimension measuresDimension = null;
        for (Dimension dimension : query.getCube().getDimensions()) {
            if (dimension.isMeasures()) {
                measuresDimension = dimension;
            }
        }
        if (measuresDimension == null) {
            return null;
        }
        boolean known = true;
        for (QueryAxis axis : query.getAxes()) {
            known &= coordinates(axis.getSet(), measures, new HashSet<>(), measuresDimension);
        }
        QueryAxis slicer = query.getSlicerAxis();
        if (slicer != null) {
            known &= coordinates(slicer.getSet(), measures, new HashSet<>(), measuresDimension);
        }
        return known ? measures : null;
    }

    /** Collects the measures an axis expression puts in its tuples; false when it holds measures it does not name. */
    private static boolean coordinates(Expression expression, Set<Member> measures, Set<NamedSet> seen,
            Dimension measuresDimension) {
        if (expression == null || expression instanceof Literal) {
            return true;
        }
        if (expression instanceof MemberExpression memberExpression) {
            if (memberExpression.getMember().isMeasure()) {
                measures.add(memberExpression.getMember());
            }
            return true;
        }
        if (expression instanceof NamedSetExpression namedSetExpression) {
            NamedSet namedSet = namedSetExpression.getNamedSet();
            return !seen.add(namedSet) || coordinates(namedSet.getExp(), measures, seen, measuresDimension);
        }
        boolean holdsMeasures = expression.getType() != null
                && expression.getType().usesDimension(measuresDimension, false);
        if (!(expression instanceof ResolvedFunCall call)) {
            // a hierarchy or a level as a set: Measures as a set is every measure
            return !holdsMeasures;
        }
        DataType[] types = call.getFunDef().getFunctionMetaData().parameterDataTypes();
        Expression[] args = call.getArgs();
        boolean known = true;
        boolean fromArguments = false;
        for (int i = 0; i < args.length; i++) {
            DataType type = types.length == 0 ? DataType.SET : types[Math.min(i, types.length - 1)];
            if (type == DataType.SET || type == DataType.MEMBER || type == DataType.TUPLE) {
                known &= coordinates(args[i], measures, seen, measuresDimension);
                fromArguments |= args[i].getType() != null && args[i].getType().usesDimension(measuresDimension, false);
            }
        }
        // a function that gives measures none of its set arguments holds -- Members of the measures level, StrToSet
        return known && (!holdsMeasures || fromArguments);
    }

    /**
     * The parts of a measure's formula that decide whether its cell is empty, beside the facts at the cell itself: the
     * tuples and the sets of {@code Sum}, {@code Aggregate}, {@code Avg}, {@code Min}, {@code Max} it reads, walked as
     * {@link #of(Member)} walks the formula -- the numerator of {@code x / y} only (a number over an empty denominator
     * is no empty cell), both sides of {@code x * y}, {@code x + y}, {@code x - y}, every argument of
     * {@code CoalesceEmpty}. The members fixed in them move the coordinate the cell is read at;
     * {@code [Unit Sales] / ([Unit Sales], [Store].[All Stores])} fixes none that decides, {@code ([Promotions].[X],
     * [Store Cost])} fixes [Promotions].[X]. A part it cannot read is returned whole.
     */
    public static List<Expression> decidingParts(Member measure) {
        List<Expression> parts = new ArrayList<>();
        deciding(measure, new HashSet<>(), parts);
        return parts;
    }

    private static void deciding(Member member, Set<Member> visiting, List<Expression> parts) {
        if (!member.isMeasure() || !member.isCalculated() || member.getExpression() == null || !visiting.add(member)) {
            return;
        }
        try {
            deciding(member.getExpression(), visiting, parts);
        } finally {
            visiting.remove(member);
        }
    }

    private static void deciding(Expression expression, Set<Member> visiting, List<Expression> parts) {
        if (expression == null || expression instanceof Literal) {
            return;
        }
        if (expression instanceof MemberExpression memberExpression) {
            if (memberExpression.getMember().isMeasure()) {
                deciding(memberExpression.getMember(), visiting, parts);
            } else {
                // a member of another hierarchy as a number: a cell at that member
                parts.add(expression);
            }
            return;
        }
        if (!(expression instanceof ResolvedFunCall call)) {
            parts.add(expression);
            return;
        }
        Expression[] args = call.getArgs();
        OperationAtom atom = call.getFunDef().getFunctionMetaData().operationAtom();
        String name = atom.name();
        if (atom instanceof ParenthesesOperationAtom) {
            if (args.length == 1) {
                deciding(args[0], visiting, parts);
                return;
            }
            parts.add(expression);
            for (Expression arg : args) {
                if (arg instanceof MemberExpression memberExpression && memberExpression.getMember().isMeasure()) {
                    deciding(memberExpression.getMember(), visiting, parts);
                }
            }
            return;
        }
        if (atom instanceof PrefixOperationAtom && args.length == 1 && ("-".equals(name) || "+".equals(name))) {
            deciding(args[0], visiting, parts);
            return;
        }
        if (atom instanceof InfixOperationAtom && args.length == 2) {
            switch (name) {
            case "*", "+", "-" -> {
                deciding(args[0], visiting, parts);
                deciding(args[1], visiting, parts);
            }
            case "/" -> deciding(args[0], visiting, parts);
            default -> parts.add(expression);
            }
            return;
        }
        if (atom instanceof FunctionOperationAtom && "coalesceempty".equalsIgnoreCase(name)) {
            for (Expression arg : args) {
                deciding(arg, visiting, parts);
            }
            return;
        }
        if (atom instanceof FunctionOperationAtom && args.length == 2) {
            switch (name.toLowerCase(Locale.ROOT)) {
            case "sum", "aggregate", "avg", "min", "max" -> {
                parts.add(args[0]);
                deciding(args[1], visiting, parts);
                return;
            }
            default -> {
            }
            }
        }
        parts.add(expression);
    }

    /**
     * Whether an expression is empty wherever the stored measures it reads have no facts, by the rules of
     * {@link #of(Member)}: an order a native ranking reads in SQL must be, or members without facts rank where SQL
     * does not put them.
     */
    public static boolean ofExpression(Expression expression) {
        return expression(expression, new HashSet<>(), Set.of());
    }

    /** Whether the measure's cell is empty wherever the stored measures it reads have no facts. */
    public static boolean of(Member measure) {
        return member(measure, new HashSet<>(), Set.of());
    }

    private static boolean member(Member member, Set<Member> visiting, Set<? extends Hierarchy> readWhole) {
        if (!member.isMeasure()) {
            // a member of another hierarchy as a number is a cell under the current measure, which the formula
            // does not name
            return false;
        }
        if (!member.isCalculated()) {
            // a stored measure a script assigns values to has them where it has no facts
            return !(member instanceof StoredMeasure stored
                    && stored.getCube() instanceof ScriptedCube scripted
                    && scripted.assignsValues(member));
        }
        Expression expression = member.getExpression();
        if (expression == null || !visiting.add(member)) {
            return false;
        }
        try {
            return expression(expression, visiting, readWhole);
        } finally {
            visiting.remove(member);
        }
    }

    private static boolean expression(Expression expression, Set<Member> visiting, Set<? extends Hierarchy> readWhole) {
        if (expression instanceof MemberExpression memberExpression) {
            return member(memberExpression.getMember(), visiting, readWhole);
        }
        if (!(expression instanceof ResolvedFunCall call)) {
            return false;
        }
        Expression[] args = call.getArgs();
        OperationAtom atom = call.getFunDef().getFunctionMetaData().operationAtom();
        String name = atom.name();
        if (atom instanceof ParenthesesOperationAtom) {
            return args.length == 1 ? expression(args[0], visiting, readWhole) : tuple(args, visiting, readWhole);
        }
        if (atom instanceof PrefixOperationAtom && args.length == 1 && ("-".equals(name) || "+".equals(name))) {
            return expression(args[0], visiting, readWhole);
        }
        if (atom instanceof InfixOperationAtom && args.length == 2) {
            return switch (name) {
            case "*" -> expression(args[0], visiting, readWhole) || expression(args[1], visiting, readWhole);
            case "/" -> expression(args[0], visiting, readWhole);
            case "+", "-" -> expression(args[0], visiting, readWhole) && expression(args[1], visiting, readWhole);
            default -> false;
            };
        }
        if (atom instanceof FunctionOperationAtom && "coalesceempty".equalsIgnoreCase(name) && args.length > 0) {
            // the first argument that is not empty: empty only where every argument is
            for (Expression arg : args) {
                if (!expression(arg, visiting, readWhole)) {
                    return false;
                }
            }
            return true;
        }
        if (atom instanceof FunctionOperationAtom && args.length == 2) {
            return switch (name.toLowerCase(Locale.ROOT)) {
            // over the empty set the value is empty where there are facts too: a shortcut over the facts would keep
            // tuples whose cells are empty
            case "sum", "aggregate", "avg", "min", "max" -> !emptySet(args[0]) && expression(args[1], visiting, readWhole);
            default -> false;
            };
        }
        return false;
    }

    /** Whether the expression is the empty set literal {@code {}}. */
    private static boolean emptySet(Expression expression) {
        return expression instanceof ResolvedFunCall call && call.getArgs().length == 0
                && "{}".equals(call.getFunDef().getFunctionMetaData().operationAtom().name());
    }

    /**
     * A tuple of fixed members vanishes with its measure; without one it reads the current measure, unnamed here. A
     * member found by navigation moves the coordinate, which the facts of this one do not decide -- unless the
     * shortcut reads its hierarchy whole.
     */
    private static boolean tuple(Expression[] args, Set<Member> visiting, Set<? extends Hierarchy> readWhole) {
        boolean measure = false;
        for (Expression arg : args) {
            if (!(arg instanceof MemberExpression memberExpression)) {
                if (arg.getType() instanceof MemberType memberType && memberType.getHierarchy() != null
                        && !memberType.getHierarchy().getDimension().isMeasures()
                        && readWhole.contains(memberType.getHierarchy())) {
                    continue;
                }
                return false;
            }
            Member member = memberExpression.getMember();
            if (member.isMeasure()) {
                if (!member(member, visiting, readWhole)) {
                    return false;
                }
                measure = true;
            } else if (member.isCalculated()) {
                return false;
            }
        }
        return measure;
    }
}
