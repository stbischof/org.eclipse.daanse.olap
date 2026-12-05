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
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.MatchType;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.OlapElement;

/**
 * A dimension holding one or more {@link FakeHierarchy fake hierarchies}, for example
 * {@code Fake.dimension("Time").hierarchy(Fake.hierarchy("Year").level("Year").members("2025")).build()}.
 */
public final class FakeDimension implements Dimension {

    private final String name;
    private final DimensionType dimensionType;
    private final List<FakeHierarchy> hierarchies = new ArrayList<>();
    private FakeCube cube;

    FakeDimension(String name, DimensionType dimensionType) {
        this.name = name;
        this.dimensionType = dimensionType;
    }

    void addHierarchy(FakeHierarchy hierarchy) {
        hierarchies.add(hierarchy);
    }

    void cube(FakeCube value) {
        this.cube = value;
    }

    /**
     * @return the hierarchy with that name
     */
    public FakeHierarchy hierarchy(String hierarchyName) {
        return hierarchies.stream().filter(h -> h.getName().equals(hierarchyName)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(getUniqueName() + " has no hierarchy "
                        + hierarchyName + "; hierarchies: " + hierarchies));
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
        return hierarchies.stream().filter(h -> s.matches(h.getName())).findFirst().orElse(null);
    }

    @Override
    public String getQualifiedName() {
        return "dimension '" + getUniqueName() + "'";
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
        return hierarchies.isEmpty() ? null : hierarchies.get(0);
    }

    @Override
    public FakeDimension getDimension() {
        return this;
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
    public List<FakeHierarchy> getHierarchies() {
        return Collections.unmodifiableList(hierarchies);
    }

    @Override
    public boolean isMeasures() {
        return dimensionType == DimensionType.MEASURES_DIMENSION;
    }

    @Override
    public DimensionType getDimensionType() {
        return dimensionType;
    }

    @Override
    public Catalog getCatalog() {
        throw Refusing.refused(Dimension.class, "getCatalog", "a fake dimension, which belongs to no catalog");
    }

    @Override
    public FakeCube getCube() {
        return cube;
    }

    @Override
    public String toString() {
        return getUniqueName();
    }
}
