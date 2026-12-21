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
package org.eclipse.daanse.olap.itests.common.evaluator;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.element.MemberBase;
import org.eclipse.daanse.olap.element.OlapMetaDataBase;
import org.eclipse.daanse.olap.evaluator.CalculableMember;
import org.eclipse.daanse.olap.evaluator.EvaluatorImpl;
import org.eclipse.daanse.olap.evaluator.EvaluatorRoot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A member the context stack can hold, since only a member that also takes part in the calculation order
 * fits into an evaluator, for example {@code ContextMember.all(level)}.
 */
class ContextMember extends MemberBase implements CalculableMember {

    private static final Logger LOGGER = LoggerFactory.getLogger(ContextMember.class);

    private final String name;

    private ContextMember(Level level, Member parent, String name, MemberType memberType) {
        super(parent, level, memberType);
        this.name = name;
        this.uniqueName = level.getHierarchy().getUniqueName() + ".[" + name + "]";
    }

    /** The All member of the hierarchy of that level. */
    static ContextMember all(Level level) {
        return new ContextMember(level, null, "All " + level.getHierarchy().getName(), MemberType.ALL);
    }

    /** A leaf of that level. */
    static ContextMember leaf(Level level, Member parent, String name) {
        return new ContextMember(level, parent, name, MemberType.REGULAR);
    }

    @Override
    protected Logger getLogger() {
        return LOGGER;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public MetaData getMetaData() {
        return OlapMetaDataBase.empty();
    }

    @Override
    public void setName(String newName) {
        throw new UnsupportedOperationException("a context member keeps the name it was built with");
    }

    @Override
    public void setProperty(String propertyName, Object value) {
        throw new UnsupportedOperationException("a context member carries no properties");
    }

    @Override
    public Property[] getProperties() {
        return getLevel().getProperties();
    }

    @Override
    public int getDepth() {
        return getLevel().getDepth();
    }

    @Override
    public Object getCaptionValue() {
        return name;
    }

    @Override
    public Object getKey() {
        return name;
    }

    @Override
    public Member createPseudoLeafMember(Member child, String leafName) {
        throw new UnsupportedOperationException("a context member has no pseudo leaves");
    }

    @Override
    public void setContextIn(EvaluatorImpl evaluator) {
        evaluator.setContext(this);
    }

    @Override
    public int getSolveOrder() {
        return 0;
    }

    @Override
    public int getHierarchyOrdinal() {
        return getHierarchy().getOrdinalInCube();
    }

    @Override
    public boolean isCalculatedInQuery() {
        return false;
    }

    @Override
    public Calc<?> getCompiledExpression(EvaluatorRoot root) {
        throw new UnsupportedOperationException("a context member carries no formula");
    }

    @Override
    public boolean containsAggregateFunction() {
        return false;
    }

    @Override
    public String toString() {
        return uniqueName;
    }
}
