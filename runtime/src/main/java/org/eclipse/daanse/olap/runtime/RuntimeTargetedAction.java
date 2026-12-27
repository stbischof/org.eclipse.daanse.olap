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

import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.TargetedAction;

/** A standard or report action of a runtime cube, its targets resolved when the cube was bound. */
record RuntimeTargetedAction(String getName, String getCaption, String getDescription, TargetType targetType,
        List<OlapElement> targetElements, List<String> targetSets, Optional<String> condition,
        boolean captionIsMdx, Invocation invocation, Content content) implements TargetedAction {

    RuntimeTargetedAction {
        targetElements = List.copyOf(targetElements);
        targetSets = List.copyOf(targetSets);
    }
}
