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
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.PhysicalCube;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;

/**
 * A cube whose measures are its own. Functions branch on this: what reads a measure outside the
 * hierarchies it reaches has nothing to do here and passes its argument through.
 *
 * <pre>{@code
 * Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount"))
 * }</pre>
 */
public class RuntimePhysicalCube extends RuntimeCube implements PhysicalCube {

    RuntimePhysicalCube(String name, String caption, boolean visible, String description) {
        super(name, caption, visible, description);
    }

    /**
     * {@inheritDoc}
     *
     * <p>What the measure's own group said: a member of a dimension the group does not vary by is read as
     * the whole of that dimension instead of leaving the cell empty. The value is then right for the whole
     * and repeats in every row of it, which is why the description has to ask for it.
     */
    @Override
    public boolean unrelatedDimensionsStayFor(Measure measure) {
        return measure instanceof RuntimeMeasure own && own.groupDef() != null
                && own.groupDef().ignoreUnrelatedDimensions();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Two cubes whose description reads the same fact source deliver the same rows; without the relational
     * half only the cube itself is the same.
     */
    @Override
    public boolean standsForTheSameFactsAs(Cube other) {
        if (this == other) {
            return true;
        }
        return other instanceof RuntimePhysicalCube physical
                && binding() instanceof PhysicalCubeDef mine
                && physical.binding() instanceof PhysicalCubeDef theirs
                && mine.facts().isPresent() && theirs.facts().isPresent()
                && mine.facts().get().source().equals(theirs.facts().get().source());
    }
}
