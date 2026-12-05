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

import org.eclipse.daanse.olap.api.element.DimensionType;

/**
 * Describes a {@link FakeDimension} with several hierarchies, for example
 * {@code Fake.dimension("Time").hierarchy(Fake.hierarchy("Year").level("Year").members("2025")).build()}.
 */
public final class DimensionBuilder {

    private final String name;
    private final List<HierarchyBuilder> hierarchies = new ArrayList<>();
    private DimensionType type = DimensionType.STANDARD_DIMENSION;

    DimensionBuilder(String name) {
        this.name = name;
    }

    /**
     * Adds a hierarchy; the dimension name given to {@link Fake#hierarchy(String, String)} is ignored here.
     */
    public DimensionBuilder hierarchy(HierarchyBuilder hierarchy) {
        hierarchies.add(hierarchy);
        return this;
    }

    /**
     * Marks the dimension as a time dimension.
     */
    public DimensionBuilder time() {
        this.type = DimensionType.TIME_DIMENSION;
        return this;
    }

    /**
     * @return the dimension with all its hierarchies
     */
    public FakeDimension build() {
        FakeDimension dimension = new FakeDimension(name, type);
        for (HierarchyBuilder hierarchy : hierarchies) {
            dimension.addHierarchy(hierarchy.buildIn(dimension));
        }
        return dimension;
    }
}
