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
package org.eclipse.daanse.olap.metadata.model;

import java.util.Map;
import java.util.Optional;
import org.eclipse.daanse.olap.metadata.relational.UsageJoin;

/**
 * The place a dimension takes in a cube. The name of the usage is the name of the dimension in
 * that cube: a Time dimension used as "Order Date" and "Ship Date" is two usages of one
 * {@link DimensionDef}.
 */
public record DimensionUsageDef(String name, DimensionDef dimension, ElementInfo info,
        UsageJoin join, Map<String, UsageHierarchy> hierarchies) {

    public DimensionUsageDef {
        hierarchies = hierarchies == null ? Map.of() : Map.copyOf(hierarchies);
    }

    /** A usage that shows every hierarchy of the dimension as the dimension does. */
    public DimensionUsageDef(String name, DimensionDef dimension, ElementInfo info,
            UsageJoin join) {
        this(name, dimension, info, join, Map.of());
    }

    /** A usage whose facts reach the dimension through a source of their own, not through a fact column. */
    public DimensionUsageDef(String name, DimensionDef dimension, ElementInfo info) {
        this(name, dimension, info, null);
    }

    /**
     * What this usage says about a hierarchy of the dimension, by its name: hidden in this cube, or not part of it
     * (SSAS: a cube dimension's hierarchies); nothing where the usage shows it as the dimension does.
     */
    public Optional<UsageHierarchy> hierarchy(String hierarchyName) {
        return Optional.ofNullable(hierarchies.get(hierarchyName));
    }
}
