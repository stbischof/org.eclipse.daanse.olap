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
import java.util.function.Supplier;

/**
 * Describes a {@link FakeCube} from its measures and hierarchies, for example
 * {@code Fake.cube("Sales").measures("Amount").hierarchy(Fake.hierarchy("Geo").level("City").members("A")).build()}.
 */
public final class CubeBuilder {

    private final String name;
    private final List<Supplier<FakeDimension>> dimensions = new ArrayList<>();
    private String[] measures = new String[0];

    CubeBuilder(String name) {
        this.name = name;
    }

    /**
     * Sets the measures, which form the first dimension of the cube.
     */
    public CubeBuilder measures(String... names) {
        this.measures = names;
        return this;
    }

    /**
     * Adds a hierarchy in a dimension of its own.
     */
    public CubeBuilder hierarchy(HierarchyBuilder hierarchy) {
        dimensions.add(hierarchy::buildDimension);
        return this;
    }

    /**
     * Adds a dimension with its hierarchies.
     */
    public CubeBuilder dimension(DimensionBuilder dimension) {
        dimensions.add(dimension::build);
        return this;
    }

    /**
     * @return the cube, its dimensions knowing the cube
     */
    public FakeCube build() {
        FakeCube cube = new FakeCube(name);
        cube.addDimension(Fake.measures(measures).getDimension());
        for (Supplier<FakeDimension> dimension : dimensions) {
            cube.addDimension(dimension.get());
        }
        return cube;
    }
}
