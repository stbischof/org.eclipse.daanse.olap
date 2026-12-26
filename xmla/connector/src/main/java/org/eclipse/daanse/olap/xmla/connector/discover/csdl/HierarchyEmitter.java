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
 */
package org.eclipse.daanse.olap.xmla.connector.discover.csdl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.KeyMember;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.tabular.ColumnKind;
import org.eclipse.daanse.olap.api.tabular.CubeTable;
import org.eclipse.daanse.olap.api.tabular.CubeTables;
import org.eclipse.daanse.olap.api.tabular.TableColumn;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.BiFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.ContainsHiddenMembersType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.SourceType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TDocumentation;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TEntityType;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.THideMembers;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.THierarchy;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TLevel;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TProperty;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TPropertyRef;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TPropertyRefs;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TPropertyStatistics;
import org.eclipse.daanse.xmla.model.csdl.v2.bi.TStability;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.EdmFactory;
import org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityProperty;
import org.eclipse.emf.ecore.util.FeatureMapUtil;
import org.eclipse.emf.ecore.xml.type.AnyType;
import org.eclipse.emf.ecore.xml.type.XMLTypeFactory;

/**
 * The columns of a dimension's table and the bi:Hierarchy elements over them.
 * <p>
 * The columns are those {@link CubeTables} gives, so the names are the names DAX writes. A hierarchy of one level is
 * the attribute's own and is its column alone; a hierarchy of several levels is a bi:Hierarchy whose levels read the
 * name columns of their attributes.
 */
public final class HierarchyEmitter {

    private final BiFactory bi = BiFactory.eINSTANCE;
    private final EdmFactory edm = EdmFactory.eINSTANCE;
    private final EmitContext ctx;
    private final TypeMapper typeMapper;
    private final DisplayFolderBuilder folders;

    public HierarchyEmitter(EmitContext ctx, TypeMapper typeMapper, DisplayFolderBuilder folders) {
        super();
        this.ctx = ctx;
        this.typeMapper = typeMapper;
        this.folders = folders;
    }

    /** The columns of a table as properties of its entity type. */
    public void emitColumns(CubeTable table, org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType edmEntity) {
        Map<String, String> ids = table.columns().stream()
                .collect(Collectors.toMap(TableColumn::name, TableColumn::csdlName));
        for (TableColumn column : table.columns()) {
            TEntityProperty property = property(column, ids::get);
            // EDM: a property the entity key names is never null. Analysis Services writes Nullable="false" on
            // the key of a dimension; a key left nullable is a model Power BI shows, but builds no query on.
            if (table.key().contains(column.name())) {
                property.setNullable(false);
            }
            if (property.getBiProperty() != null && column.kind() != ColumnKind.ROW_NUMBER) {
                traits(table, column, property.getBiProperty(), ids::get);
            }
            edmEntity.getProperty().add(property);
        }
    }

    /**
     * What a column says of its attribute besides its place: what the attribute is (Contents), that the attribute
     * does not add up and the member it stands at (AggregateBehavior, DefaultValue), and for a level of a
     * parent-child hierarchy that its name is blank where its key is (FilterNullsBy).
     */
    private void traits(CubeTable table, TableColumn column, TProperty biProp, Function<String, String> ids) {
        Level level = column.level().orElseThrow();
        // what the attribute is (Contents) comes with the attribute types of the levels
        Hierarchy hierarchy = level.getHierarchy();
        boolean top = ctx.reader().getHierarchyLevels(hierarchy).stream().filter(l -> !l.isAll()).findFirst()
                .map(l -> l.getUniqueName().equals(level.getUniqueName())).orElse(false);
        // the name of a regular attribute stands for it, the key of a parent-child level
        ColumnKind standing = level.isParentChild() ? ColumnKind.KEY : ColumnKind.NAME;
        if (!hierarchy.hasAll() && top && column.kind() == standing) {
            biProp.setAggregateBehavior(false);
            Member member = hierarchy.getDefaultMember();
            if (member != null) {
                Object value = standing == ColumnKind.KEY && member instanceof KeyMember keyed ? keyed.getKey()
                        : member.getName();
                AnyType defaultValue = XMLTypeFactory.eINSTANCE.createAnyType();
                defaultValue.getMixed().add(FeatureMapUtil.createTextEntry(String.valueOf(value)));
                biProp.setDefaultValue(defaultValue);
            }
        }
        if (level.isParentChild() && column.kind() == ColumnKind.NAME) {
            table.columns().stream()
                    .filter(c -> c.kind() == ColumnKind.KEY && c.attribute().equals(column.attribute())).findFirst()
                    .flatMap(key -> refs(List.of(key.name()), ids)).ifPresent(biProp::setFilterNullsBy);
        }
    }

    private TEntityProperty property(TableColumn column, Function<String, String> ids) {
        TEntityProperty p = edm.createTEntityProperty();
        p.setName(column.csdlName());
        TProperty biProp = bi.createTProperty();
        if (column.kind() == ColumnKind.ROW_NUMBER) {
            p.setType("Int64");
            p.setNullable(false);
            biProp.setHidden(true);
            biProp.setStability(TStability.ROW_NUMBER);
            p.setBiProperty(biProp);
            return p;
        }
        typeMapper.apply(p, column.type());
        boolean hiddenByPerspective = column.level().map(Level::getHierarchy).map(ctx::isHiddenByPerspective)
                .orElse(false);
        if (column.hidden() || hiddenByPerspective) {
            biProp.setHidden(true);
        }
        if (!column.name().equals(column.csdlName())) {
            biProp.setReferenceName(column.name());
            if (!column.hidden()) {
                biProp.setCaption(column.name());
            }
        }
        refs(column.groupBy(), ids).ifPresent(biProp::setGroupBy);
        refs(column.relatedTo(), ids).ifPresent(biProp::setRelatedTo);
        refs(column.orderBy(), ids).ifPresent(biProp::setOrderBy);
        if (column.kind() == ColumnKind.NAME) {
            column.level().flatMap(HierarchyEmitter::statisticsOf).ifPresent(biProp::setStatistics);
        }
        p.setBiProperty(biProp);
        return p;
    }

    private Optional<TPropertyRefs> refs(List<String> columns, Function<String, String> ids) {
        if (columns.isEmpty()) {
            return Optional.empty();
        }
        TPropertyRefs refs = bi.createTPropertyRefs();
        for (String column : columns) {
            TPropertyRef ref = bi.createTPropertyRef();
            ref.setName(ids.apply(column));
            refs.getPropertyRef().add(ref);
        }
        return Optional.of(refs);
    }

    private static Optional<TPropertyStatistics> statisticsOf(Level level) {
        int approx = level.getApproxRowCount();
        if (approx < 0) {
            return Optional.empty();
        }
        TPropertyStatistics stats = BiFactory.eINSTANCE.createTPropertyStatistics();
        stats.setDistinctValueCount(approx);
        return Optional.of(stats);
    }

    /** The hierarchies of several levels of a dimension, over the name columns of its table. */
    public void emitDimension(Dimension dimension, CubeTable table,
            org.eclipse.daanse.xmla.model.csdl.v2.edm.TEntityType edmEntity, TEntityType biEntity) {
        emitContents(dimension, biEntity);
        Set<String> given = new HashSet<>();
        ctx.reader().getDimensionHierarchies(dimension).stream()
                .sorted(Comparator.comparingInt(Hierarchy::getOrdinalInCube))
                .forEach(h -> emitHierarchy(h, table, biEntity, given));
    }

    /** What the dimension is (Contents), where it is more than a regular one. */
    public void emitContents(Dimension dimension, TEntityType biEntity) {
        if (dimension.getDimensionType() == DimensionType.TIME_DIMENSION) {
            biEntity.setContents("Time");
        }
    }

    private void emitHierarchy(Hierarchy hierarchy, CubeTable table, TEntityType biEntity, Set<String> given) {
        List<? extends Level> real = ctx.reader().getHierarchyLevels(hierarchy).stream().filter(l -> !l.isAll())
                .toList();
        if (real.size() < 2) {
            // the attribute's own hierarchy: its column is all a client needs
            return;
        }
        List<TableColumn> sources = new ArrayList<>();
        for (Level level : real) {
            Optional<TableColumn> source = nameColumnOf(table, level);
            if (source.isEmpty()) {
                // a level without a column, the key attribute a parent-child hierarchy stands on: Analysis Services
                // writes no such hierarchy
                ctx.debug("level {} has no column in its table, hierarchy {} is not written", level.getUniqueName(),
                        hierarchy.getUniqueName());
                return;
            }
            sources.add(source.get());
        }
        THierarchy tHierarchy = bi.createTHierarchy();
        tHierarchy.setName(unique(CubeTables.csdlIdentifier(hierarchy.getName()), given));
        if (!tHierarchy.getName().equals(hierarchy.getName())) {
            tHierarchy.setReferenceName(hierarchy.getName());
        }
        if (!Objects.equals(hierarchy.getCaption(), hierarchy.getName())) {
            tHierarchy.setCaption(hierarchy.getCaption());
        }
        if (!hierarchy.isVisible() || ctx.isHiddenByPerspective(hierarchy)) {
            tHierarchy.setHidden(true);
        }
        docSummary(hierarchy.getDescription()).ifPresent(tHierarchy::setDocumentation);
        Set<String> levelNames = new HashSet<>();
        for (int i = 0; i < real.size(); i++) {
            tHierarchy.getLevel().add(emitLevel(real.get(i), sources.get(i), levelNames));
        }
        biEntity.getHierarchy().add(tHierarchy);
        folders.forHierarchy(biEntity, hierarchy.getDisplayFolder(), tHierarchy.getName());
        if (hierarchy.hasAll() && hierarchy.getDefaultMember() != hierarchy.getAllMember()) {
            ctx.debug("the default member {} of {} cannot be expressed in CSDL",
                    hierarchy.getDefaultMember().getUniqueName(), hierarchy.getUniqueName());
        }
    }

    private static Optional<TableColumn> nameColumnOf(CubeTable table, Level level) {
        Object attribute = CubeTables.attributeOf(level);
        return table.columns().stream().filter(c -> c.kind() == ColumnKind.NAME)
                .filter(c -> c.level().map(l -> CubeTables.attributeOf(l).equals(attribute)).orElse(false))
                .findFirst();
    }

    private static String unique(String wanted, Set<String> given) {
        String candidate = wanted;
        for (int next = 2; !given.add(candidate.toLowerCase(Locale.ROOT)); next++) {
            candidate = wanted + next;
        }
        return candidate;
    }

    private TLevel emitLevel(Level level, TableColumn source, Set<String> given) {
        TLevel tLevel = bi.createTLevel();
        tLevel.setName(unique(CubeTables.csdlIdentifier(level.getName()), given));
        if (!tLevel.getName().equals(level.getName())) {
            tLevel.setReferenceName(level.getName());
        }
        if (!Objects.equals(level.getCaption(), tLevel.getName())) {
            tLevel.setCaption(level.getCaption());
        }
        SourceType sourceType = bi.createSourceType();
        TPropertyRef ref = bi.createTPropertyRef();
        ref.setName(source.csdlName());
        sourceType.setPropertyRef(ref);
        tLevel.setSource(sourceType);
        hideMembersOf(level).ifPresent(hm -> {
            ContainsHiddenMembersType chm = bi.createContainsHiddenMembersType();
            chm.setHideMembers(hm);
            tLevel.setContainsHiddenMembers(chm);
        });
        return tLevel;
    }

    private Optional<THideMembers> hideMembersOf(Level level) {
        return switch (level.getHideMemberCondition()) {
        case NEVER -> Optional.empty();
        case IF_BLANK_NAME -> Optional.of(THideMembers.NO_NAME);
        case IF_PARENTS_NAME -> Optional.of(THideMembers.PARENT_NAME);
        case ONLY_CHILD_WITH_NO_NAME -> Optional.of(THideMembers.ONLY_CHILD_WITH_NO_NAME);
        case ONLY_CHILD_WITH_PARENT_NAME -> Optional.of(THideMembers.ONLY_CHILD_WITH_PARENT_NAME);
        };
    }

    private Optional<TDocumentation> docSummary(String description) {
        if (description == null || description.isBlank()) {
            return Optional.empty();
        }
        TDocumentation doc = bi.createTDocumentation();
        doc.setSummary(description);
        return Optional.of(doc);
    }
}
