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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.calc.ResultStyle;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef;

/**
 * The commands of a cube's script that change cells, bound for one query: each assignment a pass of its
 * own in the order of the script, with the cells it covers -- per hierarchy the members its sets choose, a scope inside
 * another replacing what the outer one chooses on a hierarchy it names -- and its formula compiled; each freeze with
 * the pass it stands after. A set the query cannot resolve (a member the data has not) chooses no cell. The conditions
 * an assignment stands under are compiled and asked where the assignment is (a condition reads cells, which are loaded
 * only then).
 */
final class CellScript {

    /**
     * The cells of a command: per hierarchy the members it chooses, a hierarchy it does not name not narrowed; and per
     * hierarchy the ancestors of the chosen members, the cells the command's values sum up into.
     */
    record Cells(Map<Hierarchy, Set<Member>> members, Map<Hierarchy, Set<Member>> above) {

        static Cells of(Map<Hierarchy, Set<Member>> members) {
            Map<Hierarchy, Set<Member>> above = new LinkedHashMap<>();
            members.forEach((hierarchy, chosen) -> {
                Set<Member> ancestors = new LinkedHashSet<>();
                for (Member member : chosen) {
                    for (Member parent = member.getParentMember(); parent != null; parent = parent.getParentMember()) {
                        if (!ancestors.add(parent)) {
                            break;
                        }
                    }
                }
                ancestors.removeAll(chosen);
                above.put(hierarchy, ancestors);
            });
            return new Cells(members, above);
        }
    }

    /**
     * An assignment, bound: its pass, its cells, what it gives them, and its formula -- a calc, or the exception the
     * formula failed with, which is then the cells' error.
     */
    record Assignment(int pass, Cells cells, ScriptCommandDef.CellProperty property, Object formula,
            List<Object> conditions) {
    }

    /** A freeze: its cells keep the values they have after the assignments before it. */
    record Freeze(int pass, Cells cells) {
    }

    /** The value assignments, the last pass first. */
    final List<Assignment> values;
    /** The assignments of cell properties, the last pass first. */
    final List<Assignment> properties;
    final List<Freeze> freezes;

    private CellScript(List<Assignment> assignments, List<Freeze> freezes) {
        List<Assignment> values = new ArrayList<>();
        List<Assignment> properties = new ArrayList<>();
        for (Assignment assignment : assignments) {
            (assignment.property() == ScriptCommandDef.CellProperty.VALUE ? values : properties).add(assignment);
        }
        Collections.reverse(values);
        Collections.reverse(properties);
        this.values = List.copyOf(values);
        this.properties = List.copyOf(properties);
        this.freezes = List.copyOf(freezes);
    }

    /** The script bound at the default members of the query's cube. */
    static CellScript bind(List<ScriptCommandDef> commands, EvaluatorImpl evaluator) {
        EvaluatorImpl at = evaluator.push();
        for (CalculableMember member : evaluator.root.defaultMembers) {
            at.setContext(member);
        }
        Binding binding = new Binding(at);
        binding.walk(commands, new LinkedHashMap<>());
        return new CellScript(binding.assignments, binding.freezes);
    }

    private static final class Binding {

        private final EvaluatorImpl at;
        private final List<Assignment> assignments = new ArrayList<>();
        private final List<Freeze> freezes = new ArrayList<>();
        private final List<Object> conditions = new ArrayList<>();
        private int pass;

        Binding(EvaluatorImpl at) {
            this.at = at;
        }

        /** The commands under a scope; {@code scope} null where a set of an enclosing scope chose no cell. */
        void walk(List<ScriptCommandDef> commands, Map<Hierarchy, Set<Member>> scope) {
            for (ScriptCommandDef command : commands) {
                switch (command) {
                case ScriptCommandDef.Scope inner -> walk(inner.body(), narrowed(scope, inner.sets()));
                case ScriptCommandDef.Assignment assignment -> {
                    pass++;
                    Map<Hierarchy, Set<Member>> cells = assignment.toThis() ? scope
                            : narrowed(scope, assignment.target());
                    if (cells != null) {
                        assignments.add(new Assignment(pass, Cells.of(cells), assignment.property(),
                                compile(assignment.formula()), List.copyOf(conditions)));
                    }
                }
                case ScriptCommandDef.Freeze freeze -> {
                    Map<Hierarchy, Set<Member>> cells = freeze.sets().isEmpty() ? scope
                            : narrowed(scope, freeze.sets());
                    if (cells != null) {
                        freezes.add(new Freeze(pass, Cells.of(cells)));
                    }
                }
                // a condition reads cells: compiled here, asked where an assignment under it is
                case ScriptCommandDef.If condition -> {
                    conditions.add(compile(condition.condition()));
                    walk(condition.then(), scope);
                    conditions.remove(conditions.size() - 1);
                }
                }
            }
        }

        /** The scope with the members the sets choose in place of what it chose on their hierarchies. */
        private Map<Hierarchy, Set<Member>> narrowed(Map<Hierarchy, Set<Member>> scope, List<String> sets) {
            if (scope == null) {
                return null;
            }
            Map<Hierarchy, Set<Member>> chosen = new LinkedHashMap<>();
            for (String set : sets) {
                List<Member> members = members(set);
                if (members.isEmpty()) {
                    return null;
                }
                for (Member member : members) {
                    chosen.computeIfAbsent(member.getHierarchy(), h -> new LinkedHashSet<>()).add(member);
                }
            }
            Map<Hierarchy, Set<Member>> narrowed = new LinkedHashMap<>(scope);
            narrowed.putAll(chosen);
            return narrowed;
        }

        /** The members a set, a tuple or a member names, each member of a tuple in its own hierarchy. */
        private List<Member> members(String set) {
            List<Member> members = new ArrayList<>();
            try {
                Expression resolved = at.root.query.createValidator()
                        .validate(at.root.connection.parseExpression(set), false);
                Calc<?> calc = at.root.query.compileExpression(resolved, false, null);
                add(members, calc.evaluate(at));
            } catch (RuntimeException e) {
                // a member the data has not, as Analysis Services ignores it in a script: no cell
                return List.of();
            }
            return members;
        }

        private static void add(List<Member> members, Object value) {
            if (value instanceof Member member) {
                members.add(member);
            } else if (value instanceof Iterable<?> iterable) {
                for (Object item : iterable) {
                    add(members, item);
                }
            } else if (value instanceof Member[] tuple) {
                Collections.addAll(members, tuple);
            }
        }

        private Object compile(String formula) {
            try {
                Expression resolved = at.root.query.createValidator()
                        .validate(at.root.connection.parseExpression(formula), true);
                return at.root.query.compileExpression(resolved, true, ResultStyle.VALUE);
            } catch (RuntimeException e) {
                return e;
            }
        }
    }
}
