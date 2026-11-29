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
package org.eclipse.daanse.olap.runtime;

import java.util.ArrayList;
import java.util.List;

/**
 * Collects the cubes of a catalog and closes it.
 *
 * <p>The cube, dimension, hierarchy, level and member builders are the element objects
 * themselves, so the shape of the code follows the shape of the catalog:
 *
 * <pre>
 * RuntimeCatalogBuilder builder = RuntimeCatalog.builder("Test");
 * RuntimeCube cube = builder.cube("Test");
 *
 * RuntimeHierarchy geo = cube.dimension("Geo").hierarchy("Geo");
 * geo.level("(All)").level("Region").level("City");
 * RuntimeMember allGeo = geo.member("All Geo");
 * allGeo.child("North").children("A", "B");
 * allGeo.child("South").children("C", "D", "E");
 *
 * RuntimeCatalog catalog = builder.build();
 * </pre>
 */
class RuntimeCatalogBuilder {

    private final String name;
    private final List<RuntimeCube> cubes = new ArrayList<>();

    RuntimeCatalogBuilder(String name) {
        this.name = name;
    }

    /** Adds a cube and returns it, so that its dimensions can be declared on it. */
    public RuntimeCube cube(String cubeName) {
        return cube(cubeName, cubeName, true, null);
    }

    /** Adds a cube that shows itself under a caption, or not at all. */
    public RuntimeCube cube(String cubeName, String caption, boolean visible, String description) {
        return cube(cubeName, caption, visible, description, false);
    }

    /** Adds a cube of its own, or one that takes its measures from other cubes. */
    public RuntimeCube cube(String cubeName, String caption, boolean visible, String description,
            boolean drawsFromOtherCubes) {
        RuntimeCube cube = drawsFromOtherCubes
                ? new RuntimeVirtualCube(cubeName, caption, visible, description)
                : new RuntimePhysicalCube(cubeName, caption, visible, description);
        cubes.add(cube);
        return cube;
    }

    /** Closes the catalog. */
    public RuntimeCatalog build() {
        // a catalog without a cube describes a database only (DBSCHEMA); it is a catalog all the same
        return new RuntimeCatalog(name, cubes);
    }
}
