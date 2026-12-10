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
 * What is written about a catalog and its elements beyond their captions: descriptions, also as the chapters and
 * sections of a handbook, the terms that name the elements in each language, and the concepts behind the terms.
 *
 * <p>The knowledge holds facts: each description, term or concept once, and which element each is about
 * ({@link About}). What else belongs to an element follows from the facts by fixed ways ({@link #about(Target)}): the
 * descriptions below a description about the element, the synonyms, wider, narrower and related terms of a term
 * about it, the concepts of such a term and the other terms of those concepts. A reader of a model (such as one from
 * CWM) gives the facts; the ways are the engine's, the same for every source.
 *
 * @param descriptions the descriptions; one with a parent is a section of that one
 * @param terms        the terms, each in one language
 * @param concepts     the meanings behind terms, without a language
 * @param abouts       which element each description, term or concept is about
 * @param containers   the business domains, taxonomies and glossaries the terms and concepts lie in
 * @param bindings     which element of the catalog uses which container (a {@code Vocabulary} dependency)
 * @param unbound      what a container no binding reaches counts as
 * @param imports      the containers imported from a knowledge package and not yet taken in ({@link #importing})
 */
public record CatalogKnowledge(List<Description> descriptions, List<Term> terms, List<Concept> concepts,
        List<About> abouts, List<Container> containers, List<Binding> bindings, Unbound unbound, List<Import> imports) {

    /** Knowing nothing. */
    public static final CatalogKnowledge EMPTY = new CatalogKnowledge(List.of(), List.of(), List.of(),
            List.of());

    public CatalogKnowledge {
        descriptions = List.copyOf(descriptions);
        terms = List.copyOf(terms);
        concepts = List.copyOf(concepts);
        abouts = List.copyOf(abouts);
        containers = List.copyOf(containers);
        bindings = List.copyOf(bindings);
        unbound = unbound == null ? Unbound.AUTO : unbound;
        imports = List.copyOf(imports);
    }

    /** Knowledge that imports nothing. */
    public CatalogKnowledge(List<Description> descriptions, List<Term> terms, List<Concept> concepts,
            List<About> abouts, List<Container> containers, List<Binding> bindings, Unbound unbound) {
        this(descriptions, terms, concepts, abouts, containers, bindings, unbound, List.of());
    }

    /** Knowledge without containers or bindings: everything counts as bound to the catalog. */
    public CatalogKnowledge(List<Description> descriptions, List<Term> terms, List<Concept> concepts,
            List<About> abouts) {
        this(descriptions, terms, concepts, abouts, List.of(), List.of(), Unbound.AUTO);
    }

    /** What a container of terms or concepts is. */
    public enum ContainerKind {
        /** A business domain: the unit that carries a vocabulary in all its languages. */
        DOMAIN,
        /** A taxonomy of concepts. */
        TAXONOMY,
        /** A glossary of terms in one language. */
        GLOSSARY
    }

    /**
     * A business domain, taxonomy or glossary.
     *
     * @param parent       the container it lies in, by id; null for an outermost one
     * @param items        the terms, concepts and descriptions that lie in it directly, by id
     * @param licence      the licence its words are under, such as {@code CC-BY-4.0}; null where none is stated
     * @param owner        the cube that owns it; null for the catalog. Whoever sees the owner sees the container, as
     *                     through a binding
     * @param importedFrom the knowledge package it was imported from; null for a container of the catalog's own
     */
    public record Container(String id, ContainerKind kind, String name, String language, String parent,
            List<String> items, String licence, Target owner, String importedFrom) {
        public Container {
            java.util.Objects.requireNonNull(id, "id");
            java.util.Objects.requireNonNull(kind, "kind");
            items = List.copyOf(items);
        }

        /** A container the catalog owns, under no stated licence. */
        public Container(String id, ContainerKind kind, String name, String language, String parent,
                List<String> items) {
            this(id, kind, name, language, parent, items, null, null, null);
        }
    }

    /**
     * A container imported from a knowledge package: owned there once, used here by the elements it is imported into.
     *
     * @param from      the knowledge package, by name
     * @param container the container in it, by id
     * @param into      the elements of this catalog that use it: whoever sees one of them sees the container
     */
    public record Import(String from, String container, List<Target> into) {
        public Import {
            java.util.Objects.requireNonNull(from, "from");
            java.util.Objects.requireNonNull(container, "container");
            into = List.copyOf(into);
        }
    }

    /** A container used by an element of the catalog: whoever sees the element sees the container's vocabulary. */
    public record Binding(String container, Target target) {
    }

    /** What a container no binding reaches counts as. */
    public enum Unbound {
        /** As bound to the catalog where the knowledge binds nothing at all; hidden once anything is bound. */
        AUTO,
        /** As bound to the catalog: whoever opens the catalog sees it. */
        CATALOG,
        /** Hidden. */
        HIDDEN
    }

    /**
     * The knowledge a caller sees who sees the elements {@code seen} accepts: an item about a seen element, an item
     * in a container bound to a seen element or lying in such a container, and a section of a visible description.
     * A relation (preferred, synonym, narrower, related, concept) never makes its target visible and is kept only
     * between visible items; an item keeps only the seen elements it is about. A container no binding reaches counts
     * as {@link #unbound()} says.
     */
    public CatalogKnowledge seenBy(java.util.function.Predicate<Target> seen) {
        Map<String, Container> byId = new LinkedHashMap<>();
        containers.forEach(container -> byId.put(container.id(), container));
        boolean asCatalog = unbound == Unbound.CATALOG || unbound == Unbound.AUTO && bindings.isEmpty();
        Set<String> reached = new HashSet<>();
        Set<String> contained = new HashSet<>();
        for (Container container : containers) {
            contained.addAll(container.items());
            boolean bound = false;
            boolean boundSeen = false;
            Set<String> walked = new HashSet<>();
            for (Container up = container; up != null && walked.add(up.id()); up = byId.get(up.parent())) {
                if (up.owner() != null) {
                    bound = true;
                    boundSeen |= seen.test(up.owner());
                }
                for (Binding binding : bindings) {
                    if (binding.container().equals(up.id())) {
                        bound = true;
                        boundSeen |= seen.test(binding.target());
                    }
                }
            }
            if (bound ? boundSeen : asCatalog) {
                reached.add(container.id());
            }
        }
        Set<String> visible = new HashSet<>();
        for (Container container : containers) {
            if (reached.contains(container.id())) {
                visible.addAll(container.items());
            }
        }
        for (About about : abouts) {
            if (seen.test(about.target())) {
                visible.add(about.id());
            }
        }
        if (asCatalog) {
            // an item in no container that names no element counts as the catalog's; one that names elements is
            // seen through them; a section is seen with its description
            Set<String> naming = new HashSet<>();
            abouts.forEach(about -> naming.add(about.id()));
            Stream.of(descriptions.stream().filter(d -> d.parent() == null).map(Description::id),
                    terms.stream().map(Term::id),
                    concepts.stream().map(Concept::id))
                    .flatMap(ids -> ids).filter(id -> !contained.contains(id) && !naming.contains(id))
                    .forEach(visible::add);
        }
        // a section of a visible description is visible, down every level
        boolean grown = true;
        while (grown) {
            grown = false;
            for (Description d : descriptions) {
                if (d.parent() != null && visible.contains(d.parent()) && visible.add(d.id())) {
                    grown = true;
                }
            }
        }
        java.util.function.Predicate<String> shown = visible::contains;
        List<Description> seenDescriptions = descriptions.stream().filter(d -> shown.test(d.id()))
                .map(d -> new Description(d.id(), d.parent(), d.ordinal(), d.name(), d.type(),
                        d.language(), d.body(), d.describes().stream().filter(shown).toList()))
                .toList();
        List<Term> seenTerms = terms.stream().filter(term -> shown.test(term.id()))
                .map(term -> new Term(term.id(), term.text(), term.language(), term.glossary(), term.definition(),
                        term.example(), term.usage(),
                        term.preferred() != null && shown.test(term.preferred()) ? term.preferred() : null,
                        term.abbreviation(), term.narrower().stream().filter(shown).toList(),
                        term.related().stream().filter(shown).toList(), term.concepts().stream().filter(shown).toList()))
                .toList();
        List<Concept> seenConcepts = concepts.stream().filter(concept -> shown.test(concept.id()))
                .map(concept -> new Concept(concept.id(), concept.name(), concept.definition(), concept.example(),
                        concept.usage(), concept.taxonomyPath(), concept.related().stream().filter(shown).toList()))
                .toList();
        return new CatalogKnowledge(seenDescriptions, seenTerms, seenConcepts,
                abouts.stream().filter(a -> shown.test(a.id()) && seen.test(a.target())).toList(),
                containers.stream().filter(c -> reached.contains(c.id())).toList(),
                bindings.stream().filter(b -> reached.contains(b.container()) && seen.test(b.target())).toList(),
                unbound, imports.stream().filter(i -> i.into().stream().anyMatch(seen)).toList());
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
        /** It is a section of a description found for the element. */
        OWNER,
        /** It is a synonym, a wider, narrower or related term of a term found, or a description about such a term. */
        TERM,
        /**
         * It is a concept of a term found, a related concept, another term of the concept, or a description about it.
         */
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
        DESCRIPTION, TERM, CONCEPT
    }

    /**
     * A description of an element, or a chapter or section of a handbook (CWM {@code Description}).
     *
     * @param parent    the description it is a section of, or null
     * @param ordinal   its place among the sections of its parent
     * @param type      what kind it is ({@code chapter}, {@code section}, {@code remark} ...), or null
     * @param language  its language (BCP 47)
     * @param describes the terms and concepts it is about, by id
     */
    public record Description(String id, String parent, int ordinal, String name, String type, String language,
            String body, List<String> describes) {

        public Description {
            describes = List.copyOf(describes);
        }

        /** A description about elements only, not part of another. */
        public Description(String id, String name, String type, String language, String body) {
            this(id, null, 0, name, type, language, body, List.of());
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
     * descriptions found, and from each term found its synonyms, its preferred term, wider, narrower and related
     * terms, the descriptions about the term, its concepts, their related concepts, the other terms of those concepts
     * and the descriptions about the concepts. The walk stops there: what a related term relates to is found by
     * asking for that term.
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
            if (found.kind() == Kind.DESCRIPTION) {
                sections(index, found.id())
                        .forEach(t -> add(finds, new Found(target, Way.OWNER, Kind.DESCRIPTION, t, null)));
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
            describing(id).forEach(t -> add(finds, new Found(target, Way.TERM, Kind.DESCRIPTION, t, null)));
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
            describing(id).forEach(t -> add(finds, new Found(target, Way.CONCEPT, Kind.DESCRIPTION, t, null)));
        }
        return List.copyOf(finds.values());
    }

    /**
     * One thing wrong with the knowledge.
     *
     * @param code    the code of the rule broken within the family {@code knowledge}, {@code K1} to {@code K17}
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
        Map<String, Long> counted = Stream.of(descriptions.stream().map(Description::id),
                terms.stream().map(Term::id), concepts.stream().map(Concept::id))
                .flatMap(s -> s)
                .collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new, Collectors.counting()));
        counted.forEach((id, n) -> {
            if (n > 1) {
                problems.add(new Problem("K1", "the knowledge uses the id " + id + " " + n + " times"));
            }
        });
        Index index = index();
        for (Description d : descriptions) {
            if (d.parent() != null && !index.descriptions.containsKey(d.parent())) {
                problems.add(new Problem("K2",
                        "the description " + d.id() + " is a section of " + d.parent() + ", which is no description"));
            }
            for (String described : d.describes()) {
                if (!index.terms.containsKey(described) && !index.concepts.containsKey(described)) {
                    problems.add(new Problem("K3",
                            "the description " + d.id() + " describes " + described + ", which is no term or concept"));
                }
            }
            Set<String> seen = new HashSet<>();
            for (String up = d.id(); up != null && index.descriptions.containsKey(up);
                    up = index.descriptions.get(up).parent()) {
                if (!seen.add(up)) {
                    problems.add(new Problem("K4", "the description " + d.id() + " is a section of itself"));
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
        Map<String, Container> byId = new LinkedHashMap<>();
        containers.forEach(container -> byId.put(container.id(), container));
        Set<String> items = new HashSet<>(index.descriptions.keySet());
        items.addAll(index.terms.keySet());
        items.addAll(index.concepts.keySet());
        for (Container container : containers) {
            if (container.parent() != null && !byId.containsKey(container.parent())) {
                problems.add(new Problem("K13", "the container " + container.id() + " lies in " + container.parent()
                        + ", which is no container"));
            }
            for (String item : container.items()) {
                if (!items.contains(item)) {
                    problems.add(new Problem("K13", "the container " + container.id() + " holds " + item
                            + ", which is no description, term or concept"));
                }
            }
        }
        Set<String> bound = new HashSet<>();
        for (Binding binding : bindings) {
            if (!byId.containsKey(binding.container())) {
                problems.add(new Problem("K12", "a binding names " + binding.container() + ", which is no container"));
            } else {
                bound.add(binding.container());
            }
        }
        for (Container container : containers) {
            Set<String> walked = new HashSet<>();
            for (Container up = byId.get(container.parent()); up != null && walked.add(up.id());
                    up = byId.get(up.parent())) {
                if (bound.contains(container.id()) && bound.contains(up.id())) {
                    problems.add(new Problem("K14", "the container " + container.id() + " is bound, and so is "
                            + up.id() + " it lies in: the binding adds nothing"));
                    break;
                }
            }
        }
        for (Container container : containers) {
            boolean reached = false;
            Set<String> walked = new HashSet<>();
            for (Container up = container; up != null && walked.add(up.id()); up = byId.get(up.parent())) {
                reached |= bound.contains(up.id()) || up.owner() != null;
            }
            if (!reached && (container.parent() == null || !byId.containsKey(container.parent()))) {
                problems.add(new Problem("K15", "no binding reaches the container " + container.id() + " ("
                        + container.name() + "): it counts as " + (unbound == Unbound.HIDDEN
                                || unbound == Unbound.AUTO && !bindings.isEmpty() ? "hidden" : "bound to the catalog")));
            }
        }
        for (Container container : containers) {
            if (container.owner() != null && container.owner().type() != ElementType.CATALOG
                    && container.owner().type() != ElementType.CUBE) {
                problems.add(new Problem("K16", "the container " + container.id() + " is owned by "
                        + container.owner().uniqueName() + ", which is neither the catalog nor a cube"));
            }
        }
        for (Import open : imports) {
            problems.add(new Problem("K17", "the container " + open.container() + " imported from " + open.from()
                    + " is not there"));
        }
        return problems;
    }

    /**
     * The knowledge with its imports taken in: an imported container is copied from its knowledge package with the
     * containers inside it and their terms, concepts and descriptions (sections included), marked as imported, bound
     * to the elements it is imported into and lying in no container here. What the package says about its own
     * elements is not copied. An id the catalog already uses is not copied again, so a container imported twice is
     * bound twice. An import whose package or container is missing stays open ({@code K17}).
     *
     * @param packages the knowledge package of a name; null where there is none
     */
    public CatalogKnowledge importing(Function<String, CatalogKnowledge> packages) {
        if (imports.isEmpty()) {
            return this;
        }
        List<Description> newDescriptions = new ArrayList<>(descriptions);
        List<Term> newTerms = new ArrayList<>(terms);
        List<Concept> newConcepts = new ArrayList<>(concepts);
        List<Container> newContainers = new ArrayList<>(containers);
        List<Binding> newBindings = new ArrayList<>(bindings);
        // containers have ids of their own: a domain may share its id with the description it holds
        Set<String> used = new HashSet<>();
        Stream.of(descriptions.stream().map(Description::id), terms.stream().map(Term::id),
                concepts.stream().map(Concept::id)).flatMap(ids -> ids)
                .forEach(used::add);
        Set<String> usedContainers = new HashSet<>();
        containers.stream().map(Container::id).forEach(usedContainers::add);
        List<Import> open = new ArrayList<>();
        for (Import wanted : imports) {
            CatalogKnowledge source = packages.apply(wanted.from());
            Container top = source == null ? null
                    : source.containers().stream().filter(c -> c.id().equals(wanted.container())).findFirst()
                            .orElse(null);
            if (top == null) {
                open.add(wanted);
                continue;
            }
            wanted.into().forEach(target -> newBindings.add(new Binding(top.id(), target)));
            List<Container> taken = new ArrayList<>();
            Set<String> walked = new HashSet<>();
            List<Container> next = new ArrayList<>(List.of(top));
            while (!next.isEmpty()) {
                Container container = next.removeFirst();
                if (walked.add(container.id())) {
                    taken.add(container);
                    source.containers().stream().filter(c -> container.id().equals(c.parent())).forEach(next::add);
                }
            }
            Set<String> items = new HashSet<>();
            taken.forEach(container -> items.addAll(container.items()));
            boolean grown = true;
            while (grown) {
                grown = false;
                for (Description d : source.descriptions()) {
                    if (d.parent() != null && items.contains(d.parent()) && items.add(d.id())) {
                        grown = true;
                    }
                }
            }
            Set<String> known = new HashSet<>(used);
            known.addAll(items);
            java.util.function.Predicate<String> kept = known::contains;
            for (Container container : taken) {
                if (usedContainers.add(container.id())) {
                    newContainers.add(new Container(container.id(), container.kind(), container.name(),
                            container.language(), container == top ? null : container.parent(), container.items(),
                            container.licence(), null, wanted.from()));
                }
            }
            for (Description d : source.descriptions()) {
                if (items.contains(d.id()) && used.add(d.id())) {
                    newDescriptions.add(new Description(d.id(), d.parent(), d.ordinal(), d.name(), d.type(),
                            d.language(), d.body(), d.describes().stream().filter(kept).toList()));
                }
            }
            for (Term term : source.terms()) {
                if (items.contains(term.id()) && used.add(term.id())) {
                    newTerms.add(new Term(term.id(), term.text(), term.language(), term.glossary(), term.definition(),
                            term.example(), term.usage(), term.preferred() != null && kept.test(term.preferred())
                                    ? term.preferred() : null,
                            term.abbreviation(), term.narrower().stream().filter(kept).toList(),
                            term.related().stream().filter(kept).toList(),
                            term.concepts().stream().filter(kept).toList()));
                }
            }
            for (Concept concept : source.concepts()) {
                if (items.contains(concept.id()) && used.add(concept.id())) {
                    newConcepts.add(new Concept(concept.id(), concept.name(), concept.definition(),
                            concept.example(), concept.usage(), concept.taxonomyPath(),
                            concept.related().stream().filter(kept).toList()));
                }
            }
        }
        return new CatalogKnowledge(newDescriptions, newTerms, newConcepts, abouts, newContainers, newBindings,
                unbound, open);
    }

    /** The descriptions below a description, depth first, each level in the order of its ordinals. */
    private List<String> sections(Index index, String parent) {
        List<String> below = new ArrayList<>();
        descriptions.stream().filter(t -> parent.equals(t.parent()))
                .sorted(java.util.Comparator.comparingInt(Description::ordinal)).forEach(t -> {
                    below.add(t.id());
                    below.addAll(sections(index, t.id()));
                });
        return below;
    }

    private List<String> describing(String id) {
        return descriptions.stream().filter(t -> t.describes().contains(id)).map(Description::id).toList();
    }

    /**
     * The terms whose text holds {@code part}, ignoring case: preferred terms and their synonyms alike, each on its
     * own text, in the order the catalog gives them.
     *
     * @param part     what the text holds; empty or {@code null} holds every term
     * @param language the language asked; {@code null} asks every language. A language fits its regional forms and
     *                 they fit it ({@code de} and {@code de-DE}); a term of no language fits every language asked
     * @param kinds    the kinds of term asked (preferred, alternative, abbreviation); none asks every kind
     */
    public List<Term> terms(String part, Locale language, TermKind... kinds) {
        String held = part == null ? "" : part.toLowerCase(Locale.ROOT);
        java.util.Set<TermKind> asked = kinds.length == 0 ? java.util.EnumSet.allOf(TermKind.class)
                : java.util.EnumSet.copyOf(java.util.Arrays.asList(kinds));
        List<Term> found = new ArrayList<>();
        for (Term term : terms) {
            TermKind kind = term.preferred() == null ? TermKind.PREFERRED : synonymKind(term);
            if (asked.contains(kind) && fits(language, term.language())
                    && term.text().toLowerCase(Locale.ROOT).contains(held)) {
                found.add(term);
            }
        }
        return found;
    }

    /** Whether a term of language {@code have} answers a question in {@code asked}. */
    static boolean fits(Locale asked, String have) {
        if (asked == null || have == null || have.isBlank() || "und".equalsIgnoreCase(have)) {
            return true;
        }
        String askedLanguage = asked.getLanguage();
        if (askedLanguage.isEmpty() || "und".equals(askedLanguage)) {
            return true;
        }
        Locale term = Locale.forLanguageTag(have.replace('_', '-'));
        if (!askedLanguage.equalsIgnoreCase(term.getLanguage())) {
            return false;
        }
        // a region asked and a region given must be the same; either one alone is the language
        return asked.getCountry().isEmpty() || term.getCountry().isEmpty()
                || asked.getCountry().equalsIgnoreCase(term.getCountry());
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

        private final Map<String, Description> descriptions = new HashMap<>();
        private final Map<String, Term> terms = new HashMap<>();
        private final Map<String, Concept> concepts = new HashMap<>();
        private final Map<String, Kind> kinds = new HashMap<>();

        private Index(CatalogKnowledge knowledge) {
            knowledge.descriptions.forEach(t -> {
                descriptions.put(t.id(), t);
                kinds.put(t.id(), Kind.DESCRIPTION);
            });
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

        private final List<Description> descriptions = new ArrayList<>();
        private final List<Term> terms = new ArrayList<>();
        private final List<Concept> concepts = new ArrayList<>();
        private final List<About> abouts = new ArrayList<>();

        public Builder description(Description description, Target... about) {
            descriptions.add(description);
            return about(description.id(), about);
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

        private final List<Container> containers = new ArrayList<>();
        private final List<Binding> bindings = new ArrayList<>();
        private Unbound unbound = Unbound.AUTO;

        /** A business domain, taxonomy or glossary and what lies in it. */
        public Builder container(Container container) {
            containers.add(container);
            return this;
        }

        /** The container {@code id} is used by these elements of the catalog. */
        public Builder bind(String container, Target... targets) {
            for (Target target : targets) {
                bindings.add(new Binding(container, target));
            }
            return this;
        }

        private final List<Import> imports = new ArrayList<>();

        /** The container {@code container} of the knowledge package {@code from} is used by these elements. */
        public Builder imports(String from, String container, Target... into) {
            imports.add(new Import(from, container, List.of(into)));
            return this;
        }

        /** What a container no binding reaches counts as; {@link Unbound#AUTO} where not said. */
        public Builder unbound(Unbound setting) {
            this.unbound = setting;
            return this;
        }

        public CatalogKnowledge build() {
            return new CatalogKnowledge(descriptions, terms, concepts, abouts, containers, bindings, unbound, imports);
        }
    }
}
