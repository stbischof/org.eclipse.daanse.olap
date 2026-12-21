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
package org.eclipse.daanse.olap.itests.common.drillthrough;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A drill-through statement written back as text reads as the same statement.
 *
 * <p>The row window and the fields asked for are part of the statement, so they have to survive the way
 * back into text. A statement that names no field must not grow an empty {@code RETURN} on the way, because
 * what comes out has to go in again.
 */
class ADrillThroughWrittenBackReadsAsItselfTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .measure("Amount"))
            .build(), store -> store
                    .fact("Sales").at("Geo", "A").value("Amount", 1).add()
                    .fact("Sales").at("Geo", "B").value("Amount", 2).add()));

    /** The statement this text parses to, written back out as text. */
    private static String writtenBack(World world, String mdx) {
        Connection connection = world.connection();
        StringWriter out = new StringWriter();
        try (PrintWriter pw = new PrintWriter(out)) {
            connection.parseStatement(mdx).unparse(pw);
        }
        return out.toString();
    }

    /** With fields named, the text carries the window and the fields. */
    @Test
    void withFieldsTheTextCarriesWindowAndFields(World world) {
        String text = writtenBack(world, "DRILLTHROUGH MAXROWS 5 FIRSTROWSET 2 "
                + "SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "RETURN [Geo].[Geo].[Country], [Measures].[Amount]");

        assertThat(text).startsWith("DRILLTHROUGH").contains("MAXROWS 5").contains("FIRSTROWSET 2")
                .contains("RETURN").contains("Country").contains("Amount");
    }

    /** With fields named, what comes out goes in again and reads the same. */
    @Test
    void withFieldsItReadsAsItself(World world) {
        String mdx = "DRILLTHROUGH MAXROWS 5 FIRSTROWSET 2 SELECT {[Measures].[Amount]} ON 0 FROM [Sales] "
                + "RETURN [Geo].[Geo].[Country], [Measures].[Amount]";
        String once = writtenBack(world, mdx);

        assertThat(writtenBack(world, once)).isEqualTo(once);
    }

    /** Without fields named, no empty RETURN appears, because such a text would not read back. */
    @Test
    void withoutFieldsNoEmptyReturnAppears(World world) {
        String text = writtenBack(world, "DRILLTHROUGH MAXROWS 5 SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");

        assertThat(text).doesNotContain("RETURN");
    }

    /** Without fields named, what comes out goes in again too. */
    @Test
    void withoutFieldsItReadsAsItself(World world) {
        String once = writtenBack(world, "DRILLTHROUGH MAXROWS 5 SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");

        assertThat(writtenBack(world, once)).isEqualTo(once);
    }

    /** A statement with no window at all keeps none on the way back. */
    @Test
    void withNoWindowNoneAppears(World world) {
        String text = writtenBack(world, "DRILLTHROUGH SELECT {[Measures].[Amount]} ON 0 FROM [Sales]");

        assertThat(text).doesNotContain("MAXROWS").doesNotContain("FIRSTROWSET").doesNotContain("RETURN");
    }
}
