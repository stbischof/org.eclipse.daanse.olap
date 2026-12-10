/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.multidimensional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;

/**
 * A cube as the caller of a reader is shown it: its dimensions, hierarchies and levels as the reader lists them under
 * the caller's roles ({@link #dimensions()}, {@link #hierarchies(Dimension)}, {@link #levels(Hierarchy)}), and the
 * dimensions the cube itself holds ({@link #ownDimensions()}), against which a member found by its name is checked.
 */
final class CubeScope {

    private final CatalogReader reader;
    private final Cube cube;

    private CubeScope(CatalogReader reader, Cube cube) {
        this.reader = reader;
        this.cube = cube;
    }

    /** The cubes of the reader's catalog named so, ignoring case; every cube when no name is given. */
    static List<CubeScope> within(CatalogReader reader, Optional<String> cubeName) {
        List<CubeScope> scopes = new ArrayList<>();
        List<Cube> cubes = reader.getCubes() == null ? List.of() : reader.getCubes();
        for (Cube cube : cubes) {
            if (cubeName.isEmpty() || cubeName.get().equalsIgnoreCase(cube.getName())) {
                scopes.add(new CubeScope(reader, cube));
            }
        }
        return scopes;
    }

    CatalogReader reader() {
        return reader;
    }

    /** The name a client knows the cube by. */
    String name() {
        return cube.getName();
    }

    /** Whether a client is shown the cube at all. */
    boolean isVisible() {
        return cube.isVisible();
    }

    /** The dimensions of the cube the caller sees. */
    List<? extends Dimension> dimensions() {
        return reader.getCubeDimensions(cube);
    }

    /** The hierarchies of a dimension the caller sees. */
    List<? extends Hierarchy> hierarchies(Dimension dimension) {
        return reader.getDimensionHierarchies(dimension);
    }

    /** The levels of a hierarchy the caller sees. */
    List<? extends Level> levels(Hierarchy hierarchy) {
        return reader.getHierarchyLevels(hierarchy);
    }

    /** The dimensions the cube holds, whatever the caller sees of them. */
    List<? extends Dimension> ownDimensions() {
        return cube.getDimensions() == null ? List.of() : cube.getDimensions();
    }

    /** Whether the member is shown in the cube: without a perspective, every member the reader finds. */
    boolean shows(Member member) {
        return true;
    }
}
