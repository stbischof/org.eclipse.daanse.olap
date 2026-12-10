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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.daanse;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The knowledge rowsets read from an element ({@code SCOPE_UNIQUE_NAME}) as many levels down as asked
 * ({@code DEPTH}): catalog, cube, dimension, hierarchy, level, member. A reader that wants the overview first asks
 * for the catalog alone, then for what stands one level below it, and goes deeper only where it needs to.
 *
 * <pre>
 * catalog Harbour        "harbour"     glossary Harbour words (bound to the catalog)
 *   cube Ferries         "ferries"
 *     dimension Route    "route"
 *       level Lake       "lakes"
 *         Constance      "constance"
 *     measure Passengers "passengers"
 *   cube Kiosk           "kiosk"       glossary Kiosk words (owned by Kiosk)
 * </pre>
 */
class TheKnowledgeIsReadFromAnElementAsDeepAsAskedTest {

    private static final String LAKE = "[Route].[Route].[Lake]";

    private static World harbour;
    private static XmlaWorld xmla;

    @BeforeAll
    static void start() {
        harbour = World.of(Olap.catalog("Harbour")
                .cube("Ferries", c -> c.dimension("Route", d -> d.hierarchy(h -> h.level("Lake")))
                        .measure("Passengers"))
                .cube("Kiosk", c -> c.measure("Snacks"))
                .role("All", r -> r.catalog(Access.Catalog.ALL))
                .knowledge(k -> k
                        .description(description("harbour", "What the harbour counts."), Target.catalog("Harbour"))
                        .description(description("ferries", "The crossings of the day."), Target.cube("Ferries"))
                        .description(description("route", "Where a ferry goes."),
                                Target.in("Ferries", ElementType.DIMENSION, "[Route]"))
                        .description(description("lakes", "The lakes the ferries cross."),
                                Target.in("Ferries", ElementType.LEVEL, LAKE))
                        .description(description("constance", "The lake between three countries."),
                                Target.in("Ferries", ElementType.MEMBER, "[Route].[Route].[Constance]"))
                        .description(description("passengers", "Who went on board."),
                                Target.in("Ferries", ElementType.MEASURE, "[Measures].[Passengers]"))
                        .description(description("kiosk", "What the kiosk sells."), Target.cube("Kiosk"))
                        .term(new Term("ticket", "ticket", "en", "Harbour words", "What lets you on board."))
                        .term(new Term("snack", "snack", "en", "Kiosk words", "Something small to eat."))
                        .container(new Container("harbour-words", ContainerKind.GLOSSARY, "Harbour words", "en",
                                null, List.of("ticket")))
                        .container(new Container("kiosk-words", ContainerKind.GLOSSARY, "Kiosk words", "en", null,
                                List.of("snack"), null, Target.cube("Kiosk"), null))
                        .bind("harbour-words", Target.catalog("Harbour")))
                .build(), store -> store.fact("Ferries").at("Route", "Constance").value("Passengers", 200).add()
                        .fact("Ferries").at("Route", "Geneva").value("Passengers", 120).add()
                        .fact("Kiosk").value("Snacks", 40).add());
        xmla = XmlaWorld.of(harbour);
    }

    @AfterAll
    static void stop() {
        harbour.close();
    }

    private static Description description(String id, String body) {
        return new Description(id, id, "description", "en", body);
    }

    private static List<String> read(String rowset, String column, Map<String, String> restrictions) {
        Principal principal = () -> "someone";
        XmlaRequest caller = new XmlaRequest(principal, Set.of("All"), Map.of(), "http://localhost/xmla",
                "127.0.0.1");
        return xmla.discover(rowset, restrictions, "Harbour", caller).column(column).stream().map(String::valueOf)
                .toList();
    }

    private static List<String> described(Map<String, String> restrictions) {
        return read("DAANSESCHEMA_DESCRIPTIONS", "DESCRIPTION_ID", restrictions);
    }

    @Test
    void theCatalogAloneAndThenOneLevelBelowIt() {
        assertThat(described(Map.of("SCOPE_UNIQUE_NAME", "Harbour", "DEPTH", "0"))).as("the catalog alone")
                .containsExactly("harbour");
        assertThat(described(Map.of("DEPTH", "1"))).as("the catalog and its cubes, the catalog the start by default")
                .containsExactlyInAnyOrder("harbour", "ferries", "kiosk");
    }

    @Test
    void aCubeWithEverythingBelowItButItsMembers() {
        assertThat(described(Map.of("CUBE_NAME", "Ferries", "DEPTH", "ALL"))).as("the cube Ferries, all the way down")
                .containsExactlyInAnyOrder("ferries", "route", "lakes", "passengers");
    }

    @Test
    void aDimensionReachesItsLevelsOnlyWhenAskedDeepEnough() {
        Map<String, String> route = Map.of("CUBE_NAME", "Ferries", "SCOPE_UNIQUE_NAME", "[Route]", "DEPTH", "1");
        assertThat(described(route)).as("the dimension and its hierarchy, not yet its level")
                .containsExactly("route");
        assertThat(described(Map.of("CUBE_NAME", "Ferries", "SCOPE_UNIQUE_NAME", "[Route]", "DEPTH", "2")))
                .as("two levels down reaches the level").containsExactlyInAnyOrder("route", "lakes");
    }

    @Test
    void theMembersOfALevelAreReadWhenAskedFor() {
        assertThat(described(Map.of("CUBE_NAME", "Ferries", "SCOPE_UNIQUE_NAME", LAKE, "ELEMENT_TYPE", "member")))
                .as("what is written about the members of the level Lake").containsExactly("constance");
    }

    @Test
    void aStartTheCatalogDoesNotHaveHoldsNothing() {
        assertThat(described(Map.of("CUBE_NAME", "Ferries", "SCOPE_UNIQUE_NAME", "[Harbour basin]")))
                .as("no such element").isEmpty();
    }

    @Test
    void theGlossariesOfTheCatalogAloneLeaveOutTheCubes() {
        assertThat(read("DAANSESCHEMA_GLOSSARIES", "CONTAINER_ID", Map.of("DEPTH", "0")))
                .as("the glossary the catalog uses, not the kiosk's").containsExactly("harbour-words");
        assertThat(read("DAANSESCHEMA_GLOSSARIES", "CONTAINER_ID", Map.of("DEPTH", "1")))
                .as("one level down: the kiosk's too").containsExactlyInAnyOrder("harbour-words", "kiosk-words");
    }
}
