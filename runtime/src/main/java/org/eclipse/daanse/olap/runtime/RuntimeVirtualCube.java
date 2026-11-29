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

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.VirtualCube;
import org.eclipse.daanse.olap.metadata.model.VirtualCubeDef;

/**
 * A cube that takes its measures from other cubes and shows the dimensions of all of them. It says
 * so, so that the functions which read a measure outside the hierarchies it reaches can do their
 * work instead of passing their argument through.
 *
 * <pre>{@code
 * Olap.catalog("Trade").virtualCube("Both", v -> v.cube("Sales").cube("Returns"))
 * }</pre>
 */
public class RuntimeVirtualCube extends RuntimeCube implements VirtualCube {

    /** A virtual cube reads its measures from other cubes; ValidMeasure and the aggregates ask. */
    @Override
    public boolean drawsFromOtherCubes() {
        return true;
    }


    RuntimeVirtualCube(String name, String caption, boolean visible, String description) {
        super(name, caption, visible, description);
    }

    /**
     * Asked with the measure, because the cube it came from is a thing only a catalog that groups its
     * measures by cube can name. This one does, so it asks the measure where it is stored.
     */
    @Override
    public boolean unrelatedDimensionsStayFor(org.eclipse.daanse.olap.api.element.Measure measure) {
        if (!(measure instanceof org.eclipse.daanse.olap.api.element.StoredMeasure stored)
                || stored.getCube() == null) {
            return false;
        }
        return binding() instanceof VirtualCubeDef virtual && virtual.cubes().stream()
                .anyMatch(usage -> usage.cube().name().equals(stored.getCube().getName())
                        && usage.ignoreUnrelatedDimensions());
    }
}
