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
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Binding;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Problem;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description;
import org.junit.jupiter.api.Test;

/**
 * A container is owned once: by the catalog, by a cube of it, or by a knowledge package of the server, from which
 * catalogs import it. The statistical office keeps its words for the population in a package; the town of Jena
 * imports them into its catalog and its cube Residents; its kiosk cube owns a glossary of its own.
 *
 * <pre>
 * package statistics: domain Population > glossary Bevölkerung (de, dl-de/by-2-0: Einwohner, Zuzug), handbook
 *                     section Counting below the description Population; Einwohner is related to Haushalt (outside)
 * catalog Jena:       imports Population into the catalog and the cube Residents; Kiosk owns Kiosk words
 * </pre>
 */
class AContainerIsOwnedOnceAndImportedWhereItAppliesTest {

    private static final Target JENA = Target.catalog("Jena");
    private static final Target RESIDENTS = Target.cube("Residents");
    private static final Target KIOSK = Target.cube("Kiosk");

    private static final CatalogKnowledge STATISTICS = new CatalogKnowledge.Builder()
            .term(new Term("einwohner", "Einwohner", "de", "Bevölkerung", "Wer in der Gemeinde wohnt.", null, null,
                    null, false, List.of(), List.of("haushalt"), List.of()), Target.cube("Census"))
            .term(new Term("zuzug", "Zuzug", "de", "Bevölkerung", "Wer in die Gemeinde zieht."))
            .term(new Term("haushalt", "Haushalt", "de", "Wohnen", "Wer zusammen wirtschaftet."))
            .description(new Description("population", "Population", "chapter", "en", "How residents are counted."))
            .description(new Description("counting", "population", 1, "Counting", "section", "en",
                    "On the last day of the year.", List.of()))
            .container(new Container("population", ContainerKind.DOMAIN, "Population", null, null,
                    List.of("population")))
            .container(new Container("bevoelkerung", ContainerKind.GLOSSARY, "Bevölkerung", "de", "population",
                    List.of("einwohner", "zuzug"), "dl-de/by-2-0", null, null))
            .container(new Container("wohnen", ContainerKind.GLOSSARY, "Wohnen", "de", null, List.of("haushalt")))
            .build();

    private static CatalogKnowledge jena(String from, String container) {
        return new CatalogKnowledge.Builder()
                .term(new Term("snack", "snack", "en", "Kiosk words", "Something small to eat."))
                .container(new Container("kiosk-words", ContainerKind.GLOSSARY, "Kiosk words", "en", null,
                        List.of("snack"), null, KIOSK, null))
                .imports(from, container, JENA, RESIDENTS).build();
    }

    @Test
    void whoSeesTheOwnerSeesTheContainer() {
        CatalogKnowledge jena = jena("statistics", "population");
        assertThat(jena.seenBy(target -> true).terms()).as("seeing the kiosk").extracting(Term::id)
                .containsExactly("snack");
        assertThat(jena.seenBy(target -> !KIOSK.equals(target)).terms()).as("not seeing the kiosk").isEmpty();
        assertThat(jena.problems()).as("an owned container is reached by its owner")
                .extracting(Problem::code).doesNotContain("K15");
    }

    @Test
    void onlyTheCatalogOrACubeOwns() {
        CatalogKnowledge owned = new CatalogKnowledge.Builder()
                .container(new Container("level-words", ContainerKind.GLOSSARY, "Level words", "en", null, List.of(),
                        null, Target.in("Kiosk", ElementType.LEVEL, "[Item].[Item].[Kind]"), null))
                .build();
        assertThat(owned.problems()).as("a level owns nothing").extracting(Problem::code).containsExactly("K16");
    }

    @Test
    void anImportCopiesTheContainerWhatLiesInItAndBindsItWhereItIsImported() {
        CatalogKnowledge jena = jena("statistics", "population").importing(Map.of("statistics", STATISTICS)::get);
        assertThat(jena.imports()).as("no import left open").isEmpty();
        assertThat(jena.containers()).as("the containers, the imported ones marked")
                .extracting(Container::id, Container::parent, Container::licence, Container::importedFrom)
                .containsExactly(tuple("kiosk-words", null, null, null),
                        tuple("population", null, null, "statistics"),
                        tuple("bevoelkerung", "population", "dl-de/by-2-0", "statistics"));
        assertThat(jena.terms()).as("the words of the glossary inside the domain").extracting(Term::id)
                .containsExactly("snack", "einwohner", "zuzug");
        assertThat(jena.terms().get(1).related()).as("a relation to a word that was not imported").isEmpty();
        assertThat(jena.descriptions()).as("the handbook text and the section below it").extracting(Description::id)
                .containsExactly("population", "counting");
        assertThat(jena.abouts()).as("what the package says about its own cube").isEmpty();
        assertThat(jena.bindings()).as("where it is imported").extracting(Binding::container, Binding::target)
                .containsExactly(tuple("population", JENA), tuple("population", RESIDENTS));
        assertThat(jena.seenBy(target -> JENA.equals(target)).terms()).as("whoever opens the catalog")
                .extracting(Term::id).contains("einwohner", "zuzug");
        assertThat(jena.problems()).as("the imported knowledge is whole").isEmpty();
    }

    @Test
    void aContainerImportedTwiceIsCopiedOnceAndBoundTwice() {
        CatalogKnowledge twice = new CatalogKnowledge.Builder().imports("statistics", "bevoelkerung", JENA)
                .imports("statistics", "bevoelkerung", RESIDENTS).build()
                .importing(Map.of("statistics", STATISTICS)::get);
        assertThat(twice.containers()).as("one copy").extracting(Container::id).containsExactly("bevoelkerung");
        assertThat(twice.bindings()).as("two uses").extracting(Binding::target).containsExactly(JENA, RESIDENTS);
    }

    @Test
    void anImportWithoutItsPackageOrContainerStaysOpenAndIsNamed() {
        CatalogKnowledge noPackage = jena("census", "population").importing(Map.of("statistics", STATISTICS)::get);
        CatalogKnowledge noContainer = jena("statistics", "migration")
                .importing(Map.of("statistics", STATISTICS)::get);
        assertThat(noPackage.imports()).as("the import of a package not there").hasSize(1);
        assertThat(noContainer.problems()).as("the import of a container not there").extracting(Problem::code)
                .containsExactly("K17");
        assertThat(noPackage.seenBy(target -> RESIDENTS.equals(target)).imports())
                .as("an open import, for whoever sees where it goes").hasSize(1);
        assertThat(noPackage.seenBy(target -> KIOSK.equals(target)).imports())
                .as("an open import, for whoever sees none of its places").isEmpty();
    }
}
