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
package org.eclipse.daanse.olap.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;

import org.eclipse.daanse.olap.findings.FindingException;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Problem;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.junit.jupiter.api.Test;

/**
 * A catalog carries what is written about it; its builder checks that the knowledge names its cubes and takes in what
 * it imports from the knowledge packages it is given.
 */
class ACatalogCarriesItsKnowledgeTest {

    static final Target CATALOG = Target.catalog("Schools");

    @Test
    void theCatalogCarriesItsKnowledgeAndChecksItsCubes() {
        CatalogDef catalog = Olap.catalog("Schools").cube("Pupils", c -> c
                .dimension("School", d -> d.hierarchy(h -> h.level("Kind")))
                .measure("Pupils"))
                .knowledge(k -> k.description(new Description("handbook", "Handbook", "chapter", "en", "Figures."),
                        CATALOG))
                .build();

        assertThat(catalog.knowledge().descriptions()).extracting(Description::id).containsExactly("handbook");
        assertThatThrownBy(() -> Olap.catalog("Schools").cube("Pupils", c -> c
                .dimension("School", d -> d.hierarchy(h -> h.level("Kind")))
                .measure("Pupils"))
                .knowledge(k -> k.description(new Description("note", "Note", null, "en", "x"),
                        Target.in("Teachers", ElementType.MEASURE, "[Measures].[Teachers]")))
                .build()).isInstanceOf(FindingException.class).hasMessageContaining("cube Teachers");
    }

    @Test
    void aGlossaryNothingBindsIsReportedAndTheCatalogIsBuilt() {
        CatalogDef catalog = Olap.catalog("Schools").cube("Pupils", c -> c
                .dimension("School", d -> d.hierarchy(h -> h.level("Kind")))
                .measure("Pupils"))
                .knowledge(k -> k.term(new Term("pupil", "pupil", "en", "School words", "Someone who learns."))
                        .container(new Container("school-words", ContainerKind.GLOSSARY, "School words", "en", null,
                                List.of("pupil"))))
                .build();

        assertThat(catalog.knowledge().problems()).as("what the knowledge reports").extracting(Problem::code)
                .containsExactly("K15");
    }

    @Test
    void anImportIsTakenInFromTheKnowledgePackageTheBuilderIsGiven() {
        CatalogKnowledge words = new CatalogKnowledge.Builder()
                .term(new Term("pupil", "pupil", "en", "School words", "Someone who learns."))
                .container(new Container("school-words", ContainerKind.GLOSSARY, "School words", "en", null,
                        List.of("pupil"), "CC-BY-4.0", null, null))
                .build();
        CatalogDef catalog = Olap.catalog("Schools").cube("Pupils", c -> c
                .dimension("School", d -> d.hierarchy(h -> h.level("Kind")))
                .measure("Pupils"))
                .knowledge(k -> k.imports("words", "school-words", Target.cube("Pupils"))
                        .imports("census", "ages", CATALOG))
                .knowledgePackage("words", words)
                .build();

        assertThat(catalog.knowledge().containers()).as("the copy of the imported glossary")
                .extracting(Container::id, Container::importedFrom, Container::licence)
                .containsExactly(tuple("school-words", "words", "CC-BY-4.0"));
        assertThat(catalog.knowledge().terms()).as("its word").extracting(Term::id).containsExactly("pupil");
        assertThat(catalog.knowledge().problems()).as("an import of a package not given stays open")
                .extracting(Problem::code).containsExactly("K17");
    }
}
