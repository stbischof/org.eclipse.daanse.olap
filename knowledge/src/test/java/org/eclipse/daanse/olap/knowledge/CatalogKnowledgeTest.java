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
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Contact;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Document;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ElementType;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Found;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Kind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Party;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.TermKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Text;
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
                .text(new Text("handbook", "Handbook", "chapter", "en", "How the school figures are counted."),
                        CATALOG)
                .text(new Text("counting", "handbook", 2, "Counting", "section", "en", "Once a year, in October.",
                        List.of()))
                .text(new Text("sources", "handbook", 1, "Sources", "section", "en", "The school register.", List.of()))
                .text(new Text("register", "sources", 1, "Register", "section", "en", "Kept by each school.",
                        List.of()))
                .text(new Text("pupil-note", null, 0, "Pupil", "remark", "en", "Counted where enrolled.",
                        List.of("pupil")))
                .text(new Text("learner-note", null, 0, "Learner", "remark", "en", "Any person who learns.",
                        List.of("learner-concept")))
                .document(new Document("act", "School Act", "law", "https://example.org/school-act"), CUBE)
                .party(new Party("office", "Education Office", "owns the school figures",
                        List.of(new Contact("Data desk", "data@example.org", null, null))), CATALOG)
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
                .containsExactly(tuple(Way.DIRECT, Kind.DOCUMENT, "act"));
    }

    @Test
    void theSectionsOfAHandbookFollowItInTheirOrder() {
        assertThat(knowledge().about(CATALOG)).extracting(Found::way, Found::id).containsExactly(
                tuple(Way.DIRECT, "handbook"), tuple(Way.DIRECT, "office"), tuple(Way.OWNER, "sources"),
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
        assertThat(found).filteredOn(f -> f.kind() == Kind.TEXT).extracting(Found::way, Found::id)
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
                .text(new Text("learner-note", null, 0, "Learner", "remark", "en", "Any person who learns.",
                        List.of("learner-concept")))
                .build();

        assertThat(knowledge.about(PUPILS)).extracting(Found::way, Found::kind, Found::id).containsExactly(
                tuple(Way.DIRECT, Kind.CONCEPT, "learner-concept"),
                tuple(Way.CONCEPT, Kind.CONCEPT, "teacher-concept"),
                tuple(Way.CONCEPT, Kind.TEXT, "learner-note"));
    }

    @Test
    void whatIsReadFromATableIsFoundThroughTheMapping() {
        CatalogKnowledge knowledge = new CatalogKnowledge.Builder()
                .text(new Text("table-note", "pupils table", "remark", "en", "One row per pupil and year."))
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
                .text(new Text("a", "b", 0, "A", null, "en", "x", List.of("nothing")))
                .text(new Text("b", "a", 0, "B", null, "en", "y", List.of()))
                .term(new Term("t", "t", "en", "g", "d", null, null, "s", false, List.of("gone"), List.of(),
                        List.of("lost")))
                .term(new Term("s", "s", "en", "g", "d", null, null, "u", false, List.of(), List.of(), List.of()))
                .term(new Term("u", "u", "en", "g", "d"))
                .document(new Document("u", "U", null, null))
                .about("missing", PUPILS).build();

        assertThat(broken.problems()).as("the problems, each with the code of its rule").containsExactlyInAnyOrder(
                new CatalogKnowledge.Problem("K1", "the knowledge uses the id u 2 times"),
                new CatalogKnowledge.Problem("K3", "the text a describes nothing, which is no term or concept"),
                new CatalogKnowledge.Problem("K4", "the text a is a section of itself"),
                new CatalogKnowledge.Problem("K4", "the text b is a section of itself"),
                new CatalogKnowledge.Problem("K6",
                        "the term t prefers s, which is a synonym itself; a synonym names a preferred term"),
                new CatalogKnowledge.Problem("K7", "the term t points at gone, which is no term"),
                new CatalogKnowledge.Problem("K8", "the term t names the concept lost, which is not there"),
                new CatalogKnowledge.Problem("K10",
                        "the knowledge about [Measures].[Pupils] names missing, which is not there"));
    }
}
