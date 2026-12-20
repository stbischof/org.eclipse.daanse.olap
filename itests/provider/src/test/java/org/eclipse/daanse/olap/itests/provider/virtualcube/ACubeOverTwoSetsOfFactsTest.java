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
package org.eclipse.daanse.olap.itests.provider.virtualcube;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.testkit.result.MdxRun;
import org.eclipse.daanse.olap.testkit.result.ResultAssert;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A cube over two sets of facts: one cube, a measure group per set, each group reading its own facts -- what
 * Analysis Services calls a cube with two measure groups. It answers as a virtual cube over one cube per fact table
 * does (see {@link AVirtualCubeIsFoldedIntoMeasureGroupsTest}).
 *
 * <pre>
 * Trade (Product, Channel), no facts of its own
 *   group Sales over SalesFacts (Product, Channel): Sold   Tea/Web 10, Mug/Shop 7
 *   group Stock over StockFacts (Product):          OnHand Tea 100, Pot 5   -- leaves Channel empty, not standing
 * </pre>
 */
class ACubeOverTwoSetsOfFactsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
            .dimension("Channel", d -> d.hierarchy(h -> h.allMember("All Channel").level("Channel")))
            .cube("Trade", c -> c.dimension("Product").dimension("Channel")
                    .measure("Sales", "Sold", m -> { })
                    .measure("Stock", "OnHand", m -> { })
                    .measureGroup("Sales", g -> g.factSet("SalesFacts"))
                    .measureGroup("Stock", g -> g.factSet("StockFacts").dimension("Product")
                            .ignoreUnrelatedDimensions(false)))
            .build(), store -> store
                    .fact("SalesFacts").at("Product", "Tea").at("Channel", "Web").value("Sold", 10).add()
                    .fact("SalesFacts").at("Product", "Mug").at("Channel", "Shop").value("Sold", 7).add()
                    .fact("StockFacts").at("Product", "Tea").value("OnHand", 100).add()
                    .fact("StockFacts").at("Product", "Pot").value("OnHand", 5).add()));

    private static MeasureGroup group(Cube cube, String name) {
        return cube.getMeasureGroups().stream().filter(g -> g.getName().equals(name)).findFirst().orElseThrow();
    }

    /** Two groups over two sets of facts: neither stands for the other's rows, and some measure misses a dimension. */
    @Test
    void eachGroupReadsASetOfItsOwn(World world) {
        Cube trade = world.cube("Trade");

        assertThat(trade.getMeasureGroups()).extracting(MeasureGroup::getName).containsExactly("Sales", "Stock");
        assertThat(group(trade, "Sales").standsForTheSameFactsAs(group(trade, "Stock"))).isFalse();
        assertThat(group(trade, "Sales").standsForTheSameFactsAs(group(trade, "Sales"))).isTrue();
        assertThat(trade.hasMeasuresOfPartialReach()).isTrue();
    }

    /** A cell of a measure reads the facts of its group only; a product of one set has no value in the other. */
    @Test
    void aCellReadsTheFactsOfItsGroup(World world) {
        String mdx = "SELECT {[Measures].[Sold], [Measures].[OnHand]} ON 0, [Product].[Product].Members ON 1"
                + " FROM [Trade]";

        ResultAssert byProduct = assertThatMdx(world.run(mdx));
        byProduct.cell(on("Measures", "Sold"), on("Product", "Tea")).hasValue(10);
        byProduct.cell(on("Measures", "OnHand"), on("Product", "Tea")).hasValue(100);
        byProduct.cell(on("Measures", "Sold"), on("Product", "Mug")).hasValue(7);
        byProduct.cell(on("Measures", "OnHand"), on("Product", "Mug")).isEmpty();
        byProduct.cell(on("Measures", "Sold"), on("Product", "Pot")).isEmpty();
        byProduct.cell(on("Measures", "OnHand"), on("Product", "Pot")).hasValue(5);
        ResultAssert total = assertThatMdx(world.run("SELECT {[Measures].[Sold], [Measures].[OnHand]} ON 0 FROM [Trade]"));
        total.cell(on("Measures", "Sold")).hasValue(17);
        total.cell(on("Measures", "OnHand")).hasValue(105);
    }

    /** NON EMPTY keeps a row where either group has a fact: the members of both sets. */
    @Test
    void nonEmptyKeepsTheRowsOfBothSets(World world) {
        assertThatMdx(world.run("SELECT {[Measures].[Sold], [Measures].[OnHand]} ON 0,"
                + " NON EMPTY [Product].[Product].[Product].Members ON 1 FROM [Trade]"))
                .rows().hasNames("Tea", "Mug", "Pot");
    }

    /**
     * A dimension the group does not reach leaves its cell empty off the default member, as the group says; the
     * whole of the dimension is still what ValidMeasure reads.
     */
    @Test
    void aDimensionTheGroupDoesNotReachIsEmptyButValidMeasureReadsTheWhole(World world) {
        ResultAssert atWeb = assertThatMdx(world.run("WITH MEMBER [Measures].[Valid] AS"
                + " 'ValidMeasure([Measures].[OnHand])'"
                + " SELECT {[Measures].[OnHand], [Measures].[Valid], [Measures].[Sold]} ON 0 FROM [Trade]"
                + " WHERE [Channel].[Channel].[Web]"));
        atWeb.cell(on("Measures", "OnHand")).isEmpty();
        atWeb.cell(on("Measures", "Valid")).hasValue(105);
        atWeb.cell(on("Measures", "Sold")).hasValue(10);
    }

    /** The rows behind a cell are those of its measure's group, counted in its set of facts. */
    @Test
    void aDrillThroughReachesTheRowsOfTheGroup(Connection connection) {
        Cell sold = MdxRun.on(connection).mdx("SELECT {[Measures].[Sold]} ON 0 FROM [Trade]").onlyCell();
        Cell onHand = MdxRun.on(connection).mdx("SELECT {[Measures].[OnHand]} ON 0 FROM [Trade]"
                + " WHERE [Product].[Product].[Tea]").onlyCell();

        assertThat(sold.getDrillThroughCount()).isEqualTo(2);
        assertThat(onHand.getDrillThroughCount()).isEqualTo(1);
    }
}
