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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What is written about a catalog and its elements beyond their captions and descriptions: a handbook of texts,
 * documents outside, the parties responsible, the terms that name the elements in each language, and the concepts
 * behind the terms.
 *
 * <p>The knowledge holds facts: each text, term or concept once, and which element each is about ({@link About}).
 * What else belongs to an element follows from the facts by fixed ways ({@link #about(Target)}): the texts below a
 * text about the element, the synonyms, wider, narrower and related terms of a term about it, the concepts of such a
 * term and the other terms of those concepts. A reader of a model (such as one from CWM) gives the facts; the ways
 * are the engine's, the same for every source.
 *
 * @param texts     the texts; a text with a parent is a section of that text
 * @param documents documents kept elsewhere, by reference
 * @param parties   the parties responsible for elements
 * @param terms     the terms, each in one language
 * @param concepts  the meanings behind terms, without a language
 * @param abouts    which element each text, document, party, term or concept is about
 */
public record CatalogKnowledge(List<Text> texts, List<Document> documents, List<Party> parties, List<Term> terms,
        List<Concept> concepts, List<About> abouts) {

    /** Knowing nothing. */
    public static final CatalogKnowledge EMPTY = new CatalogKnowledge(List.of(), List.of(), List.of(), List.of(),
            List.of(), List.of());

    public CatalogKnowledge {
        texts = List.copyOf(texts);
        documents = List.copyOf(documents);
        parties = List.copyOf(parties);
        terms = List.copyOf(terms);
        concepts = List.copyOf(concepts);
        abouts = List.copyOf(abouts);
    }

    /** The kind of an element of a catalog that knowledge can be about. */
    public enum ElementType {
        CATALOG, CUBE, DIMENSION, HIERARCHY, LEVEL, MEASURE_GROUP, MEASURE, CALCULATED_MEMBER, NAMED_SET, KPI, ROLE,
        MEMBER;

        /** The name a reader sees, in lower case with blanks: {@code measure group}. */
        public String spoken() {
            return name().toLowerCase(Locale.ROOT).replace('_', ' ');
        }
    }

    /**
     * An element of the catalog: its kind, the cube it belongs to (null for the catalog and for what stands beside
     * the cubes) and its unique name as a query writes it ({@code [Measures].[Loans]}); the catalog's unique name is
     * its name.
     */
    public record Target(ElementType type, String cube, String uniqueName) {

        public static Target catalog(String name) {
            return new Target(ElementType.CATALOG, null, name);
        }

        public static Target cube(String name) {
            return new Target(ElementType.CUBE, name, "[" + name + "]");
        }

        public static Target in(String cube, ElementType type, String uniqueName) {
            return new Target(type, cube, uniqueName);
        }
    }

    /** How a find was reached from its element. */
    public enum Way {
        /** It is about the element itself. */
        DIRECT,
        /** It is about a table or column the element is read from. */
        MAPPING,
        /** It is a section of a text found for the element. */
        OWNER,
        /** It is a synonym, a wider, narrower or related term of a term found, or a text about such a term. */
        TERM,
        /** It is a concept of a term found, a related concept, another term of the concept, or a text about it. */
        CONCEPT
    }

    /** What a term is for the element it was found for. */
    public enum TermKind {
        /** It names the element. */
        PREFERRED,
        /** It is a synonym of a term that names the element. */
        ALTERNATIVE,
        /** It is a synonym marked as an abbreviation. */
        ABBREVIATION,
        /** It is wider than a term that names the element. */
        BROADER,
        /** It is narrower than a term that names the element. */
        NARROWER,
        /** It is related to a term that names the element. */
        RELATED;

        public String spoken() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What kind of knowledge a find is. */
    public enum Kind {
        TEXT, DOCUMENT, PARTY, TERM, CONCEPT
    }

    /**
     * A text: a description, or a chapter or section of a handbook.
     *
     * @param parent    the text it is a section of, or null
     * @param ordinal   its place among the sections of its parent
     * @param type      what kind of text it is ({@code chapter}, {@code section}, {@code remark} ...), or null
     * @param language  its language (BCP 47)
     * @param describes the terms and concepts the text is about, by id
     */
    public record Text(String id, String parent, int ordinal, String name, String type, String language, String body,
            List<String> describes) {

        public Text {
            describes = List.copyOf(describes);
        }

        /** A text about elements only, not part of another. */
        public Text(String id, String name, String type, String language, String body) {
            this(id, null, 0, name, type, language, body, List.of());
        }
    }

    /** A document kept elsewhere: a law, a ticket, a report, found at its reference. */
    public record Document(String id, String name, String type, String reference) {
    }

    /** A way to reach someone; a part not known is null. */
    public record Contact(String name, String email, String telephone, String url) {
    }

    /** A party responsible for elements, with what it is responsible for and how to reach it. */
    public record Party(String id, String name, String responsibility, List<Contact> contacts) {

        public Party {
            contacts = List.copyOf(contacts);
        }
    }

    /**
     * A term: a word or phrase of one language.
     *
     * @param preferred    the term to say instead, for a synonym; null for a preferred term
     * @param abbreviation whether the synonym is an abbreviation
     * @param narrower     the terms narrower than this one, by id
     * @param related      the terms related to this one, by id; the relation goes both ways
     * @param concepts     the concepts the term names, by id
     */
    public record Term(String id, String text, String language, String glossary, String definition, String example,
            String usage, String preferred, boolean abbreviation, List<String> narrower, List<String> related,
            List<String> concepts) {

        public Term {
            narrower = List.copyOf(narrower);
            related = List.copyOf(related);
            concepts = List.copyOf(concepts);
        }

        /** A preferred term with its definition and nothing related. */
        public Term(String id, String text, String language, String glossary, String definition) {
            this(id, text, language, glossary, definition, null, null, null, false, List.of(), List.of(), List.of());
        }
    }

    /**
     * A concept: a meaning, without a language.
     *
     * @param taxonomyPath the taxonomies it lies in, from the outermost, joined by {@code /}
     * @param related      the concepts related to this one, by id; the relation goes both ways
     */
    public record Concept(String id, String name, String definition, String example, String usage,
            String taxonomyPath, List<String> related) {

        public Concept {
            related = List.copyOf(related);
        }
    }

    /** That the knowledge {@code id} is about {@code target}, directly or through what the target is read from. */
    public record About(Target target, Way way, String id) {

        public About {
            if (way != Way.DIRECT && way != Way.MAPPING) {
                throw new IllegalArgumentException("a source tells " + Way.DIRECT + " or " + Way.MAPPING
                        + "; the other ways follow from the knowledge: " + way);
            }
        }
    }

    /**
     * A find for an element: the knowledge {@code id} of kind {@code kind}, reached by {@code way}; for a term,
     * what it is for the element.
     */
    public record Found(Target target, Way way, Kind kind, String id, TermKind termKind) {
    }

    /** The elements anything is about, in the order first told. */
    public List<Target> targets() {
        return abouts.stream().map(About::target).distinct().toList();
    }

    /** All finds of all elements; see {@link #about(Target)}. */
    public List<Found> found() {
        return targets().stream().flatMap(t -> about(t).stream()).toList();
    }

    /**
     * Everything that belongs to an element, each find once per way: what is told about it, the sections of the
     * texts found, and from each term found its synonyms, its preferred term, wider, narrower and related terms, the
     * texts about the term, its concepts, their related concepts, the other terms of those concepts and the texts
     * about the concepts. The walk stops there: what a related term relates to is found by asking for that term.
     */
    public List<Found> about(Target target) {
        Index index = index();
        Map<String, Found> finds = new LinkedHashMap<>();
        List<String> termsNaming = new ArrayList<>();
        for (About about : abouts) {
            if (!about.target().equals(target)) {
                continue;
            }
            Kind kind = index.kind(about.id());
            TermKind termKind = null;
            if (kind == Kind.TERM) {
                Term term = index.terms.get(about.id());
                termKind = term.preferred() == null ? TermKind.PREFERRED : synonymKind(term);
                termsNaming.add(term.id());
            }
            add(finds, new Found(target, about.way(), kind, about.id(), termKind));
        }
        for (Found found : List.copyOf(finds.values())) {
            if (found.kind() == Kind.TEXT) {
                sections(index, found.id()).forEach(t -> add(finds, new Found(target, Way.OWNER, Kind.TEXT, t, null)));
            }
        }
        // a concept told about the element leads on as one reached through a term does
        List<String> concepts = new ArrayList<>(abouts.stream()
                .filter(a -> a.target().equals(target) && index.kind(a.id()) == Kind.CONCEPT).map(About::id).toList());
        for (String id : termsNaming) {
            Term term = index.terms.get(id);
            if (term.preferred() != null) {
                add(finds, new Found(target, Way.TERM, Kind.TERM, term.preferred(), TermKind.PREFERRED));
            }
            String preferred = term.preferred() == null ? term.id() : term.preferred();
            for (Term other : terms) {
                if (preferred.equals(other.preferred()) && !other.id().equals(id)) {
                    add(finds, new Found(target, Way.TERM, Kind.TERM, other.id(), synonymKind(other)));
                }
                if (other.narrower().contains(id)) {
                    add(finds, new Found(target, Way.TERM, Kind.TERM, other.id(), TermKind.BROADER));
                }
                if (other.related().contains(id)) {
                    add(finds, new Found(target, Way.TERM, Kind.TERM, other.id(), TermKind.RELATED));
                }
            }
            term.narrower().forEach(n -> add(finds, new Found(target, Way.TERM, Kind.TERM, n, TermKind.NARROWER)));
            term.related().forEach(r -> add(finds, new Found(target, Way.TERM, Kind.TERM, r, TermKind.RELATED)));
            describing(id).forEach(t -> add(finds, new Found(target, Way.TERM, Kind.TEXT, t, null)));
            term.concepts().stream().filter(c -> !concepts.contains(c)).forEach(concepts::add);
        }
        for (String id : concepts) {
            Concept concept = index.concepts.get(id);
            if (!finds.containsKey(Way.DIRECT + "\u0000" + id) && !finds.containsKey(Way.MAPPING + "\u0000" + id)) {
                add(finds, new Found(target, Way.CONCEPT, Kind.CONCEPT, id, null));
            }
            concept.related().forEach(r -> add(finds, new Found(target, Way.CONCEPT, Kind.CONCEPT, r, null)));
            index.concepts.values().stream().filter(c -> c.related().contains(id))
                    .forEach(c -> add(finds, new Found(target, Way.CONCEPT, Kind.CONCEPT, c.id(), null)));
            for (Term other : terms) {
                if (other.concepts().contains(id) && !termsNaming.contains(other.id())) {
                    add(finds, new Found(target, Way.CONCEPT, Kind.TERM, other.id(),
                            other.preferred() == null ? TermKind.PREFERRED : synonymKind(other)));
                }
            }
            describing(id).forEach(t -> add(finds, new Found(target, Way.CONCEPT, Kind.TEXT, t, null)));
        }
        return List.copyOf(finds.values());
    }

    /**
     * One thing wrong with the knowledge.
     *
     * @param code    the code of the rule broken within the family {@code knowledge}, {@code K1} to {@code K10}
     * @param message what is wrong
     */
    public record Problem(String code, String message) {
    }

    /**
     * What is wrong with the knowledge: an id used twice, a reference to an id that is not there, a section of
     * itself.
     */
    public List<Problem> problems() {
        List<Problem> problems = new ArrayList<>();
        Map<String, Long> counted = Stream.of(texts.stream().map(Text::id), documents.stream().map(Document::id),
                parties.stream().map(Party::id), terms.stream().map(Term::id), concepts.stream().map(Concept::id))
                .flatMap(s -> s)
                .collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new, Collectors.counting()));
        counted.forEach((id, n) -> {
            if (n > 1) {
                problems.add(new Problem("K1", "the knowledge uses the id " + id + " " + n + " times"));
            }
        });
        Index index = index();
        for (Text text : texts) {
            if (text.parent() != null && !index.texts.containsKey(text.parent())) {
                problems.add(new Problem("K2",
                        "the text " + text.id() + " is a section of " + text.parent() + ", which is no text"));
            }
            for (String described : text.describes()) {
                if (!index.terms.containsKey(described) && !index.concepts.containsKey(described)) {
                    problems.add(new Problem("K3",
                            "the text " + text.id() + " describes " + described + ", which is no term or concept"));
                }
            }
            Set<String> seen = new HashSet<>();
            for (String up = text.id(); up != null && index.texts.containsKey(up); up = index.texts.get(up).parent()) {
                if (!seen.add(up)) {
                    problems.add(new Problem("K4", "the text " + text.id() + " is a section of itself"));
                    break;
                }
            }
        }
        for (Term term : terms) {
            if (term.preferred() != null) {
                Term preferred = index.terms.get(term.preferred());
                if (preferred == null) {
                    problems.add(new Problem("K5",
                            "the term " + term.id() + " prefers " + term.preferred() + ", which is no term"));
                } else if (preferred.preferred() != null) {
                    problems.add(new Problem("K6", "the term " + term.id() + " prefers " + preferred.id()
                            + ", which is a synonym itself; a synonym names a preferred term"));
                }
            }
            Stream.of(term.narrower(), term.related()).flatMap(List::stream).filter(t -> !index.terms.containsKey(t))
                    .forEach(t -> problems.add(
                            new Problem("K7", "the term " + term.id() + " points at " + t + ", which is no term")));
            term.concepts().stream().filter(c -> !index.concepts.containsKey(c)).forEach(
                    c -> problems.add(new Problem("K8",
                            "the term " + term.id() + " names the concept " + c + ", which is not there")));
        }
        for (Concept concept : concepts) {
            concept.related().stream().filter(c -> !index.concepts.containsKey(c)).forEach(c -> problems
                    .add(new Problem("K9",
                            "the concept " + concept.id() + " is related to " + c + ", which is no concept")));
        }
        for (About about : abouts) {
            if (index.kind(about.id()) == null) {
                problems.add(new Problem("K10", "the knowledge about " + about.target().uniqueName() + " names "
                        + about.id() + ", which is not there"));
            }
        }
        return problems;
    }

    /** The texts below a text, depth first, each level in the order of its ordinals. */
    private List<String> sections(Index index, String parent) {
        List<String> below = new ArrayList<>();
        texts.stream().filter(t -> parent.equals(t.parent()))
                .sorted(java.util.Comparator.comparingInt(Text::ordinal)).forEach(t -> {
                    below.add(t.id());
                    below.addAll(sections(index, t.id()));
                });
        return below;
    }

    private List<String> describing(String id) {
        return texts.stream().filter(t -> t.describes().contains(id)).map(Text::id).toList();
    }

    private static TermKind synonymKind(Term term) {
        return term.abbreviation() ? TermKind.ABBREVIATION : TermKind.ALTERNATIVE;
    }

    private static void add(Map<String, Found> finds, Found found) {
        finds.putIfAbsent(found.way() + "\u0000" + found.id(), found);
    }

    private Index index() {
        return new Index(this);
    }

    /** The knowledge by id. */
    private static final class Index {

        private final Map<String, Text> texts = new HashMap<>();
        private final Map<String, Term> terms = new HashMap<>();
        private final Map<String, Concept> concepts = new HashMap<>();
        private final Map<String, Kind> kinds = new HashMap<>();

        private Index(CatalogKnowledge knowledge) {
            knowledge.texts.forEach(t -> {
                texts.put(t.id(), t);
                kinds.put(t.id(), Kind.TEXT);
            });
            knowledge.documents.forEach(d -> kinds.put(d.id(), Kind.DOCUMENT));
            knowledge.parties.forEach(p -> kinds.put(p.id(), Kind.PARTY));
            knowledge.terms.forEach(t -> {
                terms.put(t.id(), t);
                kinds.put(t.id(), Kind.TERM);
            });
            knowledge.concepts.forEach(c -> {
                concepts.put(c.id(), c);
                kinds.put(c.id(), Kind.CONCEPT);
            });
        }

        private Kind kind(String id) {
            return kinds.get(id);
        }
    }

    /** Builds knowledge part by part. */
    public static final class Builder {

        private final List<Text> texts = new ArrayList<>();
        private final List<Document> documents = new ArrayList<>();
        private final List<Party> parties = new ArrayList<>();
        private final List<Term> terms = new ArrayList<>();
        private final List<Concept> concepts = new ArrayList<>();
        private final List<About> abouts = new ArrayList<>();

        public Builder text(Text text, Target... about) {
            texts.add(text);
            return about(text.id(), about);
        }

        public Builder document(Document document, Target... about) {
            documents.add(document);
            return about(document.id(), about);
        }

        public Builder party(Party party, Target... about) {
            parties.add(party);
            return about(party.id(), about);
        }

        public Builder term(Term term, Target... about) {
            terms.add(term);
            return about(term.id(), about);
        }

        public Builder concept(Concept concept, Target... about) {
            concepts.add(concept);
            return about(concept.id(), about);
        }

        /** That the knowledge {@code id} is about the targets directly. */
        public Builder about(String id, Target... targets) {
            for (Target target : targets) {
                abouts.add(new About(target, Way.DIRECT, id));
            }
            return this;
        }

        /** That the knowledge {@code id} is about a table or column the target is read from. */
        public Builder throughItsMapping(String id, Target target) {
            abouts.add(new About(target, Way.MAPPING, id));
            return this;
        }

        public CatalogKnowledge build() {
            return new CatalogKnowledge(texts, documents, parties, terms, concepts, abouts);
        }
    }
}
