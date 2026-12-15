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
package org.eclipse.daanse.olap.api.tabular;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.api.access.AccessMember;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.KeyMember;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.Property;

/**
 * The view {@link TableView#DIMENSION_TABLES}, as Analysis Services shows a multidimensional cube.
 * <p>
 * An attribute is what levels of the dimension's hierarchies over one key share ({@link Level#attribute()}); its
 * columns, in this order: hidden {@code [A.Key0..n]} where the key shows apart from the name (a name column, a key of
 * several columns, buckets), {@code [A]} the names, hidden {@code [A.UniqueName]} where the key does not identify a
 * member on its own (a level below the top whose members the catalog does not call unique), {@code [A.Value]} where
 * the value has a column of its own, and a hidden {@code [A.P]} per member property P the role may see. A later
 * attribute or table of a name already given gets {@code " 2"}, {@code " 3"}, ...; a CSDL identifier replaces what
 * is neither letter nor digit by {@code _} and gets {@code 2}, {@code 3}, ... where it is taken, the table's own
 * among them. The key attribute is the attribute of the deepest level of the dimension's first hierarchy; its
 * identifying columns are the table's key. A cube that names no measure group shows one, named as the cube, of all
 * its stored measures; a calculated measure of no group is held by the hidden table {@code Measures}.
 * <p>
 * The view {@link TableView#CLASS_TABLES} shows an attribute as a member class: a table of its own, named as the
 * attribute, or {@code "Pier (Start)"} where another dimension of the cube has an attribute of that name; its columns
 * {@code [Key0..n]}, {@code [A]}, {@code [UniqueName]}, {@code [Value]} and a visible {@code [P]} per property, after
 * them a column {@code [B]} of the names of each attribute B a member refers to (the one right above it in a
 * hierarchy; for the key attribute the deepest of every other hierarchy too). A relationship leads to the column of
 * B's table that tells its members apart, its key, its name where the key is the name, else its unique name (a key
 * of several parts too), and from a hidden {@code [B.Key0]} or {@code [B.UniqueName]} where it is not the name.
 */
final class DimensionTables {

    static final String ROW_NUMBER = "RowNumber";

    /** The member property that holds a measure's format. */
    private static final String FORMAT_STRING = "FORMAT_STRING";
    static final String MEASURES = "Measures";

    private final CatalogReader reader;
    private final Cube cube;
    private final TableView view;
    private final Names tableNames = new Names();
    private final CsdlIdentifiers tableIds = new CsdlIdentifiers();
    private final List<CubeTable> tables = new ArrayList<>();
    private final List<TableRelationship> relationships = new ArrayList<>();
    /** Per dimension: the table and name column of the attribute of each level, by the level's unique name. */
    private final Map<Dimension, Map<String, Target>> targets = new LinkedHashMap<>();
    /** Per dimension: the table and column the facts stand at where a group names no granularity. */
    private final Map<Dimension, Target> keyTargets = new LinkedHashMap<>();

    /** A column of a table a relationship leads to. */
    private record Target(String table, String column) {
    }

    private DimensionTables(CatalogReader reader, Cube cube, TableView view) {
        this.reader = reader;
        this.cube = cube;
        this.view = view;
    }

    static CubeTables of(CatalogReader reader, Cube cube, TableView view) {
        DimensionTables builder = new DimensionTables(Objects.requireNonNull(reader, "reader"),
                Objects.requireNonNull(cube, "cube"), Objects.requireNonNull(view, "view"));
        builder.build();
        return new CubeTables(view, builder.tables, builder.relationships);
    }

    private void build() {
        Hierarchy measuresHierarchy = null;
        Map<Dimension, Attributes> dimensions = new LinkedHashMap<>();
        for (Dimension dimension : reader.getCubeDimensions(cube)) {
            if (dimension.isMeasures()) {
                measuresHierarchy = reader.getDimensionHierarchies(dimension).stream().findFirst().orElse(null);
                continue;
            }
            Attributes attributes = attributes(dimension);
            if (attributes != null) {
                dimensions.put(dimension, attributes);
            }
        }
        if (view == TableView.CLASS_TABLES) {
            // a class whose name another dimension's class has too is named with its dimension
            Map<String, Integer> uses = new LinkedHashMap<>();
            dimensions.values().forEach(a -> a.all().values()
                    .forEach(attribute -> uses.merge(attribute.name.toLowerCase(Locale.ROOT), 1, Integer::sum)));
            dimensions.forEach((dimension, attributes) -> classTables(dimension, attributes, uses));
        } else {
            dimensions.forEach(this::dimensionTable);
        }
        groupTables(measuresHierarchy);
    }

    // ---------------------------------------------------------------- dimensions

    /** An attribute of a dimension and the levels that show it. */
    /** Whether every member of the level has a key: no calculated member, none whose key is empty. */
    private boolean everyMemberHasAKey(Level level) {
        if (!reader.getCalculatedMembers(level).isEmpty()) {
            return false;
        }
        if (!level.keyMayBeEmpty()) {
            return true;
        }
        // the unknown member stands for no row: its empty key is no member's
        return reader.getLevelMembers(level, false).stream()
                .filter(member -> !member.isUnknownMember() && !member.isAll())
                .noneMatch(member -> member instanceof KeyMember keyed
                        && (keyed.getKey() == null || "".equals(keyed.getKey())));
    }

    /** The keys of the levels of the parent-child hierarchy met so far, top first. */
    private final List<String> parentChildPath = new ArrayList<>();

    /**
     * The names of the attributes of the dimension, in lower case: a property named so is that attribute's column in
     * the view {@link TableView#DIMENSION_TABLES}, no column of the level that has it.
     */
    private final Set<String> attributeNames = new HashSet<>();

    private static final class Attribute {
        final Object identity;
        final List<Level> levels = new ArrayList<>();
        /** The identities of the attributes right above it in some hierarchy. */
        final Set<Object> above = new LinkedHashSet<>();
        Level level;
        String name;

        Attribute(Object identity) {
            this.identity = identity;
        }
    }

    /**
     * The attributes of a dimension, each named as its column or table.
     *
     * @param all     by their identity, in the order of the hierarchies
     * @param key     the identity of the key attribute
     * @param bottoms the identity of the deepest attribute of each hierarchy
     */
    private record Attributes(Map<Object, Attribute> all, Object key, List<Object> bottoms) {
    }

    /** @return the attributes of the dimension; {@code null} where it has none */
    private Attributes attributes(Dimension dimension) {
        Map<Object, Attribute> attributes = new LinkedHashMap<>();
        Level keyLevel = null;
        List<Object> bottoms = new ArrayList<>();
        boolean first = true;
        for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
            List<Level> levels = new ArrayList<>();
            for (Level level : reader.getHierarchyLevels(hierarchy)) {
                if (!level.isAll()) {
                    levels.add(level);
                }
            }
            Object previous = null;
            for (Level level : levels) {
                Object identity = CubeTables.attributeOf(level);
                Attribute attribute = attributes.computeIfAbsent(identity, Attribute::new);
                attribute.levels.add(level);
                // the level of a hierarchy of its own stands for the attribute, else the first one met
                if (attribute.level == null || levels.size() == 1 && attribute.level.getHierarchy() != hierarchy
                        && nonAllLevels(attribute.level.getHierarchy()) > 1) {
                    attribute.level = level;
                }
                if (previous != null && !previous.equals(identity)) {
                    attribute.above.add(previous);
                }
                previous = identity;
            }
            if (!levels.isEmpty()) {
                bottoms.add(CubeTables.attributeOf(levels.get(levels.size() - 1)));
            }
            if (first && !levels.isEmpty()) {
                keyLevel = levels.get(levels.size() - 1);
                first = false;
            }
        }
        if (attributes.isEmpty()) {
            return null;
        }
        attributes = inCatalogOrder(attributes, dimension.attributeOrder());
        Names names = new Names();
        for (Attribute attribute : attributes.values()) {
            // a level of a parent-child hierarchy is named as the level, as Analysis Services names it
            String wanted = attribute.level.isParentChild() ? attribute.level.getName()
                    : attribute.level.attributeName();
            attribute.name = names.give(names.taken(wanted)
                    ? wanted + " (" + attribute.level.getHierarchy().getName() + ")"
                    : wanted);
        }
        Object key = keyLevel == null ? attributes.keySet().iterator().next() : CubeTables.attributeOf(keyLevel);
        return new Attributes(attributes, key, bottoms);
    }

    /**
     * @return the attributes in the order the catalog defines them, as Analysis Services lists them in its CSDL; those
     *         it does not name after them, in the order of the hierarchies' levels; that order alone where it gives
     *         none
     */
    private static Map<Object, Attribute> inCatalogOrder(Map<Object, Attribute> attributes, List<String> order) {
        if (order.isEmpty()) {
            return attributes;
        }
        Map<Object, Attribute> ordered = new LinkedHashMap<>();
        for (String name : order) {
            attributes.forEach((identity, attribute) -> {
                if (attribute.level.attributeName().equalsIgnoreCase(name)) {
                    ordered.putIfAbsent(identity, attribute);
                }
            });
        }
        attributes.forEach(ordered::putIfAbsent);
        return ordered;
    }

    private void dimensionTable(Dimension dimension, Attributes gathered) {
        Map<Object, Attribute> attributes = new LinkedHashMap<>(gathered.all());
        // the key attribute a parent-child hierarchy stands on has no columns: its members are the rows, named by the
        // levels of the tree
        for (Attribute attribute : gathered.all().values()) {
            if (attribute.level.isParentChild()) {
                Attribute under = gathered.all().get(attribute.level.attribute());
                if (under != null && !under.level.isParentChild()) {
                    attributes.remove(under.identity);
                }
            }
        }
        Names columnNames = new Names();
        for (Attribute attribute : attributes.values()) {
            columnNames.give(attribute.name);
        }
        String table = tableNames.give(dimension.getName());
        String tableId = tableIds.give(table);
        CsdlIdentifiers columnIds = new CsdlIdentifiers(tableId);
        Role role = reader.getRole();
        List<TableColumn> columns = new ArrayList<>();
        Map<Object, String> nameColumns = new LinkedHashMap<>();
        Map<Object, List<String>> identifying = new LinkedHashMap<>();
        for (Attribute attribute : attributes.values()) {
            nameColumns.put(attribute.identity, attribute.name);
        }
        parentChildPath.clear();
        attributeNames.clear();
        for (Attribute attribute : gathered.all().values()) {
            attributeNames.add(attribute.level.attributeName().toLowerCase(Locale.ROOT));
        }
        Level parentChild = attributes.values().stream().map(a -> a.level).filter(Level::isParentChild).findFirst()
                .orElse(null);
        String rowNumber = null;
        if (parentChild != null) {
            // the members of every level are the rows: a hidden row number of them is the key
            rowNumber = columnNames.give(dimension.getName() + " " + ROW_NUMBER);
            columns.add(new TableColumn(rowNumber, columnIds.give(rowNumber), ColumnKind.ROW_NUMBER, -1, true,
                    Property.Datatype.TYPE_STRING, Optional.of(parentChild), Optional.empty(), Optional.empty(),
                    List.of(), List.of(), List.of()));
        }
        // the levels of a parent-child tree follow the columns of all other attributes, as Analysis Services orders
        // them wherever the catalog names the parent attribute
        List<Attribute> ordered = new ArrayList<>();
        attributes.values().stream().filter(a -> !a.level.isParentChild()).forEach(ordered::add);
        attributes.values().stream().filter(a -> a.level.isParentChild()).forEach(ordered::add);
        for (Attribute attribute : ordered) {
            identifying.put(attribute.identity, attributeColumns(attribute, attribute.above, nameColumns, columnNames,
                    columnIds, role, columns));
        }
        Object keyIdentity = gathered.key();
        String keyName = nameColumns.get(keyIdentity);
        List<String> key = rowNumber != null ? List.of(rowNumber) : identifying.get(keyIdentity);
        tables.add(new CubeTable(table, tableId, TableKind.DIMENSION, !dimension.isVisible(), columns,
                key.isEmpty() ? List.of(keyName) : key, List.of(), Optional.of(dimension), Optional.empty(),
                Optional.empty()));
        Map<String, Target> byLevel = new LinkedHashMap<>();
        for (Attribute attribute : attributes.values()) {
            for (Level level : attribute.levels) {
                byLevel.put(level.getUniqueName(), new Target(table, attribute.name));
            }
        }
        targets.put(dimension, rowNumber != null ? Map.of() : byLevel);
        // the facts of a parent-child dimension stand at its rows, by their row number
        keyTargets.put(dimension, new Target(table, rowNumber != null ? rowNumber : keyName));
    }

    /**
     * Adds a table per attribute of the dimension, the view {@link TableView#CLASS_TABLES}; a dimension with a
     * parent-child hierarchy has none.
     *
     * @param uses how many attributes of the cube have a name, in lower case
     */
    private void classTables(Dimension dimension, Attributes gathered, Map<String, Integer> uses) {
        Map<Object, Attribute> attributes = gathered.all();
        if (attributes.values().stream().anyMatch(a -> a.level.isParentChild())) {
            return;
        }
        Map<Object, String> classTables = new LinkedHashMap<>();
        for (Attribute attribute : attributes.values()) {
            String wanted = uses.getOrDefault(attribute.name.toLowerCase(Locale.ROOT), 0) > 1
                    ? attribute.name + " (" + dimension.getName() + ")"
                    : attribute.name;
            classTables.put(attribute.identity, tableNames.give(wanted));
        }
        Role role = reader.getRole();
        Map<String, Target> byLevel = new LinkedHashMap<>();
        for (Attribute attribute : attributes.values()) {
            String table = classTables.get(attribute.identity);
            String tableId = tableIds.give(table);
            CsdlIdentifiers columnIds = new CsdlIdentifiers(tableId);
            Names columnNames = new Names();
            columnNames.give(attribute.name);
            // the classes a member refers to, one member of each: the one above it in a hierarchy, and for a member
            // of the key class, which stands for a row of the dimension, the deepest of every other hierarchy too
            Set<Object> referred = new LinkedHashSet<>(attribute.above);
            if (attribute.identity.equals(gathered.key())) {
                for (Object bottom : gathered.bottoms()) {
                    if (!reachable(gathered.key(), bottom, attributes)) {
                        referred.add(bottom);
                    }
                }
            }
            Map<Object, String> nameColumns = new LinkedHashMap<>();
            nameColumns.put(attribute.identity, attribute.name);
            for (Object target : referred) {
                nameColumns.put(target, columnNames.give(attributes.get(target).name));
            }
            List<TableColumn> columns = new ArrayList<>();
            List<String> identifying = attributeColumns(attribute, referred, nameColumns, columnNames, columnIds, role,
                    columns);
            for (Object identity : referred) {
                Attribute target = attributes.get(identity);
                String name = nameColumns.get(identity);
                columns.add(new TableColumn(name, columnIds.give(name), ColumnKind.NAME, -1, !visible(target),
                        nameType(target.level), Optional.of(target.level), Optional.empty(), Optional.of(name),
                        List.of(), List.of(), List.of()));
                // the relationship reads what tells the referred member apart: a name may repeat
                ColumnKind kind = identifyingKind(target);
                String from = name;
                if (kind != ColumnKind.NAME) {
                    from = columnNames.give(identifyingName(target, kind, false));
                    Property.Datatype type = kind == ColumnKind.KEY
                            ? known(target.level.keyPartTypes().stream().findFirst()
                                    .orElse(target.level.getKeyColumnType()))
                            : Property.Datatype.TYPE_STRING;
                    columns.add(new TableColumn(from, columnIds.give(from), kind, kind == ColumnKind.KEY ? 0 : -1,
                            true, type, Optional.of(target.level), Optional.empty(), Optional.of(name), List.of(),
                            List.of(), List.of()));
                }
                relationships.add(new TableRelationship(table, Optional.of(from), classTables.get(identity),
                        identifyingName(target, kind, true), Cardinality.MANY_TO_ONE));
            }
            tables.add(new CubeTable(table, tableId, TableKind.MEMBER_CLASS, !dimension.isVisible(), columns,
                    identifying.isEmpty() ? List.of(attribute.name) : identifying, List.of(), Optional.of(dimension),
                    Optional.empty(), Optional.of(attribute.level)));
            Target target = new Target(table, identifyingName(attribute, identifyingKind(attribute), true));
            for (Level level : attribute.levels) {
                byLevel.put(level.getUniqueName(), target);
            }
        }
        targets.put(dimension, byLevel);
        Attribute key = attributes.get(gathered.key());
        keyTargets.put(dimension,
                new Target(classTables.get(gathered.key()), identifyingName(key, identifyingKind(key), true)));
    }

    /** @return whether the attribute {@code to} is the attribute {@code from} or above it in some hierarchy */
    private static boolean reachable(Object from, Object to, Map<Object, Attribute> attributes) {
        if (from.equals(to)) {
            return true;
        }
        for (Object above : attributes.get(from).above) {
            if (reachable(above, to, attributes)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return whether the key tells the attribute's members apart: a key of several parts, or a level whose members
     *         the catalog calls unique; a calculated member has no key, nor a member whose key is empty, and then the
     *         unique name tells them apart
     */
    private boolean keyIdentifies(Attribute attribute) {
        Level level = attribute.level;
        return (Math.max(1, level.keyColumnCount()) > 1 || level.isUnique() || level.areMembersUnique()
                || level.isParentChild()) && attribute.levels.stream().allMatch(this::everyMemberHasAKey);
    }

    /**
     * @return the kind of the one column of a class's table that tells its members apart, which a relationship to
     *         the table leads to: its key, its name where the key is the name, else its unique name
     */
    private ColumnKind identifyingKind(Attribute attribute) {
        if (!keyIdentifies(attribute) || Math.max(1, attribute.level.keyColumnCount()) > 1) {
            return ColumnKind.UNIQUE_NAME;
        }
        return keyApart(attribute.level) ? ColumnKind.KEY : ColumnKind.NAME;
    }

    /** @return the name of the identifying column of a class, in its own table or, {@code A.Key0}, in another */
    private static String identifyingName(Attribute attribute, ColumnKind kind, boolean own) {
        String prefix = own ? "" : attribute.name + ".";
        return switch (kind) {
        case KEY -> prefix + "Key0";
        case UNIQUE_NAME -> prefix + "UniqueName";
        default -> attribute.name;
        };
    }

    /** @return whether a client is shown the attribute: some level of it is visible in a visible hierarchy */
    private static boolean visible(Attribute attribute) {
        return attribute.levels.stream().anyMatch(l -> l.isVisible() && l.getHierarchy().isVisible());
    }

    /** @return whether the key of the level is shown apart from its name */
    private static boolean keyApart(Level level) {
        // a numeric key in another order than its own is no name: it is shown apart, as an attribute ordered by name
        return Math.max(1, level.keyColumnCount()) > 1 || level.namedApartFromKey() || level.isDiscretized()
                || numeric(level.getKeyColumnType()) && !level.orderedByKey();
    }

    /** @return the type of the names of the level's members: text, or the key's where the key is the name */
    private static Property.Datatype nameType(Level level) {
        return keyApart(level) ? Property.Datatype.TYPE_STRING : known(level.getKeyColumnType());
    }

    /** @return the name of a column of an attribute: {@code A.Part}, or {@code Part} in the attribute's own table */
    private String part(String attribute, String part) {
        return view == TableView.CLASS_TABLES ? part : attribute + "." + part;
    }

    /**
     * Adds the columns of an attribute.
     *
     * @param related the identities of the attributes a member has one member of
     * @return the columns that identify a member of the attribute; empty where its name does
     */
    private List<String> attributeColumns(Attribute attribute, Set<Object> related, Map<Object, String> nameColumns,
            Names columnNames, CsdlIdentifiers columnIds, Role role, List<TableColumn> columns) {
        Level level = attribute.level;
        String name = attribute.name;
        if (level.isParentChild()) {
            return parentChildColumns(attribute, columnNames, columnIds, role, columns);
        }
        int parts = Math.max(1, level.keyColumnCount());
        boolean keyApart = keyApart(level);
        // a class's table tells the members of a key of several parts apart by one column too, which a reference
        // to it reads
        boolean keyIdentifies = keyIdentifies(attribute) && !(view == TableView.CLASS_TABLES && parts > 1);
        boolean visible = visible(attribute);
        List<String> keys = new ArrayList<>();
        if (keyApart) {
            List<Property.Datatype> types = level.keyPartTypes();
            for (int part = 0; part < parts; part++) {
                String keyName = columnNames.give(part(name, "Key" + part));
                keys.add(keyName);
                Property.Datatype type = part < types.size() ? types.get(part) : Property.Datatype.TYPE_OTHER;
                columns.add(new TableColumn(keyName, columnIds.give(keyName), ColumnKind.KEY, part, true,
                        known(type), Optional.of(level), Optional.empty(), Optional.of(name), List.of(), List.of(),
                        List.of()));
            }
        }
        String uniqueName = keyIdentifies ? null : columnNames.give(part(name, "UniqueName"));
        List<String> groupBy = uniqueName != null ? List.of(uniqueName) : List.copyOf(keys);
        // ordered by its key where the key is shown apart and is the order
        List<String> orderBy = level.orderedByKey() ? List.copyOf(keys) : List.of();
        List<Property> properties = view == TableView.DIMENSION_TABLES ? valueProperties(level, role)
                : visibleProperties(level, role);
        List<String> propertyNames = new ArrayList<>();
        for (Property property : properties) {
            propertyNames.add(columnNames.give(part(name, property.getName())));
        }
        List<String> relatedTo = new ArrayList<>();
        for (Object above : related) {
            if (nameColumns.containsKey(above)) {
                relatedTo.add(nameColumns.get(above));
            }
        }
        relatedTo.addAll(propertyNames);
        Property.Datatype nameType = nameType(level);
        columns.add(new TableColumn(name, columnIds.give(name), ColumnKind.NAME, -1, !visible, nameType,
                Optional.of(level), Optional.empty(), Optional.of(name), groupBy, relatedTo, orderBy));
        if (uniqueName != null) {
            columns.add(new TableColumn(uniqueName, columnIds.give(uniqueName), ColumnKind.UNIQUE_NAME, -1, true,
                    Property.Datatype.TYPE_STRING, Optional.of(level), Optional.empty(), Optional.of(name), List.of(),
                    List.of(), List.of()));
        }
        List<String> byMember = groupBy.isEmpty() ? List.of(name) : groupBy;
        // a value of its own, not the one read from the name column, as Analysis Services shows a ValueColumn
        if (level.valueApartFromName()) {
            String valueName = columnNames.give(part(name, "Value"));
            columns.add(new TableColumn(valueName, columnIds.give(valueName), ColumnKind.VALUE, -1, !visible,
                    known(level.memberValueType()), Optional.of(level), Optional.empty(), Optional.of(name), byMember,
                    List.of(), orderBy));
        }
        for (int i = 0; i < properties.size(); i++) {
            Property property = properties.get(i);
            String propertyName = propertyNames.get(i);
            // a value of a class is a column of its own; Analysis Services hides a member property
            boolean hidden = view == TableView.CLASS_TABLES ? !visible : true;
            columns.add(new TableColumn(propertyName, columnIds.give(propertyName), ColumnKind.PROPERTY, -1, hidden,
                    known(property.getType()), Optional.of(level), Optional.of(property), Optional.of(name),
                    byMember, List.of(), List.of()));
        }
        return groupBy;
    }

    /**
     * Adds the columns of a level of a parent-child hierarchy, as Analysis Services shows them: its members' names,
     * their key and their properties, all hidden, grouped by the keys of the path down to the level.
     *
     * @return the key of the level
     */
    private List<String> parentChildColumns(Attribute attribute, Names columnNames, CsdlIdentifiers columnIds,
            Role role, List<TableColumn> columns) {
        Level level = attribute.level;
        String name = attribute.name;
        String keyName = columnNames.give(name + ".Key0");
        parentChildPath.add(keyName);
        List<String> path = List.copyOf(parentChildPath);
        columns.add(new TableColumn(keyName, columnIds.give(keyName), ColumnKind.KEY, 0, true,
                known(level.getKeyColumnType()), Optional.of(level), Optional.empty(), Optional.of(name), List.of(),
                List.of(), List.of()));
        List<Property> properties = valueProperties(level, role);
        List<String> propertyNames = new ArrayList<>();
        for (Property property : properties) {
            propertyNames.add(columnNames.give(name + "." + property.getName()));
        }
        columns.add(new TableColumn(name, columnIds.give(name), ColumnKind.NAME, -1, true, Property.Datatype.TYPE_STRING,
                Optional.of(level), Optional.empty(), Optional.of(name), path, List.copyOf(propertyNames),
                List.of(keyName)));
        for (int i = 0; i < properties.size(); i++) {
            Property property = properties.get(i);
            String propertyName = propertyNames.get(i);
            columns.add(new TableColumn(propertyName, columnIds.give(propertyName), ColumnKind.PROPERTY, -1, true,
                    known(property.getType()), Optional.of(level), Optional.of(property), Optional.of(name), path,
                    List.of(), List.of()));
        }
        return List.of(keyName);
    }

    /**
     * @return the visible properties of the level named as no other attribute of the dimension: one named as an
     *         attribute is that attribute's column, as Analysis Services shows it, and the parent attribute of a
     *         parent-child hierarchy is no column at all
     */
    private List<Property> valueProperties(Level level, Role role) {
        String own = level.isParentChild() ? null : level.attributeName().toLowerCase(Locale.ROOT);
        return visibleProperties(level, role).stream().filter(property -> {
            String named = property.getName().toLowerCase(Locale.ROOT);
            return named.equals(own) || !attributeNames.contains(named);
        }).toList();
    }

    /** The properties of the level's members that are no internal ones and the role may see. */
    private List<Property> visibleProperties(Level level, Role role) {
        List<Property> properties = new ArrayList<>();
        for (Property property : level.getProperties()) {
            if (property.isInternal() || property.getName().startsWith("$")) {
                continue;
            }
            if (role != null && !role.canAccess(cube, level, property.getName())) {
                continue;
            }
            properties.add(property);
        }
        return properties;
    }

    private static boolean numeric(Property.Datatype type) {
        return type == Property.Datatype.TYPE_INTEGER || type == Property.Datatype.TYPE_LONG
                || type == Property.Datatype.TYPE_NUMERIC;
    }

    private int nonAllLevels(Hierarchy hierarchy) {
        int count = 0;
        for (Level level : reader.getHierarchyLevels(hierarchy)) {
            if (!level.isAll()) {
                count++;
            }
        }
        return count;
    }

    private static Property.Datatype known(Property.Datatype type) {
        return type == null || type == Property.Datatype.TYPE_OTHER ? Property.Datatype.TYPE_STRING : type;
    }

    // ---------------------------------------------------------------- measures

    private void groupTables(Hierarchy measuresHierarchy) {
        List<Member> all = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // a measure the role may not see is, for the role, no measure of its table
        Role role = reader.getRole();
        for (Member measure : cube.getMeasures()) {
            if ((role == null || role.getAccess(measure) != AccessMember.NONE) && seen.add(measure.getUniqueName())) {
                all.add(measure);
            }
        }
        if (measuresHierarchy != null) {
            for (Member measure : reader.getCalculatedMembers(measuresHierarchy)) {
                if ((role == null || role.getAccess(measure) != AccessMember.NONE)
                        && seen.add(measure.getUniqueName())) {
                    all.add(measure);
                }
            }
        }
        List<? extends MeasureGroup> groups = cube.getMeasureGroups();
        List<Member> ofNoGroup = new ArrayList<>();
        if (groups.isEmpty()) {
            List<Member> stored = new ArrayList<>();
            for (Member measure : all) {
                (measure.isCalculated() ? ofNoGroup : stored).add(measure);
            }
            groupTable(cube.getName(), Optional.empty(), stored);
        } else {
            Map<MeasureGroup, List<Member>> byGroup = new LinkedHashMap<>();
            for (MeasureGroup group : groups) {
                byGroup.put(group, new ArrayList<>());
            }
            for (Member measure : all) {
                Optional<MeasureGroup> group = measure instanceof Measure m ? m.getMeasureGroup() : Optional.empty();
                List<Member> holder = group.map(byGroup::get).orElse(null);
                (holder == null ? ofNoGroup : holder).add(measure);
            }
            byGroup.forEach((group, measures) -> groupTable(group.getName(), Optional.of(group), measures));
        }
        String table = tableNames.give(MEASURES);
        String tableId = tableIds.give(table);
        CsdlIdentifiers ids = new CsdlIdentifiers(tableId);
        List<TableMeasure> measures = tableMeasures(ofNoGroup, ids, ROW_NUMBER);
        tables.add(new CubeTable(table, tableId, TableKind.MEASURES, measures.stream().allMatch(TableMeasure::hidden),
                List.of(rowNumber(ids)), List.of(ROW_NUMBER), measures, Optional.empty(), Optional.empty(),
                Optional.empty()));
    }

    private void groupTable(String name, Optional<MeasureGroup> group, List<Member> measures) {
        String table = tableNames.give(name);
        String tableId = tableIds.give(table);
        CsdlIdentifiers ids = new CsdlIdentifiers(tableId);
        TableColumn rowNumber = rowNumber(ids);
        tables.add(new CubeTable(table, tableId, TableKind.MEASURE_GROUP, false, List.of(rowNumber),
                List.of(ROW_NUMBER), tableMeasures(measures, ids, ROW_NUMBER), Optional.empty(), group,
                Optional.empty()));
        Optional<Measure> stored = measures.stream().filter(m -> !m.isCalculated() && m instanceof Measure)
                .map(Measure.class::cast).findFirst();
        for (Map.Entry<Dimension, Target> entry : keyTargets.entrySet()) {
            Dimension dimension = entry.getKey();
            if (group.isPresent() && !group.get().reaches(dimension)) {
                continue;
            }
            Target to = stored.flatMap(m -> m.granularityIn(dimension))
                    .map(level -> targets.get(dimension).get(level.getUniqueName()))
                    .filter(Objects::nonNull).orElse(entry.getValue());
            Cardinality cardinality = stored.map(m -> m.isManyToMany(dimension)).orElse(false)
                    ? Cardinality.MANY_TO_MANY
                    : Cardinality.MANY_TO_ONE;
            relationships.add(new TableRelationship(table, Optional.empty(), to.table(), to.column(), cardinality));
        }
    }

    private static TableColumn rowNumber(CsdlIdentifiers ids) {
        return new TableColumn(ROW_NUMBER, ids.give(ROW_NUMBER), ColumnKind.ROW_NUMBER, -1, true,
                Property.Datatype.TYPE_LONG, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                List.of(), List.of());
    }

    private static List<TableMeasure> tableMeasures(List<Member> measures, CsdlIdentifiers ids, String rowNumber) {
        Names names = new Names();
        names.give(rowNumber);
        List<String> given = new ArrayList<>();
        List<String> givenIds = new ArrayList<>();
        for (Member measure : measures) {
            String name = names.give(measure.getName());
            given.add(name);
            givenIds.add(ids.give(name));
        }
        // the hidden measures that format the others come after all of them, as Analysis Services lists them
        List<TableMeasure> result = new ArrayList<>();
        for (int i = 0; i < measures.size(); i++) {
            Member measure = measures.get(i);
            int index = i;
            Optional<TableMeasure.FormatString> formatBy = Optional.empty();
            if (measure.getPropertyValue(FORMAT_STRING) instanceof String format) {
                formatBy = TabularFormats.of(format).map(dotNet -> {
                    String companion = names.give(given.get(index) + ".FormatString");
                    return new TableMeasure.FormatString(companion, ids.give(companion), dotNet);
                });
            }
            result.add(new TableMeasure(given.get(i), givenIds.get(i), !measure.isVisible(), measure, formatBy));
        }
        return result;
    }

    // ---------------------------------------------------------------- names

    /** Names given so far, ignoring case as DAX does; a name given again gets " 2", " 3", ... */
    static final class Names {
        private final Set<String> given = new HashSet<>();

        boolean taken(String name) {
            return given.contains(name.toLowerCase(Locale.ROOT));
        }

        String give(String wanted) {
            String candidate = wanted;
            for (int next = 2; !given.add(candidate.toLowerCase(Locale.ROOT)); next++) {
                candidate = wanted + " " + next;
            }
            return candidate;
        }
    }

    /**
     * CSDL identifiers given so far: what is neither letter nor digit becomes {@code _}, a leading digit gets one in
     * front, and an identifier taken gets {@code 2}, {@code 3}, ... as Analysis Services numbers a column named like
     * its table.
     */
    static final class CsdlIdentifiers {
        private final Set<String> given = new HashSet<>();

        CsdlIdentifiers(String... reserved) {
            for (String name : reserved) {
                given.add(name.toLowerCase(Locale.ROOT));
            }
        }

        String give(String name) {
            String wanted = identifier(name);
            String candidate = wanted;
            for (int next = 2; !given.add(candidate.toLowerCase(Locale.ROOT)); next++) {
                candidate = wanted + next;
            }
            return candidate;
        }

        static String identifier(String name) {
            StringBuilder text = new StringBuilder(name.length());
            for (int i = 0; i < name.length(); i++) {
                char sign = name.charAt(i);
                text.append(Character.isLetterOrDigit(sign) || sign == '_' ? sign : '_');
            }
            if (text.isEmpty() || Character.isDigit(text.charAt(0))) {
                text.insert(0, '_');
            }
            return text.toString();
        }
    }
}
