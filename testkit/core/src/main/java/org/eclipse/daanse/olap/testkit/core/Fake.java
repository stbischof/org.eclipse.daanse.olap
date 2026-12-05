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

import org.eclipse.daanse.olap.api.element.Member.MemberType;

/**
 * Entry point for small real API objects instead of mocks, for example
 * {@code FakeHierarchy geo = Fake.hierarchy("Geo").withAll().level("City").members("A", "B").build();}.
 */
public final class Fake {

    private Fake() {
    }

    /**
     * @return a builder for a hierarchy that lives in a dimension of the same name
     */
    public static HierarchyBuilder hierarchy(String name) {
        return new HierarchyBuilder(name, name, MemberType.REGULAR);
    }

    /**
     * @return a builder for a hierarchy that lives in the named dimension
     */
    public static HierarchyBuilder hierarchy(String dimension, String name) {
        return new HierarchyBuilder(dimension, name, MemberType.REGULAR);
    }

    /**
     * @return the measures hierarchy {@code [Measures]} with one stored measure per name
     */
    public static FakeHierarchy measures(String... names) {
        return new HierarchyBuilder("Measures", "Measures", MemberType.MEASURE).level("MeasuresLevel")
                .members(names).build();
    }

    /**
     * @return a builder for a dimension with several hierarchies
     */
    public static DimensionBuilder dimension(String name) {
        return new DimensionBuilder(name);
    }

    /**
     * @return a builder for a cube with measures and hierarchies
     */
    public static CubeBuilder cube(String name) {
        return new CubeBuilder(name);
    }

    /**
     * @return a builder for an evaluator at the head of a {@link FakeExecutionChain}
     */
    public static ExecutionChainBuilder evaluator() {
        return new ExecutionChainBuilder();
    }
}
