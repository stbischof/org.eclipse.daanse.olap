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
package org.eclipse.daanse.olap.function.def.visualtotals;

import java.util.ArrayList;
import java.util.Set;
import java.util.Map;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;

import org.eclipse.daanse.mdx.model.api.expression.operation.BracesOperationAtom;
import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.StringCalc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.VisualTotalMember;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.query.Validator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.query.component.MemberExpressionImpl;
import org.eclipse.daanse.olap.query.component.UnresolvedFunCallImpl;

public class VisualTotalsCalc extends AbstractNestedTupleListCalc {
    private final TupleListCalc tupleListCalc;
    private final StringCalc stringCalc;

    public VisualTotalsCalc(
            ResolvedFunCall call, TupleListCalc tupleListCalc, StringCalc stringCalc)
    {
        super(call.getType(), new Calc[] {tupleListCalc, stringCalc});
        this.tupleListCalc = tupleListCalc;
        this.stringCalc = stringCalc;
    }

    /**
     * Every member that is followed by one of its descendants becomes a total over the visible descendants
     * that follow it, walked from the end of the set so that an inner total is ready when its ancestor is
     * worked out. Three rules beyond "what follows it" (SSAS, and /004):
     * <ul>
     * <li>the first member that is no descendant ends the collection; descendants after it count only towards
     * an outer total;</li>
     * <li>nothing is counted twice: a descendant that an inner total already covers is skipped, and so is a
     * descendant met a second time;</li>
     * <li>the same member more than once shows the same total at every occurrence, and another occurrence of
     * the member being totalled is skipped, not taken as the end of the collection.</li>
     * </ul>
     * A member that already is a total (an inner VisualTotals) is left as it is.
     */
    @Override
    public TupleList evaluateInternal(Evaluator evaluator) {
        final List<Member> list = tupleListCalc.evaluate(evaluator).slice(0);
        final List<Member> resultList = new ArrayList<>(list);
        final Map<Member, VisualTotalMember> totals = new HashMap<>();
        final Map<VisualTotalMember, Set<Member>> covered = new HashMap<>();
        final Map<Member, List<Integer>> occurrences = new HashMap<>();
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof VisualTotalMember)) {
                occurrences.computeIfAbsent(list.get(i), m -> new ArrayList<>()).add(i);
            }
        }
        for (int i = list.size() - 1; i >= 0; --i) {
            Member member = list.get(i);
            if (member instanceof VisualTotalMember) {
                continue;
            }
            List<Integer> at = occurrences.get(member);
            if (at.size() > 1 && !totals.containsKey(member)) {
                // a member several times: decided at its first occurrence, when every position after it is worked out
                if (i == at.get(0)) {
                    totalOfRepeated(member, at, resultList, covered, totals, evaluator);
                }
                continue;
            }
            if (totals.containsKey(member)) {
                // an earlier occurrence of a member totalled further on: the same total, set now so that
                // an ancestor worked out next sees the total and what it covers, not the plain member
                resultList.set(i, totals.get(member));
                continue;
            }
            List<Member> children = followingDescendants(member, i + 1, resultList, covered);
            if (children.isEmpty()) {
                continue;
            }
            VisualTotalMember total = createMember(member, children, evaluator);
            Set<Member> under = new HashSet<>();
            for (Member child : children) {
                under.add(child instanceof VisualTotalMember inner ? inner.getMember() : child);
                if (child instanceof VisualTotalMember inner) {
                    under.addAll(covered.getOrDefault(inner, Set.of()));
                }
            }
            covered.put(total, under);
            totals.put(member, total);
            resultList.set(i, total);
        }
        // occurrences after the one that made the total, met before it existed, show the same total
        for (int i = 0; i < resultList.size(); i++) {
            VisualTotalMember total = totals.get(resultList.get(i));
            if (total != null && !(resultList.get(i) instanceof VisualTotalMember)) {
                resultList.set(i, total);
            }
        }
        return new UnaryTupleList(resultList);
    }

    /**
     * The total of a member that stands several times in the set, as Analysis Services works it out: each
     * occurrence reaches the descendants that follow it up to the next occurrence. Are those, where there are
     * any, the same members, every occurrence is their total ({Germany, Bavaria, Germany} both Bavaria); are
     * they different, every occurrence is empty ({Germany, Bavaria, Germany, Thuringia}).
     */
    private void totalOfRepeated(Member member, List<Integer> at, List<Member> resultList,
            Map<VisualTotalMember, Set<Member>> covered, Map<Member, VisualTotalMember> totals, Evaluator evaluator) {
        List<Member> reached = null;
        Set<Member> reachedPlain = null;
        Set<Member> under = new HashSet<>();
        boolean alike = true;
        for (int k = 0; k < at.size(); k++) {
            int to = k + 1 < at.size() ? at.get(k + 1) : resultList.size();
            List<Member> segment = followingDescendants(member, at.get(k) + 1, resultList.subList(0, to), covered);
            if (segment.isEmpty()) {
                continue;
            }
            Set<Member> plain = new HashSet<>();
            for (Member child : segment) {
                Member inner = child instanceof VisualTotalMember total ? total.getMember() : child;
                plain.add(inner);
                under.add(inner);
                if (child instanceof VisualTotalMember total) {
                    under.addAll(covered.getOrDefault(total, Set.of()));
                }
            }
            if (reached == null) {
                reached = segment;
                reachedPlain = plain;
            } else if (!reachedPlain.equals(plain)) {
                alike = false;
            }
        }
        if (reached == null) {
            return;     // no descendant behind any occurrence: the member stays as it is
        }
        VisualTotalMember total = createMember(member, alike ? reached : List.of(), evaluator);
        covered.put(total, under);
        totals.put(member, total);
        for (int position : at) {
            resultList.set(position, total);
        }
    }

    private VisualTotalMember createMember(Member member, List<Member> childMemberList, Evaluator evaluator) {
        final String name = member.getName();
        final String caption;
        // a pattern that comes out NULL is no pattern: the caption stays the member's
        final String namePattern = stringCalc == null ? null : stringCalc.evaluate(evaluator);
        caption = namePattern == null ? member.getCaption() : substitute(namePattern, member.getCaption());
        final Expression exp = makeExpr(childMemberList);
        final Validator validator = evaluator.getQuery().createValidator();
        final Expression validatedExp = exp.accept(validator);
        return member.getHierarchy().createVisualTotalMember(member, name, caption, validatedExp);
    }

    /** The visible descendants of a member from a position on, each once, until the first stranger. */
    private List<Member> followingDescendants(Member member, int from, List<Member> list,
            Map<VisualTotalMember, Set<Member>> covered) {
        List<Member> childMemberList = new ArrayList<>();
        Set<Member> seen = new HashSet<>();
        for (int i = from; i < list.size(); i++) {
            Member descendant = list.get(i);
            Member plain = descendant instanceof VisualTotalMember total ? total.getMember() : descendant;
            if (plain == member) {
                continue;   // the member itself again: not the end, and nothing to count
            }
            if (!plain.isChildOrEqualTo(member)) {
                break;
            }
            if (!seen.add(plain)) {
                continue;   // met before, or inside a total met before
            }
            childMemberList.add(descendant);
            if (descendant instanceof VisualTotalMember total) {
                seen.addAll(covered.getOrDefault(total, Set.of()));
            }
        }
        return childMemberList;
    }

    private Expression makeExpr(final List<?> childMemberList) {
        Expression[] memberExprs = new Expression[childMemberList.size()];
        for (int i = 0; i < childMemberList.size(); i++) {
            final Member childMember = (Member) childMemberList.get(i);
            memberExprs[i] = new MemberExpressionImpl(childMember);
        }
        return new UnresolvedFunCallImpl(
                 new FunctionOperationAtom( "Aggregate"),
            new Expression[] {
                new UnresolvedFunCallImpl(
                    new BracesOperationAtom(),
                    memberExprs)
            });
    }
    
    /**
     * Substitutes a name into a pattern.
     *
     * Asterisks are replaced with the name,
     * double-asterisks are replaced with a single asterisk.
     * For example,
     *
     * substitute("** Subtotal - *",
     * "Dairy")
     *
     * returns
     *
     * "* Subtotal - Dairy"
     *
     * @param namePattern Pattern
     * @param name Name to substitute into pattern
     * @return Substituted pattern
     */
    public static String substitute(String namePattern, String name) {
        final StringBuilder buf = new StringBuilder(256);
        final int namePatternLen = namePattern.length();
        int startIndex = 0;

        while (true) {
            int endIndex = namePattern.indexOf('*', startIndex);

            if (endIndex == -1) {
                // No '*' left
                // append the rest of namePattern from startIndex onwards
                buf.append(namePattern.substring(startIndex));
                break;
            }

            // endIndex now points to the '*'; check for '**'
            ++endIndex;
            if (endIndex < namePatternLen
                && namePattern.charAt(endIndex) == '*')
            {
                // Found '**', replace with '*'
                 // Include first '*'.
                buf.append(namePattern.substring(startIndex, endIndex));
                // Skip over 2nd '*'
                ++endIndex;
            } else {
                // Found single '*' - substitute (omitting the '*')
                // Exclude '*'
                buf.append(namePattern.substring(startIndex, endIndex - 1));
                buf.append(name);
            }

            startIndex = endIndex;
        }

        return buf.toString();
    }

}