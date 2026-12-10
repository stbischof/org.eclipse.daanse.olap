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
package org.eclipse.daanse.olap.xmla.connector.embedded.daanse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.xmla.connector.embedded.testkit.RowsetAssert.assertThatRows;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Concept;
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
 * A school catalog tells more than captions: a handbook with sections, a remark on the cube Pupils, terms in English
 * and German around the measure Pupils and a concept behind them. The four {@code DAANSESCHEMA_*} rowsets of
 * descriptions, terms, their relations and concepts serve it, each row with its element and the way it was reached; a role that hides the
 * cube Staff hides what is written about it.
 *
 * <pre>
 * catalog Schools: handbook (sections Sources > Register, Counting)
 * cube Pupils:     remark Counted; [Measures].[Pupils]: term pupil (synonym student, abbreviation ppl., wider
 *                  learner, narrower first-grader), German Schüler by the concept learner
 * cube Staff:      [Measures].[Teachers]: term teacher
 * roles Full (all), NoStaff (Staff hidden)
 * </pre>
 */
class WhatIsWrittenAboutACatalogTest {

    private static final Target CATALOG = Target.catalog("Schools");
    private static final Target PUPILS_CUBE = Target.cube("Pupils");
    private static final Target PUPILS = Target.in("Pupils", ElementType.MEASURE, "[Measures].[Pupils]");
    private static final Target TEACHERS = Target.in("Staff", ElementType.MEASURE, "[Measures].[Teachers]");

    private static World schools;
    private static XmlaWorld xmla;

    @BeforeAll
    static void start() {
        schools = World.of(Olap.catalog("Schools")
                .cube("Pupils", c -> c.dimension("School", d -> d.hierarchy(h -> h.allMember("All Schools")
                        .level("Kind"))).measure("Pupils"))
                .cube("Staff", c -> c.measure("Teachers"))
                .role("Full", r -> r.catalog(Access.Catalog.ALL))
                .role("NoStaff", r -> r.catalog(Access.Catalog.CUSTOM).cube("Pupils", Access.Cube.ALL)
                        .cube("Staff", Access.Cube.NONE))
                .knowledge(k -> k
                        .description(new Description("handbook", "Handbook", "chapter", "en", "How the school figures are counted."),
                                CATALOG)
                        .description(new Description("counting", "handbook", 2, "Counting", "section", "en",
                                "Once a year, in October.", List.of()))
                        .description(new Description("sources", "handbook", 1, "Sources", "section", "en", "The school register.",
                                List.of()))
                        .description(new Description("register", "sources", 1, "Register", "section", "en",
                                "Kept by each school.", List.of()))
                        .description(new Description("counted", "Counted", "remark", "en",
                                "Pupils are counted where they are enrolled."), PUPILS_CUBE)
                        .term(new Term("pupil", "pupil", "en", "School words", "A person enrolled at a school.",
                                null, null, null, false, List.of("first-grader"), List.of(), List.of("learner")),
                                PUPILS)
                        .term(new Term("student", "student", "en", "School words", "Synonym of pupil.", null, null,
                                "pupil", false, List.of(), List.of(), List.of()))
                        .term(new Term("ppl", "ppl.", "en", "School words", "Short for pupils.", null, null, "pupil",
                                true, List.of(), List.of(), List.of()))
                        .term(new Term("learner-word", "learner", "en", "School words", "Anyone who learns.", null,
                                null, null, false, List.of("pupil"), List.of(), List.of()))
                        .term(new Term("first-grader", "first-grader", "en", "School words",
                                "A pupil of the first year."))
                        .term(new Term("schueler", "Schüler", "de", "Schulwörter",
                                "Wer an einer Schule angemeldet ist.", null, null, null, false, List.of(), List.of(),
                                List.of("learner")))
                        .term(new Term("teacher", "teacher", "en", "School words", "A person who teaches."),
                                TEACHERS)
                        .concept(new Concept("learner", "learner (person)", "A person in education.", null, null,
                                "Education/People", List.of())))
                .build(), store -> store
                        .fact("Pupils").at("School", "Primary").value("Pupils", 300).add()
                        .fact("Staff").value("Teachers", 25).add());
        xmla = XmlaWorld.of(schools);
    }

    @AfterAll
    static void stop() {
        schools.close();
    }

    private static XmlaRequest holding(String... roles) {
        Principal principal = () -> "someone";
        return new XmlaRequest(principal, Set.of(roles), Map.of(), "http://localhost/xmla", "127.0.0.1");
    }

    @Test
    void theHandbookOfTheCatalogComesWithItsSectionsInOrder() {
        assertThatRows(xmla.discover("DAANSESCHEMA_DESCRIPTIONS", Map.of("ELEMENT_TYPE", "catalog"), "Schools"))
                .hasColumn("DESCRIPTION_ID", "handbook", "sources", "register", "counting")
                .hasColumn("REACHED_BY", "DIRECT", "OWNER", "OWNER", "OWNER")
                .hasColumn("PARENT_DESCRIPTION_ID", null, "handbook", "sources", "handbook");
    }

    @Test
    void theTermsOfAMeasureSayWhatEachIsForIt() {
        assertThatRows(xmla.discover("DAANSESCHEMA_TERMS",
                Map.of("CUBE_NAME", "Pupils", "ELEMENT_UNIQUE_NAME", "[Measures].[Pupils]"), "Schools"))
                .hasColumn("TERM", "pupil", "student", "ppl.", "learner", "first-grader", "Schüler")
                .hasColumn("TERM_KIND", "preferred", "alternative", "abbreviation", "broader", "narrower", "preferred")
                .hasColumn("REACHED_BY", "DIRECT", "TERM", "TERM", "TERM", "TERM", "CONCEPT")
                .row("TERM", "pupil").has("ELEMENT_TYPE", "measure").has("CONCEPT_NAME", "learner (person)")
                .has("TAXONOMY_PATH", "Education/People").has("LANGUAGE", "en");
    }

    @Test
    void oneLanguageIsOneRestriction() {
        assertThatRows(xmla.discover("DAANSESCHEMA_TERMS", Map.of("CUBE_NAME", "Pupils", "LANGUAGE", "de"),
                "Schools")).hasColumn("TERM", "Schüler");
    }

    @Test
    void theRelationsOfATermNameTheOtherSide() {
        assertThatRows(xmla.discover("DAANSESCHEMA_TERM_RELATIONS",
                Map.of("ELEMENT_UNIQUE_NAME", "[Measures].[Pupils]", "TERM_ID", "student"), "Schools"))
                .hasColumn("RELATION", "synonym of").hasColumn("OTHER_NAME", "pupil");
        assertThatRows(xmla.discover("DAANSESCHEMA_TERM_RELATIONS",
                Map.of("ELEMENT_UNIQUE_NAME", "[Measures].[Pupils]", "TERM_ID", "pupil"), "Schools"))
                .hasColumn("RELATION", "narrower", "wider", "means")
                .hasColumn("OTHER_KIND", "term", "term", "concept");
    }

    @Test
    void theConceptHasItsRowsetAndTheCubeItsDescription() {
        assertThatRows(xmla.discover("DAANSESCHEMA_CONCEPTS", Map.of("CUBE_NAME", "Pupils"), "Schools"))
                .hasColumn("CONCEPT_NAME", "learner (person)").hasColumn("REACHED_BY", "CONCEPT");
        assertThatRows(xmla.discover("DAANSESCHEMA_DESCRIPTIONS", Map.of("ELEMENT_TYPE", "cube"), "Schools"))
                .hasColumn("DESCRIPTION_ID", "counted").hasColumn("CUBE_NAME", "Pupils");
    }

    @Test
    void aRoleThatHidesACubeHidesWhatIsWrittenAboutIt() {
        assertThat(xmla.discover("DAANSESCHEMA_TERMS", Map.of(), "Schools", holding("Full")).column("TERM"))
                .contains("teacher");
        assertThat(xmla.discover("DAANSESCHEMA_TERMS", Map.of(), "Schools", holding("NoStaff")).column("TERM"))
                .contains("pupil").doesNotContain("teacher");
    }

    /** The catalog's reader would find the measure from another cube; the row belongs to the cube that has it. */
    @Test
    void aMeasureIsWrittenAboutOnlyInACubeThatHasIt() {
        try (World other = World.of(Olap.catalog("Shops")
                .cube("Sales", c -> c.measure("Amount"))
                .cube("Stock", c -> c.measure("Units"))
                .knowledge(k -> k.term(new Term("takings", "takings", "en", "Shop words", "Money taken."),
                        Target.in("Sales", ElementType.MEASURE, "[Measures].[Amount]"),
                        Target.in("Stock", ElementType.MEASURE, "[Measures].[Amount]")))
                .build(), store -> store.fact("Sales").value("Amount", 1).add().fact("Stock").value("Units", 2).add())) {
            assertThatRows(XmlaWorld.of(other).discover("DAANSESCHEMA_TERMS", Map.of(), "Shops"))
                    .hasColumn("CUBE_NAME", "Sales");
        }
    }

    @Test
    void theRowsetsAreListedWithTheirRestrictions() {
        assertThatRows(xmla.discover("DISCOVER_SCHEMA_ROWSETS", Map.of("SchemaName", "DAANSESCHEMA_TERMS"), null))
                .hasColumn("SchemaName", "DAANSESCHEMA_TERMS")
                .row("SchemaName", "DAANSESCHEMA_TERMS").has("SchemaGuid", "7c0e3f52-4a1b-4d0e-9c3a-5b6e1f2a8d03");
    }

    /**
     * The rowsets read the knowledge as the caller's roles see it, by reference: the word "ticket" is about the
     * catalog and related to "fare", which lies in a glossary bound to the cube Ferries alone. Whoever sees Ferries is
     * shown the relation; the clerk, who sees the kiosk only, is shown "ticket" without it.
     */
    @Test
    void theRowsetsShowTheVocabularyAsTheCallerSeesWhatItIsBoundTo() {
        try (World harbour = World.of(Olap.catalog("Harbour")
                .cube("Ferries", c -> c.measure("Passengers"))
                .cube("Kiosk", c -> c.measure("Snacks"))
                .role("All", r -> r.catalog(Access.Catalog.ALL))
                .role("Clerk", r -> r.catalog(Access.Catalog.CUSTOM).cube("Kiosk", Access.Cube.ALL)
                        .cube("Ferries", Access.Cube.NONE))
                .knowledge(k -> k
                        .term(new Term("ticket", "ticket", "en", "Harbour words", "What lets you on board.", null,
                                null, null, false, List.of(), List.of("fare"), List.of()), Target.catalog("Harbour"))
                        .term(new Term("fare", "fare", "en", "Ferry words", "What a crossing costs."))
                        .container(new org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container("ferry-words",
                                org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind.GLOSSARY,
                                "Ferry words", "en", null, List.of("fare")))
                        .bind("ferry-words", Target.cube("Ferries")))
                .build(), store -> store.fact("Ferries").value("Passengers", 200).add()
                        .fact("Kiosk").value("Snacks", 40).add())) {
            XmlaWorld rows = XmlaWorld.of(harbour);
            Map<String, String> ticket = Map.of("ELEMENT_TYPE", "catalog", "TERM_ID", "ticket");
            assertThat(rows.discover("DAANSESCHEMA_TERM_RELATIONS", ticket, "Harbour", holding("All"))
                    .column("OTHER_NAME")).as("the relations of ticket for whoever sees Ferries").contains("fare");
            assertThat(rows.discover("DAANSESCHEMA_TERM_RELATIONS", ticket, "Harbour", holding("Clerk"))
                    .column("OTHER_NAME")).as("the relations of ticket for the clerk").doesNotContain("fare");
            assertThat(rows.discover("DAANSESCHEMA_TERMS", Map.of("ELEMENT_TYPE", "catalog"), "Harbour",
                    holding("Clerk")).column("TERM")).as("the clerk's words about the catalog").contains("ticket");
        }
    }
}
