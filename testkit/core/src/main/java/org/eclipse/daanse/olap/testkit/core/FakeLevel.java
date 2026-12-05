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

import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.api.formatter.MemberFormatter;

/**
 * A level of a {@link FakeHierarchy} holding its members in hierarchical order, for example
 * {@code Fake.hierarchy("Geo").level("City").members("A", "B").build().level("City")}.
 */
public final class FakeLevel implements Level {

    private final String name;
    private final FakeHierarchy hierarchy;
    private final int depth;
    private final LevelType levelType;
    private final boolean all;
    private final List<Member> members = new ArrayList<>();

    FakeLevel(String name, FakeHierarchy hierarchy, int depth, LevelType levelType, boolean all) {
        this.name = name;
        this.hierarchy = hierarchy;
        this.depth = depth;
        this.levelType = levelType;
        this.all = all;
    }

    void addMember(FakeMember member) {
        members.add(member);
    }

    @Override
    public String getUniqueName() {
        return hierarchy.getUniqueName() + ".[" + name + "]";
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
        return members.stream().filter(m -> s.matches(m.getName())).findFirst().orElse(null);
    }

    @Override
    public String getQualifiedName() {
        return "level '" + getUniqueName() + "'";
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
        return hierarchy;
    }

    @Override
    public Dimension getDimension() {
        return hierarchy.getDimension();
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
    public int getDepth() {
        return depth;
    }

    @Override
    public FakeLevel getChildLevel() {
        List<FakeLevel> levels = hierarchy.getLevels();
        return depth + 1 < levels.size() ? levels.get(depth + 1) : null;
    }

    @Override
    public FakeLevel getParentLevel() {
        return depth == 0 ? null : hierarchy.getLevels().get(depth - 1);
    }

    @Override
    public boolean isAll() {
        return all;
    }

    @Override
    public boolean areMembersUnique() {
        return depth == 0 || (depth == 1 && hierarchy.hasAll());
    }

    @Override
    public LevelType getLevelType() {
        return levelType;
    }

    @Override
    public Property[] getProperties() {
        return new Property[0];
    }

    @Override
    public Property[] getInheritedProperties() {
        return new Property[0];
    }

    @Override
    public MemberFormatter getMemberFormatter() {
        return null;
    }

    @Override
    public int getApproxRowCount() {
        return members.size();
    }

    @Override
    public int getCardinality() {
        return members.size();
    }

    @Override
    public List<Member> getMembers() {
        return Collections.unmodifiableList(members);
    }

    @Override
    public boolean isUnique() {
        return areMembersUnique();
    }

    @Override
    public boolean isParentChild() {
        return false;
    }

    @Override
    public boolean isParentAsLeafEnable() {
        return false;
    }

    @Override
    public String getParentAsLeafNameFormat() {
        return null;
    }

    @Override
    public String toString() {
        return getUniqueName();
    }
}
