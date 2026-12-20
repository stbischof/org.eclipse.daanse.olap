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

import java.util.List;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.testkit.world.OlapExtension;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A virtual cube is a cube with a measure group per set of facts it reads, the way Analysis Services shows any cube:
 * one group per group of a base cube it takes measures from, named like that group, reaching what the base cube
 * reaches, and leaving unrelated dimensions standing where the cube usage says so -- not where the base group does.
 *
 * <pre>
 * Sales (Product, Channel)  group Retail: Sold, Units   Retail itself does not ignore unrelated dimensions
 * Stock (Product, Store)    group Stock:  OnHand        Stock itself does (the default)
 * Both = Sales (usage ignores unrelated dimensions) + Stock (usage does not), over Product, Channel, Store
 * </pre>
 */
class AVirtualCubeIsFoldedIntoMeasureGroupsTest {

    @RegisterExtension
    static OlapExtension olap = OlapExtension.of(World.of(Olap.catalog("Shop")
            .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
            .dimension("Channel", d -> d.hierarchy(h -> h.allMember("All Channel").level("Channel")))
            .dimension("Store", d -> d.hierarchy(h -> h.allMember("All Store").level("Store")))
            .cube("Sales", c -> c.dimension("Product").dimension("Channel")
                    .measure("Retail", "Sold", m -> { }).measure("Retail", "Units", m -> { })
                    .measureGroup("Retail", g -> g.ignoreUnrelatedDimensions(false)))
            .cube("Stock", c -> c.dimension("Product").dimension("Store").measure("OnHand"))
            .virtualCube("Both", v -> v.cube("Sales", true).cube("Stock", false)
                    .dimension("Product").dimension("Channel").dimension("Store")
                    .measure("Sales", "Sold").measure("Sales", "Units").measure("Stock", "OnHand"))
            .build(), store -> store
                    .fact("Sales").at("Product", "Tea").at("Channel", "Web").value("Sold", 10).value("Units", 1).add()
                    .fact("Sales").at("Product", "Mug").at("Channel", "Shop").value("Sold", 7).value("Units", 2).add()
                    .fact("Stock").at("Product", "Tea").at("Store", "S1").value("OnHand", 100).add()));

    private static MeasureGroup group(Cube cube, String name) {
        return cube.getMeasureGroups().stream().filter(g -> g.getName().equals(name)).findFirst().orElseThrow();
    }

    private static Dimension dimension(Cube cube, String name) {
        return cube.getDimensions().stream().filter(d -> d.getName().equals(name)).findFirst().orElseThrow();
    }

    private static List<String> names(List<Member> members) {
        return members.stream().map(Member::getName).toList();
    }

    /** One group per group of a base cube, named like it, shown by the folded cube, holding the measures taken. */
    @Test
    void aGroupPerGroupOfABaseCubeNamedLikeIt(World world) {
        Cube both = world.cube("Both");

        assertThat(both.getMeasureGroups()).extracting(MeasureGroup::getName).containsExactly("Retail", "Stock");
        assertThat(group(both, "Retail").getCube()).isSameAs(both);
        assertThat(names(group(both, "Retail").getMeasures())).containsExactly("Sold", "Units");
        assertThat(names(group(both, "Stock").getMeasures())).containsExactly("OnHand");
        Measure sold = (Measure) both.getMeasures().stream().filter(m -> m.getName().equals("Sold")).findFirst()
                .orElseThrow();
        assertThat(sold.getMeasureGroup()).containsSame(group(both, "Retail"));
        assertThat(sold.measureGroup()).contains("Retail");
    }

    /** A group reaches what its base cube reaches, and the measures dimension. */
    @Test
    void aGroupReachesWhatItsBaseCubeReaches(World world) {
        Cube both = world.cube("Both");
        MeasureGroup retail = group(both, "Retail");
        MeasureGroup stock = group(both, "Stock");

        assertThat(retail.reaches(dimension(both, "Product"))).isTrue();
        assertThat(retail.reaches(dimension(both, "Channel"))).isTrue();
        assertThat(retail.reaches(dimension(both, "Store"))).isFalse();
        assertThat(stock.reaches(dimension(both, "Store"))).isTrue();
        assertThat(stock.reaches(dimension(both, "Channel"))).isFalse();
        assertThat(stock.reaches(dimension(both, "Measures"))).isTrue();
    }

    /**
     * What stays standing is the cube usage's word, not the base group's, either way: Retail leaves Store standing
     * in Both and nothing in Sales, Stock the other way round.
     */
    @Test
    void theCubeUsageSaysWhatStaysStanding(World world) {
        assertThat(group(world.cube("Both"), "Retail").ignoreUnrelatedDimensions()).isTrue();
        assertThat(group(world.cube("Both"), "Stock").ignoreUnrelatedDimensions()).isFalse();
        assertThat(group(world.cube("Sales"), "Retail").ignoreUnrelatedDimensions()).isFalse();
        assertThat(group(world.cube("Stock"), "Stock").ignoreUnrelatedDimensions()).isTrue();

        assertThatMdx(world.run("SELECT {[Measures].[Sold], [Measures].[OnHand]} ON 0 FROM [Both] "
                + "WHERE [Store].[Store].[S1]")).cell(on("Measures", "Sold")).hasValue(17);
        assertThatMdx(world.run("SELECT {[Measures].[Sold], [Measures].[OnHand]} ON 0 FROM [Both] "
                + "WHERE [Channel].[Channel].[Web]")).cell(on("Measures", "OnHand")).isEmpty();
    }

    /** The folded group and the base cube's group read the same rows; the other base cube's group does not. */
    @Test
    void aFoldedGroupStandsForTheFactsOfItsBaseGroup(World world) {
        MeasureGroup folded = group(world.cube("Both"), "Retail");

        assertThat(folded.standsForTheSameFactsAs(group(world.cube("Sales"), "Retail"))).isTrue();
        assertThat(folded.standsForTheSameFactsAs(group(world.cube("Stock"), "Stock"))).isFalse();
        assertThat(world.cube("Sales").getMeasureGroups()).extracting(MeasureGroup::getName).containsExactly("Retail");
    }
}
