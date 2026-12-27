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
package org.eclipse.daanse.olap.evaluator;

import java.util.List;

import java.util.Locale;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef;

/** A cube whose MDX script changes cells: the commands of its description, in their order. */
public interface ScriptedCube {

    /** The commands that change cells; empty where the cube has no script. */
    List<ScriptCommandDef> script();

    /**
     * Whether a value assignment of the script may reach the measure: one under scopes and a target whose sets name
     * measures, this one among them, or name none at all (then every measure). Read from the text of the sets, as
     * the native evaluation asks it before a query binds the script; a measure it reaches is not empty with its facts
     * (months below the granularity of the quota have values, no facts).
     */
    default boolean assignsValues(Member measure) {
        // compared without blanks on both sides: a set may write [Measures].[Unit Sales] or [Measures]. [Unit Sales]
        return assigns(script(), measure.getUniqueName().toLowerCase(Locale.ROOT).replaceAll("\\s+", ""),
                false, false);
    }

    private static boolean assigns(List<ScriptCommandDef> commands, String measure, boolean named, boolean includes) {
        for (ScriptCommandDef command : commands) {
            switch (command) {
            case ScriptCommandDef.Scope scope -> {
                boolean inner = named || namesMeasures(scope.sets());
                boolean in = namesMeasures(scope.sets()) ? includes(scope.sets(), measure) : includes;
                if (assigns(scope.body(), measure, inner, in)) {
                    return true;
                }
            }
            case ScriptCommandDef.Assignment assignment -> {
                if (assignment.property() != ScriptCommandDef.CellProperty.VALUE) {
                    continue;
                }
                boolean byTarget = !assignment.toThis() && namesMeasures(assignment.target());
                if (byTarget ? includes(assignment.target(), measure) : !named || includes) {
                    return true;
                }
            }
            case ScriptCommandDef.If condition -> {
                if (assigns(condition.then(), measure, named, includes)) {
                    return true;
                }
            }
            case ScriptCommandDef.Freeze freeze -> {
            }
            }
        }
        return false;
    }

    private static boolean namesMeasures(List<String> sets) {
        return sets.stream().anyMatch(set -> set.toLowerCase(Locale.ROOT).contains("[measures]"));
    }

    private static boolean includes(List<String> sets, String measure) {
        for (String set : sets) {
            String text = set.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            if (text.contains(measure) || text.contains("[measures].members") || text.contains("[measures].allmembers")) {
                return true;
            }
        }
        return false;
    }
}
