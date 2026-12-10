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
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.io.StringReader;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.eclipse.daanse.olap.knowledge.GlossaryImport;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.Access;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.Rowset;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaRow;
import org.eclipse.daanse.olap.xmla.connector.embedded.testkit.XmlaWorld;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * {@code DAANSESCHEMA_GLOSSARIES} lists the containers of a catalog's vocabulary and the elements that use them. The
 * ferries of Lake Constance keep their words in the business domain Crossing, bound to the cube Ferries, with an
 * English and a German glossary inside it; the kiosk owns a glossary of its own; the names of the lake's places come
 * from a knowledge package under a licence; the word "ticket" names a glossary no container declares. The clerk, who
 * sees the kiosk only, is not shown the ferries' vocabulary.
 *
 * <pre>
 * domain Crossing (bound to Ferries)  > glossary Ferry words (en: fare), glossary Fährwörter (de: Fahrpreis, Fähre)
 * glossary Kiosk words (owned by Kiosk: snack)
 * glossary Seenamen (de, CC-BY-4.0, imported from the package places into the catalog: Bodensee)
 * term ticket in Harbour words, about the catalog, in no container
 * </pre>
 */
class WhichVocabulariesACatalogHoldsTest {

    private static World lake;
    private static XmlaWorld xmla;

    @BeforeAll
    static void start() throws IOException {
        // the package places, kept as a spreadsheet
        CatalogKnowledge places = GlossaryImport.csv(new StringReader("""
                term;definition
                Bodensee;Der See zwischen drei Ländern.
                """), new GlossaryImport.Glossary("seenamen", "Seenamen", "de", "CC-BY-4.0"),
                new CatalogKnowledge.Builder()).build();
        lake = World.of(Olap.catalog("Lake")
                .cube("Ferries", c -> c.measure("Passengers"))
                .cube("Kiosk", c -> c.measure("Snacks"))
                .role("All", r -> r.catalog(Access.Catalog.ALL))
                .role("Clerk", r -> r.catalog(Access.Catalog.CUSTOM).cube("Kiosk", Access.Cube.ALL)
                        .cube("Ferries", Access.Cube.NONE))
                .knowledge(k -> k
                        .term(new Term("ticket", "ticket", "en", "Harbour words", "What lets you on board."),
                                Target.catalog("Lake"))
                        .term(new Term("fare", "fare", "en", "Ferry words", "What a crossing costs."))
                        .term(new Term("fahrpreis", "Fahrpreis", "de", "Fährwörter", "Was eine Überfahrt kostet."))
                        .term(new Term("faehre", "Fähre", "de", "Fährwörter", "Das Schiff über den See."))
                        .term(new Term("snack", "snack", "en", "Kiosk words", "Something small to eat."))
                        .container(new Container("crossing", ContainerKind.DOMAIN, "Crossing", null, null,
                                List.of()))
                        .container(new Container("ferry-words", ContainerKind.GLOSSARY, "Ferry words", "en",
                                "crossing", List.of("fare")))
                        .container(new Container("faehr-woerter", ContainerKind.GLOSSARY, "Fährwörter", "de",
                                "crossing", List.of("fahrpreis", "faehre")))
                        .container(new Container("kiosk-words", ContainerKind.GLOSSARY, "Kiosk words", "en", null,
                                List.of("snack"), null, Target.cube("Kiosk"), null))
                        .bind("crossing", Target.cube("Ferries"))
                        .imports("places", "seenamen", Target.catalog("Lake")))
                .knowledgePackage("places", places)
                .build(), store -> store.fact("Ferries").value("Passengers", 200).add()
                        .fact("Kiosk").value("Snacks", 40).add());
        xmla = XmlaWorld.of(lake);
    }

    @AfterAll
    static void stop() {
        lake.close();
    }

    private static XmlaRequest holding(String... roles) {
        Principal principal = () -> "someone";
        return new XmlaRequest(principal, Set.of(roles), Map.of(), "http://localhost/xmla", "127.0.0.1");
    }

    private static Rowset glossaries(Map<String, String> restrictions, String role) {
        return xmla.discover("DAANSESCHEMA_GLOSSARIES", restrictions, "Lake", holding(role));
    }

    @Test
    void eachContainerIsListedWithTheElementThatUsesItAndHowItIsReached() {
        assertThat(glossaries(Map.of(), "All").rows()).as("the containers of Lake and who uses them")
                .extracting(r -> r.get("CONTAINER_ID"), r -> r.get("CONTAINER_KIND"), r -> r.get("ELEMENT_TYPE"),
                        r -> r.get("ELEMENT_UNIQUE_NAME"), r -> r.get("REACHED_BY"))
                .containsExactly(tuple("crossing", "domain", "cube", "[Ferries]", "BINDING"),
                        tuple("ferry-words", "glossary", "cube", "[Ferries]", "PARENT"),
                        tuple("faehr-woerter", "glossary", "cube", "[Ferries]", "PARENT"),
                        tuple("kiosk-words", "glossary", "cube", "[Kiosk]", "OWNER"),
                        tuple("seenamen", "glossary", "catalog", "Lake", "BINDING"),
                        tuple("glossary:Harbour words:en", "glossary", "catalog", "Lake", "CATALOG"));
    }

    @Test
    void aContainerNamesItsLanguageItsParentAndHowManyTermsLieInIt() {
        Rowset inGerman = glossaries(Map.of("LANGUAGE", "de"), "All");
        assertThat(inGerman.column("CONTAINER_ID")).as("the German containers")
                .containsExactly("faehr-woerter", "seenamen");
        XmlaRow german = inGerman.rows().getFirst();
        assertThat(german.get("CONTAINER_NAME")).as("the German glossary's name").isEqualTo("Fährwörter");
        assertThat(german.get("PARENT_ID")).as("the domain it lies in").isEqualTo("crossing");
        assertThat(german.get("TERM_COUNT")).as("its two words").isEqualTo(2);
        assertThat(german.get("CUBE_NAME")).as("the cube that uses it").isEqualTo("Ferries");
        XmlaRow domain = only(glossaries(Map.of("CONTAINER_KIND", "domain"), "All"));
        assertThat(domain.get("TERM_COUNT")).as("the domain counts the words of the glossaries inside it")
                .isEqualTo(3);
        assertThat(domain.has("LANGUAGE")).as("a domain carries all languages, so it names none").isFalse();
        assertThat(domain.has("PARENT_ID")).as("the domain lies in nothing").isFalse();
        assertThat(german.has("LICENCE")).as("the catalog's own words state no licence").isFalse();
    }

    @Test
    void anImportedGlossaryNamesItsPackageAndItsLicence() {
        XmlaRow places = glossaries(Map.of("LANGUAGE", "de"), "All").rows().get(1);
        assertThat(places.get("IMPORTED_FROM")).as("the package it came from").isEqualTo("places");
        assertThat(places.get("LICENCE")).as("its licence").isEqualTo("CC-BY-4.0");
        assertThat(places.get("TERM_COUNT")).as("its word").isEqualTo(1);
    }

    @Test
    void aCubeNamesTheContainersItsElementsUse() {
        assertThat(glossaries(Map.of("CUBE_NAME", "Kiosk"), "All").column("CONTAINER_ID"))
                .as("the containers the kiosk uses").containsExactly("kiosk-words");
    }

    @Test
    void whoDoesNotSeeTheElementIsNotShownItsVocabulary() {
        assertThat(glossaries(Map.of(), "Clerk").column("CONTAINER_ID")).as("the clerk's containers")
                .containsExactly("kiosk-words", "seenamen", "glossary:Harbour words:en");
    }

    private static XmlaRow only(Rowset rowset) {
        assertThat(rowset.rows()).as("one row").hasSize(1);
        return rowset.rows().getFirst();
    }
}
