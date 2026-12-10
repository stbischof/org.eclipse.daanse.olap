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
package org.eclipse.daanse.olap.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;

import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.About;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Concept;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Found;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Kind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Problem;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.TermKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Way;
import org.junit.jupiter.api.Test;

/**
 * The knowledge of a small school catalog: a handbook, a law, an office, terms in English and German around the
 * measure Pupils and two concepts. Each test asks for one element and checks one way of reaching.
 */
class CatalogKnowledgeTest {

    static final Target CATALOG = Target.catalog("Schools");
    static final Target CUBE = Target.cube("Pupils");
    static final Target PUPILS = Target.in("Pupils", ElementType.MEASURE, "[Measures].[Pupils]");

    static CatalogKnowledge knowledge() {
        return new CatalogKnowledge.Builder()
                .description(new Description("handbook", "Handbook", "chapter", "en",
                        "How the school figures are counted."), CATALOG)
                .description(new Description("counting", "handbook", 2, "Counting", "section", "en",
                        "Once a year, in October.", List.of()))
                .description(new Description("sources", "handbook", 1, "Sources", "section", "en",
                        "The school register.", List.of()))
                .description(new Description("register", "sources", 1, "Register", "section", "en",
                        "Kept by each school.", List.of()))
                .description(new Description("pupil-note", null, 0, "Pupil", "remark", "en", "Counted where enrolled.",
                        List.of("pupil")))
                .description(new Description("learner-note", null, 0, "Learner", "remark", "en",
                        "Any person who learns.", List.of("learner-concept")))
                .description(new Description("pupils-cube", "Pupils", "remark", "en", "One count of pupils a year."),
                        CUBE)
                .term(new Term("pupil", "pupil", "en", "School words", "A person enrolled at a school.", null, null,
                        null, false, List.of("first-grader"), List.of(), List.of("learner-concept")), PUPILS)
                .term(new Term("student", "student", "en", "School words", "Synonym of pupil.", null, null, "pupil",
                        false, List.of(), List.of(), List.of()))
                .term(new Term("ppl", "ppl.", "en", "School words", "Short for pupils.", null, null, "pupil", true,
                        List.of(), List.of(), List.of()))
                .term(new Term("learner", "learner", "en", "School words", "Anyone who learns.", null, null, null,
                        false, List.of("pupil"), List.of(), List.of()))
                .term(new Term("first-grader", "first-grader", "en", "School words", "A pupil of the first year."))
                .term(new Term("enrolment", "enrolment", "en", "School words", "Being taken onto a school's roll.",
                        null, null, null, false, List.of(), List.of("pupil"), List.of()))
                .term(new Term("schueler", "Schüler", "de", "Schulwörter", "Wer an einer Schule angemeldet ist.",
                        null, null, null, false, List.of(), List.of(), List.of("learner-concept")))
                .concept(new Concept("learner-concept", "learner (person)", "A person in education.", null, null,
                        "Education/People", List.of("teacher-concept")))
                .concept(new Concept("teacher-concept", "teacher (person)", "A person who teaches.", null, null,
                        "Education/People", List.of()))
                .build();
    }

    @Test
    void whatIsToldAboutAnElementIsFoundDirectly() {
        assertThat(knowledge().about(CUBE)).extracting(Found::way, Found::kind, Found::id)
                .containsExactly(tuple(Way.DIRECT, Kind.DESCRIPTION, "pupils-cube"));
    }

    @Test
    void theSectionsOfAHandbookFollowItInTheirOrder() {
        assertThat(knowledge().about(CATALOG)).extracting(Found::way, Found::id).containsExactly(
                tuple(Way.DIRECT, "handbook"), tuple(Way.OWNER, "sources"),
                tuple(Way.OWNER, "register"), tuple(Way.OWNER, "counting"));
    }

    @Test
    void aTermTellsWhatItIsForTheElement() {
        List<Found> found = knowledge().about(PUPILS).stream().filter(f -> f.kind() == Kind.TERM).toList();

        assertThat(found).extracting(Found::id, Found::way, Found::termKind).containsExactly(
                tuple("pupil", Way.DIRECT, TermKind.PREFERRED),
                tuple("student", Way.TERM, TermKind.ALTERNATIVE),
                tuple("ppl", Way.TERM, TermKind.ABBREVIATION),
                tuple("learner", Way.TERM, TermKind.BROADER),
                tuple("enrolment", Way.TERM, TermKind.RELATED),
                tuple("first-grader", Way.TERM, TermKind.NARROWER),
                tuple("schueler", Way.CONCEPT, TermKind.PREFERRED));
    }

    @Test
    void theConceptsOfATermAndTheTextsAboutThemAreFound() {
        List<Found> found = knowledge().about(PUPILS);

        assertThat(found).filteredOn(f -> f.kind() == Kind.CONCEPT).extracting(Found::id)
                .containsExactly("learner-concept", "teacher-concept");
        assertThat(found).filteredOn(f -> f.kind() == Kind.DESCRIPTION).extracting(Found::way, Found::id)
                .containsExactly(tuple(Way.TERM, "pupil-note"), tuple(Way.CONCEPT, "learner-note"));
    }

    @Test
    void aSynonymToldAboutAnElementBringsItsPreferredTerm() {
        Target pupilsShort = Target.in("Pupils", ElementType.MEASURE, "[Measures].[Pupils Short]");
        CatalogKnowledge knowledge = new CatalogKnowledge.Builder()
                .term(new Term("pupil", "pupil", "en", "School words", "A person enrolled at a school."))
                .term(new Term("ppl", "ppl.", "en", "School words", "Short for pupils.", null, null, "pupil", true,
                        List.of(), List.of(), List.of()), pupilsShort)
                .build();

        assertThat(knowledge.about(pupilsShort)).extracting(Found::id, Found::way, Found::termKind).containsExactly(
                tuple("ppl", Way.DIRECT, TermKind.ABBREVIATION), tuple("pupil", Way.TERM, TermKind.PREFERRED));
    }

    @Test
    void aConceptToldAboutAnElementLeadsOnAsOneReachedThroughATerm() {
        CatalogKnowledge knowledge = new CatalogKnowledge.Builder()
                .concept(new Concept("learner-concept", "learner (person)", "A person in education.", null, null,
                        "Education/People", List.of("teacher-concept")), PUPILS)
                .concept(new Concept("teacher-concept", "teacher (person)", "A person who teaches.", null, null,
                        "Education/People", List.of()))
                .description(new Description("learner-note", null, 0, "Learner", "remark", "en",
                        "Any person who learns.", List.of("learner-concept")))
                .build();

        assertThat(knowledge.about(PUPILS)).extracting(Found::way, Found::kind, Found::id).containsExactly(
                tuple(Way.DIRECT, Kind.CONCEPT, "learner-concept"),
                tuple(Way.CONCEPT, Kind.CONCEPT, "teacher-concept"),
                tuple(Way.CONCEPT, Kind.DESCRIPTION, "learner-note"));
    }

    @Test
    void whatIsReadFromATableIsFoundThroughTheMapping() {
        CatalogKnowledge knowledge = new CatalogKnowledge.Builder()
                .description(new Description("table-note", "pupils table", "remark", "en",
                        "One row per pupil and year."))
                .throughItsMapping("table-note", PUPILS).build();

        assertThat(knowledge.about(PUPILS)).extracting(Found::way, Found::id)
                .containsExactly(tuple(Way.MAPPING, "table-note"));
    }

    @Test
    void allFindsListEachElementThatIsTold() {
        assertThat(knowledge().targets()).containsExactly(CATALOG, CUBE, PUPILS);
        assertThat(knowledge().found()).extracting(Found::target).containsOnly(CATALOG, CUBE, PUPILS);
    }

    @Test
    void aSourceTellsOnlyWhatIsDirectOrThroughTheMapping() {
        assertThatThrownBy(() -> new About(PUPILS, Way.TERM, "pupil")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("follow from the knowledge");
    }

    @Test
    void brokenReferencesAreProblems() {
        CatalogKnowledge broken = new CatalogKnowledge.Builder()
                .description(new Description("a", "b", 0, "A", null, "en", "x", List.of("nothing")))
                .description(new Description("b", "a", 0, "B", null, "en", "y", List.of()))
                .term(new Term("t", "t", "en", "g", "d", null, null, "s", false, List.of("gone"), List.of(),
                        List.of("lost")))
                .term(new Term("s", "s", "en", "g", "d", null, null, "u", false, List.of(), List.of(), List.of()))
                .term(new Term("u", "u", "en", "g", "d"))
                .description(new Description("u", "U", null, "en", "z"))
                .about("missing", PUPILS).build();

        assertThat(broken.problems()).as("the problems, each with the code of its rule").containsExactlyInAnyOrder(
                new CatalogKnowledge.Problem("K1", "the knowledge uses the id u 2 times"),
                new CatalogKnowledge.Problem("K3", "the description a describes nothing, which is no term or concept"),
                new CatalogKnowledge.Problem("K4", "the description a is a section of itself"),
                new CatalogKnowledge.Problem("K4", "the description b is a section of itself"),
                new CatalogKnowledge.Problem("K6",
                        "the term t prefers s, which is a synonym itself; a synonym names a preferred term"),
                new CatalogKnowledge.Problem("K7", "the term t points at gone, which is no term"),
                new CatalogKnowledge.Problem("K8", "the term t names the concept lost, which is not there"),
                new CatalogKnowledge.Problem("K10",
                        "the knowledge about [Measures].[Pupils] names missing, which is not there"));
    }

    /**
     * The words of the ferries: "change over the year before" and its abbreviation "YoY" in English, "Veränderung zum
     * Vorjahr" in German, "passenger" of no language. A part of the text is found ignoring case, in the language
     * asked or in every language, of the kinds asked.
     */
    @Test
    void termsAreFoundByAPartOfTheirText() {
        CatalogKnowledge knowledge = new CatalogKnowledge.Builder()
                .term(new Term("change-en", "change over the year before", "en", "Ferry words", "2025 less 2024."))
                .term(new Term("yoy", "YoY", "en-GB", "Ferry words", null, null, null, "change-en", true, List.of(),
                        List.of(), List.of()))
                .term(new Term("change-de", "Veränderung zum Vorjahr", "de-DE", "Fährwörter", "2025 weniger 2024."))
                .term(new Term("passenger", "passenger", null, "Ferry words", "Somebody carried."))
                .build();

        assertThat(knowledge.terms("YEAR", null)).as("year, in every language").extracting(Term::id)
                .containsExactly("change-en");
        assertThat(knowledge.terms("vorjahr", java.util.Locale.GERMAN)).as("Vorjahr in German").extracting(Term::id)
                .containsExactly("change-de");
        assertThat(knowledge.terms("vorjahr", java.util.Locale.ENGLISH)).as("Vorjahr in English").isEmpty();
        assertThat(knowledge.terms("", java.util.Locale.UK)).as("everything in British English").extracting(Term::id)
                .containsExactly("change-en", "yoy", "passenger");
        assertThat(knowledge.terms("", java.util.Locale.US)).as("everything in American English")
                .extracting(Term::id).containsExactly("change-en", "passenger");
        assertThat(knowledge.terms("o", null, TermKind.ABBREVIATION)).as("the abbreviations").extracting(Term::id)
                .containsExactly("yoy");
        assertThat(knowledge.terms(null, null, TermKind.PREFERRED)).as("the preferred terms").extracting(Term::id)
                .containsExactly("change-en", "change-de", "passenger");
    }

    /**
     * The harbour's vocabulary: a business domain with a taxonomy of vessels and two glossaries (English, German),
     * bound to the cube Ferries; the shop's glossary bound to the catalog; a term about the measure Fares alone; a
     * visible term related to one in a container nobody binds.
     */
    private static CatalogKnowledge harbour(CatalogKnowledge.Unbound unbound) {
        Target ferries = Target.cube("Ferries");
        Target fares = Target.in("Ferries", ElementType.MEASURE, "[Measures].[Fares]");
        Target catalog = Target.catalog("Harbour");
        return new CatalogKnowledge.Builder()
                .concept(new Concept("ferry", "ferry", "A boat that carries people across.", null, null, null,
                        List.of()))
                .term(new Term("ferry-en", "ferry", "en", "Harbour words", "A boat that carries people.", null, null,
                        null, false, List.of(), List.of("secret"), List.of("ferry")))
                .term(new Term("ferry-de", "Fähre", "de", "Hafenwörter", "Ein Boot für Leute."))
                .term(new Term("till", "till", "en", "Shop words", "Where the money goes."))
                .term(new Term("fare", "fare", "en", null, "What a crossing costs."), fares)
                .term(new Term("secret", "secret", "en", "Loose words", "Not for everybody."))
                .container(new CatalogKnowledge.Container("harbour", CatalogKnowledge.ContainerKind.DOMAIN,
                        "Harbour", null, null, List.of()))
                .container(new CatalogKnowledge.Container("vessels", CatalogKnowledge.ContainerKind.TAXONOMY,
                        "Vessels", null, "harbour", List.of("ferry")))
                .container(new CatalogKnowledge.Container("words-en", CatalogKnowledge.ContainerKind.GLOSSARY,
                        "Harbour words", "en", "harbour", List.of("ferry-en")))
                .container(new CatalogKnowledge.Container("words-de", CatalogKnowledge.ContainerKind.GLOSSARY,
                        "Hafenwörter", "de", "harbour", List.of("ferry-de")))
                .container(new CatalogKnowledge.Container("shop", CatalogKnowledge.ContainerKind.GLOSSARY,
                        "Shop words", "en", null, List.of("till")))
                .container(new CatalogKnowledge.Container("loose", CatalogKnowledge.ContainerKind.GLOSSARY,
                        "Loose words", "en", null, List.of("secret")))
                .bind("harbour", ferries).bind("shop", catalog).unbound(unbound).build();
    }

    private static List<String> termIds(CatalogKnowledge knowledge) {
        return knowledge.terms().stream().map(Term::id).toList();
    }

    @Test
    void aVocabularyIsSeenByWhoSeesWhatItIsBoundTo() {
        CatalogKnowledge all = harbour(CatalogKnowledge.Unbound.AUTO);
        CatalogKnowledge everything = all.seenBy(target -> true);
        assertThat(termIds(everything)).as("seeing every element").containsExactly("ferry-en", "ferry-de", "till",
                "fare");
        assertThat(everything.terms().get(0).related()).as("the relation to a hidden term").isEmpty();
        assertThat(everything.concepts()).as("the concept, in a taxonomy of the domain").extracting(Concept::id)
                .containsExactly("ferry");

        CatalogKnowledge noFerries = all.seenBy(target -> target.cube() == null);
        assertThat(termIds(noFerries)).as("not seeing the cube Ferries").containsExactly("till");
        assertThat(noFerries.concepts()).as("the concept without Ferries").isEmpty();
        assertThat(noFerries.containers()).as("the containers seen").extracting(CatalogKnowledge.Container::id)
                .containsExactly("shop");
        assertThat(noFerries.abouts()).as("what the term of Fares is about").isEmpty();
    }

    @Test
    void aContainerNoBindingReachesCountsAsTheSettingSays() {
        assertThat(termIds(harbour(CatalogKnowledge.Unbound.CATALOG).seenBy(target -> target.cube() == null)))
                .as("unbound as the catalog").containsExactly("till", "secret");
        assertThat(termIds(harbour(CatalogKnowledge.Unbound.HIDDEN).seenBy(target -> true)))
                .as("unbound hidden").doesNotContain("secret");
        assertThat(termIds(harbour(CatalogKnowledge.Unbound.AUTO).seenBy(target -> true)))
                .as("auto with bindings").doesNotContain("secret");
        CatalogKnowledge unbound = new CatalogKnowledge.Builder()
                .term(new Term("secret", "secret", "en", "Loose words", "Not for everybody."))
                .container(new CatalogKnowledge.Container("loose", CatalogKnowledge.ContainerKind.GLOSSARY,
                        "Loose words", "en", null, List.of("secret")))
                .build();
        assertThat(termIds(unbound.seenBy(target -> false))).as("auto without any binding: as before")
                .containsExactly("secret");
        assertThat(unbound.problems()).as("the container nobody binds is named").extracting(Problem::code)
                .containsExactly("K15");
    }

    @Test
    void aSectionOfAHiddenDescriptionStaysHiddenWhenNothingIsBound() {
        CatalogKnowledge written = new CatalogKnowledge.Builder()
                .description(new Description("about-ferries", null, 0, "about-ferries", "documentation", "en",
                        "The ferries cross the lake.", List.of()), Target.cube("Ferries"))
                .description(new Description("timetable", "about-ferries", 1, "timetable", "documentation", "en",
                        "They run from April to October.", List.of()))
                .build();

        assertThat(written.seenBy(target -> target.cube() == null).descriptions())
                .as("the descriptions of one who does not see the cube Ferries").isEmpty();
        assertThat(written.seenBy(target -> true).descriptions()).as("the descriptions of one who sees it")
                .extracting(Description::id).containsExactly("about-ferries", "timetable");
    }
}
