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
import java.util.Map;
import java.util.Map.Entry;

import org.eclipse.daanse.olap.api.DataTypeJdbc;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DrillThroughAction;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.KPI;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;

/**
 * A cube over fake dimensions with a measures dimension first, for example
 * {@code Fake.cube("Sales").measures("Amount").hierarchy(Fake.hierarchy("Geo").level("City").members("A")).build()}.
 */
public final class FakeCube implements Cube {

    private final String name;
    private final List<FakeDimension> dimensions = new ArrayList<>();
    private RecordingCatalogReader catalogReader;

    FakeCube(String name) {
        this.name = name;
    }

    void addDimension(FakeDimension dimension) {
        dimensions.add(dimension);
        dimension.cube(this);
    }

    /**
     * @return the hierarchy with that name or unique name
     */
    public FakeHierarchy hierarchy(String hierarchyName) {
        return hierarchyList().stream()
                .filter(h -> h.getName().equals(hierarchyName) || h.getUniqueName().equals(hierarchyName))
                .findFirst().orElseThrow(() -> new IllegalArgumentException(
                        getUniqueName() + " has no hierarchy " + hierarchyName + "; hierarchies: " + hierarchyList()));
    }

    /**
     * @return the measure with that name
     */
    public FakeMember measure(String measureName) {
        return hierarchy("Measures").member(measureName);
    }

    /**
     * @return the catalog reader this cube hands out for every role, recording all calls
     */
    public RecordingCatalogReader catalogReader() {
        if (catalogReader == null) {
            catalogReader = RecordingCatalogReader.of(this);
        }
        return catalogReader;
    }

    private List<FakeHierarchy> hierarchyList() {
        List<FakeHierarchy> all = new ArrayList<>();
        for (FakeDimension dimension : dimensions) {
            all.addAll(dimension.getHierarchies());
        }
        return all;
    }

    @Override
    public String getUniqueName() {
        return "[" + name + "]";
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
        return dimensions.stream().filter(d -> s.matches(d.getName())).findFirst().orElse(null);
    }

    @Override
    public String getQualifiedName() {
        return "cube '" + name + "'";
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
    public Hierarchy getHierarchy() {
        return null;
    }

    @Override
    public Dimension getDimension() {
        return null;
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
    public Catalog getCatalog() {
        throw Refusing.refused(Cube.class, "getCatalog", "a fake cube, which belongs to no catalog");
    }

    @Override
    public List<FakeDimension> getDimensions() {
        return Collections.unmodifiableList(dimensions);
    }

    @Override
    public NamedSet[] getNamedSets() {
        return new NamedSet[0];
    }

    @Override
    public List<Member> getMeasures() {
        return dimensions.stream().filter(FakeDimension::isMeasures).findFirst()
                .map(d -> d.getHierarchy().members()).orElse(List.of());
    }

    @Override
    public Hierarchy lookupHierarchy(NameSegment s, boolean unique) {
        return hierarchyList().stream()
                .filter(h -> (unique ? h.getUniqueName() : h.getName()).equals(s.getName())).findFirst()
                .orElse(null);
    }

    @Override
    public CatalogReader getCatalogReader(Role role) {
        return catalogReader();
    }



    @Override
    public Member createCalculatedMember(Formula formula) {
        throw Refusing.refused(Cube.class, "createCalculatedMember", "a fake cube, which is fixed once built");
    }

    @Override
    public void createNamedSet(Formula formula) {
        throw Refusing.refused(Cube.class, "createNamedSet", "a fake cube, which is fixed once built");
    }

    @Override
    public DrillThroughAction getDefaultDrillThroughAction() {
        return null;
    }

    @Override
    public List<DrillThroughAction> getDrillThroughActions() {
        return List.of();
    }

    @Override
    public List<Member> getLevelMembers(Level level, boolean includeCalculated) {
        return RecordingCatalogReader.levelMembers(level, includeCalculated);
    }

    @Override
    public int getLevelCardinality(Level level, boolean approximate, boolean materialize) {
        return level.getMembers().size();
    }

    @Override
    public List<? extends KPI> getKPIs() {
        return List.of();
    }

    @Override
    public List<Hierarchy> getHierarchies() {
        return new ArrayList<>(hierarchyList());
    }

    @Override
    public void modifyFact(List<Map<String, Entry<DataTypeJdbc, Object>>> sessionValues) {
        throw Refusing.refused(Cube.class, "modifyFact", "a fake cube, which holds no facts");
    }

    @Override
    public void restoreFact() {
        throw Refusing.refused(Cube.class, "restoreFact", "a fake cube, which holds no facts");
    }

    @Override
    public java.util.Set<Dimension> nonJoiningDimensions(java.util.Set<Dimension> otherDims) {
        // a fake cube holds no facts, so no dimension of it stands apart from them
        return java.util.Set.of();
    }

    @Override
    public java.util.Set<Dimension> nonJoiningDimensions(org.eclipse.daanse.olap.api.element.Member[] tuple) {
        return java.util.Set.of();
    }

    @Override
    public void commit(List<Map<String, Map.Entry<DataTypeJdbc, Object>>> sessionValues, String userId) {
        throw Refusing.refused(Cube.class, "commit", "a fake cube, which holds no facts");
    }

    @Override
    public List<Map<String, Entry<DataTypeJdbc, Object>>> getAllocationValues(String tupleString, Object value,
            AllocationPolicy allocationPolicy, Role role) {
        throw Refusing.refused(Cube.class, "getAllocationValues", "a fake cube, which holds no facts");
    }

    @Override
    public Hierarchy getTimeHierarchy(String name) {
        throw Refusing.refused(Cube.class, "getTimeHierarchy", "a fake cube, which knows no time dimension");
    }

    @Override
    public boolean isLoadInProgress() {
        return false;
    }

    @Override
    public String toString() {
        return getUniqueName();
    }
}
