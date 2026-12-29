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
package org.eclipse.daanse.olap.metadata.model;

import java.util.List;

/**
 * A measure group a perspective shows (SSAS PerspectiveMeasureGroup), with the measures of it that it shows; an empty
 * list shows them all.
 *
 * @param group    the name of the measure group in the cube
 * @param measures the names of the stored measures it shows; empty for all
 */
public record PerspectiveMeasureGroupDef(String group, List<String> measures) {

    public PerspectiveMeasureGroupDef {
        measures = List.copyOf(measures);
    }
}
