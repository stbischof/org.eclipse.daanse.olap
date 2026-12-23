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

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.result.Coord;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * StrToMember as SSAS has it (.4): {@code StrToMember(Member_Name [, CONSTRAINED])} -- under CONSTRAINED the text names
 * a member and nothing else, refused in SSAS's wording; without it the text stays a name path.
 */
class AStringReadAsAMemberTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Trade").cube("Sales", c -> c
            .dimension("Geo", d -> d.hierarchy(h -> h.level("Country").level("City")))
            .measure("Amount")).build(), store -> {
                store.fact("Sales").at("Geo", "DE", "Jena").value("Amount", 10).add();
                store.fact("Sales").at("Geo", "FR", "Lille").value("Amount", 5).add();
            }));

    private static String valueOf(String member) {
        return "SELECT {[Measures].[Amount]} ON 0, {" + member + "} ON 1 FROM [Sales]";
    }

    private static Object cell(World world, String member) {
        var outcome = world.run(valueOf(member));
        return outcome.view().orElseThrow(() -> new AssertionError(outcome.failure().orElse(null)))
                .cell(Coord.of(0, 0)).orElseThrow().value();
    }

    private static String failure(World world, String member) {
        var outcome = world.run(valueOf(member));
        return outcome.failure().map(Throwable::toString).orElseThrow(() -> new AssertionError("no failure: " + member));
    }

    @Test
    void constrainedAdmitsAMemberName(World world) {
        assertThat(cell(world, "StrToMember(\"[Geo].[Geo].[DE]\", CONSTRAINED)")).isEqualTo(10.0);
        assertThat(cell(world, "StrToMember(\"[Geo].[Geo].[FR].[Lille]\", CONSTRAINED)")).isEqualTo(5.0);
    }

    @Test
    void constrainedRefusesAFunctionInSsasWording(World world) {
        assertThat(failure(world, "StrToMember(\"[Geo].[Geo].[Jena].Parent\", CONSTRAINED)"))
                .contains("The restrictions imposed by the CONSTRAINED flag in the STRTOMEMBER function were violated");
    }

    /**
     * Without CONSTRAINED the text is read as a name path: {@code .Parent} is a further name segment, not found. SSAS
     * would evaluate the text as an expression there -- a difference of its own.
     */
    @Test
    void withoutConstrainedTheTextIsReadAsANamePath(World world) {
        assertThat(cell(world, "StrToMember(\"[Geo].[Geo].[DE]\")")).isEqualTo(10.0);
        assertThat(failure(world, "StrToMember(\"[Geo].[Geo].[DE].Parent\")"))
                .doesNotContain("CONSTRAINED").contains("not found");
    }

    @Test
    void aSecondArgumentOtherThanConstrainedDoesNotResolve(World world) {
        assertThat(failure(world, "StrToMember(\"[Geo].[Geo].[DE]\", [Geo].[Geo])")).contains("StrToMember");
    }
}
