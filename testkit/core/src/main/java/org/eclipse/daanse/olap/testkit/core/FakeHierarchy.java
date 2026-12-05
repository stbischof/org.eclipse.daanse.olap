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
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.VisualTotalMember;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Formula;

/**
 * A hierarchy with real levels and members, built by {@link Fake#hierarchy(String)}, for example
 * {@code Fake.hierarchy("Geo").withAll().level("City").members("A", "B").build()}.
 */
public final class FakeHierarchy implements Hierarchy {

    private final String name;
    private final FakeDimension dimension;
    private final List<FakeLevel> levels = new ArrayList<>();
    private final List<FakeMember> calculatedMembers = new ArrayList<>();
    private FakeMember allMember;
    private FakeMember nullMember;
    private FakeMember defaultMember;

    FakeHierarchy(String name, FakeDimension dimension) {
        this.name = name;
        this.dimension = dimension;
    }

    void addLevel(FakeLevel level) {
        levels.add(level);
    }

    void allMember(FakeMember member) {
        this.allMember = member;
    }

    void nullMember(FakeMember member) {
        this.nullMember = member;
    }

    void defaultMember(FakeMember member) {
        this.defaultMember = member;
    }

    void addCalculated(FakeMember member) {
        calculatedMembers.add(member);
    }

    /**
     * @param path the names from a root member down, without the All member
     * @return the stored member at that path
     */
    public FakeMember member(String... path) {
        List<? extends Member> candidates = allMember == null ? getRootMembers() : allMember.children();
        FakeMember found = null;
        for (String step : path) {
            found = (FakeMember) candidates.stream().filter(m -> m.getName().equals(step)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(getUniqueName() + " has no member at path "
                            + List.of(path) + "; members: " + names(members())));
            candidates = found.children();
        }
        if (found == null) {
            throw new IllegalArgumentException("a member path needs at least one name");
        }
        return found;
    }

    /**
     * @return the calculated member with that name
     */
    public FakeMember calculated(String memberName) {
        return calculatedMembers.stream().filter(m -> m.getName().equals(memberName)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(getUniqueName() + " has no calculated member "
                        + memberName + "; calculated members: " + names(calculatedMembers)));
    }

    /**
     * @return the calculated members in the order they were declared
     */
    public List<FakeMember> calculatedMembers() {
        return Collections.unmodifiableList(calculatedMembers);
    }

    /**
     * @return the level with that name
     */
    public FakeLevel level(String levelName) {
        return levels.stream().filter(l -> l.getName().equals(levelName)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(getUniqueName() + " has no level " + levelName
                        + "; levels: " + names(levels)));
    }

    /**
     * @return every stored member in hierarchical order, the All member first
     */
    public List<Member> members() {
        List<Member> all = new ArrayList<>();
        List<? extends Member> roots = getRootMembers();
        for (Member root : roots) {
            collect((FakeMember) root, all);
        }
        return all;
    }

    private static void collect(FakeMember member, List<Member> into) {
        into.add(member);
        for (FakeMember child : member.children()) {
            collect(child, into);
        }
    }

    private static String names(List<? extends OlapElement> elements) {
        return elements.stream().map(OlapElement::getUniqueName).collect(Collectors.joining(", ", "[", "]"));
    }

    @Override
    public String getUniqueName() {
        if (dimension.isMeasures()) {
            return dimension.getUniqueName();
        }
        return dimension.getUniqueName() + ".[" + name + "]";
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getDescription() {
        return null;
    }

    @Override
    public OlapElement lookupChild(CatalogReader schemaReader, Segment s, MatchType matchType) {
        for (FakeLevel level : levels) {
            if (s.matches(level.getName())) {
                return level;
            }
        }
        return getRootMembers().stream().filter(m -> s.matches(m.getName())).findFirst().orElse(null);
    }

    @Override
    public String getQualifiedName() {
        return "hierarchy '" + getUniqueName() + "'";
    }

    @Override
    public String getCaption() {
        return name;
    }

    @Override
    public String getLocalized(LocalizedProperty prop, Locale locale) {
        return prop == LocalizedProperty.CAPTION ? getCaption() : getDescription();
    }

    @Override
    public FakeHierarchy getHierarchy() {
        return this;
    }

    @Override
    public FakeDimension getDimension() {
        return dimension;
    }

    @Override
    public boolean isVisible() {
        return true;
    }

    @Override
    public MetaData getMetaData() {
        return EmptyMetaData.INSTANCE;
    }

    @Override
    public List<FakeLevel> getLevels() {
        return Collections.unmodifiableList(levels);
    }

    @Override
    public Member getDefaultMember() {
        if (defaultMember != null) {
            return defaultMember;
        }
        if (allMember != null) {
            return allMember;
        }
        List<Member> roots = getRootMembers();
        return roots.isEmpty() ? nullMember : roots.get(0);
    }

    @Override
    public Member getAllMember() {
        return allMember;
    }

    @Override
    public Member getNullMember() {
        return nullMember;
    }

    @Override
    public boolean hasAll() {
        return allMember != null;
    }

    @Override
    public Member createMember(Member parent, Level level, String name, Formula formula) {
        throw Refusing.refused(Hierarchy.class, "createMember", "a fake hierarchy, which is fixed once built");
    }

    @Override
    public VisualTotalMember createVisualTotalMember(Member member, String name, String caption, Expression exp) {
        throw Refusing.refused(Hierarchy.class, "createVisualTotalMember",
                "a fake hierarchy, which is fixed once built");
    }

    @Override
    public String getUniqueNameSsas() {
        return getUniqueName();
    }

    @Override
    public String getDisplayFolder() {
        return null;
    }

    @Override
    public String origin() {
        return null;
    }

    @Override
    public List<Member> getRootMembers() {
        return levels.isEmpty() ? List.of() : levels.get(0).getMembers();
    }

    @Override
    public int getOrdinalInCube() {
        FakeCube cube = dimension.getCube();
        return cube == null ? 0 : cube.getHierarchies().indexOf(this);
    }

    @Override
    public String getSubName() {
        return name;
    }

    @Override
    public String toString() {
        return getUniqueName();
    }
}
