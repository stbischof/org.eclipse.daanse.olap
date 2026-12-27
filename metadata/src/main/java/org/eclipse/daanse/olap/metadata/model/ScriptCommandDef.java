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
 * A command of a cube's MDX script that changes cells, as Analysis Services runs it: a scope, an
 * assignment, a freeze or a condition, in the order of the script. Sets, formulas and conditions are MDX text, bound
 * per query; each assignment is a pass of its own, a later one over an earlier one where they cover the same cells.
 */
public sealed interface ScriptCommandDef {

    /**
     * {@code SCOPE (sets); body END SCOPE}: the commands of the body work on the cells the sets choose, each set
     * choosing members of its hierarchy; a scope inside another replaces what the outer one chooses on a hierarchy it
     * names and keeps the rest.
     */
    record Scope(List<String> sets, List<ScriptCommandDef> body) implements ScriptCommandDef {

        public Scope {
            sets = List.copyOf(sets);
            body = List.copyOf(body);
        }
    }

    /**
     * {@code target = formula}: the cells of the target take the formula's value, or the cell property it names.
     *
     * @param target the sets or the tuple left of the {@code =}; empty for {@code This}, the cells of the scope
     */
    record Assignment(List<String> target, CellProperty property, String formula) implements ScriptCommandDef {

        public Assignment {
            target = List.copyOf(target);
        }

        /** Whether the assignment is to {@code This}, the cells of its scope. */
        public boolean toThis() {
            return target.isEmpty();
        }
    }

    /**
     * {@code FREEZE (sets)}: the cells the sets choose within the scope keep the values they have at this point of the
     * script; no later assignment changes them, nor what it sums up into them. Empty sets freeze the cells of the scope.
     */
    record Freeze(List<String> sets) implements ScriptCommandDef {

        public Freeze {
            sets = List.copyOf(sets);
        }
    }

    /** {@code IF condition THEN commands END IF}: the commands hold where the condition holds, asked once per query. */
    record If(String condition, List<ScriptCommandDef> then) implements ScriptCommandDef {

        public If {
            then = List.copyOf(then);
        }
    }

    /** What an assignment gives a cell: its value or one of its properties. */
    enum CellProperty {
        VALUE, FORMAT_STRING, LANGUAGE, BACK_COLOR, FORE_COLOR, FONT_NAME, FONT_SIZE, FONT_FLAGS, NON_EMPTY_BEHAVIOR
    }
}
