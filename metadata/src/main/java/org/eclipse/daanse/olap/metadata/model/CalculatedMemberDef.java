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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A member computed by an MDX formula.
 *
 * @param hierarchy    MDX text naming the hierarchy it belongs to, {@code [Measures]} for a measure
 * @param parent       MDX text naming its parent member; {@code null} for a root
 * @param formula      the MDX expression
 * @param formatString {@code null} for the default format
 * @param solveOrder   precedence among intersecting calculated members
 * @param properties   further member properties, as MDX expressions by name
 * @param measureGroup the measure group a calculated measure is shown with (Analysis Services' associated measure
 *                     group); {@code null} for none. It says where a client lists the measure, not which facts it
 *                     reads -- a formula reads what it names
 */
public record CalculatedMemberDef(String name, String hierarchy, String parent, String formula,
        String formatString, int solveOrder, Map<String, String> properties, LocalizedText displayFolder,
        ElementInfo info, String measureGroup) {

    public CalculatedMemberDef {
        // in the order given: a property clause is written out in it
        properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
    }

    /** A calculated member shown with no measure group of its own. */
    public CalculatedMemberDef(String name, String hierarchy, String parent, String formula, String formatString,
            int solveOrder, Map<String, String> properties, LocalizedText displayFolder, ElementInfo info) {
        this(name, hierarchy, parent, formula, formatString, solveOrder, properties, displayFolder, info, null);
    }
}
