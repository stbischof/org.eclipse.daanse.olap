/*
* Copyright (c) 2024 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*
* Contributors:
*   SmartCity Jena - initial
*/
package org.eclipse.daanse.olap.api.element;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import org.eclipse.daanse.olap.api.action.OlapAction;

public interface DrillThroughAction extends OlapAction {

    /** Whether a DRILLTHROUGH without a RETURN clause uses it, on the cells it is offered on. */
    boolean getIsDefault();

    List<OlapElement> getOlapElements();

    /**
     * The name of the measure group on whose cells the action is offered, SSAS's {@code MeasureGroupMeasures("...")}
     * target; none = every cell.
     */
    default Optional<String> measureGroup() {
        return Optional.empty();
    }

    /** How many rows its statement returns at most (SSAS MaximumRows); none = the engine's bound. */
    default OptionalInt maximumRows() {
        return OptionalInt.empty();
    }

    /** The MDX condition under which a cell is offered the action, computed at the cell; none = always. */
    default Optional<String> condition() {
        return Optional.empty();
    }

    /** Whether {@link #getCaption()} is MDX to compute at the cell. */
    default boolean captionIsMdx() {
        return false;
    }

    /** When a client runs it, with the MDSCHEMA_ACTIONS INVOCATION code. */
    default TargetedAction.Invocation invocation() {
        return TargetedAction.Invocation.INTERACTIVE;
    }

}