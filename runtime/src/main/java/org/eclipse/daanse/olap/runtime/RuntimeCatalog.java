/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.runtime;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.daanse.olap.api.Context;
import org.eclipse.daanse.olap.api.Parameter;
import org.eclipse.daanse.olap.api.access.AccessCatalog;
import org.eclipse.daanse.olap.api.access.AccessCube;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.Perspective;
import org.eclipse.daanse.olap.api.element.db.DatabaseSchema;
import org.eclipse.daanse.olap.access.RoleImpl;
import org.eclipse.daanse.olap.api.query.IdentifierSegment;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.element.OlapMetaDataBase;
import org.eclipse.daanse.olap.knowledge.CatalogKnowledge;
import org.eclipse.daanse.olap.metadata.model.LocalizedText;

/**
 * The root of the element tree.
 *
 * <p>Build one with {@link #builder(String)}; the builder is the only way in, so that a catalog is complete
 * the moment it exists.
 */
public class RuntimeCatalog implements Catalog {

    private final String name;
    private final String id = UUID.randomUUID().toString();
    private final Instant loadDate = Instant.now();
    private final List<Cube> cubes = new ArrayList<>();
    private final Role rootRole;
    private Role defaultRole;
    // insertion order: the roles are named to a client in the order the description declares them
    private final Map<String, Role> roles =
            Collections.synchronizedMap(new LinkedHashMap<>());
    private Function<String, Role> roleSource = name -> null;
    private final List<Parameter> parameters = new CopyOnWriteArrayList<>();
    // insertion order: a client is told about the sets in the order the description declares them
    private final Map<String, NamedSet> namedSets =
            Collections.synchronizedMap(new LinkedHashMap<>());
    private Connection internalConnection;
    private volatile LocalizedText description;

    RuntimeCatalog(String name, List<RuntimeCube> cubes) {
        this.name = name;
        RoleImpl role = new RoleImpl();
        role.grant(this, AccessCatalog.ALL);
        for (RuntimeCube cube : cubes) {
            cube.catalog(this);
            this.cubes.add(cube);
            role.grant(cube, AccessCube.ALL);
        }
        role.makeImmutable();
        this.rootRole = role;
        this.defaultRole = role;
    }

    /** The role that sees everything; the engine resolves names with it. */
    public Role rootRole() {
        return rootRole;
    }

    /** A set the catalog knows by name, above every cube. */
    void namedSet(NamedSet set) {
        namedSets.put(set.getName(), set);
    }

    /** The sets the catalog knows by name, in the order the description declares them. */
    List<? extends NamedSet> namedSets() {
        synchronized (namedSets) {
            return List.copyOf(namedSets.values());
        }
    }

    void role(String name, Role role) {
        roles.put(name, role);
    }

    /** The names of the roles the description declares, in the order it declares them. */
    public List<String> roleNames() {
        synchronized (roles) {
            return List.copyOf(roles.keySet());
        }
    }

    void defaultRole(Role role) {
        this.defaultRole = role;
    }

    /** Asked for a role the catalog does not know, such as one looked up per tenant. */
    public void roleSource(Function<String, Role> source) {
        this.roleSource = source;
    }

    /** Starts a new catalog. */
    static RuntimeCatalogBuilder builder(String name) {
        return new RuntimeCatalogBuilder(name);
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String getDescription() {
        LocalizedText text = description;
        return text == null ? null : text.text();
    }

    /**
     * The description in that language: its translation, by the language alone where the locale has none, its own
     * text otherwise.
     */
    public String getDescription(Locale language) {
        LocalizedText text = description;
        return text == null ? null : text.resolve(language);
    }

    /** Sets the description the catalog's description gives, with its translations. */
    void description(LocalizedText text) {
        this.description = text;
    }

    @Override
    public String getId() {
        return id;
    }

    /**
     * Gives every cube a place to stand while values are tried out: a hierarchy named {@code Scenario} whose
     * member the engine reads a cell under, so that a what-if value reaches the cell without anything being
     * written. Only a catalog that has somewhere to put a written value gets one.
     */
    public void standsForTryingValuesOut() {
        for (Cube cube : getCubes()) {
            if (!(cube instanceof RuntimeCube own)) {
                continue;
            }
            boolean already = own.getHierarchies().stream().anyMatch(Hierarchy::isScenario);
            if (already) {
                continue;
            }
            RuntimeHierarchy stand = own.dimension("Scenario").hierarchy("Scenario", true);
            stand.level("Scenario");
            stand.allMember("All Scenarios");
        }
    }

    @Override
    public List<Cube> getCubes() {
        return List.copyOf(cubes);
    }

    @Override
    public Optional<? extends Cube> lookupCube(String cubeName) {
        // as MDX finds a name: the exact one first, else one that differs in case only
        Optional<? extends Cube> exact = cubes.stream().filter(c -> c.getName().equals(cubeName)).findFirst();
        return exact.isPresent() ? exact
                : cubes.stream().filter(c -> c.getName().equalsIgnoreCase(cubeName)).findFirst();
    }

    private volatile CatalogKnowledge knowledge =
            CatalogKnowledge.EMPTY;

    /** What is written about the catalog and its elements, as its description tells it. */
    /** The knowledge as each role sees it, worked out once per role and kept with this catalog. */
    private final Map<Role, CatalogKnowledge> seen =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** The knowledge as a reader of {@code role} sees it, {@code sees} telling which elements it sees. */
    public CatalogKnowledge knowledgeSeenBy(Role role,
            Predicate<CatalogKnowledge.Target> sees) {
        if (role == null) {
            return knowledge.seenBy(sees);
        }
        return seen.computeIfAbsent(role, r -> knowledge.seenBy(sees));
    }

    public void knowledge(CatalogKnowledge value) {
        seen.clear();
        knowledge = Objects.requireNonNull(value);
    }

    @Override
    public CatalogKnowledge getKnowledge() {
        return knowledge;
    }

    private final List<Perspective> perspectives =
            new CopyOnWriteArrayList<>();

    /** A perspective of one of the catalog's cubes, bound after the cubes. */
    public void perspective(Perspective perspective) {
        perspectives.add(perspective);
    }

    @Override
    public List<Perspective> getPerspectives() {
        return List.copyOf(perspectives);
    }

    @Override
    public Optional<Perspective> lookupPerspective(String perspectiveName) {
        // as a cube's name: the exact one first, else one that differs in case only
        Optional<Perspective> exact = perspectives.stream()
                .filter(p -> p.getName().equals(perspectiveName)).findFirst();
        return exact.isPresent() ? exact
                : perspectives.stream().filter(p -> p.getName().equalsIgnoreCase(perspectiveName)).findFirst();
    }

    @Override
    public Role getDefaultRole() {
        return defaultRole;
    }

    @Override
    public Role lookupRole(String role) {
        Role known = roles.get(role);
        if (known == null && role != null) {
            // as a name is found: one that differs in case only
            known = roles.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(role))
                    .map(Map.Entry::getValue).findFirst().orElse(null);
        }
        return known != null ? known : roleSource.apply(role);
    }

    @Override
    public CatalogReader getCatalogReaderWithDefaultRole() {
        // without access control, as the API says: the engine's own reads see the whole catalog
        return reader(rootRole, null);
    }

    /**
     * Makes the readers of this catalog: a source family with reads of its own (a context-constrained one, a
     * native one) puts a reader of its own here; the runtime's own reader otherwise.
     */
    @FunctionalInterface
    public interface ReaderFactory {
        RuntimeCatalogReader create(RuntimeCatalog catalog, Role role, Context<?> context,
                RuntimeCube cube);
    }

    private ReaderFactory readers = RuntimeCatalogReader::new;

    public void readers(ReaderFactory factory) {
        this.readers = factory;
    }

    /** A reader of this catalog for a role, over one cube or none, as the family makes them. */
    public RuntimeCatalogReader reader(Role role, RuntimeCube cube) {
        return readers.create(this, role, context, cube);
    }

    private Context<?> context;

    private MemberBudget memberBudget;

    /**
     * The rows of the dimensions read for the levels of several hierarchies, by cube, levels and the members they
     * were narrowed to (RuntimeCatalogReader.rowsOf): the reads that cost -- a fetch over the facts, or a source's
     * rows -- are made once per catalog. Forgotten whole when members or cells change; bounded by entries, as the
     * answers are small sets of key paths.
     */
    private final Map<Object, Set<List<List<Object>>>> dimensionRows =
            new ConcurrentHashMap<>();

    private static final int MAX_DIMENSION_ROWS_ENTRIES = 10_000;

    Set<List<List<Object>>> dimensionRows(Object key,
            Function<Object, Set<List<List<Object>>>> read) {
        if (dimensionRows.size() >= MAX_DIMENSION_ROWS_ENTRIES) {
            dimensionRows.clear();
        }
        return dimensionRows.computeIfAbsent(key, read);
    }

    /** Forgets the rows of the dimensions: after members or cells changed, the next question reads them again. */
    public void forgetDimensionRows() {
        dimensionRows.clear();
    }

    /** The budget the member loaders of this catalog share; {@code null} for a catalog built by hand. */
    public MemberBudget memberBudget() {
        return memberBudget;
    }

    void memberBudget(MemberBudget value) {
        this.memberBudget = value;
    }

    /**
     * Attaches this catalog to the context serving it.
     *
     * <p>A reader has to be able to answer which context it belongs to: the calc layer
     * reads configuration through that path, and a reader that answers null makes a
     * perfectly ordinary expression fail with a null pointer.
     */
    public void context(Context<?> value) {
        this.context = value;
    }

    /** The context serving this catalog, or {@code null} while none has claimed it. */
    public Context<?> context() {
        return context;
    }

    @Override
    public Parameter[] getParameters() {
        return parameters.toArray(new Parameter[0]);
    }

    void parameter(Parameter parameter) {
        parameters.add(parameter);
    }

    @Override
    public Instant getCatalogLoadDate() {
        return loadDate;
    }

    @Override
    public List<Exception> getWarnings() {
        return List.copyOf(warnings);
    }

    private final List<Exception> warnings = new CopyOnWriteArrayList<>();

    /** What went wrong while the catalog was bound without stopping the binding; a client reads it as a warning. */
    public void warning(Exception warning) {
        warnings.add(warning);
    }

    @Override
    public NamedSet getNamedSet(String setName) {
        return namedSets.get(setName);
    }

    @Override
    public NamedSet getNamedSet(IdentifierSegment segment) {
        synchronized (namedSets) {
            for (Map.Entry<String, NamedSet> entry : namedSets.entrySet()) {
                if (Util.matches(segment, entry.getKey())) {
                    return entry.getValue();
                }
            }
        }
        return null;
    }

    private Supplier<List<? extends DatabaseSchema>> databaseSchemas = List::of;

    @Override
    public List<? extends DatabaseSchema> getDatabaseSchemas() {
        return databaseSchemas.get();
    }

    /** A source family that has a database under it describes its schemas here. */
    public void databaseSchemas(Supplier<List<? extends DatabaseSchema>> supplier) {
        this.databaseSchemas = supplier;
    }

    /**
     * The connection the engine uses for its own lookups while it resolves a query.
     *
     * <p>Set by the context that serves this catalog, because the catalog itself does not
     * know which context it belongs to until one is built over it.
     */
    @Override
    public Connection getInternalConnection() {
        if (internalConnection == null) {
            throw new IllegalStateException("catalog " + name
                    + " has no context yet; build one with ProviderContext.over(...) first");
        }
        return internalConnection;
    }

    public void internalConnection(Connection connection) {
        this.internalConnection = connection;
    }

    private final Map<String, Object> meta = new LinkedHashMap<>();

    void meta(String key, Object value) {
        meta.put(key, value);
    }

    @Override
    public MetaData getMetaData() {
        return new OlapMetaDataBase(meta);
    }

    @Override
    public String toString() {
        return "RuntimeCatalog[" + name + "]";
    }

    private Object family;

    @SuppressWarnings("unchecked")
    public <T> T family() {
        return (T) family;
    }

    public void family(Object value) {
        this.family = value;
    }
}
