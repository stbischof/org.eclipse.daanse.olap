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
package org.eclipse.daanse.olap.itests.provider.meta;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.OlapElement.LocalizedProperty;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every field the builder takes arrives at run time: one row per field, each reading what the engine shows for an
 * element whose builder set it. Fields whose effect is a behaviour rather than a value are carried by their own
 * targets: the key kind and order of a level, the cache policy.
 */
class EveryBuilderFieldArrivesTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop").caption("Laden").caption(Locale.GERMAN, "Laden DE")
            .cube("Sales", c -> c.caption("Verkauf").caption(Locale.GERMAN, "Verkauf DE").meta("owner", "finance")
                    .dimension("Geo", d -> d.caption("Gebiet").hierarchy(h -> h.caption("Gebiete").allMember("All Geo")
                            .level("Country", l -> l.caption("Land").property("Size", ValueKind.NUMERIC, "Größe", "how big"))))
                    .dimension("Bin", d -> d.hidden().hierarchy(h -> h.hidden().level("Code", l -> l.hidden())))
                    .measure("Amount", m -> m.caption("Betrag").formatter(value -> "<" + value + ">"))
                    .measure("Units", m -> m.hidden())
                    .calculatedMember("Twice", "[Measures].[Amount] * 2", m -> m.caption("Doppelt").displayFolder("Calc"))
                    .namedSet("Countries", "[Geo].[Geo].[Country].Members", "Sets", "every country")
                    .kpi("Growth", k -> k.caption("Wachstum").displayFolder("KPIs").value("[Measures].[Amount]")))
            .cube("Hidden", c -> c.hidden().measure("Pieces"))
            .build();

    static World world;

    @BeforeAll
    static void open() {
        world = World.of(SHOP, store -> store.fact("Sales").at("Geo", "DE").at("Bin", "a").value("Amount", 10)
                .value("Units", 1).add().fact("Hidden").value("Pieces", 3).add());
    }

    @AfterAll
    static void close() {
        world.close();
    }

    static Cube sales() {
        return world.cube("Sales");
    }

    static Dimension dimension(String name) {
        return sales().getDimensions().stream().filter(d -> d.getName().equals(name)).findFirst().orElseThrow();
    }

    static Hierarchy hierarchy(String dimension) {
        return dimension(dimension).getHierarchies().get(0);
    }

    static Level level(String dimension, String name) {
        return hierarchy(dimension).getLevels().stream().filter(l -> true).map(Level.class::cast).filter(l -> l.getName().equals(name)).findFirst()
                .orElseThrow();
    }

    static String cell(String mdx) {
        var outcome = world.run(mdx);
        var view = outcome.view().orElseThrow(() -> new AssertionError(outcome.describeFailure()));
        return view.cells().get(0).formattedValue();
    }

    static Arguments row(String field, Function<Void, Object> read, Object expected) {
        return Arguments.of(field, read, expected);
    }

    static Stream<Arguments> fields() {
        return Stream.of(
                row("catalog caption in a locale", v -> sales().getCatalog().getMetaData()
                        .getLocalized(LocalizedProperty.CAPTION, Locale.GERMAN).orElse(null), "Laden DE"),
                row("cube caption", v -> sales().getCaption(), "Verkauf"),
                row("cube caption in a locale", v -> sales().getLocalized(LocalizedProperty.CAPTION, Locale.GERMAN),
                        "Verkauf DE"),
                row("cube hidden", v -> world.cube("Hidden").isVisible(), false),
                row("cube meta entry", v -> sales().getMetaData().get("owner"), "finance"),
                row("dimension caption", v -> dimension("Geo").getCaption(), "Gebiet"),
                row("dimension hidden", v -> dimension("Bin").isVisible(), false),
                row("hierarchy caption", v -> hierarchy("Geo").getCaption(), "Gebiete"),
                row("hierarchy hidden", v -> hierarchy("Bin").isVisible(), false),
                row("level caption", v -> level("Geo", "Country").getCaption(), "Land"),
                row("level hidden", v -> level("Bin", "Code").isVisible(), false),
                row("property caption", v -> Arrays.stream(level("Geo", "Country").getProperties())
                        .filter(p -> p.getName().equals("Size")).findFirst().orElseThrow().getCaption(), "Größe"),
                row("measure caption", v -> world.run("WITH MEMBER [Measures].[C] AS '[Measures].[Amount].Caption'"
                        + " SELECT {[Measures].[C]} ON 0 FROM [Sales]").view().orElseThrow().cells().get(0).formattedValue(), "Betrag"),
                row("measure formatter", v -> cell("SELECT {[Measures].[Amount]} ON 0 FROM [Sales]"), "<10.0>"),
                row("named set display folder", v -> Arrays.stream(sales().getNamedSets())
                        .filter(s -> s.getName().equals("Countries")).findFirst().orElseThrow().getDisplayFolder(),
                        "Sets"),
                row("kpi caption", v -> sales().getKPIs().stream().filter(k -> k.getName().equals("Growth"))
                        .findFirst().orElseThrow().getCaption(), "Wachstum"),
                row("kpi display folder", v -> sales().getKPIs().stream().filter(k -> k.getName().equals("Growth"))
                        .findFirst().orElseThrow().getDisplayFolder(), "KPIs"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fields")
    void theFieldArrives(String field, Function<Void, Object> read, Object expected) {
        assertThat(read.apply(null)).as(field).isEqualTo(expected);
    }
}
