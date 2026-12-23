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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.fun;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.Set;

import org.eclipse.daanse.mdx.model.api.expression.operation.FunctionOperationAtom;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.function.FunctionMetaData;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.ResolvedFunCall;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.ScalarType;
import org.eclipse.daanse.olap.query.component.DimensionExpressionImpl;
import org.eclipse.daanse.olap.query.component.MemberExpressionImpl;
import org.eclipse.daanse.olap.query.component.ParameterExpressionImpl;
import org.eclipse.daanse.olap.query.component.ResolvedFunCallImpl;
import org.junit.jupiter.api.Test;

/**
 * Which members the non-empty check of a crossjoin takes from the formulas of calculated members: the
 * stored non-measure members, read through calculated members except those containing the crossjoin
 * itself, the all member for the argument of a relative function and for a dimension, hierarchy or
 * level, and the value or default of a member parameter.
 */
class MemberExtractingVisitorTest {

    private final ResolvedFunCall crossJoin = call("CrossJoin");

    static ResolvedFunCall call(String name, Expression... args) {
        FunctionMetaData metaData = mock(FunctionMetaData.class);
        when(metaData.operationAtom()).thenReturn(new FunctionOperationAtom(name));
        FunctionDefinition definition = mock(FunctionDefinition.class);
        when(definition.getFunctionMetaData()).thenReturn(metaData);
        return new ResolvedFunCallImpl(definition, args, ScalarType.INSTANCE);
    }

    static Member stored(String name) {
        Member member = mock(Member.class, name);
        Hierarchy hierarchy = mock(Hierarchy.class, name + " hierarchy");
        Member all = mock(Member.class, name + " all");
        when(hierarchy.getAllMember()).thenReturn(all);
        when(member.getHierarchy()).thenReturn(hierarchy);
        return member;
    }

    static Member calculated(String name, Expression[] formula) {
        Member member = stored(name);
        when(member.isCalculated()).thenReturn(true);
        when(member.getExpression()).thenAnswer(invocation -> formula[0]);
        return member;
    }

    private Set<Member> extract(Expression exp, boolean mapToAllMember) {
        Set<Member> found = new HashSet<>();
        exp.accept(new MemberExtractingVisitor(found, crossJoin, mapToAllMember));
        return found;
    }

    @Test
    void aStoredMemberIsTaken() {
        Member m = stored("m");

        assertThat(extract(new MemberExpressionImpl(m), false)).containsExactly(m);
    }

    @Test
    void aCalculatedMemberIsReadAndTheArgumentOfARelativeFunctionBecomesTheAllMember() {
        Member m = stored("m");
        Member t = stored("t");
        Expression[] formula = new Expression[1];
        Member c = calculated("c", formula);
        formula[0] = call("()", new MemberExpressionImpl(m), call("PrevMember", new MemberExpressionImpl(t)));

        assertThat(extract(new MemberExpressionImpl(c), false))
                .containsExactlyInAnyOrder(m, t.getHierarchy().getAllMember());
    }

    @Test
    void aCalculatedMemberWhoseFormulaHoldsTheCrossJoinIsNotRead() {
        Member m = stored("m");
        Expression[] formula = new Expression[1];
        Member d = calculated("d", formula);
        formula[0] = call("()", new MemberExpressionImpl(m), crossJoin);

        assertThat(extract(new MemberExpressionImpl(d), false)).isEmpty();
    }

    @Test
    void aMemberThatNamesItselfEnds() {
        Member m = stored("m");
        Expression[] formula = new Expression[1];
        Member s = calculated("s", formula);
        formula[0] = call("+", new MemberExpressionImpl(s), new MemberExpressionImpl(m));

        assertThat(extract(new MemberExpressionImpl(s), false)).containsExactly(m);
    }

    @Test
    void aDimensionCountsAsItsAllMemberOnlyWhenMappingToAll() {
        Member all = mock(Member.class);
        Hierarchy hierarchy = mock(Hierarchy.class);
        when(hierarchy.getAllMember()).thenReturn(all);
        Dimension dimension = mock(Dimension.class);
        when(dimension.getHierarchy()).thenReturn(hierarchy);
        when(hierarchy.getDimension()).thenReturn(dimension);

        assertThat(extract(new DimensionExpressionImpl(dimension), true)).containsExactly(all);
        assertThat(extract(new DimensionExpressionImpl(dimension), false)).isEmpty();

        when(dimension.isMeasures()).thenReturn(true);
        assertThat(extract(new DimensionExpressionImpl(dimension), true)).isEmpty();
    }

    /**
     * A set of the members of a whole dimension, hierarchy or level is told by its hierarchy; the visitor itself does not
     * read it (it is read in the row's context inside a Count or a Rank), nor a relative set.
     */
    @Test
    void aSetOfTheMembersOfAWholeDimensionIsToldByItsHierarchy() {
        Hierarchy hierarchy = mock(Hierarchy.class);
        Dimension dimension = mock(Dimension.class);
        when(dimension.getHierarchy()).thenReturn(hierarchy);
        when(hierarchy.getDimension()).thenReturn(dimension);

        assertThat(MemberExtractingVisitor.hierarchyListedWhole(call("Members", new DimensionExpressionImpl(dimension))))
                .isSameAs(hierarchy);
        assertThat(MemberExtractingVisitor.hierarchyListedWhole(call("AllMembers",
                new DimensionExpressionImpl(dimension)))).isSameAs(hierarchy);
        assertThat(MemberExtractingVisitor.hierarchyListedWhole(call("Children", new DimensionExpressionImpl(dimension))))
                .isNull();
        // the resolver's wrapper of a constant set
        assertThat(MemberExtractingVisitor.hierarchyListedWhole(call("Cache", call("Members",
                new DimensionExpressionImpl(dimension))))).isSameAs(hierarchy);
        assertThat(extract(call("Members", new DimensionExpressionImpl(dimension)), false)).isEmpty();
    }

    @Test
    void aMemberParameterCountsAsItsValueOrElseItsDefault() {
        Member m = stored("m");
        Member fallback = stored("fallback");
        Parameter withValue = mock(Parameter.class);
        when(withValue.getType()).thenReturn(MemberType.Unknown);
        when(withValue.getValue()).thenReturn(m);
        Parameter withoutValue = mock(Parameter.class);
        when(withoutValue.getType()).thenReturn(MemberType.Unknown);
        when(withoutValue.getDefaultExp()).thenReturn(new MemberExpressionImpl(fallback));

        assertThat(extract(new ParameterExpressionImpl(withValue), false)).containsExactly(m);
        assertThat(extract(new ParameterExpressionImpl(withoutValue), false)).containsExactly(fallback);
    }

    @Test
    void theFinderFindsTheCallByIdentityThroughACalculatedMemberAndEndsAtASelfReference() {
        Expression[] formula = new Expression[1];
        Member c = calculated("c", formula);
        formula[0] = call("()", crossJoin);
        Expression[] loop = new Expression[1];
        Member s = calculated("s", loop);
        loop[0] = call("+", new MemberExpressionImpl(s));

        ResolvedFunCallFinder finder = new ResolvedFunCallFinder(crossJoin);
        call("()", new MemberExpressionImpl(c)).accept(finder);
        assertThat(finder.found).isTrue();

        ResolvedFunCallFinder other = new ResolvedFunCallFinder(crossJoin);
        call("CrossJoin").accept(other);
        new MemberExpressionImpl(s).accept(other);
        assertThat(other.found).describedAs("another call of the same name is not this call").isFalse();
    }
}
