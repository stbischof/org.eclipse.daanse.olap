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
package org.eclipse.daanse.olap.xmla.connector.multidimensional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Binding;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Concept;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Container;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.ContainerKind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Found;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Kind;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Target;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Term;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge.Description;
import org.eclipse.daanse.olap.xmla.connector.ContextListSupplyer;
import org.eclipse.daanse.olap.xmla.connector.common.DiscoverScope;
import org.eclipse.daanse.xmla.api.RestrictionValues;
import org.eclipse.daanse.xmla.api.XmlaRequest;
import org.eclipse.daanse.xmla.model.rowset.daanse.DaanseschemaConceptsRow;
import org.eclipse.daanse.xmla.model.rowset.daanse.DaanseschemaDescriptionsRow;
import org.eclipse.daanse.xmla.model.rowset.daanse.DaanseschemaGlossariesRow;
import org.eclipse.daanse.xmla.model.rowset.daanse.DaanseschemaTermRelationsRow;
import org.eclipse.daanse.xmla.model.rowset.daanse.DaanseschemaTermsRow;
import org.eclipse.daanse.xmla.model.rowset.daanse.RowsetDaanseFactory;
import org.eclipse.emf.ecore.EObject;

/**
 * The rowsets of what is written about a catalog and its elements ({@code DAANSESCHEMA_*}): each row names its
 * element and how it was reached from it; the finds are the catalog's ({@link CatalogKnowledge#about(Target)}).
 * A caller sees the rows of the elements its role shows: the catalog when it may open it, an element of a cube when
 * the cube is listed for it and, for a dimension, hierarchy, level, measure or member, when that element is shown.
 */
public final class KnowledgeDiscover {

    private static final RowsetDaanseFactory FACTORY = RowsetDaanseFactory.eINSTANCE;

    private final ContextListSupplyer contexts;

    public KnowledgeDiscover(ContextListSupplyer contexts) {
        this.contexts = contexts;
    }

    /** A find for an element of a catalog, with the catalog's knowledge to read it from. */
    private record Hit(String catalog, Found found, CatalogKnowledge knowledge) {
    }

    public List<EObject> descriptions(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> language = restrictions.value("LANGUAGE");
        List<EObject> rows = new ArrayList<>();
        for (Hit hit : hits(restrictions, caller, Kind.DESCRIPTION)) {
            Description description = byId(hit.knowledge().descriptions(), Description::id).get(hit.found().id());
            if (language.isPresent() && !language.get().equalsIgnoreCase(description.language())) {
                continue;
            }
            DaanseschemaDescriptionsRow row = FACTORY.createDaanseschemaDescriptionsRow();
            target(hit, row::setCatalogName, row::setCubeName, row::setElementType, row::setElementUniqueName,
                    row::setReachedBy);
            row.setDescriptionId(description.id());
            set(description.parent(), row::setParentDescriptionId);
            row.setOrdinal(description.ordinal());
            set(description.name(), row::setDescriptionName);
            set(description.type(), row::setDescriptionType);
            set(description.language(), row::setLanguage);
            set(description.body(), row::setBody);
            rows.add(row);
        }
        return rows;
    }

    public List<EObject> terms(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> language = restrictions.value("LANGUAGE");
        List<EObject> rows = new ArrayList<>();
        for (Hit hit : hits(restrictions, caller, Kind.TERM)) {
            Term term = byId(hit.knowledge().terms(), Term::id).get(hit.found().id());
            if (language.isPresent() && !language.get().equalsIgnoreCase(term.language())) {
                continue;
            }
            Map<String, Concept> concepts = byId(hit.knowledge().concepts(), Concept::id);
            DaanseschemaTermsRow row = FACTORY.createDaanseschemaTermsRow();
            target(hit, row::setCatalogName, row::setCubeName, row::setElementType, row::setElementUniqueName,
                    row::setReachedBy);
            row.setTermId(term.id());
            row.setTerm(term.text());
            set(term.language(), row::setLanguage);
            set(term.glossary(), row::setGlossaryName);
            row.setTermKind(hit.found().termKind().spoken());
            set(term.preferred(), row::setPreferredTermId);
            set(term.definition(), row::setDefinition);
            set(term.example(), row::setExample);
            set(term.usage(), row::setUsage);
            List<Concept> named = term.concepts().stream().map(concepts::get).toList();
            if (!named.isEmpty()) {
                row.setConceptName(named.stream().map(Concept::name).collect(Collectors.joining("; ")));
                String paths = named.stream().map(Concept::taxonomyPath).filter(p -> p != null && !p.isEmpty())
                        .distinct().collect(Collectors.joining("; "));
                set(paths.isEmpty() ? null : paths, row::setTaxonomyPath);
            }
            rows.add(row);
        }
        return rows;
    }

    /**
     * How each term found for an element relates: the term it is a synonym of, its narrower, wider and related terms
     * and the concepts it means.
     */
    public List<EObject> termRelations(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> termId = restrictions.value("TERM_ID");
        List<EObject> rows = new ArrayList<>();
        for (Hit hit : hits(restrictions, caller, Kind.TERM)) {
            CatalogKnowledge knowledge = hit.knowledge();
            Map<String, Term> terms = byId(knowledge.terms(), Term::id);
            Map<String, Concept> concepts = byId(knowledge.concepts(), Concept::id);
            Term term = terms.get(hit.found().id());
            if (termId.isPresent() && !termId.get().equals(term.id())) {
                continue;
            }
            List<String[]> relations = new ArrayList<>();
            if (term.preferred() != null) {
                relations.add(new String[] { "synonym of", term.preferred(), terms.get(term.preferred()).text(),
                        "term" });
            }
            term.narrower().forEach(n -> relations.add(new String[] { "narrower", n, terms.get(n).text(), "term" }));
            for (Term other : knowledge.terms()) {
                if (other.narrower().contains(term.id())) {
                    relations.add(new String[] { "wider", other.id(), other.text(), "term" });
                }
            }
            LinkedHashSet<String> related = new LinkedHashSet<>(term.related());
            knowledge.terms().stream().filter(o -> o.related().contains(term.id())).map(Term::id)
                    .forEach(related::add);
            related.forEach(r -> relations.add(new String[] { "related", r, terms.get(r).text(), "term" }));
            term.concepts().forEach(c -> relations.add(new String[] { "means", c, concepts.get(c).name(),
                    "concept" }));
            for (String[] relation : relations) {
                DaanseschemaTermRelationsRow row = FACTORY.createDaanseschemaTermRelationsRow();
                target(hit, row::setCatalogName, row::setCubeName, row::setElementType, row::setElementUniqueName,
                        row::setReachedBy);
                row.setTermId(term.id());
                row.setRelation(relation[0]);
                row.setOtherId(relation[1]);
                row.setOtherName(relation[2]);
                row.setOtherKind(relation[3]);
                rows.add(row);
            }
        }
        return rows;
    }

    public List<EObject> concepts(RestrictionValues restrictions, XmlaRequest caller) {
        List<EObject> rows = new ArrayList<>();
        for (Hit hit : hits(restrictions, caller, Kind.CONCEPT)) {
            Concept concept = byId(hit.knowledge().concepts(), Concept::id).get(hit.found().id());
            DaanseschemaConceptsRow row = FACTORY.createDaanseschemaConceptsRow();
            target(hit, row::setCatalogName, row::setCubeName, row::setElementType, row::setElementUniqueName,
                    row::setReachedBy);
            row.setConceptId(concept.id());
            set(concept.name(), row::setConceptName);
            set(concept.definition(), row::setDefinition);
            set(concept.example(), row::setExample);
            set(concept.usage(), row::setUsage);
            set(concept.taxonomyPath(), row::setTaxonomyPath);
            rows.add(row);
        }
        return rows;
    }

    /**
     * The business domains, taxonomies and glossaries of the catalogs the caller sees, one row per container and
     * element that uses it: the cube that owns it ({@code OWNER}), the element it is bound or imported into
     * ({@code BINDING}), the element a container it lies in reaches so ({@code PARENT}), or, reaching nothing, the
     * catalog ({@code CATALOG}). A glossary that only the terms name, by its name and language, is the catalog's. The
     * knowledge is read as the caller's roles see it, so a container that reaches nothing the caller sees is not
     * listed; {@code SCOPE_UNIQUE_NAME} and {@code DEPTH} keep the rows of the elements from a start as deep as asked.
     */
    public List<EObject> glossaries(RestrictionValues restrictions, XmlaRequest caller) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> kind = restrictions.value("CONTAINER_KIND");
        Optional<String> language = restrictions.value("LANGUAGE");
        List<EObject> rows = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            CatalogReader reader = contexts.getConnection(caller, catalog.getName()).getCatalogReader();
            CatalogKnowledge knowledge = reader.getKnowledge();
            Optional<Scope> scope = Scope.of(restrictions, reader, catalog.getName());
            Map<String, Container> byId = byId(knowledge.containers(), Container::id);
            Set<String> terms = new HashSet<>();
            knowledge.terms().forEach(term -> terms.add(term.id()));
            List<Container> all = new ArrayList<>(knowledge.containers());
            // a glossary no container declares is named by its terms, by its name and language
            Map<Container, Integer> named = new LinkedHashMap<>();
            for (Term term : knowledge.terms()) {
                if (term.glossary() != null && all.stream().noneMatch(c -> c.kind() == ContainerKind.GLOSSARY
                        && term.glossary().equals(c.name()) && Objects.equals(term.language(), c.language()))) {
                    named.merge(new Container("glossary:" + term.glossary()
                            + (term.language() == null ? "" : ":" + term.language()), ContainerKind.GLOSSARY,
                            term.glossary(), term.language(), null, List.of()), 1, Integer::sum);
                }
            }
            for (Container container : all) {
                if (!kept(container, kind, language)) {
                    continue;
                }
                int count = termsIn(container, knowledge, terms);
                for (Use use : uses(container, byId, knowledge.bindings(), catalog.getName())) {
                    if (shown(reader, use.target()) && (cubeName.isEmpty() || use.target().cube() != null
                            && cubeName.get().equalsIgnoreCase(use.target().cube()))
                            && (scope.isEmpty() || scope.get().holds(use.target(), reader))) {
                        rows.add(glossaryRow(catalog.getName(), container, count, use));
                    }
                }
            }
            named.forEach((implicit, count) -> {
                Target opened = Target.catalog(catalog.getName());
                if (kept(implicit, kind, language) && cubeName.isEmpty()
                        && (scope.isEmpty() || scope.get().holds(opened, reader))) {
                    rows.add(glossaryRow(catalog.getName(), implicit, count,
                            new Use(opened, "CATALOG")));
                }
            });
        }
        return rows;
    }

    /**
     * Where a read starts and how deep it goes ({@code SCOPE_UNIQUE_NAME}, {@code DEPTH}): the element and the
     * elements below it, in the order catalog, cube, dimension, hierarchy, level, member; a measure group, calculated
     * member, named set and KPI stand beside the dimensions, a measure beside the hierarchies, a role beside the cubes.
     * Members are read only where {@code ELEMENT_TYPE} asks for them.
     *
     * @param type       what the element is; null where the restriction names no element of the catalog
     * @param cube       its cube; null for the catalog
     * @param uniqueName its unique name
     * @param depth      how many levels below it are read; {@link Integer#MAX_VALUE} for all
     * @param members    whether members are read
     */
    private record Scope(CatalogKnowledge.ElementType type, String cube, String uniqueName, int depth,
            boolean members) {

        /** The scope the restrictions name; none where they name neither a start nor a depth. */
        static Optional<Scope> of(RestrictionValues restrictions, CatalogReader reader, String catalog) {
            Optional<String> start = restrictions.value("SCOPE_UNIQUE_NAME").filter(v -> !v.isBlank());
            Optional<String> deep = restrictions.value("DEPTH").filter(v -> !v.isBlank());
            if (start.isEmpty() && deep.isEmpty()) {
                return Optional.empty();
            }
            int depth = deep.map(String::trim).map(d -> "ALL".equalsIgnoreCase(d) ? Integer.MAX_VALUE : depth(d))
                    .orElse(Integer.MAX_VALUE);
            boolean members = restrictions.value("ELEMENT_TYPE").filter("member"::equalsIgnoreCase).isPresent();
            Optional<String> cubeName = restrictions.value("CUBE_NAME");
            // without a start, the read starts at the cube named, else at the catalog
            String name = start.orElseGet(() -> cubeName.map(cube -> "[" + cube + "]").orElse(catalog)).trim();
            String bare = name.startsWith("[") && name.endsWith("]") ? name.substring(1, name.length() - 1) : name;
            if (name.equalsIgnoreCase(catalog)) {
                return Optional.of(new Scope(CatalogKnowledge.ElementType.CATALOG, null, catalog, depth, members));
            }
            String cube = cubeName.orElse(bare);
            for (CubeScope in : CubeScope.within(reader, Optional.of(cube))) {
                if (bare.equalsIgnoreCase(in.name())) {
                    return Optional.of(new Scope(CatalogKnowledge.ElementType.CUBE, in.name(), "[" + in.name() + "]",
                            depth, members));
                }
                for (Dimension dimension : in.dimensions()) {
                    if (name.equalsIgnoreCase(dimension.getUniqueName())) {
                        return Optional.of(new Scope(CatalogKnowledge.ElementType.DIMENSION, in.name(), name, depth,
                                members));
                    }
                    for (Hierarchy hierarchy : in.hierarchies(dimension)) {
                        if (name.equalsIgnoreCase(hierarchy.getUniqueName())) {
                            return Optional.of(new Scope(CatalogKnowledge.ElementType.HIERARCHY, in.name(), name,
                                    depth, members));
                        }
                        for (var level : in.levels(hierarchy)) {
                            if (name.equalsIgnoreCase(level.getUniqueName())) {
                                return Optional.of(new Scope(CatalogKnowledge.ElementType.LEVEL, in.name(), name,
                                        depth, members));
                            }
                        }
                    }
                }
            }
            // a start the catalog does not have holds nothing
            return Optional.of(new Scope(null, cube, name, depth, members));
        }

        private static int depth(String value) {
            try {
                int depth = Integer.parseInt(value);
                if (depth >= 0) {
                    return depth;
                }
            } catch (NumberFormatException notANumber) {
                // said below
            }
            throw new IllegalArgumentException("DEPTH is a number from 0, or ALL: " + value);
        }

        /** How far below the catalog an element of a type stands. */
        private static int rank(CatalogKnowledge.ElementType type) {
            return switch (type) {
            case CATALOG -> 0;
            case CUBE, ROLE -> 1;
            case DIMENSION, MEASURE_GROUP, CALCULATED_MEMBER, NAMED_SET, KPI -> 2;
            case HIERARCHY, MEASURE -> 3;
            case LEVEL -> 4;
            case MEMBER -> 5;
            };
        }

        /** Whether the target is the element or below it, no deeper than asked. */
        boolean holds(Target target, CatalogReader reader) {
            if (type == null || target.type() == CatalogKnowledge.ElementType.MEMBER && !members) {
                return false;
            }
            int below = rank(target.type()) - rank(type);
            if (below < 0 || below > depth) {
                return false;
            }
            if (type == CatalogKnowledge.ElementType.CATALOG) {
                return true;
            }
            if (target.cube() == null || !cube.equalsIgnoreCase(target.cube())) {
                return false;
            }
            String name = target.uniqueName() == null ? "" : target.uniqueName().toLowerCase(java.util.Locale.ROOT);
            String start = uniqueName.toLowerCase(java.util.Locale.ROOT);
            return switch (type) {
            case CUBE -> true;
            // below a dimension or hierarchy is what its unique name starts with: the measures below [Measures]
            case DIMENSION, HIERARCHY -> name.equals(start) || name.startsWith(start + ".");
            case LEVEL -> name.equals(start) || target.type() == CatalogKnowledge.ElementType.MEMBER
                    && levelOf(target, reader).equalsIgnoreCase(uniqueName);
            default -> false;
            };
        }

        /** The unique name of the level of a member target; empty where it cannot be found. */
        private static String levelOf(Target target, CatalogReader reader) {
            for (CubeScope in : CubeScope.within(reader, Optional.of(target.cube()))) {
                Optional<Member> member = member(in, target.uniqueName());
                if (member.isPresent()) {
                    return member.get().getLevel().getUniqueName();
                }
            }
            return "";
        }
    }

    /** An element that uses a container, and how the container reaches it. */
    private record Use(Target target, String way) {
    }

    private static boolean kept(Container container, Optional<String> kind, Optional<String> language) {
        return (kind.isEmpty() || kind.get().equalsIgnoreCase(spoken(container.kind())))
                && (language.isEmpty() || language.get().equalsIgnoreCase(container.language()));
    }

    private static String spoken(ContainerKind kind) {
        return kind.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Who uses a container: its owner and bindings, then those of the containers it lies in; else the catalog. */
    private static List<Use> uses(Container container, Map<String, Container> byId, List<Binding> bindings,
            String catalog) {
        LinkedHashSet<Use> uses = new LinkedHashSet<>();
        Set<String> walked = new HashSet<>();
        for (Container up = container; up != null && walked.add(up.id()); up = byId.get(up.parent())) {
            if (up.owner() != null) {
                uses.add(new Use(up.owner(), up == container ? "OWNER" : "PARENT"));
            }
            String way = up == container ? "BINDING" : "PARENT";
            for (Binding binding : bindings) {
                if (binding.container().equals(up.id())) {
                    uses.add(new Use(binding.target(), way));
                }
            }
        }
        if (uses.isEmpty()) {
            uses.add(new Use(Target.catalog(catalog), "CATALOG"));
        }
        return List.copyOf(uses);
    }

    /**
     * How many of the terms the caller sees lie in a container: named among its items, or among those of a container
     * inside it, or, for a glossary, naming it by its name and language.
     */
    private static int termsIn(Container container, CatalogKnowledge knowledge, Set<String> terms) {
        Set<String> inside = new HashSet<>();
        Set<String> walked = new HashSet<>();
        List<Container> open = new ArrayList<>(List.of(container));
        while (!open.isEmpty()) {
            Container next = open.removeLast();
            if (!walked.add(next.id())) {
                continue;
            }
            next.items().stream().filter(terms::contains).forEach(inside::add);
            if (next.kind() == ContainerKind.GLOSSARY) {
                knowledge.terms().stream().filter(t -> next.name() != null && next.name().equals(t.glossary())
                        && Objects.equals(next.language(), t.language())).map(Term::id).forEach(inside::add);
            }
            knowledge.containers().stream().filter(c -> next.id().equals(c.parent())).forEach(open::add);
        }
        return inside.size();
    }

    private static DaanseschemaGlossariesRow glossaryRow(String catalog, Container container, int terms, Use use) {
        DaanseschemaGlossariesRow row = FACTORY.createDaanseschemaGlossariesRow();
        row.setCatalogName(catalog);
        row.setContainerId(container.id());
        row.setContainerKind(spoken(container.kind()));
        set(container.name(), row::setContainerName);
        set(container.language(), row::setLanguage);
        set(container.parent(), row::setParentId);
        set(container.licence(), row::setLicence);
        set(container.importedFrom(), row::setImportedFrom);
        row.setTermCount(terms);
        Target target = use.target();
        set(target.cube(), row::setCubeName);
        row.setElementType(target.type().spoken());
        // a catalog may be served under another name than its description's: the catalog is named as served
        row.setElementUniqueName(
                target.type() == CatalogKnowledge.ElementType.CATALOG ? catalog : target.uniqueName());
        row.setReachedBy(use.way());
        return row;
    }

    /**
     * The finds of one kind for the elements the restrictions name, below {@code SCOPE_UNIQUE_NAME} no deeper than
     * {@code DEPTH}, and the caller is shown.
     */
    private List<Hit> hits(RestrictionValues restrictions, XmlaRequest caller, Kind kind) {
        Optional<String> catalogName = restrictions.value("CATALOG_NAME").or(restrictions::catalogProperty);
        Optional<String> cubeName = restrictions.value("CUBE_NAME");
        Optional<String> elementType = restrictions.value("ELEMENT_TYPE");
        Optional<String> uniqueName = restrictions.value("ELEMENT_UNIQUE_NAME");
        Optional<String> reachedBy = restrictions.value("REACHED_BY");
        List<Hit> hits = new ArrayList<>();
        for (Catalog catalog : DiscoverScope.catalogs(contexts, catalogName, caller)) {
            CatalogReader reader = contexts.getConnection(caller, catalog.getName()).getCatalogReader();
            // the knowledge as the caller's roles see it: what the engine shows every door alike
            CatalogKnowledge knowledge = reader.getKnowledge();
            if (knowledge.abouts().isEmpty()) {
                continue;
            }
            Optional<Scope> scope = Scope.of(restrictions, reader, catalog.getName());
            for (Target target : knowledge.targets()) {
                if (cubeName.isPresent() && (target.cube() == null || !cubeName.get().equalsIgnoreCase(target.cube()))
                        || elementType.isPresent() && !elementType.get().equalsIgnoreCase(target.type().spoken())
                        || uniqueName.isPresent() && !uniqueName.get().equalsIgnoreCase(target.uniqueName())
                        || scope.isPresent() && !scope.get().holds(target, reader) || !shown(reader, target)) {
                    continue;
                }
                for (Found found : knowledge.about(target)) {
                    if (found.kind() == kind
                            && (reachedBy.isEmpty() || reachedBy.get().equalsIgnoreCase(found.way().name()))) {
                        hits.add(new Hit(catalog.getName(), found, knowledge));
                    }
                }
            }
        }
        return hits;
    }

    /**
     * Whether the caller is shown the element: anything of a catalog it may open that belongs to no cube; for a
     * cube's element, the cube must be listed for the caller and a dimension, hierarchy, level, measure or member
     * shown in it. A measure group, calculated member without a name to resolve, named set or KPI follows its cube.
     */
    private static boolean shown(CatalogReader reader, Target target) {
        if (target.cube() == null) {
            return true;
        }
        for (CubeScope scope : CubeScope.within(reader, Optional.of(target.cube()))) {
            if (!scope.isVisible()) {
                continue;
            }
            String name = target.uniqueName();
            switch (target.type()) {
            case DIMENSION:
                return scope.dimensions().stream().anyMatch(d -> name.equalsIgnoreCase(d.getUniqueName()));
            case HIERARCHY:
                return hierarchies(scope).stream().anyMatch(h -> name.equalsIgnoreCase(h.getUniqueName()));
            case LEVEL:
                return hierarchies(scope).stream().flatMap(h -> scope.levels(h).stream())
                        .anyMatch(l -> name.equalsIgnoreCase(l.getUniqueName()));
            case MEASURE, MEMBER, CALCULATED_MEMBER:
                // a calculated member of the cube is found by its name; one a query defines is not there to look up
                // the catalog's reader finds a member of any cube: it counts only where the cube holds its dimension
                return member(scope, name).filter(m -> scope.ownDimensions().contains(m.getDimension()))
                        .map(scope::shows).orElse(target.type() == CatalogKnowledge.ElementType.CALCULATED_MEMBER);
            default:
                return true;
            }
        }
        return false;
    }

    private static List<Hierarchy> hierarchies(CubeScope scope) {
        List<Hierarchy> all = new ArrayList<>();
        for (Dimension dimension : scope.dimensions()) {
            all.addAll(scope.hierarchies(dimension));
        }
        return all;
    }

    private static Optional<Member> member(CubeScope scope, String uniqueName) {
        try {
            return Optional.ofNullable(scope.reader().getMemberByUniqueName(
                    org.eclipse.daanse.olap.common.Util.parseIdentifier(uniqueName), false));
        } catch (RuntimeException notAName) {
            return Optional.empty();
        }
    }

    private static void target(Hit hit, java.util.function.Consumer<String> catalog,
            java.util.function.Consumer<String> cube, java.util.function.Consumer<String> type,
            java.util.function.Consumer<String> uniqueName, java.util.function.Consumer<String> reachedBy) {
        Target target = hit.found().target();
        catalog.accept(hit.catalog());
        set(target.cube(), cube);
        type.accept(target.type().spoken());
        // a catalog may be served under another name than its description's: the catalog is named as served
        uniqueName.accept(target.type() == CatalogKnowledge.ElementType.CATALOG ? hit.catalog() : target.uniqueName());
        reachedBy.accept(hit.found().way().name());
    }

    /** Sets a column that has a value; a column without one is left out of the row, not written empty. */
    private static void set(String value, java.util.function.Consumer<String> setter) {
        if (value != null) {
            setter.accept(value);
        }
    }

    private static <T> Map<String, T> byId(List<T> items, Function<T, String> id) {
        return items.stream().collect(Collectors.toMap(id, Function.identity(), (a, b) -> a));
    }
}
