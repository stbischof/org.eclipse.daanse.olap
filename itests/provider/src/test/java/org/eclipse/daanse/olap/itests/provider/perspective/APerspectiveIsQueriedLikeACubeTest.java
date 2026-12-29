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
package org.eclipse.daanse.olap.itests.provider.perspective;

import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.assertThatMdx;
import static org.eclipse.daanse.olap.testkit.result.ResultAssertions.on;

import org.assertj.core.api.Assertions;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A perspective is queried by its name as if it were a cube, and the query reads the cube. What it changes is
 * what Analysis Services changes: the measures default to its default measure, and a stored measure it does
 * not show falls off the axes, silently and wherever it came from. A calculated measure it does not show, its
 * hidden sets, the slicer and the formulas stay as in the cube; a name that is not there fails as in the
 * cube, and a role that may not see the cube does not see the perspective.
 */
class APerspectiveIsQueriedLikeACubeTest {

    /**
     * Sales: Amount and Count, the cube defaulting to Count; the calculated measures Twice (hidden in the perspective)
     * and Half (shown); a set Top the perspective does not show. Direct shows Amount and Half and defaults to Amount.
     */
    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .measure("Amount").measure("Count").defaultMeasure("Count")
                    .calculatedMember("Twice", "[Measures].[Count] * 2")
                    .calculatedMember("Half", "[Measures].[Amount] / 2")
                    .namedSet("Top", "{[Geo].[Geo].[DE]}"))
            .cube("Stock", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .measure("OnHand"))
            .perspective("Direct", p -> p.cube("Sales").defaultMeasure("Amount").measureGroup("Sales", "Amount")
                    .calculatedMember("Half"))
            .role("Stockkeeper", r -> r.cube("Stock", Access.Cube.ALL))
            .build();

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE").value("Amount", 10).value("Count", 1).add()
                .fact("Sales").at("Geo", "FR").value("Amount", 30).value("Count", 3).add()
                .fact("Stock").at("Geo", "DE").value("OnHand", 5).add());
    }

    @Test
    void aQueryOnThePerspectiveReadsItsCube() {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, {[Geo].[Geo].[DE], [Geo].[Geo].[FR]} ON 1"
                    + " FROM [Direct]")).cell(on("Geo", "FR"), on("Measures", "Amount")).hasNumber(30);
        }
    }

    @Test
    void theMeasuresDefaultToThePerspectivesDefaultMeasure() {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT {[Measures].DefaultMember} ON 0 FROM [Direct]")).columns()
                    .hasNames("Amount");
            // the cube's own
            assertThatMdx(world.run("SELECT {[Measures].DefaultMember} ON 0 FROM [Sales]"))
                    .columns().hasNames("Count");
        }
    }

    @Test
    void aStoredMeasureThePerspectiveDoesNotShowFallsOffTheAxesWhereverItComesFrom() {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT {[Measures].[Amount], [Measures].[Count]} ON 0 FROM [Direct]")).columns()
                    .hasNames("Amount");
            // tuple
            assertThatMdx(world.run("SELECT {([Measures].[Count], [Geo].[Geo].[DE])} ON 0 FROM [Direct]"))
                    .columns().isEmpty();
            // under NON EMPTY
            assertThatMdx(world.run("SELECT NON EMPTY {[Measures].[Count], [Measures].[Amount]} ON 0 FROM [Direct]"))
                    .columns().hasNames("Amount");
            // from Filter
            assertThatMdx(world.run("SELECT Filter([Measures].Members, 1 = 1) ON 0 FROM [Direct]"))
                    .columns().hasNames("Amount");
            // from StrToMember
            assertThatMdx(world.run("SELECT {StrToMember(\"[Measures].[Count]\")} ON 0 FROM [Direct]"))
                    .columns().isEmpty();
            // the cube shows both
            assertThatMdx(world.run("SELECT {[Measures].[Amount], [Measures].[Count]} ON 0 FROM [Sales]"))
                    .columns().hasNames("Amount", "Count");
        }
    }

    @Test
    void whatElseItHidesStaysUsable() {
        try (World world = shop()) {
            // a hidden calculated measure, whose formula reads a hidden stored one
            assertThatMdx(world.run("SELECT {[Measures].[Twice], [Measures].[Half]} ON 0, {[Geo].[Geo].[FR]} ON 1"
                    + " FROM [Direct]")).cell(on("Geo", "FR"), on("Measures", "Twice")).hasNumber(6);
            // a hidden set
            assertThatMdx(world.run("SELECT {[Measures].[Amount]} ON 0, [Top] ON 1 FROM [Direct]"))
                    .rows().hasNames("DE");
            // a hidden stored measure in the slicer is left alone
            assertThatMdx(world.run("SELECT {[Geo].[Geo].[FR]} ON 0 FROM [Direct] WHERE [Measures].[Count]"))
                    .cell(on("Geo", "FR")).hasNumber(3);
        }
    }

    /**
     * Calculated members and sets a perspective shows only where it names them, also where it names none of
     * them: a perspective naming only a measure group shows no calculated measure and no set.
     */
    @Test
    void aPerspectiveShowsOnlyTheCalculationsItNames() {
        CatalogDef bare = Olap.catalog("Shop")
                .cube("Sales", c -> c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                        .measure("Amount").measure("Count")
                        .calculatedMember("Twice", "[Measures].[Count] * 2")
                        .namedSet("Top", "{[Geo].[Geo].[DE]}"))
                .perspective("Bare", p -> p.cube("Sales").measureGroup("Sales", "Amount"))
                .perspective("Direct", p -> p.cube("Sales").measureGroup("Sales", "Amount").calculatedMember("Twice")
                        .namedSet("Top"))
                .build();
        try (World world = World.of(bare, store -> store.fact("Sales").at("Geo", "DE").value("Amount", 10)
                .value("Count", 1).add())) {
            var catalog = world.context().getConnectionWithDefaultRole().getCatalog();
            var cube = catalog.getCubes().stream().filter(c -> c.getName().equals("Sales")).findFirst().orElseThrow();
            var twice = cube.getCatalogReader(null).getCalculatedMembers(cube.getHierarchies().stream()
                    .filter(h -> h.getDimension().isMeasures()).findFirst().orElseThrow()).get(0);
            var top = cube.getNamedSets()[0];
            for (var perspective : catalog.getPerspectives()) {
                boolean names = perspective.getName().equals("Direct");
                Assertions.assertThat(perspective.shows(twice)).as(perspective.getName())
                        .isEqualTo(names);
                Assertions.assertThat(perspective.shows(top)).as(perspective.getName())
                        .isEqualTo(names);
            }
        }
    }

    @Test
    void theMetadataFunctionsCountTheWholeCube() {
        try (World world = shop()) {
            String count = "WITH MEMBER [Measures].[N] AS Count([Measures].Members) SELECT {[Measures].[N]} ON 0 FROM ";
            assertThatMdx(world.run(count + "[Direct]")).cell(on("Measures", "N")).hasNumber(2);
            assertThatMdx(world.run(count + "[Sales]")).cell(on("Measures", "N")).hasNumber(2);
        }
    }

    @Test
    void aNameThatIsNotThereFailsAsInTheCube() {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT {[Measures].[Nope]} ON 0 FROM [Direct]")).fails()
                    .withMessageContaining("Nope");
            assertThatMdx(world.run("SELECT FROM [Nowhere]")).fails().withMessageContaining("'Nowhere' not found");
        }
    }

    @Test
    void aRoleThatMayNotSeeTheCubeDoesNotSeeThePerspective() {
        try (World world = shop()) {
            assertThatMdx(world.run("SELECT FROM [Direct]", "Stockkeeper")).fails()
                    .withMessageContaining("'Direct' not found");
            assertThatMdx(world.run("SELECT FROM [Stock]", "Stockkeeper")).succeeded();
        }
    }
}
