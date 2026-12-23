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

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * StrToSet as SSAS has it: the string alone is enough -- the set takes the hierarchies its text names -- and CONSTRAINED
 * admits member names only, failing with SSAS's message otherwise. The form with hierarchies as further arguments
 * (Mondrian's) stays.
 */
class AStringReadAsASetTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade").cube("Sales", c -> c
            .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
            .dimension("Kind", d -> d.hierarchy(h -> h.level("Kind")))
            .measure("Amount")).build(), store -> {
                store.fact("Sales").at("Geo", "DE", "Jena").at("Kind", "A").value("Amount", 10).add();
                store.fact("Sales").at("Geo", "FR", "Lille").at("Kind", "B").value("Amount", 5).add();
            }));

    @Test
    void theStringAloneIsEnough(World world) {
        assertThatMdx(world.run("SELECT StrToSet(\"{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}\") ON 0 FROM [Sales]"))
                .cell(on("Geo", "DE")).hasValue(10);
        assertThatMdx(world.run("WITH MEMBER [Measures].[n] AS "
                + "Count(StrToSet(\"{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}\")) SELECT {[Measures].[n]} ON 0 FROM [Sales]"))
                .cell(on("Measures", "n")).hasValue(2);
    }

    @Test
    void tuplesAndFunctionsInTheStringAreRead(World world) {
        assertThatMdx(world.run("WITH MEMBER [Measures].[n] AS Count(StrToSet("
                + "\"CrossJoin([Geo].[Geo].[Country].Members, [Kind].[Kind].[Kind].Members)\")) "
                + "SELECT {[Measures].[n]} ON 0 FROM [Sales]")).cell(on("Measures", "n")).hasValue(4);
        assertThatMdx(world.run("WITH MEMBER [Measures].[n] AS Count(StrToSet(\"{([Geo].[Geo].[DE], [Kind].[Kind].[A])}\")) "
                + "SELECT {[Measures].[n]} ON 0 FROM [Sales]")).cell(on("Measures", "n")).hasValue(1);
    }

    /** A member or a tuple alone in the string is a set of one, as MDX turns a member into a set wherever a set is asked for. */
    @Test
    void aMemberOrATupleAloneIsASetOfOne(World world) {
        assertThatMdx(world.run("SELECT StrToSet(\"[Geo].[Geo].[FR]\") ON 0 FROM [Sales]")).cell(on("Geo", "FR")).hasValue(5);
        assertThatMdx(world.run("WITH MEMBER [Measures].[n] AS Count(StrToSet(\"([Geo].[Geo].[DE], [Kind].[Kind].[A])\")) "
                + "SELECT {[Measures].[n]} ON 0 FROM [Sales]")).cell(on("Measures", "n")).hasValue(1);
    }

    /** A set the query names in its WITH clause is found by its name in the string. */
    @Test
    void aNamedSetOfTheQueryIsFoundByItsName(World world) {
        assertThatMdx(world.run("WITH SET [Two] AS {[Geo].[Geo].[DE], [Geo].[Geo].[FR]} "
                + "MEMBER [Measures].[n] AS Count(StrToSet(\"[Two]\")) SELECT {[Measures].[n]} ON 0 FROM [Sales]"))
                .cell(on("Measures", "n")).hasValue(2);
    }

    @Test
    void constrainedAdmitsMemberNames(World world) {
        assertThatMdx(world.run("WITH MEMBER [Measures].[n] AS "
                + "Count(StrToSet(\"{[Geo].[Geo].[DE], [Geo].[Geo].[FR]}\", CONSTRAINED)) SELECT {[Measures].[n]} ON 0 FROM [Sales]"))
                .cell(on("Measures", "n")).hasValue(2);
    }

    @Test
    void constrainedRefusesAFunction(World world) {
        var outcome = world.run("SELECT StrToSet(\"[Geo].[Geo].[Country].Members\", CONSTRAINED) ON 0 FROM [Sales]");
        assertThat(outcome.failure()).get().extracting(Throwable::toString).asString()
                .contains("The restrictions imposed by the CONSTRAINED flag in the STRTOSET function were violated");
    }

    @Test
    void theFormWithHierarchiesStays(World world) {
        assertThatMdx(world.run("SELECT StrToSet(\"{[Geo].[Geo].[FR]}\", [Geo].[Geo]) ON 0 FROM [Sales]"))
                .cell(on("Geo", "FR")).hasValue(5);
    }

    /** A computed text gives no type before it runs; that call names its hierarchies (Mondrian's form), and says so. */
    @Test
    void aComputedTextNeedsItsHierarchies(World world) {
        var outcome = world.run("SELECT StrToSet(\"{\" || \"[Geo].[Geo].[DE]}\") ON 0 FROM [Sales]");
        assertThat(outcome.failure()).get().extracting(Throwable::toString).asString()
                .contains("needs the hierarchies of its result");
        assertThatMdx(world.run("SELECT StrToSet(\"{\" || \"[Geo].[Geo].[DE]}\", [Geo].[Geo]) ON 0 FROM [Sales]"))
                .cell(on("Geo", "DE")).hasValue(10);
    }
}
