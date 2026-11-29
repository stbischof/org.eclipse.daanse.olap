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
package org.eclipse.daanse.olap.runtime;

import java.util.List;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.access.HierarchyAccess;
import org.eclipse.daanse.olap.api.access.RollupPolicy;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.calc.tuple.TupleListCalc;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.LimitedMember;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.calc.base.aggregate.LimitedRollupCalc;
import org.eclipse.daanse.olap.calc.base.nested.AbstractNestedTupleListCalc;
import org.eclipse.daanse.olap.calc.base.type.tuplebase.UnaryTupleList;
import org.eclipse.daanse.olap.evaluator.EvaluatorRoot;
import org.eclipse.daanse.olap.util.type.TypeWrapperExp;

/**
 * A member as a role sees it when some of what lies below is hidden from the role. It looks like
 * the member it stands for, but its cells are worked out from what the role may see: with the
 * rollup policy PARTIAL the aggregate of its visible children, with HIDDEN nothing.
 */
public class RuntimeLimitedMember extends RuntimeMember implements LimitedMember {

    private final RuntimeMember source;

    /**
     * {@inheritDoc}
     *
     * <p>What a role sees works its value out from the children it may see, so it is a member of its own --
     * and it shows the stored member it stands in for.
     */
    @Override
    public org.eclipse.daanse.olap.api.element.Member shows() {
        return source;
    }
    private final HierarchyAccess access;
    private final Calc<?> calc;

    RuntimeLimitedMember(RuntimeMember source, HierarchyAccess access, RuntimeCatalogReader reader) {
        this(source, access, () -> reader.getMemberChildren(source));
    }

    RuntimeLimitedMember(RuntimeMember source, HierarchyAccess access, Supplier<List<Member>> aggregated) {
        super(source);
        this.source = source;
        this.access = access;
        Hierarchy hierarchy = source.getHierarchy();
        TupleListCalc visibleChildren = new AbstractNestedTupleListCalc(
                new SetType(new org.eclipse.daanse.olap.api.type.MemberType(hierarchy.getDimension(), hierarchy, null, null)), new Calc[0]) {
            @Override
            public TupleList evaluateInternal(Evaluator evaluator) {
                List<Member> children = access.getRollupPolicy() == RollupPolicy.HIDDEN ? List.of()
                        : aggregated.get();
                return new UnaryTupleList(new java.util.ArrayList<>(children));
            }

            @Override
            public boolean dependsOn(Hierarchy h) {
                return true;
            }
        };
        this.calc = new LimitedRollupCalc(NumericType.INSTANCE, visibleChildren);
    }

    @Override
    public Member getMember() {
        return source;
    }

    @Override
    public HierarchyAccess getHierarchyAccess() {
        return access;
    }

    /** The engine works its cells out, but clients see an ordinary member. */
    @Override
    public boolean isEvaluated() {
        return true;
    }

    @Override
    public boolean isCalculated() {
        return false;
    }

    @Override
    public boolean isCalculatedInQuery() {
        return false;
    }

    @Override
    public Expression getExpression() {
        return new TypeWrapperExp(calc.getType());
    }

    @Override
    public Calc getCompiledExpression(EvaluatorRoot root) {
        return calc;
    }

    @Override
    public int getSolveOrder() {
        return Integer.MIN_VALUE + 1; // below every calculated member, which work on top of it
    }

    /**
     * Two members, not one: what the role sees works its cells out from the visible children, so it
     * is equal to another view of the same member and to nothing else - and never one-sidedly to the
     * member it stands for, whose own equality would say no.
     */
    @Override
    public boolean equals(Object other) {
        return other instanceof RuntimeLimitedMember limited && limited.source.equals(source);
    }

    /** The hash of the member it stands for, so both land in the same place of a hash set. */
    @Override
    public int hashCode() {
        return source.hashCode();
    }

    /** The place in the level belongs to the member; a role looking at it does not move it. */
    @Override
    public int getOrdinal() {
        return source.getOrdinal();
    }
}
