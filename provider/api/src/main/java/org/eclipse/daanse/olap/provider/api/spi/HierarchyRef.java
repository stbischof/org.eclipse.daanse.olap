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
package org.eclipse.daanse.olap.provider.api.spi;

/**
 * Names a hierarchy in the place it takes in a cube. A Time dimension used as "Order Date" and
 * "Ship Date" gives two refs: the members are the same, the facts they select are not.
 *
 * @param dimension the name of the dimension usage in the cube
 */
public record HierarchyRef(String cube, String dimension, String hierarchy) {

    public CubeRef cubeRef() {
        return new CubeRef(cube);
    }

    public LevelRef level(String level) {
        return new LevelRef(this, level);
    }
}
