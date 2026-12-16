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
package org.eclipse.daanse.olap.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Concept;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.junit.jupiter.api.Test;

/**
 * A SKOS vocabulary becomes a taxonomy of concepts and a glossary per language whose terms name them. The words for
 * bodies of water: a lake, the reservoir narrower than it, and the dam related to the reservoir, which the file names
 * only inside the reservoir; the scheme states its licence.
 *
 * <pre>
 * lake      de See, en lake (also: mere)  > reservoir
 * reservoir de Stausee, en reservoir      ~ dam
 * dam       de Talsperre
 * </pre>
 */
class AGlossaryIsReadFromSkosTest {

    private static final String WATER = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                     xmlns:skos="http://www.w3.org/2004/02/skos/core#" xmlns:dct="http://purl.org/dc/terms/">
              <skos:ConceptScheme rdf:about="https://example.org/water">
                <dct:title>Gewässer</dct:title>
                <dct:license rdf:resource="https://creativecommons.org/licenses/by/4.0/"/>
              </skos:ConceptScheme>
              <skos:Concept rdf:about="https://example.org/water#lake">
                <skos:prefLabel xml:lang="de">See</skos:prefLabel>
                <skos:prefLabel xml:lang="en">lake</skos:prefLabel>
                <skos:altLabel xml:lang="en">mere</skos:altLabel>
                <skos:definition xml:lang="de">Ein stehendes Gewässer im Binnenland.</skos:definition>
                <skos:narrower rdf:resource="https://example.org/water#reservoir"/>
              </skos:Concept>
              <rdf:Description rdf:about="https://example.org/water#reservoir">
                <rdf:type rdf:resource="http://www.w3.org/2004/02/skos/core#Concept"/>
                <skos:prefLabel xml:lang="de">Stausee</skos:prefLabel>
                <skos:prefLabel xml:lang="en">reservoir</skos:prefLabel>
                <skos:scopeNote xml:lang="en">Only lakes that a dam holds back.</skos:scopeNote>
                <skos:related>
                  <skos:Concept rdf:about="https://example.org/water#dam">
                    <skos:prefLabel xml:lang="de">Talsperre</skos:prefLabel>
                  </skos:Concept>
                </skos:related>
              </rdf:Description>
            </rdf:RDF>
            """;

    private static CatalogKnowledge read(String rdfXml, GlossaryImport.Glossary glossary) throws IOException {
        return GlossaryImport.skos(new ByteArrayInputStream(rdfXml.getBytes(StandardCharsets.UTF_8)), glossary,
                new CatalogKnowledge.Builder()).build();
    }

    @Test
    void theConceptsLieInATaxonomyAndTheirLabelsInAGlossaryPerLanguage() throws IOException {
        CatalogKnowledge water = read(WATER, new GlossaryImport.Glossary("water", null, "de", null));

        assertThat(water.containers()).as("the domain, its taxonomy and a glossary per language")
                .extracting(Container::id, Container::kind, Container::name, Container::language, Container::parent,
                        Container::licence)
                .containsExactly(
                        tuple("water", ContainerKind.DOMAIN, "Gewässer", null, null,
                                "https://creativecommons.org/licenses/by/4.0/"),
                        tuple("water:concepts", ContainerKind.TAXONOMY, "Gewässer", null, "water",
                                "https://creativecommons.org/licenses/by/4.0/"),
                        tuple("water:de", ContainerKind.GLOSSARY, "Gewässer", "de", "water",
                                "https://creativecommons.org/licenses/by/4.0/"),
                        tuple("water:en", ContainerKind.GLOSSARY, "Gewässer", "en", "water",
                                "https://creativecommons.org/licenses/by/4.0/"));
        assertThat(water.concepts()).as("each concept, named in the language asked for, the nested one too")
                .extracting(Concept::id, Concept::name)
                .containsExactly(tuple("water:lake", "See"), tuple("water:reservoir", "Stausee"),
                        tuple("water:dam", "Talsperre"));
    }

    @Test
    void theTermsKeepTheRelationsOfTheirConceptsInTheirOwnLanguage() throws IOException {
        Map<String, Term> terms = read(WATER, new GlossaryImport.Glossary("water", "Water", "en", "CC0-1.0")).terms()
                .stream().collect(Collectors.toMap(Term::text, Function.identity()));

        assertThat(terms.get("See").narrower()).as("narrower, from the lake").containsExactly("water:reservoir@de");
        assertThat(terms.get("lake").narrower()).as("in English too").containsExactly("water:reservoir@en");
        assertThat(terms.get("See").definition()).as("the definition of its language")
                .isEqualTo("Ein stehendes Gewässer im Binnenland.");
        assertThat(terms.get("reservoir").usage()).as("the scope note").isEqualTo("Only lakes that a dam holds back.");
        assertThat(terms.get("Stausee").related()).as("related, to the German name of the dam")
                .containsExactly("water:dam@de");
        assertThat(terms.get("reservoir").related()).as("the dam has no English name").isEmpty();
        assertThat(terms.get("Talsperre").related()).as("related goes both ways").containsExactly("water:reservoir@de");
        assertThat(terms.get("mere")).as("the alternative label says to use the preferred one")
                .extracting(Term::preferred, Term::concepts).containsExactly("water:lake@en",
                        List.of("water:lake"));
    }

    @Test
    void theLicenceTheCallerStatesAndTheImportByTheVocabularysId() throws IOException {
        CatalogKnowledge water = read(WATER, new GlossaryImport.Glossary("water", "Water", "en", "CC0-1.0"));
        assertThat(water.containers()).as("the caller's licence").extracting(Container::licence)
                .containsOnly("CC0-1.0");

        CatalogKnowledge reservoirs = new CatalogKnowledge.Builder()
                .imports("waters", "water", Target.cube("Reservoirs")).build()
                .importing(Map.of("waters", water)::get);
        assertThat(reservoirs.concepts()).as("the concepts come along").hasSize(3);
        assertThat(reservoirs.terms()).as("and every term of both languages").hasSize(6);
        assertThat(reservoirs.problems()).as("nothing left open").isEmpty();
    }

    @Test
    void aFileWithADocumentTypeIsNotRead() {
        String withType = "<?xml version=\"1.0\"?><!DOCTYPE rdf:RDF [<!ENTITY e \"x\">]>"
                + "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\"/>";
        assertThatThrownBy(() -> read(withType, new GlossaryImport.Glossary("water", null, null, null)))
                .as("a declared document type").isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not RDF/XML");
    }
}
