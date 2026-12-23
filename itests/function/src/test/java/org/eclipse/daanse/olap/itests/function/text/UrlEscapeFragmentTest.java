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
package org.eclipse.daanse.olap.itests.function.text;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * UrlEscapeFragment escapes a text for a URL the way SSAS does: letters,
 * digits and : ' ! * ( ) ~ - _ . / stay, every other character becomes %xx in lower-case hex of its UTF-8 bytes; an
 * empty text stays empty, NULL is an error cell. A report action passes a member's unique name through it.
 */
class UrlEscapeFragmentTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("Parent").level("Child")))
                    .measure("X"))
            .build(), store -> store
                    .fact("Sales").at("H", "q", "x y").value("X", 32).add()));

    private static String asked(String formula) {
        return "WITH MEMBER [Measures].[Asked] AS '" + formula.replace("'", "''")
                + "' SELECT {[Measures].[Asked]} ON 0 FROM [Sales]";
    }

    @Test
    void everyCharacterOutsideTheSafeOnesIsEscapedInLowerCaseHex(World world) {
        assertThatMdx(world.run(asked(
                "UrlEscapeFragment(\"a:b?c=d#e+f%g'h,i;j@k!l*m(n)o$p~q-r_s.t/u\\v\"\"w<x>y{z}|^`äé\")")))
                .cell(on("Measures", "Asked"))
                .hasValue("a:b%3fc%3dd%23e%2bf%25g'h%2ci%3bj%40k!l*m(n)o%24p~q-r_s.t/u%5cv%22w%3cx%3ey%7bz%7d%7c%5e%60%c3%a4%c3%a9");
    }

    @Test
    void aMembersUniqueNameIsEscapedAsAReportParameter(World world) {
        assertThatMdx(world.run(asked("UrlEscapeFragment([H].[H].[q].[x y].UniqueName)")))
                .cell(on("Measures", "Asked")).hasValue("%5bH%5d.%5bH%5d.%5bq%5d.%5bx%20y%5d");
    }

    @Test
    void anEmptyTextStaysEmpty(World world) {
        assertThatMdx(world.run(asked("UrlEscapeFragment(\"\")"))).cell(on("Measures", "Asked")).hasValue("");
    }

    @Test
    void nullIsAnErrorCell(World world) {
        assertThatMdx(world.run(asked("UrlEscapeFragment(NULL)"))).cell(on("Measures", "Asked"))
                .hasErrorContaining("The parameter for UrlEscapeFragment should be a string");
    }
}
