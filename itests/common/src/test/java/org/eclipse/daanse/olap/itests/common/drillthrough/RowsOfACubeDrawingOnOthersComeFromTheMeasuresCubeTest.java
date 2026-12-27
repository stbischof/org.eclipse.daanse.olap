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

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The rows behind a cell of a cube that draws on others come from the cube the measure's facts live in.
 *
 * <pre>
 * Kind   Sold (Sales)        Returned (Returns)
 * F      1 + 2 = 3, 2 facts  8,            1 fact
 * M      4,         1 fact   16 + 32 = 48, 2 facts
 * </pre>
 *
 * Each base cube carries a hierarchy of its own besides the shared one, so a drill-through that read the
 * wrong cube would find no facts at all, and one that ignored the shared member would read three rows where
 * there are two. The amounts are powers of two, so the value of a cell names its facts exactly.
 *
 * <p>A field of the other base cube is a column all the same -- it was asked for -- and it has no value for
 * these rows, so it stands there empty.
 */
class RowsOfACubeDrawingOnOthersComeFromTheMeasuresCubeTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .dimension("Kind", d -> d.hierarchy(h -> h.allMember("All Kind").level("Kind")))
            .cube("Sales", c -> c
                    .dimension("Kind")
                    .dimension("Shop", d -> d.hierarchy(h -> h.allMember("All Shop").level("Shop")))
                    .measure("Sold"))
            .cube("Returns", c -> c
                    .dimension("Kind")
                    .dimension("Reason", d -> d.hierarchy(h -> h.allMember("All Reason").level("Reason")))
                    .measure("Returned"))
            .virtualCube("Net", v -> v.cube("Sales").cube("Returns").dimension("Kind")
                    .measure("Sales", "Sold").measure("Returns", "Returned"))
            .build(), store -> store
                    .fact("Sales").at("Kind", "F").at("Shop", "s1").value("Sold", 1).add()
                    .fact("Sales").at("Kind", "F").at("Shop", "s2").value("Sold", 2).add()
                    .fact("Sales").at("Kind", "M").at("Shop", "s1").value("Sold", 4).add()
                    .fact("Returns").at("Kind", "F").at("Reason", "r1").value("Returned", 8).add()
                    .fact("Returns").at("Kind", "M").at("Reason", "r1").value("Returned", 16).add()
                    .fact("Returns").at("Kind", "M").at("Reason", "r2").value("Returned", 32).add()));

    private static Cell cell(World world, String mdx) {
        Connection connection = world.connection();
        return connection.execute(connection.parseQuery(mdx)).getCell(new int[] { 0 });
    }

    /** A measure of one base cube reads its own facts, counted in the cube drawing on both. */
    @Test
    void aMeasureReadsTheFactsOfItsOwnCube(World world) {
        Cell sold = cell(world, "SELECT {[Measures].[Sold]} ON 0 FROM [Net]");

        assertThat(sold.getValue()).isEqualTo(7.0);
        assertThat(sold.canDrillThrough()).isTrue();
        assertThat(sold.getDrillThroughCount()).isEqualTo(3);
    }

    /** The other measure reads the other cube's facts, which are as many but not the same. */
    @Test
    void theOtherMeasureReadsTheOtherCubesFacts(World world) {
        Cell returned = cell(world, "SELECT {[Measures].[Returned]} ON 0 FROM [Net]");

        assertThat(returned.getValue()).isEqualTo(56.0);
        assertThat(returned.getDrillThroughCount()).isEqualTo(3);
    }

    /** A member of the shared hierarchy restricts the rows in whichever cube they are read from. */
    @Test
    void aMemberOfTheSharedHierarchyRestrictsBothWays(World world) {
        assertThat(cell(world, "SELECT {[Measures].[Sold]} ON 0 FROM [Net] WHERE [Kind].[Kind].[F]")
                .getDrillThroughCount()).isEqualTo(2);
        assertThat(cell(world, "SELECT {[Measures].[Returned]} ON 0 FROM [Net] WHERE [Kind].[Kind].[F]")
                .getDrillThroughCount()).isEqualTo(1);
        assertThat(cell(world, "SELECT {[Measures].[Returned]} ON 0 FROM [Net] WHERE [Kind].[Kind].[M]")
                .getDrillThroughCount()).isEqualTo(2);
    }

    /** A set of the shared hierarchy that leaves one kind out restricts to the other. */
    @Test
    void aSetThatLeavesOneKindOutRestrictsToTheOther(World world) {
        assertThat(cell(world, "SELECT {[Measures].[Returned]} ON 0 FROM [Net] "
                + "WHERE {[Kind].[Kind].[M]}").getDrillThroughCount()).isEqualTo(2);
    }

    /** The values of the rows are the facts of that cube, read under the columns asked for. */
    @Test
    void theRowsAreTheFactsOfThatCube(World world) throws Exception {
        String mdx = "DRILLTHROUGH SELECT {[Measures].[Sold]} ON 0 FROM [Net] WHERE [Kind].[Kind].[F] "
                + "RETURN [Shop].[Shop].[Shop], [Measures].[Sold]";
        List<String> rows = new ArrayList<>();
        Connection connection = world.connection();
        try (ResultSet found = connection.createStatement()
                .executeQuery(connection.parseStatement(mdx), Optional.empty(), null)) {
            while (found.next()) {
                rows.add(found.getString(1) + "=" + found.getDouble(2));
            }
        }

        assertThat(rows).containsExactly("s1=1.0", "s2=2.0");
    }

    /**
     * A field of the other base cube was asked for, so it is a column -- and it has no value for these
     * rows, so every one of them leaves it empty.
     */
    @Test
    void aFieldOfTheOtherCubeIsAnEmptyColumn(World world) throws Exception {
        String mdx = "DRILLTHROUGH SELECT {[Measures].[Sold]} ON 0 FROM [Net] "
                + "RETURN [Reason].[Reason].[Reason], [Measures].[Sold]";
        Connection connection = world.connection();
        try (ResultSet found = connection.createStatement()
                .executeQuery(connection.parseStatement(mdx), Optional.empty(), null)) {
            assertThat(found.getMetaData().getColumnCount()).isEqualTo(2);
            assertThat(found.getMetaData().getColumnLabel(1)).isEqualTo("Reason");
            int seen = 0;
            while (found.next()) {
                assertThat(found.getObject(1)).isNull();
                seen++;
            }
            assertThat(seen).isEqualTo(3);
        }
    }
}
