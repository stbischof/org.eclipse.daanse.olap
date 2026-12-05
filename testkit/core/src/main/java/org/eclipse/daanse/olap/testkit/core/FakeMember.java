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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.api.query.component.Expression;

/**
 * A member of a {@link FakeHierarchy} that knows its parent, children, level and unique name, for
 * example {@code Fake.hierarchy("Geo").level("City").members("A", "B").build().member("A")}.
 */
public final class FakeMember implements Member {

    private final String name;
    private final FakeLevel level;
    private final FakeMember parent;
    private final MemberType memberType;
    private Member dataMember;
    private final List<FakeMember> children = new ArrayList<>();
    private final Map<String, Object> properties = new LinkedHashMap<>();
    private int ordinal = -1;

    FakeMember(String name, FakeLevel level, FakeMember parent, MemberType memberType) {
        this.name = name;
        this.level = level;
        this.parent = parent;
        this.memberType = memberType;
    }

    void addChild(FakeMember child) {
        children.add(child);
    }

    void ordinal(int value) {
        this.ordinal = value;
    }

    /**
     * @return the stored children of this member in the order they were declared
     */
    public List<FakeMember> children() {
        return Collections.unmodifiableList(children);
    }

    @Override
    public String getUniqueName() {
        if (parent == null || parent.isAll()) {
            return level.getHierarchy().getUniqueName() + ".[" + name + "]";
        }
        return parent.getUniqueName() + ".[" + name + "]";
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
        return children.stream().filter(child -> s.matches(child.getName())).findFirst().orElse(null);
    }

    @Override
    public String getQualifiedName() {
        return "member '" + getUniqueName() + "'";
    }

    @Override
    public String getCaption() {
        Object caption = properties.get("CAPTION");
        return caption == null ? name : caption.toString();
    }

    @Override
    public String getLocalized(LocalizedProperty prop, Locale locale) {
        return prop == LocalizedProperty.CAPTION ? getCaption() : getDescription();
    }

    @Override
    public FakeHierarchy getHierarchy() {
        return level.getHierarchy();
    }

    @Override
    public Dimension getDimension() {
        return getHierarchy().getDimension();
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
    public FakeMember getParentMember() {
        return parent;
    }

    @Override
    public FakeLevel getLevel() {
        return level;
    }

    @Override
    public String getParentUniqueName() {
        return parent == null ? null : parent.getUniqueName();
    }

    @Override
    public MemberType getMemberType() {
        return memberType;
    }

    @Override
    public boolean isParentChildLeaf() {
        return false;
    }

    @Override
    public boolean isParentChildPhysicalMember() {
        return false;
    }

    @Override
    public void setName(String name) {
        throw Refusing.refused(Member.class, "setName", "a fake member, whose name is fixed");
    }

    @Override
    public boolean isAll() {
        return memberType == MemberType.ALL;
    }

    @Override
    public boolean isMeasure() {
        return memberType == MemberType.MEASURE;
    }

    @Override
    public boolean isNull() {
        return memberType == MemberType.NULL;
    }

    @Override
    public boolean isChildOrEqualTo(Member member) {
        if (member == null) {
            return false;
        }
        for (Member m = this; m != null; m = m.getParentMember()) {
            if (m.getUniqueName().equals(member.getUniqueName())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isCalculated() {
        return memberType == MemberType.FORMULA;
    }

    @Override
    public boolean isEvaluated() {
        return isCalculated();
    }

    @Override
    public int getSolveOrder() {
        return -1;
    }

    @Override
    public Expression getExpression() {
        if (isCalculated()) {
            throw Refusing.refused(Member.class, "getExpression", "a fake calculated member, which has no formula");
        }
        return null;
    }

    @Override
    public List<Member> getAncestorMembers() {
        List<Member> ancestors = new ArrayList<>();
        for (Member m = parent; m != null; m = m.getParentMember()) {
            ancestors.add(m);
        }
        return ancestors;
    }

    @Override
    public boolean isCalculatedInQuery() {
        return false;
    }

    @Override
    public Object getPropertyValue(String propertyName) {
        return properties.get(propertyName);
    }

    @Override
    public Object getPropertyValue(String propertyName, boolean matchCase) {
        if (matchCase) {
            return getPropertyValue(propertyName);
        }
        return properties.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(propertyName))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    @Override
    public String getPropertyFormattedValue(String propertyName) {
        Object value = getPropertyValue(propertyName);
        return value == null ? null : value.toString();
    }

    @Override
    public void setProperty(String name, Object value) {
        properties.put(name, value);
    }

    @Override
    public Property[] getProperties() {
        return level.getProperties();
    }

    @Override
    public int getOrdinal() {
        return ordinal;
    }

    @Override
    public Comparable getOrderKey() {
        return null;
    }

    @Override
    public boolean isHidden() {
        return false;
    }

    @Override
    public int getDepth() {
        return level.getDepth();
    }

    @Override
    public Member getDataMember() {
        return dataMember;
    }

    /**
     * Gives this member a data member, as a member of a parent-child hierarchy has one: the member that
     * carries the facts of its own, apart from what its children carry. A member without one answers null,
     * as every regular member does, so calcs that only work with parent-child members ($AggregateChildren)
     * can be tested on both sides.
     */
    public FakeMember withDataMember(Member value) {
        this.dataMember = value;
        return this;
    }

    @Override
    public boolean isOnSameHierarchyChain(Member otherMember) {
        return isChildOrEqualTo(otherMember) || otherMember.isChildOrEqualTo(this);
    }

    @Override
    public int compareTo(Object o) {
        return getUniqueName().compareTo(((Member) o).getUniqueName());
    }

    @Override
    public String toString() {
        return getUniqueName();
    }
}
