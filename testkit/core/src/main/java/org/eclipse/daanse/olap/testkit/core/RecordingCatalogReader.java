/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.NameResolver;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.element.Perspective;
import org.eclipse.daanse.olap.api.query.Segment;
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
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.evaluator.NativeEvaluator;
import org.eclipse.daanse.olap.api.function.FunctionDefinition;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.component.Expression;

/**
 * A catalog reader that answers from the structure of fake hierarchies and writes every call into
 * {@link #calls()}, for example {@code RecordingCatalogReader.of(geo).getMemberChildren(geo.member("DE"))}.
 */
public final class RecordingCatalogReader implements CatalogReader {

    private final Cube cube;
    private final List<Hierarchy> hierarchies;
    private final CallLog log = new CallLog();
    private Context<?> context;

    private RecordingCatalogReader(Cube cube, List<Hierarchy> hierarchies) {
        this.cube = cube;
        this.hierarchies = hierarchies;
    }

    /**
     * @return a reader over all hierarchies of the cube
     */
    public static RecordingCatalogReader of(Cube cube) {
        return new RecordingCatalogReader(cube, new ArrayList<>(cube.getHierarchies()));
    }

    /**
     * @return a reader over the given hierarchies, without a cube
     */
    public static RecordingCatalogReader of(Hierarchy... hierarchies) {
        return new RecordingCatalogReader(null, List.of(hierarchies));
    }

    /**
     * Makes {@link #getContext()} answer with the given context instead of refusing.
     */
    public RecordingCatalogReader withContext(Context<?> value) {
        this.context = value;
        return this;
    }

    /**
     * @return every call so far, oldest first, such as {@code getMemberParent([Geo].[Geo].[DE].[Berlin])}
     */
    public List<String> calls() {
        return log.calls();
    }

    /**
     * @return how often the method of that name was called, whatever the arguments
     */
    public long callCount(String method) {
        return log.count(method);
    }

    @Override
    public String toString() {
        return "RecordingCatalogReader" + calls();
    }

    static List<Member> levelMembers(Level level, boolean includeCalculated) {
        List<Member> members = new ArrayList<>(level.getMembers());
        if (includeCalculated && level.getHierarchy() instanceof FakeHierarchy fake) {
            fake.calculatedMembers().stream().filter(m -> m.getLevel() == level).forEach(members::add);
        }
        return members;
    }

    private static List<Member> childrenOf(Member member) {
        Level childLevel = member.getLevel().getChildLevel();
        if (childLevel == null || member.isCalculated() || member.isNull()) {
            return List.of();
        }
        List<Member> children = new ArrayList<>();
        for (Member candidate : childLevel.getMembers()) {
            if (candidate.getParentMember() == member) {
                children.add(candidate);
            }
        }
        return children;
    }

    private List<Member> allMembers() {
        List<Member> all = new ArrayList<>();
        for (Hierarchy hierarchy : hierarchies) {
            for (Level level : hierarchy.getLevels()) {
                all.addAll(levelMembers(level, true));
            }
        }
        return all;
    }

    private static boolean matches(Member member, List<Segment> parts) {
        String unique = member.getUniqueName();
        String[] names = unique.substring(1, unique.length() - 1).split("\\]\\.\\[");
        if (names.length != parts.size()) {
            return false;
        }
        for (int i = 0; i < names.length; i++) {
            if (!parts.get(i).matches(names[i])) {
                return false;
            }
        }
        return true;
    }

    private UnsupportedOperationException refused(String method) {
        return Refusing.refused(CatalogReader.class, method, "RecordingCatalogReader");
    }

    @Override
    public Catalog getCatalog() {
        log.add("getCatalog");
        throw refused("getCatalog");
    }

    @Override
    public Role getRole() {
        log.add("getRole");
        // a fake reads without a role: whoever asks sees everything
        return null;
    }

    @Override
    public List<Dimension> getCubeDimensions(Cube cube) {
        log.add("getCubeDimensions", cube);
        return new ArrayList<>(cube.getDimensions());
    }

    @Override
    public List<Hierarchy> getDimensionHierarchies(Dimension dimension) {
        log.add("getDimensionHierarchies", dimension);
        return new ArrayList<>(dimension.getHierarchies());
    }

    @Override
    public List<Member> getHierarchyRootMembers(Hierarchy hierarchy) {
        log.add("getHierarchyRootMembers", hierarchy);
        return hierarchy.getRootMembers();
    }

    @Override
    public int getChildrenCountFromCache(Member member) {
        log.add("getChildrenCountFromCache", member);
        return childrenOf(member).size();
    }

    @Override
    public int getLevelCardinality(Level level, boolean approximate, boolean materialize) {
        log.add("getLevelCardinality", level, approximate, materialize);
        return level.getMembers().size();
    }

    @Override
    public Member substitute(Member member) {
        log.add("substitute", member);
        return member;
    }

    @Override
    public List<Member> getMemberChildren(Member member) {
        log.add("getMemberChildren", member);
        return childrenOf(member);
    }

    @Override
    public List<Member> getMemberChildren(Member member, Evaluator context) {
        log.add("getMemberChildren", member, context);
        return childrenOf(member);
    }

    @Override
    public List<Member> getMemberChildren(List<Member> members) {
        log.add("getMemberChildren", members);
        return members.stream().flatMap(m -> childrenOf(m).stream()).toList();
    }

    @Override
    public List<Member> getMemberChildren(List<Member> members, Evaluator context) {
        log.add("getMemberChildren", members, context);
        return members.stream().flatMap(m -> childrenOf(m).stream()).toList();
    }

    @Override
    public void getParentChildContributingChildren(Member dataMember, Hierarchy hierarchy, List<Member> list) {
        log.add("getParentChildContributingChildren", dataMember, hierarchy);
        // as the real reader does: the data member's own facts first, then what its children carry
        if (dataMember != null) {
            list.add(dataMember);
            list.addAll(childrenOf(dataMember));
        }
    }

    @Override
    public Member getMemberParent(Member member) {
        log.add("getMemberParent", member);
        return member.getParentMember();
    }

    @Override
    public void getMemberAncestors(Member member, List<Member> ancestorList) {
        log.add("getMemberAncestors", member);
        for (Member m = member.getParentMember(); m != null; m = m.getParentMember()) {
            ancestorList.add(m);
        }
    }

    @Override
    public int getMemberDepth(Member member) {
        log.add("getMemberDepth", member);
        return member.getDepth();
    }

    @Override
    public Member getMemberByUniqueName(List<Segment> uniqueNameParts, boolean failIfNotFound,
            MatchType matchType) {
        log.add("getMemberByUniqueName", uniqueNameParts, failIfNotFound, matchType);
        return memberByUniqueName(uniqueNameParts, failIfNotFound);
    }

    @Override
    public Member getMemberByUniqueName(List<Segment> uniqueNameParts, boolean failIfNotFound) {
        log.add("getMemberByUniqueName", uniqueNameParts, failIfNotFound);
        return memberByUniqueName(uniqueNameParts, failIfNotFound);
    }

    private Member memberByUniqueName(List<Segment> parts, boolean failIfNotFound) {
        for (Member member : allMembers()) {
            if (matches(member, parts)) {
                return member;
            }
        }
        if (failIfNotFound) {
            throw new IllegalArgumentException("no member " + String.join(".", parts.stream().map(CallLog::render).toList())
                    + " among " + allMembers());
        }
        return null;
    }

    @Override
    public OlapElement lookupCompound(OlapElement parent, List<Segment> names, boolean failIfNotFound,
            DataType category, MatchType matchType) {
        log.add("lookupCompound", parent, names, failIfNotFound, category, matchType);
        throw refused("lookupCompound");
    }

    @Override
    public OlapElement lookupCompound(OlapElement parent, List<Segment> names, boolean failIfNotFound,
            DataType category) {
        log.add("lookupCompound", parent, names, failIfNotFound, category);
        throw refused("lookupCompound");
    }

    @Override
    public Member getCalculatedMember(List<Segment> nameParts) {
        log.add("getCalculatedMember", nameParts);
        return getCalculatedMembersQuietly().stream().filter(m -> matches(m, nameParts)).findFirst().orElse(null);
    }

    @Override
    public NamedSet getNamedSet(List<Segment> nameParts) {
        log.add("getNamedSet", nameParts);
        return null;
    }

    @Override
    public void getMemberRange(Level level, Member startMember, Member endMember, List<Member> list) {
        log.add("getMemberRange", level, startMember, endMember);
        List<Member> members = level.getMembers();
        int from = members.indexOf(startMember);
        int to = members.indexOf(endMember);
        if (from >= 0 && to >= 0) {
            list.addAll(members.subList(Math.min(from, to), Math.max(from, to) + 1));
        }
    }

    @Override
    public Member getLeadMember(Member member, int n) {
        log.add("getLeadMember", member, n);
        List<Member> members = member.getLevel().getMembers();
        int index = members.indexOf(member) + n;
        return index >= 0 && index < members.size() ? members.get(index) : member.getHierarchy().getNullMember();
    }

    @Override
    public int compareMembersHierarchically(Member m1, Member m2) {
        log.add("compareMembersHierarchically", m1, m2);
        return Integer.compare(m1.getOrdinal(), m2.getOrdinal());
    }

    @Override
    public OlapElement getElementChild(OlapElement parent, Segment name, MatchType matchType) {
        log.add("getElementChild", parent, name, matchType);
        return parent.lookupChild(this, name, matchType);
    }

    @Override
    public OlapElement getElementChild(OlapElement parent, Segment name) {
        log.add("getElementChild", parent, name);
        return parent.lookupChild(this, name, MatchType.EXACT);
    }

    @Override
    public List<Member> getLevelMembers(Level level, boolean includeCalculated) {
        log.add("getLevelMembers", level, includeCalculated);
        return levelMembers(level, includeCalculated);
    }

    @Override
    public List<Member> getLevelMembers(Level level, boolean includeCalculated, Evaluator context) {
        log.add("getLevelMembers", level, includeCalculated, context);
        return levelMembers(level, includeCalculated);
    }

    @Override
    public List<Member> getLevelMembers(Level level, Evaluator context) {
        log.add("getLevelMembers", level, context);
        return levelMembers(level, false);
    }

    @Override
    public List<Level> getHierarchyLevels(Hierarchy hierarchy) {
        log.add("getHierarchyLevels", hierarchy);
        return new ArrayList<>(hierarchy.getLevels());
    }

    @Override
    public Member getHierarchyDefaultMember(Hierarchy hierarchy) {
        log.add("getHierarchyDefaultMember", hierarchy);
        return hierarchy.getDefaultMember();
    }

    @Override
    public boolean isDrillable(Member member) {
        log.add("isDrillable", member);
        return !childrenOf(member).isEmpty();
    }

    @Override
    public boolean isVisible(Member member) {
        log.add("isVisible", member);
        return member.isVisible();
    }

    @Override
    public List<Cube> getCubes() {
        log.add("getCubes");
        return cube == null ? List.of() : List.of(cube);
    }

    @Override
    public List<Perspective> getPerspectives() {
        log.add("getPerspectives");
        return List.of();
    }

    @Override
    public List<Member> getCalculatedMembers(Hierarchy hierarchy) {
        log.add("getCalculatedMembers", hierarchy);
        return hierarchy instanceof FakeHierarchy fake ? new ArrayList<>(fake.calculatedMembers()) : List.of();
    }

    @Override
    public List<Member> getCalculatedMembers(Level level) {
        log.add("getCalculatedMembers", level);
        return getCalculatedMembersQuietly().stream().filter(m -> m.getLevel() == level).toList();
    }

    @Override
    public List<Member> getCalculatedMembers() {
        log.add("getCalculatedMembers");
        return getCalculatedMembersQuietly();
    }

    private List<Member> getCalculatedMembersQuietly() {
        List<Member> calculated = new ArrayList<>();
        for (Hierarchy hierarchy : hierarchies) {
            if (hierarchy instanceof FakeHierarchy fake) {
                calculated.addAll(fake.calculatedMembers());
            }
        }
        return calculated;
    }

    @Override
    public Member lookupMemberChildByName(Member parent, Segment childName, MatchType matchType) {
        log.add("lookupMemberChildByName", parent, childName, matchType);
        return childrenOf(parent).stream().filter(m -> childName.matches(m.getName())).findFirst().orElse(null);
    }

    @Override
    public List<Member> lookupMemberChildrenByNames(Member parent, List<NameSegment> childNames,
            MatchType matchType) {
        log.add("lookupMemberChildrenByNames", parent, childNames, matchType);
        List<Member> found = new ArrayList<>();
        for (NameSegment childName : childNames) {
            childrenOf(parent).stream().filter(m -> childName.matches(m.getName())).findFirst()
                    .ifPresent(found::add);
        }
        return found;
    }

    @Override
    public NativeEvaluator getNativeSetEvaluator(FunctionDefinition fun, Expression[] args, Evaluator evaluator,
            Calc calc) {
        log.add("getNativeSetEvaluator", fun, args, evaluator, calc);
        return null;
    }

    @Override
    public Parameter getParameter(String name) {
        log.add("getParameter", name);
        return null;
    }

    @Override
    public CatalogReader withoutAccessControl() {
        log.add("withoutAccessControl");
        return this;
    }

    @Override
    public CatalogReader withLocus() {
        log.add("withLocus");
        return this;
    }

    @Override
    public List<NameResolver.Namespace> getNamespaces() {
        log.add("getNamespaces");
        throw refused("getNamespaces");
    }

    @Override
    public Map<? extends Member, AccessMember> getMemberChildrenWithDetails(Member member, Evaluator evaluator) {
        log.add("getMemberChildrenWithDetails", member, evaluator);
        throw refused("getMemberChildrenWithDetails");
    }

    @Override
    public Context<?> getContext() {
        log.add("getContext");
        if (context == null) {
            throw refused("getContext");
        }
        return context;
    }

    @Override
    public List<? extends DatabaseSchema> getDatabaseSchemas() {
        log.add("getDatabaseSchemas");
        return List.of();
    }
}
