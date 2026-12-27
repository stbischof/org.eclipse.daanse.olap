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
package org.eclipse.daanse.olap.provider.store;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URL;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.CubeDef;
import org.eclipse.daanse.olap.metadata.model.DimensionDef;
import org.eclipse.daanse.olap.metadata.model.DimensionUsageDef;
import org.eclipse.daanse.olap.metadata.model.FactRow;
import org.eclipse.daanse.olap.metadata.model.HierarchyDef;
import org.eclipse.daanse.olap.metadata.model.LevelDef;
import org.eclipse.daanse.olap.metadata.model.MeasureDef;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDimensionDef;
import org.eclipse.daanse.olap.metadata.model.ParentChildHierarchyDef;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.metadata.relational.OrderedColumnDef;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.ContextHint;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSpec;
import org.eclipse.daanse.olap.provider.api.spi.ProviderCapabilities;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.api.spi.WritebackSink;

/**
 * Members and facts held in memory, for a catalog described in code.
 *
 * <pre>{@code
 * MemoryStore store = MemoryStore.of(catalog);
 * store.members("Geo").add("North").add("North", "A").add("North", "B");
 * store.fact("Sales").at("Geo", "North", "A").value("Amount", 10).add();
 * }</pre>
 *
 * <p>Members belong to a dimension of the description, so every usage of a shared dimension sees
 * the same members. A fact names one member per dimension usage by its key path. A fact that
 * names no member of a dimension counts for every member of it: the value does not vary by that
 * dimension, and is not additive along it. A fact that names a hierarchy with an empty key path
 * belongs to no member of it: only the All member still sees it, as after a join that found no row.
 *
 * <p>Cells are aggregated when they are fetched, with the aggregator of each measure.
 */
public final class MemoryStore implements MemberSource, CellSource, ProviderCapabilities, DrillThroughSource,
        WritebackSink {

    /** A member with the members below it. */
    static final class Node {
        final MemberSpec spec;
        final Map<Object, Node> children = new LinkedHashMap<>();

        Node(MemberSpec spec) {
            this.spec = spec;
        }
    }

    /** The values of one fact and the key path it has in the hierarchies it names. */
    private record Fact(Map<String, List<Object>> paths, Map<String, Object> values) {
    }

    private final CatalogDef catalog;
    private final Map<HierarchyDef, Node> trees = new LinkedHashMap<>();
    /** The rows of a dimension that declares them: each row the key path it has in the hierarchies it names. */
    private final Map<DimensionDef, List<Map<HierarchyDef, List<Object>>>> dimensionRows = new LinkedHashMap<>();
    private final Map<String, List<Fact>> facts = new LinkedHashMap<>();
    /** The facts written since the last commit, to take back on a rollback. */
    private final Map<String, List<Fact>> written = new LinkedHashMap<>();
    private boolean membersFromFacts;

    private MemoryStore(CatalogDef catalog) {
        this.catalog = catalog;
    }

    public static MemoryStore of(CatalogDef catalog) {
        return new MemoryStore(catalog);
    }

    // ---- filling ---------------------------------------------------------------------------

    /** The members of the default hierarchy of a dimension, named as in the description. */
    public Members members(String dimension) {
        return members(dimension, null);
    }

    public Members members(String dimension, String hierarchy) {
        for (DimensionDef candidate : dimensions()) {
            if (candidate.name().equals(dimension)) {
                for (HierarchyDef h : candidate.hierarchies()) {
                    if (hierarchy == null || h.name().equals(hierarchy)) {
                        return new Members(h, trees.computeIfAbsent(h, x -> new Node(null)));
                    }
                }
            }
        }
        throw new IllegalArgumentException("The catalog " + catalog.name() + " has no dimension " + dimension
                + (hierarchy == null ? "" : " with a hierarchy " + hierarchy));
    }

    /**
     * The rows of a dimension, as a dimension table holds them: one key path per hierarchy a row names. Declared,
     * the rows say which members of different hierarchies of the dimension stand together, facts or no facts (a
     * subcategory without sales still stands with its category); without them the facts are the rows.
     *
     * <pre>{@code
     * store.rows("Product")
     *      .row(r -> r.at("Category", "Boats").at("Subcategory", "Sail"))
     *      .row(r -> r.at("Category", "Garden").at("Subcategory", "Spades"));
     * }</pre>
     *
     * <p>A row may leave a hierarchy out: its members then stand with nothing in that row, as a fact row with an
     * empty key path belongs to the All member only.
     */
    public DimensionTable rows(String dimension) {
        for (DimensionDef candidate : dimensions()) {
            if (candidate.name().equals(dimension)) {
                return new DimensionTable(candidate, dimensionRows.computeIfAbsent(candidate, d -> new ArrayList<>()));
            }
        }
        throw new IllegalArgumentException("The catalog " + catalog.name() + " has no dimension " + dimension);
    }

    /** Declares the rows of one dimension. */
    public static final class DimensionTable {

        private final DimensionDef dimension;
        private final List<Map<HierarchyDef, List<Object>>> rows;

        DimensionTable(DimensionDef dimension, List<Map<HierarchyDef, List<Object>>> rows) {
            this.dimension = dimension;
            this.rows = rows;
        }

        public DimensionTable row(Consumer<Row> filling) {
            Row row = new Row();
            filling.accept(row);
            rows.add(Map.copyOf(row.paths));
            return this;
        }

        /** One row: the member it carries in each hierarchy, by key path. */
        public final class Row {

            private final Map<HierarchyDef, List<Object>> paths = new LinkedHashMap<>();

            public Row at(String hierarchy, Object... keyPath) {
                for (HierarchyDef def : dimension.hierarchies()) {
                    if (def.name().equals(hierarchy)) {
                        Object[] keys = new Object[keyPath.length];
                        for (int depth = 0; depth < keyPath.length; depth++) {
                            keys[depth] = key(def, depth, keyPath[depth]);
                        }
                        paths.put(def, List.of(keys));
                        return this;
                    }
                }
                throw new IllegalArgumentException("The dimension " + dimension.name() + " has no hierarchy " + hierarchy);
            }
        }
    }

    /**
     * The declared rows of the dimension of the levels, projected to the key paths of the levels; empty for a
     * dimension without declared rows, so the runtime reads the facts. A row that does not reach a level (it leaves
     * the hierarchy out, or stops above the level) is not a row of that projection.
     */
    @Override
    public synchronized Optional<Set<List<List<Object>>>> rows(List<LevelRef> levels, QueryContext context) {
        if (levels.isEmpty()) {
            return Optional.empty();
        }
        List<HierarchyDef> hierarchies = new ArrayList<>(levels.size());
        int[] depths = new int[levels.size()];
        DimensionDef dimension = null;
        for (int i = 0; i < levels.size(); i++) {
            LevelRef level = levels.get(i);
            DimensionDef of = null;
            HierarchyDef hierarchy = null;
            for (DimensionUsageDef usage : catalog.cube(level.hierarchy().cube()).map(CubeDef::dimensions).orElse(List.of())) {
                if (usage.name().equals(level.hierarchy().dimension())) {
                    for (HierarchyDef h : usage.dimension().hierarchies()) {
                        if (h.name().equals(level.hierarchy().hierarchy())) {
                            of = usage.dimension();
                            hierarchy = h;
                        }
                    }
                }
            }
            if (hierarchy == null || (dimension != null && !dimension.equals(of))) {
                return Optional.empty();
            }
            dimension = of;
            int depth = -1;
            for (int d = 0; d < hierarchy.levels().size(); d++) {
                if (hierarchy.levels().get(d).name().equals(level.level())) {
                    depth = d + 1;
                }
            }
            if (depth < 0) {
                return Optional.empty();
            }
            hierarchies.add(hierarchy);
            depths[i] = depth;
        }
        List<Map<HierarchyDef, List<Object>>> declared = dimensionRows.get(dimension);
        if (declared == null) {
            return Optional.empty();
        }
        Set<List<List<Object>>> projected = new LinkedHashSet<>();
        rows: for (Map<HierarchyDef, List<Object>> row : declared) {
            List<List<Object>> keyPaths = new ArrayList<>(levels.size());
            for (int i = 0; i < levels.size(); i++) {
                List<Object> path = row.get(hierarchies.get(i));
                if (path == null || path.size() < depths[i]) {
                    continue rows;
                }
                keyPaths.add(List.copyOf(path.subList(0, depths[i])));
            }
            projected.add(List.copyOf(keyPaths));
        }
        return Optional.of(projected);
    }

    private Set<DimensionDef> dimensions() {
        Set<DimensionDef> all = new LinkedHashSet<>(catalog.sharedDimensions());
        for (CubeDef cube : catalog.cubes()) {
            cube.dimensions().forEach(u -> all.add(u.dimension()));
        }
        return all;
    }

    /** Declares the members of one hierarchy. */
    public static final class Members {

        private final HierarchyDef hierarchy;
        private final Node root;

        Members(HierarchyDef hierarchy, Node root) {
            this.hierarchy = hierarchy;
            this.root = root;
        }

        /** The member with this key path; the members above it are declared on the way. */
        public Members add(Object... keyPath) {
            node(keyPath);
            return this;
        }

        /**
         * The member at the end of this path, each step with a name, caption or properties of its
         * own; the members above it are declared on the way, and a step declared before keeps what
         * it was declared with.
         */
        public Members addPath(MemberSpec... path) {
            Node node = root;
            int depth = 0;
            for (MemberSpec step : path) {
                Object key = key(hierarchy, depth++, step.key());
                MemberSpec spec = new MemberSpec(key, step.name(), step.caption(), step.level(), step.orderKey(),
                        step.leaf(), step.properties());
                node = node.children.computeIfAbsent(key, k -> new Node(spec));
            }
            return this;
        }

        /**
         * A member for every day from one date to another, under the levels given, top level first:
         * {@code addDates(from, to, TimeLevel.YEAR, TimeLevel.MONTH, TimeLevel.DAY)}.
         */
        public Members addDates(LocalDate from, LocalDate to, TimeLevel... levels) {
            for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
                add(TimeLevel.keyPath(day, levels));
            }
            // the months stand in calendar order, whatever order the range or earlier calls put them in: a range
            // across a year end under MONTH without YEAR, or March declared before January
            int monthDepth = Arrays.asList(levels).indexOf(TimeLevel.MONTH);
            if (monthDepth >= 0) {
                inCalendarOrder(root, monthDepth);
            }
            return this;
        }

        private static void inCalendarOrder(Node node, int depth) {
            if (depth > 0) {
                node.children.values().forEach(child -> inCalendarOrder(child, depth - 1));
                return;
            }
            List<Map.Entry<Object, Node>> months = new ArrayList<>(node.children.entrySet());
            months.sort(Comparator.comparingInt(e -> TimeLevel.monthNumber(e.getKey())));
            node.children.clear();
            months.forEach(e -> node.children.put(e.getKey(), e.getValue()));
        }

        private Node node(Object... keyPath) {
            Node node = root;
            for (int depth = 0; depth < keyPath.length; depth++) {
                node = node.children.computeIfAbsent(key(hierarchy, depth, keyPath[depth]), k -> new Node(MemberSpec.of(k)));
            }
            return node;
        }
    }

    /**
     * From now on every fact declares the members it names, in the order the facts come. Handy when
     * the facts are all there is; members without facts still have to be declared.
     */
    public MemoryStore declareMembersFromFacts() {
        this.membersFromFacts = true;
        return this;
    }

    /**
     * Loads one fact per element.
     *
     * <pre>{@code
     * store.load("Sales", sales.stream(), (sale, fact) -> fact
     *     .at("Store", sale.country(), sale.city())
     *     .value("Amount", sale.amount()));
     * }</pre>
     */
    public <T> MemoryStore load(String cube, Stream<T> elements,
            BiConsumer<T, FactBuilder> mapping) {
        elements.forEach(element -> {
            FactBuilder fact = fact(cube);
            mapping.accept(element, fact);
            fact.add();
        });
        return this;
    }

    /**
     * Loads one fact per line of a CSV file with a header line.
     *
     * <pre>{@code
     * store.loadCsv("Sales", url, csv -> csv
     *     .dimension("Store", "COUNTRY", "CITY")
     *     .measure("Amount", "AMOUNT"));
     * }</pre>
     */
    public MemoryStore loadCsv(String cube, URL csv, Consumer<CsvMapping> mapping) {
        CsvMapping columns = new CsvMapping();
        mapping.accept(columns);
        for (Map<String, String> row : Csv.read(csv)) {
            FactBuilder fact = fact(cube);
            columns.dimensions.forEach((dimension, names) -> {
                List<Object> path = new ArrayList<>();
                for (String name : names) {
                    String value = row.get(name);
                    if (value == null) {
                        break;
                    }
                    path.add(value);
                }
                fact.at(dimension, path.toArray());
            });
            columns.measures.forEach((measure, name) -> {
                String value = row.get(name);
                if (value != null) {
                    fact.value(measure, Csv.number(value));
                }
            });
            fact.add();
        }
        return this;
    }

    /** Which columns of a CSV file make up the members and the values of a fact. */
    public static final class CsvMapping {

        private final Map<String, List<String>> dimensions = new LinkedHashMap<>();
        private final Map<String, String> measures = new LinkedHashMap<>();

        CsvMapping() {
        }

        /** The columns that hold the keys of a member, top level first. */
        public CsvMapping dimension(String dimension, String... keyColumns) {
            dimensions.put(dimension, List.of(keyColumns));
            return this;
        }

        public CsvMapping measure(String measure, String column) {
            measures.put(measure, column);
            return this;
        }
    }

    /**
     * The cubes whose written values this store takes. Nothing said means every cube of the catalog, which
     * is what one store for the whole catalog means.
     */
    private final Set<String> writable = new LinkedHashSet<>();

    /** Takes the written values of these cubes only. */
    public MemoryStore writable(String... cubes) {
        writable.addAll(List.of(cubes));
        return this;
    }

    @Override
    public boolean takes(CubeRef cube, String measureGroup) {
        // a cube that reads its set through a filter takes a write only when the filter would keep the written fact,
        // which carries nothing but the measure
        var filter = readingOfGroup(cube.cube(), measureGroup).filter();
        return (writable.isEmpty() || writable.contains(cube.cube())) && (filter == null || filter.test(name -> null));
    }

    /** Starts a fact of a cube. */
    public FactBuilder fact(String cube) {
        if (catalog.cube(cube).isEmpty()) {
            // a set of facts that cubes share: its keys read as the dimensions of the first cube on it
            for (CubeDef any : catalog.cubes()) {
                if (any instanceof PhysicalCubeDef physical && physical.factSet().equals(cube)) {
                    return new FactBuilder(physical.name(), cube);
                }
            }
            // the set of a measure group with facts of its own: its keys read as the dimensions of its cube
            for (CubeDef any : catalog.cubes()) {
                if (any instanceof PhysicalCubeDef physical && physical.measureGroups().stream()
                        .anyMatch(group -> cube.equals(group.factSet()))) {
                    return new FactBuilder(physical.name(), cube);
                }
            }
            throw new IllegalArgumentException("The catalog " + catalog.name() + " has no cube or set of facts " + cube);
        }
        return new FactBuilder(cube, setOf(cube));
    }

    /**
     * The cubes that read a set of facts, each with the filter it reads them through: the cube of that name, every
     * cube that shares the set, and every cube with a measure group over the set.
     */
    private List<Map.Entry<String, Predicate<FactRow>>> readersOf(
            String set) {
        List<Map.Entry<String, Predicate<FactRow>>> readers =
                new ArrayList<>();
        for (CubeDef any : catalog.cubes()) {
            if (any instanceof PhysicalCubeDef physical ? physical.factSet().equals(set) : any.name().equals(set)) {
                readers.add(new AbstractMap.SimpleImmutableEntry<>(any.name(), filterOf(any.name())));
            }
            if (any instanceof PhysicalCubeDef physical) {
                for (MeasureGroupDef group : physical.measureGroups()) {
                    if (set.equals(group.factSet())) {
                        readers.add(new AbstractMap.SimpleImmutableEntry<>(any.name(), group.factFilter()));
                    }
                }
            }
        }
        return readers;
    }

    /** The set of facts read and the filter it is read through. */
    private record Reading(String set,
            Predicate<FactRow> filter) {
    }

    /**
     * Where a cube reads a measure from: the set of the measure's group, through the group's filter, where the group
     * names a set of its own -- else the cube's set through the cube's filter. Every query names measures
     * of one group only (the cell reader fetches per group), so its first measure says which.
     */
    private Reading readingOf(String cube, String measure) {
        if (measure != null && catalog.cube(cube).orElse(null) instanceof PhysicalCubeDef physical) {
            for (MeasureGroupDef group : physical.measureGroups()) {
                if (group.factSet() != null && group.measures().stream().anyMatch(m -> m.name().equals(measure))) {
                    return new Reading(group.factSet(), group.factFilter());
                }
            }
        }
        return new Reading(setOf(cube), filterOf(cube));
    }

    /** Where a cube reads the measures of a group from, as {@link #readingOf(String, String)} by the group's name. */
    private Reading readingOfGroup(String cube, String measureGroup) {
        if (measureGroup != null && catalog.cube(cube).orElse(null) instanceof PhysicalCubeDef physical) {
            for (MeasureGroupDef group : physical.measureGroups()) {
                if (group.factSet() != null && group.name().equals(measureGroup)) {
                    return new Reading(group.factSet(), group.factFilter());
                }
            }
        }
        return new Reading(setOf(cube), filterOf(cube));
    }

    /** Every set a cube reads, through its filter: the cube's own, and that of each group with a set of its own. */
    private List<Reading> readingsOf(String cube) {
        List<Reading> readings = new ArrayList<>();
        readings.add(new Reading(setOf(cube), filterOf(cube)));
        if (catalog.cube(cube).orElse(null) instanceof PhysicalCubeDef physical) {
            for (MeasureGroupDef group : physical.measureGroups()) {
                if (group.factSet() != null) {
                    readings.add(new Reading(group.factSet(), group.factFilter()));
                }
            }
        }
        return readings;
    }

    /**
     * The many-to-many hierarchies of the group a query reads, each with the members the bridge group's facts give a
     * fact of it: a bridge fact ties the member of the dimensions it shares with the group -- an order, an account --
     * to members of the many-to-many dimension.
     */
    private record Bridges(List<Bridge> bridges) {

        static final Bridges NONE = new Bridges(List.of());

        /** The path keys of every many-to-many hierarchy. */
        List<String> manyKeys() {
            return bridges.stream().flatMap(b -> b.manyKeys().stream()).toList();
        }

        /** The paths a fact has in each many-to-many hierarchy, an empty list where the bridge gives it none. */
        Map<String, List<List<Object>>> of(Fact fact) {
            if (bridges.isEmpty()) {
                return Map.of();
            }
            Map<String, List<List<Object>>> many = new LinkedHashMap<>();
            for (Bridge bridge : bridges) {
                List<List<Object>> shared = new ArrayList<>();
                for (String key : bridge.sharedKeys()) {
                    shared.add(fact.paths().get(key));
                }
                Map<String, List<List<Object>>> found = bridge.byShared().getOrDefault(shared, Map.of());
                for (String key : bridge.manyKeys()) {
                    many.put(key, found.getOrDefault(key, List.of()));
                }
            }
            return many;
        }
    }

    /**
     * One many-to-many dimension of a group: the path keys of the hierarchies the group shares with its bridge, those
     * of the many-to-many dimension, and the bridge's facts by their shared paths.
     */
    private record Bridge(List<String> sharedKeys, List<String> manyKeys,
            Map<List<List<Object>>, Map<String, List<List<Object>>>> byShared) {
    }

    private Bridges bridgesOf(String cube, List<MeasureRef> measures) {
        if (measures.isEmpty() || !(catalog.cube(cube).orElse(null) instanceof PhysicalCubeDef physical)) {
            return Bridges.NONE;
        }
        MeasureGroupDef group = physical.measureGroups().stream()
                .filter(g -> g.measures().stream().anyMatch(m -> m.name().equals(measures.get(0).measure())))
                .findFirst().orElse(null);
        if (group == null || group.dimensions().stream().noneMatch(
                MeasureGroupDimensionDef::isManyToMany)) {
            return Bridges.NONE;
        }
        List<Bridge> bridges = new ArrayList<>();
        for (MeasureGroupDimensionDef varies : group.dimensions()) {
            if (!varies.isManyToMany()) {
                continue;
            }
            MeasureGroupDef bridge = physical.measureGroups().stream()
                    .filter(g -> g.name().equals(varies.throughGroup())).findFirst().orElseThrow();
            List<String> sharedKeys = new ArrayList<>();
            for (MeasureGroupDimensionDef mine : group.dimensions()) {
                boolean shared = !mine.isManyToMany() && bridge.dimensions().stream()
                        .anyMatch(b -> b.usage().equals(mine.usage()) && !b.isManyToMany());
                if (shared) {
                    sharedKeys.addAll(pathKeysOf(physical, mine.usage()));
                }
            }
            List<String> manyKeys = pathKeysOf(physical, varies.usage());
            Map<List<List<Object>>, Map<String, List<List<Object>>>> byShared = new LinkedHashMap<>();
            for (Fact tie : factsOf(readingOfGroup(cube, bridge.name()))) {
                List<List<Object>> shared = new ArrayList<>();
                for (String key : sharedKeys) {
                    shared.add(tie.paths().get(key));
                }
                Map<String, List<List<Object>>> members = byShared.computeIfAbsent(shared, s -> new LinkedHashMap<>());
                for (String key : manyKeys) {
                    List<Object> path = tie.paths().get(key);
                    if (path != null) {
                        List<List<Object>> paths = members.computeIfAbsent(key, k -> new ArrayList<>());
                        if (!paths.contains(path)) {
                            paths.add(path);
                        }
                    }
                }
            }
            bridges.add(new Bridge(sharedKeys, manyKeys, byShared));
        }
        return new Bridges(bridges);
    }

    /** The path keys of every hierarchy of a usage of the cube. */
    private static List<String> pathKeysOf(PhysicalCubeDef cube, String usage) {
        List<String> keys = new ArrayList<>();
        for (DimensionUsageDef used : cube.dimensions()) {
            if (used.name().equals(usage)) {
                used.dimension().hierarchies().forEach(h -> keys.add(pathKey(usage, h.name())));
            }
        }
        return keys;
    }

    /** The set of facts a cube reads: its own name, or the set it shares with other cubes. */
    private String setOf(String cube) {
        return catalog.cube(cube).filter(PhysicalCubeDef.class::isInstance)
                .map(c -> ((PhysicalCubeDef) c).factSet()).orElse(cube);
    }

    /** What a cube reads its rows through; {@code null} when it reads all facts of its set. */
    private Predicate<FactRow> filterOf(String cube) {
        return catalog.cube(cube).filter(PhysicalCubeDef.class::isInstance)
                .map(c -> ((PhysicalCubeDef) c).factFilter()).orElse(null);
    }

    /**
     * The facts a cube reads: those of its set that its filter keeps. Every reader of cells, rows, counts and roll-up
     * safety goes through here, so two cubes over one set answer each from their own rows.
     */
    private List<Fact> factsOf(String cube) {
        List<Fact> every = new ArrayList<>();
        for (Reading reading : readingsOf(cube)) {
            every.addAll(factsOf(reading));
        }
        return every;
    }

    /** The facts a cube reads a measure from (see {@link #readingOf(String, String)}). */
    private List<Fact> factsOf(String cube, List<MeasureRef> measures) {
        return factsOf(readingOf(cube, measures.isEmpty() ? null : measures.get(0).measure()));
    }

    private List<Fact> factsOf(Reading reading) {
        List<Fact> all = facts.getOrDefault(reading.set(), List.of());
        var filter = reading.filter();
        return filter == null ? all : all.stream().filter(f -> filter.test(f.values()::get)).toList();
    }

    public final class FactBuilder {

        private final String cube;
        private final String set;
        private final Map<String, List<Object>> paths = new LinkedHashMap<>();
        private final Map<String, Object> values = new LinkedHashMap<>();

        /** A fact of the set {@code set}; its keys read as the dimensions of {@code cube}. */
        FactBuilder(String cube, String set) {
            this.cube = cube;
            this.set = set;
        }

        /** The member of the default hierarchy of a dimension of the cube this fact belongs to. */
        public FactBuilder at(String dimension, Object... keyPath) {
            return atHierarchy(dimension, defaultHierarchy(cube, dimension), keyPath);
        }

        /** The member of one hierarchy of a dimension; a fact may name one in each. */
        public FactBuilder atHierarchy(String dimension, String hierarchy, Object... keyPath) {
            HierarchyDef def = hierarchyOf(cube, dimension, hierarchy);
            Object[] keys = new Object[keyPath.length];
            for (int depth = 0; depth < keyPath.length; depth++) {
                keys[depth] = key(def, depth, keyPath[depth]);
            }
            paths.put(pathKey(dimension, hierarchy), List.of(keys));
            return this;
        }

        public FactBuilder value(String measure, Object value) {
            values.put(measure, value);
            return this;
        }

        public MemoryStore add() {
            synchronized (MemoryStore.this) {
                return addLocked();
            }
        }

        private MemoryStore addLocked() {
            facts.computeIfAbsent(set, c -> new ArrayList<>()).add(new Fact(Map.copyOf(paths), Map.copyOf(values)));
            if (membersFromFacts) {
                // every cube on the set whose filter keeps the fact knows its members, as a member query over a
                // filtered table reads only the kept rows
                Fact added = facts.get(set).get(facts.get(set).size() - 1);
                for (var reader : readersOf(set)) {
                    var filter = reader.getValue();
                    if (filter != null && !filter.test(added.values()::get)) {
                        continue;
                    }
                    paths.forEach((key, path) -> {
                        if (!path.isEmpty()) {
                            String[] names = key.split("\u0000");
                            membersOf(reader.getKey(), names[0], names[1]).add(path.toArray());
                        }
                    });
                }
            }
            return MemoryStore.this;
        }
    }

    /**
     * The members of a hierarchy as the dimension this cube uses holds them; looked up through the cube, not
     * by the dimension's name, because two cubes may each describe a dimension of their own under one name.
     */
    private Members membersOf(String cube, String usage, String hierarchy) {
        for (DimensionUsageDef u : catalog.cube(cube).orElseThrow().dimensions()) {
            if (u.name().equals(usage)) {
                for (HierarchyDef h : u.dimension().hierarchies()) {
                    if (hierarchy == null || "null".equals(hierarchy) || h.name().equals(hierarchy)) {
                        return new Members(h, trees.computeIfAbsent(h, x -> new Node(null)));
                    }
                }
            }
        }
        throw new IllegalArgumentException("The cube " + cube + " has no dimension " + usage
                + (hierarchy == null ? "" : " with a hierarchy " + hierarchy));
    }

    /** The hierarchy a cube's dimension names; null when there is none, and then a key stays as given. */
    private HierarchyDef hierarchyOf(String cube, String usage, String hierarchy) {
        for (DimensionUsageDef u : catalog.cube(cube).map(CubeDef::dimensions).orElse(List.of())) {
            if (u.name().equals(usage)) {
                for (HierarchyDef h : u.dimension().hierarchies()) {
                    if (hierarchy == null || h.name().equals(hierarchy)) {
                        return h;
                    }
                }
            }
        }
        return null;
    }

    /**
     * A key as the key kind of its level reads it: on an INTEGER level the text 2024 from a CSV file and the number
     * 2024 from {@link TimeLevel} are one key, so one member. A level without a key kind, and a text that is
     * no number of the kind, keep the key as given. A parent-child hierarchy reads every step with its one level.
     */
    static Object key(HierarchyDef hierarchy, int depth, Object key) {
        // a binary key as a database hands it over: arrays equal in content are one key
        if (key instanceof byte[] bytes) {
            key = new Binary(bytes);
        }
        if (hierarchy == null || key == null || hierarchy.levels().isEmpty()) {
            return key;
        }
        LevelDef level = hierarchy.levels().get(Math.min(depth, hierarchy.levels().size() - 1));
        if (level.keyKind() == null) {
            return key;
        }
        try {
            return switch (level.keyKind()) {
            case STRING -> key instanceof String ? key : String.valueOf(key);
            case INTEGER -> key instanceof Number n ? (n.doubleValue() == Math.rint(n.doubleValue()) ? whole(n.longValue()) : key)
                    : key instanceof String text ? whole(Long.parseLong(text.trim())) : key;
            case NUMERIC -> key instanceof Number n ? (Object) n.doubleValue()
                    : key instanceof String text ? (Object) Double.parseDouble(text.trim()) : key;
            default -> key;
            };
        } catch (NumberFormatException notANumber) {
            return key;
        }
    }

    private static Object whole(long value) {
        return value == (int) value ? (Object) (int) value : (Object) value;
    }

    private static String pathKey(String dimension, String hierarchy) {
        return dimension + "\u0000" + hierarchy;
    }

    private static String pathKey(HierarchyRef hierarchy) {
        return pathKey(hierarchy.dimension(), hierarchy.hierarchy());
    }

    private String defaultHierarchy(String cube, String dimension) {
        for (DimensionUsageDef usage : catalog.cube(cube).orElseThrow().dimensions()) {
            if (usage.name().equals(dimension)) {
                return usage.dimension().hierarchies().get(0).name();
            }
        }
        throw new IllegalArgumentException("The cube " + cube + " has no dimension " + dimension);
    }

    // ---- members ---------------------------------------------------------------------------

    private Node tree(HierarchyRef ref) {
        CubeDef cube = catalog.cube(ref.cube()).orElseThrow(
                () -> new IllegalArgumentException("No cube " + ref.cube()));
        for (DimensionUsageDef usage : cube.dimensions()) {
            if (usage.name().equals(ref.dimension())) {
                for (HierarchyDef hierarchy : usage.dimension().hierarchies()) {
                    if (hierarchy.name().equals(ref.hierarchy())) {
                        return trees.computeIfAbsent(hierarchy, x -> new Node(null));
                    }
                }
            }
        }
        throw new IllegalArgumentException("No hierarchy " + ref);
    }

    private static List<MemberSpec> specs(Node node) {
        return node.children.values().stream().map(n -> n.spec.leaf(n.children.isEmpty())).toList();
    }

    @Override
    public List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context) {
        return specs(tree(hierarchy));
    }

    @Override
    public Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint,
            QueryContext context) {
        Map<MemberRef, List<MemberSpec>> answer = new LinkedHashMap<>();
        for (MemberRef parent : parents) {
            Node node = tree(parent.hierarchy());
            for (Object key : parent.keyPath()) {
                node = node == null ? null : node.children.get(key);
            }
            answer.put(parent, node == null ? List.of() : specs(node));
        }
        return answer;
    }

    @Override
    public OptionalLong levelCardinality(LevelRef level) {
        return OptionalLong.empty();
    }

    @Override
    public Optional<PlacedMember> byNamePath(HierarchyRef hierarchy, List<String> namePath, QueryContext context) {
        return Optional.empty();
    }

    // ---- what the store does itself ----------------------------------------------------------

    /**
     * The cells of a level add up to the cell of their parent only when every fact sits at or below
     * that level. A fact that does not name the hierarchy counts for every member, a fact at an upper
     * level for none of the children, and in a parent-child hierarchy a parent has facts of its own.
     */
    @Override
    public boolean rollupSafe(LevelRef level) {
        if (isParentChild(level.hierarchy())) {
            return false;
        }
        int depth = depth(level);
        for (Fact fact : factsOf(level.hierarchy().cube())) {
            List<Object> path = fact.paths().get(pathKey(level.hierarchy()));
            if (path == null || path.size() < depth) {
                return false;
            }
        }
        return true;
    }

    // ---- the rows behind a cell --------------------------------------------------------------

    /**
     * One column of a drill-through: how a fact gives its value, and under which name.
     *
     * @param label  the name the column is shown under, which is the element's own name
     * @param unique the name the element was asked for by, used where two labels would be the same
     * @param read    the value of this column for a fact
     * @param pathKey the hierarchy a level's column reads, {@code null} for a measure
     * @param depth   the level's place in the paths of that hierarchy
     */
    private record Field(String label, String unique, Function<Fact, Object> read, String pathKey,
            int depth) {

        Field(String label, String unique, Function<Fact, Object> read) {
            this(label, unique, read, null, -1);
        }

        Object readOf(Fact fact) {
            return read.apply(fact);
        }

        /** The column's value in a path of its hierarchy: the member a bridge gives a fact. */
        Object readOf(List<Object> path) {
            return path == null || path.size() <= depth ? null : path.get(depth);
        }
    }

    /** The labels of these fields, where a name that two of them share is replaced by what was asked for. */
    private static List<String> label(List<Field> fields) {
        List<String> labels = new ArrayList<>(fields.size());
        for (Field field : fields) {
            boolean shared = fields.stream().filter(other -> other.label().equals(field.label())).count() > 1;
            labels.add(shared ? field.unique() : field.label());
        }
        return labels;
    }

    /**
     * Every column of a cube: the leaf of each dimension and then each measure. This is what a
     * drill-through that names no field answers with.
     */
    private List<Field> everyField(CubeDef cube) {
        List<Field> fields = new ArrayList<>();
        for (DimensionUsageDef usage : cube.dimensions()) {
            String hierarchy = usage.dimension().hierarchies().get(0).name();
            String key = pathKey(usage.name(), hierarchy);
            fields.add(new Field(usage.name(), usage.name(), fact -> {
                List<Object> path = fact.paths().get(key);
                return path == null || path.isEmpty() ? null : path.get(path.size() - 1);
            }));
        }
        for (String measure : cube.measureNames()) {
            fields.add(new Field(measure, measure, fact -> valueOf(cube.name(), measure, fact)));
        }
        return fields;
    }

    /**
     * The columns these names ask for, in the order they were named. A name the cube does not have is an
     * error that says which one it was: a column quietly left out would answer a question nobody asked.
     */
    private List<Field> askedFields(CubeDef cube, List<String> returns) {
        List<Field> fields = new ArrayList<>();
        for (String asked : returns) {
            fields.add(fieldOf(cube, asked));
        }
        return fields;
    }

    private Field fieldOf(CubeDef cube, String asked) {
        List<String> parts = segmentsOf(asked);
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("The drill-through asks for " + asked + ", which names nothing");
        }
        Optional<Field> here = resolve(cube, parts, asked);
        if (here.isPresent()) {
            return here.get();
        }
        // Asked for by name, and the catalog has it -- only not in this cube. A cube that draws on others
        // carries the fields of all of them, and the rows of one of them have no value for the fields of
        // another: the column stands, empty. A name no cube has at all is a different matter and says so.
        for (CubeDef other : catalog.cubes()) {
            if (resolve(other, parts, asked).isPresent()) {
                return new Field(parts.get(parts.size() - 1), asked, fact -> null);
            }
        }
        throw new IllegalArgumentException("The cube " + cube.name() + " has no field " + asked);
    }

    /** The column this name asks for in this cube, or nothing where the cube does not have it. */
    private Optional<Field> resolve(CubeDef cube, List<String> parts, String asked) {
        String last = parts.get(parts.size() - 1);
        if ("Measures".equals(parts.get(0)) || parts.size() <= 2) {
            if (cube.measureNames().contains(last)) {
                return Optional.of(new Field(last, asked, fact -> valueOf(cube.name(), last, fact)));
            }
            if ("Measures".equals(parts.get(0))) {
                return Optional.empty();
            }
        }
        for (DimensionUsageDef usage : cube.dimensions()) {
            if (!usage.name().equals(parts.get(0))) {
                continue;
            }
            for (HierarchyDef hierarchy : usage.dimension().hierarchies()) {
                if (parts.size() > 1 && !hierarchy.name().equals(parts.get(1))) {
                    continue;
                }
                String key = pathKey(usage.name(), hierarchy.name());
                int depth = depthOf(hierarchy, last);
                if (depth < 0) {
                    continue;
                }
                return Optional.of(new Field(last, asked, fact -> {
                    List<Object> path = fact.paths().get(key);
                    return path == null || path.size() <= depth ? null : path.get(depth);
                }, key, depth));
            }
        }
        return Optional.empty();
    }

    /** Where this level stands in the hierarchy, counting only the levels its members are keyed by. */
    private static int depthOf(HierarchyDef hierarchy, String level) {
        for (int i = 0; i < hierarchy.levels().size(); i++) {
            if (hierarchy.levels().get(i).name().equals(level)) {
                return i;
            }
        }
        return -1;
    }

    /** The parts of a name like {@code [Region].[Region].[City]}, without their brackets. */
    private static List<String> segmentsOf(String unique) {
        String trimmed = unique == null ? "" : unique.trim();
        if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
            return trimmed.isEmpty() ? List.of() : List.of(trimmed);
        }
        return List.of(trimmed.substring(1, trimmed.length() - 1).split("\\]\\.\\["));
    }

    /** The facts of the cell, in the columns the drill-through asked for. */
    @Override
    public synchronized Rows rows(CellQuery cell, List<String> returns, int maxRows, QueryContext context) {
        CubeDef cube = catalog.cube(cell.cube().cube()).orElseThrow();
        List<Field> fields = returns == null || returns.isEmpty() ? everyField(cube) : askedFields(cube, returns);
        List<String> columns = label(fields);
        List<Object[]> found = new ArrayList<>();
        Bridges bridges = bridgesOf(cube.name(), cell.measures());
        List<String> manyKeys = bridges.manyKeys();
        List<String> shownMany = fields.stream().map(Field::pathKey).filter(k -> k != null && manyKeys.contains(k))
                .distinct().toList();
        for (Fact fact : factsOf(cube.name(), cell.measures())) {
            if (maxRows > 0 && found.size() >= maxRows) {
                break;
            }
            Map<String, List<List<Object>>> many = bridges.of(fact);
            if (!matches(cell.filter(), fact, many)) {
                continue;
            }
            // a fact of a many-to-many cell is one row, however many of the cell's members it belongs to -- unless a
            // column of the many-to-many dimension is shown: then a row for each of its members in the cell, as the
            // facts joined to the bridge give them
            for (Map<String, List<Object>> members : membersShown(cell.filter(), fact, many, shownMany)) {
                if (maxRows > 0 && found.size() >= maxRows) {
                    break;
                }
                Object[] row = new Object[fields.size()];
                for (int i = 0; i < fields.size(); i++) {
                    Field field = fields.get(i);
                    row[i] = field.pathKey() != null && members.containsKey(field.pathKey())
                            ? field.readOf(members.get(field.pathKey())) : field.readOf(fact);
                }
                found.add(row);
            }
        }
        return new Rows() {
            private int current = -1;

            @Override
            public List<String> columns() {
                return columns;
            }

            @Override
            public boolean next() {
                return ++current < found.size();
            }

            @Override
            public Object value(int column) {
                return found.get(current)[column];
            }

            @Override
            public void close() {
                // nothing is held
            }
        };
    }

    /**
     * The members of the shown many-to-many hierarchies a fact has in a cell, one map for each combination: a path of
     * each hierarchy the fact is tied to and the cell's filter keeps. One empty map where none is shown; none where
     * the fact has no member of a shown one.
     */
    private static List<Map<String, List<Object>>> membersShown(CellFilter filter, Fact fact,
            Map<String, List<List<Object>>> many, List<String> shown) {
        List<Map<String, List<Object>>> combinations = List.of(Map.of());
        for (String key : shown) {
            List<List<Object>> kept = new ArrayList<>();
            for (List<Object> path : many.getOrDefault(key, List.of())) {
                Map<String, List<List<Object>>> only = new LinkedHashMap<>(many);
                only.put(key, List.of(path));
                if (matches(filter, fact, only)) {
                    kept.add(path);
                }
            }
            List<Map<String, List<Object>>> next = new ArrayList<>();
            for (Map<String, List<Object>> combination : combinations) {
                for (List<Object> path : kept) {
                    Map<String, List<Object>> more = new LinkedHashMap<>(combination);
                    more.put(key, path);
                    next.add(more);
                }
            }
            combinations = next;
        }
        return combinations;
    }

    @Override
    public synchronized long count(CellQuery cell, QueryContext context) {
        Bridges bridges = bridgesOf(cell.cube().cube(), cell.measures());
        return factsOf(cell.cube().cube(), cell.measures()).stream()
                .filter(f -> matches(cell.filter(), f, bridges.of(f))).count();
    }

    // ---- derived measures ----------------------------------------------------------------------

    private final Map<String, Optional<Function<FactRow, Object>>> derivedMeasures =
            new ConcurrentHashMap<>();

    private Optional<Function<FactRow, Object>> derivedOf(
            String cube, String measure) {
        return derivedMeasures.computeIfAbsent(cube + "\u0000" + measure, k -> catalog.cube(cube)
                .filter(PhysicalCubeDef.class::isInstance)
                .flatMap(c -> ((PhysicalCubeDef) c).measures().stream().filter(m -> m.name().equals(measure))
                        .findFirst())
                .map(MeasureDef::derived));
    }

    /**
     * The value a fact gives a measure: the one it carries under the measure's name, or, for a derived measure,
     * what the measure's function makes of its other values -- per fact, before any aggregation.
     */
    private Object valueOf(String cube, String measure, Fact fact) {
        var derived = derivedOf(cube, measure);
        if (derived.isEmpty()) {
            return fact.values().get(measure);
        }
        try {
            return derived.get().apply(fact.values()::get);
        } catch (RuntimeException e) {
            throw new IllegalStateException("The derived measure " + measure + " of the cube " + cube
                    + " failed on the fact " + fact.values() + ": " + e, e);
        }
    }

    // ---- written values ------------------------------------------------------------------------

    /**
     * Makes the leaf cell hold the value, by adding a fact for the difference to what it holds. The
     * fact counts at once and stays until {@link #rollback()}; {@link #commit()} keeps it for good.
     */
    @Override
    public synchronized void write(List<MemberRef> coordinate, MeasureRef measure, Object value,
            QueryContext context) {
        List<CellFilter> filters = new ArrayList<>();
        Map<String, List<Object>> paths = new LinkedHashMap<>();
        for (MemberRef member : coordinate) {
            filters.add(new CellFilter.In(member.hierarchy(), List.of(member)));
            paths.put(pathKey(member.hierarchy()), member.keyPath());
        }
        if (derivedOf(measure.cube(), measure.measure()).isPresent()) {
            // a derived measure has no value of its own to change: what a fact gives it comes from the others
            throw new IllegalArgumentException("The measure " + measure.measure()
                    + " is derived from the other values of each fact and cannot be written");
        }
        for (String bridged : bridgesOf(measure.cube(), List.of(measure)).manyKeys()) {
            if (paths.containsKey(bridged)) {
                // a fact of the cell belongs to other members of the dimension too: how a written value would be
                // shared between them is not said, Analysis Services writes no many-to-many cell either
                throw new IllegalArgumentException("The measure " + measure.measure() + " is read many-to-many in "
                        + bridged.substring(0, bridged.indexOf('\u0000')) + "; a cell of it cannot be written");
            }
        }
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("The memory store writes numbers; " + measure.measure() + " was given '"
                    + value + "'" + (value == null ? "" : " (" + value.getClass().getSimpleName() + ")"));
        }
        CellFilter at = filters.isEmpty() ? new CellFilter.All() : filters.size() == 1 ? filters.get(0)
                : new CellFilter.And(filters);
        PhysicalCubeDef cubeDef = (PhysicalCubeDef) catalog.cube(measure.cube()).orElseThrow();
        boolean sums = cubeDef.measures().stream().filter(m -> m.name().equals(measure.measure())).findFirst()
                .map(m -> m.aggregator() == AggregatorDef.Standard.SUM).orElse(true);
        Reading reading = readingOf(measure.cube(), measure.measure());
        String set = reading.set();
        var filter = reading.filter();
        List<Fact> rows = facts.computeIfAbsent(set, c -> new ArrayList<>());
        if (!sums) {
            // Any aggregator but a sum: the leaf's own values give way to the written one. They are taken out
            // of this measure (the facts stay for the others) and come back on a rollback.
            for (int i = 0; i < rows.size(); i++) {
                Fact fact = rows.get(i);
                if (matches(at, fact) && fact.values().containsKey(measure.measure())) {
                    Map<String, Object> rest = new LinkedHashMap<>(fact.values());
                    rest.remove(measure.measure());
                    Fact without = new Fact(fact.paths(), Map.copyOf(rest));
                    rows.set(i, without);
                    replaced.add(new Object[] { set, fact, without });
                }
            }
            Fact own = new Fact(Map.copyOf(paths), Map.of(measure.measure(), value));
            refuseUnlessKept(measure.cube(), filter, own);
            rows.add(own);
            written.computeIfAbsent(set, c -> new ArrayList<>()).add(own);
            return;
        }
        double[] current = new double[1];
        fetch(new CellQuery(new CubeRef(measure.cube()), List.of(measure), List.of(), at),
                context, (c, m, v) -> current[0] = v instanceof Number n ? n.doubleValue() : 0d);
        Fact delta = new Fact(Map.copyOf(paths), Map.of(measure.measure(), number.doubleValue() - current[0]));
        refuseUnlessKept(measure.cube(), filter, delta);
        rows.add(delta);
        written.computeIfAbsent(set, c -> new ArrayList<>()).add(delta);
    }

    /**
     * A written fact carries the measure's value and the cell's coordinates, nothing else; a cube that reads its set
     * through a filter would not see it unless the filter keeps it, so the write is refused instead of lost.
     */
    private static void refuseUnlessKept(String cube,
            Predicate<FactRow> filter, Fact fact) {
        if (filter != null && !filter.test(fact.values()::get)) {
            throw new IllegalArgumentException("The cube " + cube + " reads its facts through a filter that a written"
                    + " value would not pass: it carries only the measure, none of the fields the filter reads");
        }
    }

    @Override
    public synchronized void commit() {
        written.clear();
        replaced.clear();
    }

    /** The facts a write of a measure that does not add up took the measure out of: cube, original, replacement. */
    private final List<Object[]> replaced = new ArrayList<>();

    /**
     * Takes back the facts written since the last commit -- those facts, not facts that look like them.
     *
     * <p>A difference a write produced may say exactly what a fact that was loaded says; taking back by
     * what a fact says would take the loaded one with it and leave the cell empty.
     */
    @Override
    public synchronized void rollback() {
        written.forEach((cube, deltas) -> {
            List<Fact> rows = facts.get(cube);
            if (rows == null) {
                return;
            }
            for (Fact delta : deltas) {
                for (Iterator<Fact> row = rows.iterator(); row.hasNext();) {
                    if (row.next() == delta) {
                        row.remove();
                        break;
                    }
                }
            }
        });
        written.clear();
        for (int r = replaced.size() - 1; r >= 0; r--) {
            Object[] change = replaced.get(r);
            List<Fact> rows = facts.get(change[0]);
            for (int i = 0; rows != null && i < rows.size(); i++) {
                if (rows.get(i) == change[2]) {
                    rows.set(i, (Fact) change[1]);
                    break;
                }
            }
        }
        replaced.clear();
    }

    // ---- cells -----------------------------------------------------------------------------

    @Override
    // reads hold the store like writes do: a write or rollback meanwhile changed the fact lists under the
    // reader
    public synchronized void fetch(CellQuery query, QueryContext context, CellSink sink) {
        PhysicalCubeDef cube = (PhysicalCubeDef) catalog.cube(query.cube().cube()).orElseThrow();
        Map<String, MeasureDef> measures = new LinkedHashMap<>();
        cube.measures().forEach(m -> measures.put(m.name(), m));
        Map<List<MemberRef>, Map<MeasureRef, Aggregation>> cells = new LinkedHashMap<>();
        Bridges bridges = bridgesOf(cube.name(), query.measures());
        for (Fact fact : factsOf(cube.name(), query.measures())) {
            if (context.isCancelled()) {
                return;
            }
            Map<String, List<List<Object>>> many = bridges.of(fact);
            if (!matches(query.filter(), fact, many)) {
                continue;
            }
            for (List<MemberRef> coordinate : coordinates(query, fact, many)) {
                for (MeasureRef measure : query.measures()) {
                    // A fact that carries no value for this measure still makes the cell one that has facts.
                    // That is the difference between counting none of them, which is zero, and having none
                    // to count, which is empty -- and it is the same difference a database makes between a
                    // group whose column is null throughout and a group that does not exist.
                    Aggregation aggregation = cells.computeIfAbsent(coordinate, c -> new LinkedHashMap<>())
                            .computeIfAbsent(measure, m -> aggregation(measures.get(m.measure()).aggregator()));
                    Object value = valueOf(measure.cube(), measure.measure(), fact);
                    // an aggregator over ordered values sees a fact without value too: a text aggregation puts its
                    // stand-in there, an n-th value counts it -- as SQL's STRING_AGG(COALESCE(..)) and NTH_VALUE do
                    if (value != null || aggregation.aggregator instanceof AggregatorDef.OverOrderedValues) {
                        aggregation.add(value, fact.values()::get);
                    }
                }
            }
        }
        cells.forEach((coordinate, byMeasure) -> byMeasure.forEach((measure, aggregation) -> {
            Object result = aggregation.result();
            // A cell without a value is told by not being there. Counting none of them is a value, zero, so
            // a count over facts that carry nothing is still reported.
            if (result != null) {
                sink.cell(coordinate, measure, result);
            }
        }));
    }

    /**
     * The places a fact takes among the grouped levels; several when it does not vary by one of them, or when it
     * belongs to many members of a many-to-many hierarchy -- once in each of them.
     */
    private List<List<MemberRef>> coordinates(CellQuery query, Fact fact, Map<String, List<List<Object>>> many) {
        List<List<MemberRef>> coordinates = new ArrayList<>();
        coordinates.add(new ArrayList<>());
        for (LevelRef level : query.groupBy()) {
            List<Object> path = fact.paths().get(pathKey(level.hierarchy()));
            List<MemberRef> here = new ArrayList<>();
            List<List<Object>> bridged = many.get(pathKey(level.hierarchy()));
            if (bridged != null && isParentChild(level.hierarchy())) {
                // the bridge gives the fact to members of one level nested in each other: it counts for each of them
                // and for each of their ancestors, once -- a boss of two credited employees counts it once
                // a member asked counts it when a member the bridge names lies below it
                Set<List<Object>> reached = new LinkedHashSet<>();
                for (List<Object> one : bridged) {
                    for (int length = 1; length <= one.size(); length++) {
                        reached.add(one.subList(0, length));
                    }
                }
                List<MemberRef> asked = new ArrayList<>();
                membersAsked(query.filter(), level, asked);
                if (asked.isEmpty()) {
                    reached.forEach(prefix -> here.add(new MemberRef(level, prefix)));
                } else {
                    for (MemberRef member : asked) {
                        boolean counts = member.own() ? bridged.contains(member.keyPath())
                                : reached.contains(member.keyPath());
                        if (counts) {
                            here.add(member);
                        }
                    }
                }
            } else if (bridged != null) {
                int depth = depth(level);
                Set<List<Object>> seen = new HashSet<>();
                for (List<Object> one : bridged) {
                    if (one.size() >= depth && seen.add(one.subList(0, depth))) {
                        here.add(new MemberRef(level, one.subList(0, depth)));
                    }
                }
            } else if (path == null) {
                // the fact counts for every member of this hierarchy that was asked for
                membersAsked(query.filter(), level, here);
            } else if (isParentChild(level.hierarchy())) {
                // members nest within the one level: the fact counts for itself and for every ancestor
                List<MemberRef> asked = new ArrayList<>();
                membersAsked(query.filter(), level, asked);
                if (asked.isEmpty()) {
                    for (int length = 1; length <= path.size(); length++) {
                        here.add(new MemberRef(level, path.subList(0, length)));
                    }
                } else {
                    for (MemberRef member : asked) {
                        List<Object> prefix = member.keyPath();
                        // a data member (own) counts the facts written to the member itself only
                        boolean counts = member.own() ? path.equals(prefix)
                                : path.size() >= prefix.size() && path.subList(0, prefix.size()).equals(prefix);
                        if (counts) {
                            here.add(member);
                        }
                    }
                }
            } else {
                int depth = depth(level);
                if (path.size() >= depth) {
                    here.add(new MemberRef(level, path.subList(0, depth)));
                }
            }
            List<List<MemberRef>> next = new ArrayList<>();
            for (List<MemberRef> soFar : coordinates) {
                for (MemberRef member : here) {
                    List<MemberRef> extended = new ArrayList<>(soFar);
                    extended.add(member);
                    next.add(extended);
                }
            }
            coordinates = next;
        }
        return coordinates;
    }

    private static void membersAsked(CellFilter filter, LevelRef level, List<MemberRef> found) {
        switch (filter) {
        case CellFilter.In in -> in.members().stream().filter(m -> m.level().equals(level)).forEach(found::add);
        case CellFilter.And and -> and.parts().forEach(part -> membersAsked(part, level, found));
        default -> {
        }
        }
    }

    private boolean isParentChild(HierarchyRef ref) {
        for (DimensionUsageDef usage : catalog.cube(ref.cube()).orElseThrow().dimensions()) {
            if (usage.name().equals(ref.dimension())) {
                for (HierarchyDef hierarchy : usage.dimension().hierarchies()) {
                    if (hierarchy.name().equals(ref.hierarchy())) {
                        return hierarchy instanceof ParentChildHierarchyDef;
                    }
                }
            }
        }
        return false;
    }

    /** How many keys lead to a member of the level. */
    private int depth(LevelRef level) {
        CubeDef cube = catalog.cube(level.hierarchy().cube()).orElseThrow();
        for (DimensionUsageDef usage : cube.dimensions()) {
            if (usage.name().equals(level.hierarchy().dimension())) {
                for (HierarchyDef hierarchy : usage.dimension().hierarchies()) {
                    if (hierarchy.name().equals(level.hierarchy().hierarchy())) {
                        for (int i = 0; i < hierarchy.levels().size(); i++) {
                            if (hierarchy.levels().get(i).name().equals(level.level())) {
                                return i + 1;
                            }
                        }
                    }
                }
            }
        }
        throw new IllegalArgumentException("No level " + level);
    }

    private static boolean matches(CellFilter filter, Fact fact) {
        return matches(filter, fact, Map.of());
    }

    /**
     * Whether the fact passes the filter. In a many-to-many hierarchy ({@code many}: the paths of the members the
     * bridge gives the fact, an empty list for none) a fact passes a set of members when one of its members lies in
     * the set -- once, however many do -- and a fact the bridge gives no member passes no member of it; only the whole
     * hierarchy, which no filter names, holds every fact.
     */
    private static boolean matches(CellFilter filter, Fact fact, Map<String, List<List<Object>>> many) {
        return switch (filter) {
        case CellFilter.All all -> true;
        case CellFilter.And and -> and.parts().stream().allMatch(part -> matches(part, fact, many));
        case CellFilter.In in -> in.members().stream().anyMatch(member -> below(fact, member, many));
        case CellFilter.NotIn notIn -> many.containsKey(pathKey(notIn.hierarchy()))
                ? many.get(pathKey(notIn.hierarchy())).stream().anyMatch(path -> notIn.members().stream()
                        .noneMatch(member -> below(path, member)))
                : fact.paths().get(pathKey(notIn.hierarchy())) == null
                        || notIn.members().stream().noneMatch(member -> below(fact, member, many));
        case CellFilter.AnyTuple any -> any.tuples().stream()
                .anyMatch(tuple -> tuple.stream().allMatch(member -> below(fact, member, many)));
        };
    }

    private static boolean below(Fact fact, MemberRef member, Map<String, List<List<Object>>> many) {
        List<List<Object>> bridged = many.get(pathKey(member.hierarchy()));
        if (bridged != null) {
            return bridged.stream().anyMatch(path -> below(path, member));
        }
        return below(fact, member);
    }

    private static boolean below(List<Object> path, MemberRef member) {
        List<Object> prefix = member.keyPath();
        return member.own() ? path.equals(prefix)
                : path.size() >= prefix.size() && path.subList(0, prefix.size()).equals(prefix);
    }

    /** Whether the fact sits at or below the member, or does not vary by its dimension at all. */
    private static boolean below(Fact fact, MemberRef member) {
        List<Object> path = fact.paths().get(pathKey(member.hierarchy()));
        if (path == null) {
            return true;
        }
        List<Object> prefix = member.keyPath();
        if (member.own()) {
            // the facts written to the member itself (a data member): the path exactly
            return path.equals(prefix);
        }
        return path.size() >= prefix.size() && path.subList(0, prefix.size()).equals(prefix);
    }

    /**
     * How an aggregator of your own computes a cell from the values of its facts; the name is the one
     * the measure gives with {@code AggregatorDef.Custom}.
     */
    public MemoryStore aggregator(String name, Function<List<Object>, Object> overValues) {
        customAggregators.put(name, overValues);
        return this;
    }

    private final Map<String, Function<List<Object>, Object>> customAggregators =
            new ConcurrentHashMap<>();

    private Aggregation aggregation(AggregatorDef aggregator) {
        // a measure that adds up over all but time is summed here; the engine makes the leaves of time one value
        if (AggregatorDef.read(aggregator) instanceof AggregatorDef.Standard standard) {
            return new Aggregation(standard, null);
        }
        if (aggregator instanceof AggregatorDef.OverOrderedValues ordered) {
            // computed over the cell's facts in the order the aggregator names, by the fact values of those names
            return new Aggregation(aggregator, ordered::aggregate);
        }
        Function<List<Object>, Object> custom = customAggregators.get(aggregator.name());
        if (custom == null) {
            throw new IllegalStateException("The memory store was given no aggregator named "
                    + aggregator.name() + "; there is " + customAggregators.keySet());
        }
        return new Aggregation(aggregator, custom);
    }

    /** The running aggregate of one cell and one measure. */
    private static final class Aggregation {

        private final AggregatorDef aggregator;
        private double sum;
        private long count;
        private long numbers;
        /**
         * The smallest and the largest value as they were given: the minimum of integers is an integer,
         * and the minimum of texts is a text -- whatever the values compare as.
         */
        private Comparable<Object> min;
        private Comparable<Object> max;
        private final Set<Object> distinct = new HashSet<>();

        /** The order keys of the kept values, for an aggregator over ordered values; parallel to {@link #values}. */
        private final List<List<Object>> orderKeys = new ArrayList<>();

        /** Set for an aggregator of the caller; it sees every value, so they are kept. */
        private final Function<List<Object>, Object> custom;
        private final List<Object> values = new ArrayList<>();
        /**
         * The one value of the cell, where exactly one fact gave one. A measure that does not aggregate
         * has an answer at the grain of its facts and none above it, and this is how the two are told
         * apart without keeping every value.
         */
        private Object only;

        Aggregation(AggregatorDef aggregator, Function<List<Object>, Object> custom) {
            this.aggregator = aggregator;
            this.custom = custom;
        }

        void add(Object value, FactRow fact) {
            if (custom != null) {
                values.add(value);
                if (aggregator instanceof AggregatorDef.OverOrderedValues ordered) {
                    List<Object> keys = new ArrayList<>();
                    // the fact field of an order column is its qualified name: a field without table is named by
                    // its name (ColumnDef.field), a column of a table by table.column -- so that the columns of two
                    // tables of one name stay apart, as the facts of a mapping's join hold them
                    for (var column : ordered.orderBy()) {
                        keys.add(fact.value(column.column().toString()));
                    }
                    orderKeys.add(keys);
                }
                return;
            }
            count++;
            only = count == 1 ? value : null;
            // 1 and 1.0 are one value
            distinct.add(value instanceof Number n ? n.doubleValue() : value);
            if (value instanceof Number number) {
                sum += number.doubleValue();
                numbers++;
            }
            if (value instanceof Comparable<?> comparable) {
                @SuppressWarnings("unchecked")
                Comparable<Object> candidate = (Comparable<Object>) comparable;
                min = min == null || lessThan(candidate, min) ? candidate : min;
                max = max == null || lessThan(max, candidate) ? candidate : max;
            }
        }

        /** The kept values in the order the aggregator names; values whose keys tie keep the order of the facts. */
        private List<Object> inOrder(AggregatorDef.OverOrderedValues ordered) {
            List<Integer> positions = new ArrayList<>();
            for (int i = 0; i < values.size(); i++) {
                positions.add(i);
            }
            positions.sort((a, b) -> {
                for (int k = 0; k < ordered.orderBy().size(); k++) {
                    int order = compareKeys(orderKeys.get(a).get(k), orderKeys.get(b).get(k));
                    if (order != 0) {
                        return ordered.orderBy().get(k).direction()
                                == OrderedColumnDef.Direction.DESC ? -order : order;
                    }
                }
                return 0;
            });
            List<Object> sorted = new ArrayList<>(values.size());
            for (int position : positions) {
                sorted.add(values.get(position));
            }
            return sorted;
        }

        /** Nulls first, numbers as numbers, everything else as it compares, else as text. */
        @SuppressWarnings({ "unchecked", "rawtypes" })
        private static int compareKeys(Object a, Object b) {
            if (a == null || b == null) {
                return a == b ? 0 : a == null ? -1 : 1;
            }
            if (a instanceof Number x && b instanceof Number y) {
                return Double.compare(x.doubleValue(), y.doubleValue());
            }
            if (a instanceof Comparable ca && a.getClass() == b.getClass()) {
                return ca.compareTo(b);
            }
            return String.valueOf(a).compareTo(String.valueOf(b));
        }

        /**
         * Whether the one value stands before the other.
         *
         * <p>Values of different kinds do not compare; the one that arrived first then stays, because a
         * source that mixes kinds in one measure has no order of its own to offer.
         */
        private static boolean lessThan(Comparable<Object> one, Comparable<Object> other) {
            if (one instanceof Number x && other instanceof Number y && one.getClass() != other.getClass()) {
                return compareNumbers(x, y) < 0;
            }
            try {
                return one.compareTo(other) < 0;
            } catch (ClassCastException e) {
                return false;
            }
        }

        /** Exact where both are whole or decimal numbers, as doubles where one is a floating point number. */
        private static int compareNumbers(Number x, Number y) {
            BigDecimal a = exact(x);
            BigDecimal b = exact(y);
            return a != null && b != null ? a.compareTo(b) : Double.compare(x.doubleValue(), y.doubleValue());
        }

        private static BigDecimal exact(Number number) {
            return switch (number) {
            case BigDecimal decimal -> decimal;
            case BigInteger whole -> new BigDecimal(whole);
            case Long _, Integer _, Short _, Byte _ -> BigDecimal.valueOf(number.longValue());
            default -> null;
            };
        }

        Object result() {
            if (custom != null) {
                return custom.apply(aggregator instanceof AggregatorDef.OverOrderedValues ordered
                        && !ordered.orderBy().isEmpty() ? inOrder(ordered) : values);
            }
            AggregatorDef.Standard standard = (AggregatorDef.Standard) aggregator;
            return switch (standard) {
            // Adding up none of them is not zero: a cell whose facts carry no value has nothing to add.
            case SUM -> count == 0 ? null : sum;
            case COUNT -> (double) count;
            case MIN -> min;
            case MAX -> max;
            // the mean of the numbers among the values: a text is no number to divide by
            case AVG -> numbers == 0 ? null : sum / numbers;
            case DISTINCT_COUNT -> (double) distinct.size();
            // A measure that does not aggregate answers at the grain of its facts: one fact, one value. Above several
            // facts it has none: the cell is empty, as Analysis Services answers AggregateFunction None.
            case NONE -> count > 1 ? null : only;
            };
        }
    }

    /**
     * A binary key: equal to another of the same content, written as hexadecimal digits -- an array compares by
     * identity, and two arrays a source hands over for the same row would be two members.
     */
    record Binary(byte[] bytes) {

        Binary {
            bytes = bytes.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Binary binary && Arrays.equals(bytes, binary.bytes);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(bytes);
        }

        @Override
        public String toString() {
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                hex.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
            }
            return hex.toString();
        }
    }
}
