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
package org.eclipse.daanse.olap.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.metadata.FindingAssert.assertThatModel;

import java.util.List;

import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef.CellProperty;
import org.junit.jupiter.api.Test;

/** A cube's MDX script that changes cells is described in its order, and checked. */
class ACubeScriptIsDescribedTest {

    private static CatalogDef quota() {
        return Olap.catalog("Shop")
                .cube("Sales", c -> c
                        .dimension("Time", d -> d.hierarchy(h -> h.level("Year").level("Quarter")))
                        .measure("Quota")
                        .script(s -> s
                                .scope(List.of("[Time].[Time].[Year].&[2013]", "[Measures].[Quota]"), b -> b
                                        .assign("ParallelPeriod([Time].[Time].[Year], 1) * 1.35")
                                        .freeze(List.of())
                                        .assign(CellProperty.FORMAT_STRING, "\"#,#\""))
                                .assign(List.of("[Time].[Time].[Year].&[2011]", "[Measures].[Quota]"),
                                        CellProperty.VALUE, "\"NA\"")
                                .when("IsEmpty([Measures].[Quota])", t -> t.assign(List.of("[Measures].[Quota]"),
                                        CellProperty.FORMAT_STRING, "\"#;;;None\""))))
                .build();
    }

    @Test
    void theCommandsStandInTheOrderOfTheScript() {
        List<ScriptCommandDef> script = quota().cubes().get(0).script();
        assertThat(script).hasSize(3);
        ScriptCommandDef.Scope scope = (ScriptCommandDef.Scope) script.get(0);
        assertThat(scope.sets()).containsExactly("[Time].[Time].[Year].&[2013]", "[Measures].[Quota]");
        assertThat(scope.body()).hasSize(3);
        assertThat(((ScriptCommandDef.Assignment) scope.body().get(0)).toThis()).isTrue();
        assertThat(scope.body().get(1)).isEqualTo(new ScriptCommandDef.Freeze(List.of()));
        assertThat(((ScriptCommandDef.Assignment) scope.body().get(2)).property()).isEqualTo(CellProperty.FORMAT_STRING);
        assertThat(((ScriptCommandDef.Assignment) script.get(1)).target()).hasSize(2);
        assertThat(((ScriptCommandDef.If) script.get(2)).then()).hasSize(1);
    }

    @Test
    void aCubeWithoutAScriptHasNone() {
        assertThat(Olap.catalog("Shop").cube("Sales", c -> c.measure("Quota")).build().cubes().get(0).script())
                .isEmpty();
    }

    @Test
    void anAssignmentToThisOutsideAScopeIsReported() {
        assertThatModel(() -> Olap.catalog("Shop")
                .cube("Sales", c -> c.measure("Quota").script(s -> s.assign("1")))
                .build())
                .fails()
                .withProblem(DescriptionRules.M066, "catalog Shop / cube Sales / script Sales",
                        "an assignment to This stands in no scope");
    }

    @Test
    void aScopeWithoutASetIsReported() {
        assertThatModel(() -> Olap.catalog("Shop")
                .cube("Sales", c -> c.measure("Quota").script(s -> s.scope(List.of(), b -> b.assign("1"))))
                .build())
                .fails()
                .withProblem(DescriptionRules.M064, "catalog Shop / cube Sales / script Sales",
                        "a scope names no set, or an empty one");
    }
}
