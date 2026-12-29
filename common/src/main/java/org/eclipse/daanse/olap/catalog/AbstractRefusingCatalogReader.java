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
package org.eclipse.daanse.olap.catalog;

import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.NameResolver;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.Perspective;
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.query.component.Expression;

/**
 * Implements every method of {@link org.eclipse.daanse.olap.api.catalog.CatalogReader} by refusing it.
 *
 * <p>A subclass overrides only what it can answer. Anything else throws an
 * {@link UnsupportedOperationException} naming the method, so a failing test says
 * whether the provider is incomplete or the caller is wrong. It never returns
 * {@code null}, which would hide exactly the defects these tests look for.
 */
public abstract class AbstractRefusingCatalogReader implements CatalogReader {

    @Override
    public int compareMembersHierarchically(Member a0, Member a1) {
        throw refuse("compareMembersHierarchically");
    }

    @Override
    public Member getCalculatedMember(List<Segment> a0) {
        throw refuse("getCalculatedMember");
    }

    @Override
    public List<Member> getCalculatedMembers() {
        throw refuse("getCalculatedMembers");
    }

    @Override
    public List<Member> getCalculatedMembers(Level a0) {
        throw refuse("getCalculatedMembers");
    }

    @Override
    public List<Member> getCalculatedMembers(Hierarchy a0) {
        throw refuse("getCalculatedMembers");
    }

    @Override
    public Catalog getCatalog() {
        throw refuse("getCatalog");
    }

    @Override
    public int getChildrenCountFromCache(Member a0) {
        throw refuse("getChildrenCountFromCache");
    }

    @Override
    public Context<?> getContext() {
        throw refuse("getContext");
    }

    @Override
    public List<Dimension> getCubeDimensions(Cube a0) {
        throw refuse("getCubeDimensions");
    }

    @Override
    public List<Cube> getCubes() {
        throw refuse("getCubes");
    }

    @Override
    public List<Perspective> getPerspectives() {
        throw refuse("getPerspectives");
    }

    @Override
    public List<? extends DatabaseSchema> getDatabaseSchemas() {
        throw refuse("getDatabaseSchemas");
    }

    @Override
    public List<Hierarchy> getDimensionHierarchies(Dimension a0) {
        throw refuse("getDimensionHierarchies");
    }

    @Override
    public OlapElement getElementChild(OlapElement a0, Segment a1) {
        throw refuse("getElementChild");
    }

    @Override
    public OlapElement getElementChild(OlapElement a0, Segment a1, MatchType a2) {
        throw refuse("getElementChild");
    }

    @Override
    public Member getHierarchyDefaultMember(Hierarchy a0) {
        throw refuse("getHierarchyDefaultMember");
    }

    @Override
    public List<Level> getHierarchyLevels(Hierarchy a0) {
        throw refuse("getHierarchyLevels");
    }

    @Override
    public List<Member> getHierarchyRootMembers(Hierarchy a0) {
        throw refuse("getHierarchyRootMembers");
    }

    @Override
    public Member getLeadMember(Member a0, int a1) {
        throw refuse("getLeadMember");
    }

    @Override
    public int getLevelCardinality(Level a0, boolean a1, boolean a2) {
        throw refuse("getLevelCardinality");
    }

    @Override
    public List<Member> getLevelMembers(Level a0, boolean a1) {
        throw refuse("getLevelMembers");
    }

    @Override
    public List<Member> getLevelMembers(Level a0, Evaluator a1) {
        throw refuse("getLevelMembers");
    }

    @Override
    public List<Member> getLevelMembers(Level a0, boolean a1, Evaluator a2) {
        throw refuse("getLevelMembers");
    }

    @Override
    public void getMemberAncestors(Member a0, List<Member> a1) {
        throw refuse("getMemberAncestors");
    }

    @Override
    public Member getMemberByUniqueName(List<Segment> a0, boolean a1) {
        throw refuse("getMemberByUniqueName");
    }

    @Override
    public Member getMemberByUniqueName(List<Segment> a0, boolean a1, MatchType a2) {
        throw refuse("getMemberByUniqueName");
    }

    @Override
    public List<Member> getMemberChildren(Member a0) {
        throw refuse("getMemberChildren");
    }

    @Override
    public List<Member> getMemberChildren(List<Member> a0) {
        throw refuse("getMemberChildren");
    }

    @Override
    public List<Member> getMemberChildren(Member a0, Evaluator a1) {
        throw refuse("getMemberChildren");
    }

    @Override
    public List<Member> getMemberChildren(List<Member> a0, Evaluator a1) {
        throw refuse("getMemberChildren");
    }

    @Override
    public Map<? extends Member, AccessMember> getMemberChildrenWithDetails(Member a0, Evaluator a1) {
        throw refuse("getMemberChildrenWithDetails");
    }

    @Override
    public int getMemberDepth(Member a0) {
        throw refuse("getMemberDepth");
    }

    @Override
    public Member getMemberParent(Member a0) {
        throw refuse("getMemberParent");
    }

    @Override
    public void getMemberRange(Level a0, Member a1, Member a2, List<Member> a3) {
        throw refuse("getMemberRange");
    }

    @Override
    public NamedSet getNamedSet(List<Segment> a0) {
        throw refuse("getNamedSet");
    }

    @Override
    public List<NameResolver.Namespace> getNamespaces() {
        throw refuse("getNamespaces");
    }

    @Override
    public NativeEvaluator getNativeSetEvaluator(FunctionDefinition a0, Expression[] a1, Evaluator a2, Calc a3) {
        throw refuse("getNativeSetEvaluator");
    }

    @Override
    public Parameter getParameter(String a0) {
        throw refuse("getParameter");
    }

    @Override
    public void getParentChildContributingChildren(Member a0, Hierarchy a1, List<Member> a2) {
        throw refuse("getParentChildContributingChildren");
    }

    @Override
    public Role getRole() {
        throw refuse("getRole");
    }

    @Override
    public boolean isDrillable(Member a0) {
        throw refuse("isDrillable");
    }

    @Override
    public boolean isVisible(Member a0) {
        throw refuse("isVisible");
    }

    @Override
    public OlapElement lookupCompound(OlapElement a0, List<Segment> a1, boolean a2, DataType a3) {
        throw refuse("lookupCompound");
    }

    @Override
    public OlapElement lookupCompound(OlapElement a0, List<Segment> a1, boolean a2, DataType a3, MatchType a4) {
        throw refuse("lookupCompound");
    }

    @Override
    public Member lookupMemberChildByName(Member a0, Segment a1, MatchType a2) {
        throw refuse("lookupMemberChildByName");
    }

    @Override
    public List<Member> lookupMemberChildrenByNames(Member a0, List<NameSegment> a1, MatchType a2) {
        throw refuse("lookupMemberChildrenByNames");
    }

    @Override
    public Member substitute(Member a0) {
        throw refuse("substitute");
    }

    @Override
    public CatalogReader withLocus() {
        throw refuse("withLocus");
    }

    @Override
    public CatalogReader withoutAccessControl() {
        throw refuse("withoutAccessControl");
    }

    /** The one place that says no, so every refusal reads the same. */
    protected UnsupportedOperationException refuse(String method) {
        return new UnsupportedOperationException(
                getClass().getSimpleName() + "." + method + " is not implemented by the provider");
    }
}
