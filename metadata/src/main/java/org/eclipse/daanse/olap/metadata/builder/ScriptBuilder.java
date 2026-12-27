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
package org.eclipse.daanse.olap.metadata.builder;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef.CellProperty;

/**
 * The commands of a cube's MDX script that change cells, in their order:
 * {@code script(s -> s.scope(List.of("[Measures].[Quota]"), b -> b.assign("[Measures].[Sales] * 1.35")))}.
 */
public final class ScriptBuilder {

    private final List<ScriptCommandDef> commands = new ArrayList<>();

    ScriptBuilder() {
    }

    /** A scope over the sets, its commands given by {@code body}. */
    public ScriptBuilder scope(List<String> sets, Consumer<ScriptBuilder> body) {
        ScriptBuilder inner = new ScriptBuilder();
        body.accept(inner);
        commands.add(new ScriptCommandDef.Scope(sets, inner.build()));
        return this;
    }

    /** {@code This = formula}: the cells of the scope take the formula's value. */
    public ScriptBuilder assign(String formula) {
        return assign(List.of(), CellProperty.VALUE, formula);
    }

    /** {@code property(This) = formula}. */
    public ScriptBuilder assign(CellProperty property, String formula) {
        return assign(List.of(), property, formula);
    }

    /** {@code property(target) = formula}, the target the sets or the tuple left of the {@code =}. */
    public ScriptBuilder assign(List<String> target, CellProperty property, String formula) {
        commands.add(new ScriptCommandDef.Assignment(target, property, formula));
        return this;
    }

    /** {@code FREEZE (sets)}; no sets freeze the cells of the scope. */
    public ScriptBuilder freeze(List<String> sets) {
        commands.add(new ScriptCommandDef.Freeze(sets));
        return this;
    }

    /** {@code IF condition THEN … END IF}. */
    public ScriptBuilder when(String condition, Consumer<ScriptBuilder> then) {
        ScriptBuilder inner = new ScriptBuilder();
        then.accept(inner);
        commands.add(new ScriptCommandDef.If(condition, inner.build()));
        return this;
    }

    /** A command read elsewhere, as it stands. */
    public ScriptBuilder command(ScriptCommandDef command) {
        commands.add(command);
        return this;
    }

    List<ScriptCommandDef> build() {
        return List.copyOf(commands);
    }
}
