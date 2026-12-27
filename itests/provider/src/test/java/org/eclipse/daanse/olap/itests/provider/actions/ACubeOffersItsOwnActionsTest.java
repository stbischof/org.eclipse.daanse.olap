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
package org.eclipse.daanse.olap.itests.provider.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.eclipse.daanse.olap.action.TargetedActions;
import org.eclipse.daanse.olap.action.TargetedActions.Coordinate;
import org.eclipse.daanse.olap.action.TargetedActions.Offer;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.findings.FindingException;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.builder.CubeBuilder;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.metadata.model.ActionDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * A cube's own standard and report actions (StandardAction and ReportAction in Analysis Services): offered on a
 * coordinate that is their target or a member of it and where their condition holds, with caption and content
 * computed with that member in context.
 *
 * <pre>
 * Geo: DE > Berlin 10, Jena 20      Product: Boats, Cars
 * City Map        on the members of [Geo].[Geo].[City]       URL "http://maps/?q=" + city + "," + country
 * Big Cities      on the same members, when Amount > 10        a statement
 * Sales Report    on the members of [Product].[Product].[Category], condition only a comment
 * Help            on the cube
 * </pre>
 */
class ACubeOffersItsOwnActionsTest {

    private static CubeBuilder sales(CubeBuilder c) {
        return c.dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country").level("City")))
                .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Products").level("Category")))
                .measure("Amount");
    }

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> sales(c)
                    .standardAction("City Map", a -> a.on(ActionDef.TargetType.LEVEL_MEMBERS, "[Geo].[Geo].[City]")
                            .url("\"http://maps/?q=\" + [Geo].[Geo].CurrentMember.Name + \",\""
                                    + " + [Geo].[Geo].CurrentMember.Parent.Name")
                            .captionMdx("\"View Map for \" + [Geo].[Geo].CurrentMember.Caption + \"...\"")
                            .description("The city on a map"))
                    .standardAction("Big Cities", a -> a.on(ActionDef.TargetType.LEVEL_MEMBERS, "[Geo].[Geo].[City]")
                            .when("[Measures].[Amount] > 10")
                            .content(ActionDef.ContentType.STATEMENT, "\"SELECT FROM [Sales]\""))
                    .reportAction("Sales Report", a -> a
                            .on(ActionDef.TargetType.LEVEL_MEMBERS, "[Product].[Product].[Category]")
                            .when("// a comment and nothing else\n")
                            .server("localhost").path("ReportServer?/Sales")
                            .parameter("Category", "UrlEscapeFragment([Product].[Product].CurrentMember.UniqueName)")
                            .formatParameter("rs:Command", "Render"))
                    .standardAction("Help", a -> a.url("\"http://help/\" + \"Sales\"")))
            .role("France", r -> r.cube("Sales", Access.Cube.ALL, c -> c
                    .hierarchy("[Geo]", Access.Hierarchy.CUSTOM, h -> h.member("[Geo].[FR]", Access.Member.ALL))))
            .build();

    private static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").at("Geo", "DE", "Berlin").at("Product", "Boats").value("Amount", 10).add()
                .fact("Sales").at("Geo", "DE", "Jena").at("Product", "Cars").value("Amount", 20).add()
                .fact("Sales").at("Geo", "FR", "Paris").at("Product", "Cars").value("Amount", 5).add());
    }

    private static List<Offer> offered(Connection connection, Coordinate type, String coordinate) {
        Cube cube = connection.getCatalog().lookupCube("Sales").orElseThrow();
        return TargetedActions.offeredOn(connection, cube, type, coordinate);
    }

    private static List<String> names(List<Offer> offers) {
        return offers.stream().map(o -> o.action().getName()).toList();
    }

    @Test
    void aCityIsOfferedItsMapWithCaptionAndContentComputedThere() {
        try (World world = shop()) {
            List<Offer> jena = offered(world.connection(), Coordinate.MEMBER, "[Geo].[Geo].[DE].[Jena]");

            assertThat(names(jena)).containsExactly("City Map", "Big Cities");
            Offer map = jena.get(0);
            assertThat(map.actionType()).isEqualTo(0x01);
            assertThat(map.caption()).isEqualTo("View Map for Jena...");
            assertThat(map.content()).isEqualTo("http://maps/?q=Jena,DE");
            assertThat(map.action().getDescription()).isEqualTo("The city on a map");
            assertThat(jena.get(1).actionType()).isEqualTo(0x04);
            assertThat(jena.get(1).content()).isEqualTo("SELECT FROM [Sales]");
        }
    }

    @Test
    void anActionWhoseConditionDoesNotHoldIsNotOffered() {
        try (World world = shop()) {
            assertThat(names(offered(world.connection(), Coordinate.MEMBER, "[Geo].[Geo].[DE].[Berlin]")))
                    .containsExactly("City Map");
        }
    }

    @Test
    void aMemberOfAnotherLevelOrTheLevelItselfIsOfferedNothing() {
        try (World world = shop()) {
            assertThat(offered(world.connection(), Coordinate.MEMBER, "[Geo].[Geo].[DE]")).isEmpty();
            assertThat(offered(world.connection(), Coordinate.LEVEL, "[Geo].[Geo].[City]")).isEmpty();
            assertThat(offered(world.connection(), Coordinate.CELL, "([Geo].[Geo].[DE].[Jena])")).isEmpty();
        }
    }

    /** A report is a URL: server/path, each parameter as computed, each format parameter as written. */
    @Test
    void aCategoryIsOfferedItsReportAsAUrl() {
        try (World world = shop()) {
            List<Offer> bikes = offered(world.connection(), Coordinate.MEMBER, "[Product].[Product].[Boats]");

            assertThat(names(bikes)).containsExactly("Sales Report");
            assertThat(bikes.get(0).actionType()).isEqualTo(0x01);
            assertThat(bikes.get(0).caption()).isEqualTo("Sales Report");
            assertThat(bikes.get(0).content()).isEqualTo(
                    "localhost/ReportServer?/Sales&Category=%5bProduct%5d.%5bProduct%5d.%5bBoats%5d&rs:Command=Render");
        }
    }

    @Test
    void theCubeIsOfferedWhatIsOfferedOnTheCube() {
        try (World world = shop()) {
            List<Offer> cube = offered(world.connection(), Coordinate.CUBE, "[Sales]");
            assertThat(names(cube)).containsExactly("Help");
            assertThat(cube.get(0).content()).isEqualTo("http://help/Sales");
        }
    }

    @Test
    void aMemberTheRoleDoesNotSeeIsOfferedNothing() {
        try (World world = shop()) {
            assertThat(offered(world.connection("France"), Coordinate.MEMBER, "[Geo].[Geo].[DE].[Jena]")).isEmpty();
            assertThat(names(offered(world.connection("France"), Coordinate.MEMBER, "[Geo].[Geo].[FR].[Paris]")))
                    .containsExactly("City Map");
        }
    }

    @Test
    void aTargetTheCubeDoesNotHaveOrCellsAreNamedErrors() {
        CatalogDef town = Olap.catalog("Shop").cube("Sales", c -> sales(c)
                .standardAction("Map", a -> a.on(ActionDef.TargetType.LEVEL_MEMBERS, "[Geo].[Geo].[Town]")
                        .url("\"x\""))).build();
        assertThatThrownBy(() -> bound(town))
                .hasStackTraceContaining("The action Map of cube Sales is offered on [Geo].[Geo].[Town]");
        CatalogDef cells = Olap.catalog("Shop").cube("Sales", c -> sales(c)
                .standardAction("Map", a -> a.on(ActionDef.TargetType.CELLS, "[Measures].[Amount]").url("\"x\"")))
                .build();
        assertThatThrownBy(() -> bound(cells))
                .hasStackTraceContaining("only a drill-through action is offered on cells");
    }

    /** The catalog is bound when a connection first asks for it. */
    private static void bound(CatalogDef catalog) {
        try (World world = World.of(catalog, store -> { })) {
            world.connection().getCatalog();
        }
    }

    @Test
    void anActionWithoutContentOrReportServerIsAProblemOfTheModel() {
        assertThatThrownBy(() -> Olap.catalog("Shop").cube("Sales", c -> sales(c)
                .standardAction("Empty", a -> a.on(ActionDef.TargetType.LEVEL_MEMBERS, "[Geo].[Geo].[City]"))
                .reportAction("Nowhere", a -> a.path("x"))).build())
                .isInstanceOf(FindingException.class).hasMessageContaining("has no expression for its content")
                .hasMessageContaining("names no report server");
    }
}
