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
import java.util.Map;

/**
 * A dimension usage a perspective shows (SSAS PerspectiveDimension), with the hierarchies of it that it shows; an empty
 * list shows them all. A perspective masks hierarchies, never single levels, as in SSAS.
 *
 * @param usage          the name of the dimension usage in the cube
 * @param hierarchies    the names of the hierarchies it shows; empty for all
 * @param defaultMembers the default member of a hierarchy within the perspective, by hierarchy name, as a unique name
 *                       (SSAS DefaultMember of a PerspectiveAttribute); empty for the hierarchies' own. No recorded
 *                       server uses one, so only the form is fixed here
 */
public record PerspectiveDimensionDef(String usage, List<String> hierarchies, Map<String, String> defaultMembers) {

    public PerspectiveDimensionDef {
        hierarchies = List.copyOf(hierarchies);
        defaultMembers = Map.copyOf(defaultMembers);
    }
}
