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
package org.eclipse.daanse.olap.itests.function.text;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import java.util.Locale;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * UCase and LCase follow the locale of the connection (rule 5): umlauts, Cyrillic and Greek are
 * converted, non-letters, spaces and the empty text stay, under tr an i becomes a dotted I and an I a
 * dotless i, under de the sharp s becomes SS in UCase.
 */
class UCaseAndLCaseFollowTheLocaleTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("Parent").level("Child")))
                    .measure("X")
                    .calculatedMember("Nil", "IIf(1 = 0, \"x\", NULL)", m -> m.hierarchy("[Measures]")))
            .build(), store -> store
                    .fact("Sales").at("H", "p", "Alpha Beta").value("X", 1).add()
                    .fact("Sales").at("H", "p", "Beta").value("X", 2).add()
                    .fact("Sales").at("H", "p", "gamma").value("X", 4).add()
                    .fact("Sales").at("H", "p", "aBc").value("X", 8).add()
                    .fact("Sales").at("H", "q", "Abe").value("X", 16).add()
                    .fact("Sales").at("H", "q", "xyz").value("X", 32).add()));

    private static final String CHILDREN = "[H].[H].[Child].Members";

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    private static void value(World world, String formula, Object expected) {
        if (expected == null) {
            assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).isEmpty();
        } else {
            assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasValue(expected);
        }
    }

    private static void error(World world, String formula, String part) {
        assertThatMdx(world.run(asked(formula))).cell(on("Measures", "Asked")).hasErrorContaining(part);
    }

    private static String under(World world, Locale locale, String formula) {
        var c = world.connection(locale);
        return String.valueOf(c.execute(c.parseQuery(asked(formula))).getCell(new int[] { 0 }).getValue());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "en | UCase(\"abc\")         | ABC",
            "en | UCase(\"äöü\")         | ÄÖÜ",
            "en | UCase(\"привет\")      | ПРИВЕТ",
            "en | UCase(\"αβγ\")         | ΑΒΓ",
            "en | UCase(\"a-1 b\")       | A-1 B",
            "en | UCase(\"\")            | ''",
            "en | LCase(\"ÄÖÜ\")         | äöü",
            "de | UCase(\"straße\")      | STRASSE",
            "tr | UCase(\"istanbul\")    | İSTANBUL",
            "tr | LCase(\"ISTANBUL\")    | ıstanbul",
            "en | LCase(\"ISTANBUL\")    | istanbul" })
    void byLocaleAndText(String locale, String call, String expected, World world) {
        Assertions.assertThat(under(world, Locale.forLanguageTag(locale), call)).isEqualTo(expected);
    }

    /** As a filter, UCase(Name) = "ABC" keeps exactly the member of mixed spelling. */
    @Test
    void asAFilter(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[X]} ON 0, Filter(" + CHILDREN + ", UCase([H].[H].CurrentMember.Name) = \"ABC\") ON 1 FROM [Sales]"))
                .rows().hasNames("aBc");
    }
}
