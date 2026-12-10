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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.element.CubeBase;

/**
 * A cube of the element tree; {@link RuntimePhysicalCube} and {@link RuntimeVirtualCube} say whether its
 * measures are its own or taken from other cubes.
 */
public class RuntimeCube extends CubeBase {

    private static final Logger LOGGER = LoggerFactory.getLogger(RuntimeCube.class);

    private final List<RuntimeDimension> ownDimensions = new ArrayList<>();
    private RuntimeDimension measuresDimension;
    private int hierarchyOrdinals;

    /** Hands out the next position in the evaluator's one-member-per-hierarchy array. */
    int nextHierarchyOrdinal() {
        return hierarchyOrdinals++;
    }

    private final java.util.List<org.eclipse.daanse.olap.api.element.KPI> kpis = new java.util.ArrayList<>();
    private final List<org.eclipse.daanse.olap.api.query.component.Formula> calculatedMembers =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private final List<org.eclipse.daanse.olap.api.query.component.Formula> namedSets =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private Object binding;

    public RuntimeCube(String name) {
        this(name, name, true, null);
    }

    /** A cube that shows itself as its description says: under a caption, or not at all. */
    public RuntimeCube(String name, String caption, boolean visible, String description) {
        super(name, caption == null ? name : caption, visible, description, new ArrayList<>());
    }

    /** Adds a regular dimension. */
    RuntimeDimension dimension(String dimensionName) {
        return dimension(dimensionName, DimensionType.STANDARD_DIMENSION);
    }

    /** Adds a dimension of an explicit type. */
    RuntimeDimension dimension(String dimensionName, DimensionType dimensionType) {
        RuntimeDimension d = new RuntimeDimension(this, dimensionName, dimensionType);
        if (dimensionType == DimensionType.MEASURES_DIMENSION) {
            // the engine finds the current measure at position 0 of its context
            ownDimensions.add(0, d);
            dimensions.add(0, d);
            measuresDimension = d;
        } else {
            ownDimensions.add(d);
            dimensions.add(d);
        }
        return d;
    }

    /** The measures dimension, created on first use. */
    RuntimeDimension measures() {
        if (measuresDimension == null) {
            measuresDimension = dimension("Measures", DimensionType.MEASURES_DIMENSION);
        }
        return measuresDimension;
    }

    @Override
    public List<Dimension> getDimensions() {
        return dimensions;
    }

    @Override
    public List<Member> getMeasures() {
        if (measuresDimension == null) {
            return List.of();
        }
        org.eclipse.daanse.olap.api.element.Hierarchy measures = measuresDimension.getHierarchies().get(0);
        List<Member> calculated = calculatedMembers(measures);
        if (calculated.isEmpty()) {
            return measures.getLevels().get(0).getMembers();
        }
        // stored measures first, then the calculated ones the cube defines
        List<Member> all = new ArrayList<>(measures.getLevels().get(0).getMembers());
        all.addAll(calculated);
        return all;
    }

    @Override
    protected Logger getLogger() {
        return LOGGER;
    }


    /**
     * {@inheritDoc}
     *
     * <p>The same answer as {@link #takesWrites()}: the sink of the context is where a committed value
     * goes, so a client that asks a metadata document whether to offer writing is told the truth.
     */
    @Override
    public boolean isWriteEnabled() {
        return family instanceof WritesThrough writes ? writes.isWriteEnabled() : takesWrites();
    }

    /** The {@link RuntimeContext#writebackSink() sink} of the context serving this cube. */
    org.eclipse.daanse.olap.provider.api.spi.WritebackSink sink() {
        return catalog instanceof RuntimeCatalog own ? RuntimeContext.of(own.context()).writebackSink() : null;
    }

    /**
     * This cube takes writes when there is somewhere to put them and that place takes at least one of its
     * measure groups. A cube whose groups the sink all refuse says no, and a client does not offer writing.
     */
    @Override
    public boolean takesWrites() {
        if (family instanceof WritesThrough writes) {
            return writes.takesWrites();
        }
        if (sink() == null && !(this instanceof RuntimeVirtualCube)) {
            return false;
        }
        // Asked of the measures, and each of them asks with the cube its facts live in -- the same name the
        // write itself uses. Asking with this cube's name answered a different question for a cube that
        // shows the measures of others: the sink was asked about a cube that holds no facts, so a client
        // was promised what the write then refused, or refused what the write would have taken.
        for (org.eclipse.daanse.olap.api.element.Member measure : getMeasures()) {
            if (measure instanceof RuntimeMeasure own && !own.isCalculated() && own.takesWrites()) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Nothing to put in effect: a value tried out in this art lives in the stand it was written in and is
     * applied while a cell is read, so the fact source is never rewritten and there is nothing to restore.
     * The work simply runs.
     */
    @Override
    public <T> T withPendingRows(java.util.List<java.util.Map<String,
            java.util.Map.Entry<org.eclipse.daanse.olap.api.DataTypeJdbc, Object>>> sessionValues,
            java.util.function.Supplier<T> work) {
        return family instanceof WritesThrough writes ? writes.withPendingRows(sessionValues, work) : work.get();
    }

    private volatile boolean loading = true;

    /**
     * True while the starter binds the catalog's MDX (calculated members, sets, role grants): its names are
     * read under ignoreInvalidMembers then, and afterwards as a query reads them.
     */
    @Override
    public boolean isLoadInProgress() {
        return loading;
    }

    /**
     * The catalog is bound; from now on names are read under the query's switch. A source family that binds a
     * catalog itself calls it once its MDX is compiled and its roles are bound, as the provider's starter does.
     */
    public void loaded() {
        loading = false;
    }


    @Override
    public org.eclipse.daanse.olap.api.element.Hierarchy getTimeHierarchy(String funName) {
        for (org.eclipse.daanse.olap.api.element.Dimension d : dimensions) {
            if (d.getDimensionType() == org.eclipse.daanse.olap.api.element.DimensionType.TIME_DIMENSION) {
                return d.getHierarchies().get(0);
            }
        }
        // the message the relational way gives
        throw new org.eclipse.daanse.olap.api.exception.OlapRuntimeException(
                "Cannot use the function '" + funName + "', no time dimension is available for this cube.");
    }

    /** A written value lives in the scenario and the sink, not in fact rows: UPDATE CUBE writes through the cell. */
    @Override
    public boolean allocatesIntoFactRows() {
        return family instanceof WritesThrough;
    }

    @Override
    public java.util.List<java.util.Map<String, java.util.Map.Entry<
            org.eclipse.daanse.olap.api.DataTypeJdbc, Object>>> getAllocationValues(
            String measureName, Object newValue,
            org.eclipse.daanse.olap.api.result.AllocationPolicy policy,
            org.eclipse.daanse.olap.api.access.Role role) {
        if (family instanceof WritesThrough writes) {
            return writes.getAllocationValues(measureName, newValue, policy, role);
        }
        throw new UnsupportedOperationException(
                "RuntimeCube.getAllocationValues is not implemented by the provider: writeback needs a backend");
    }

    @Override
    public void commit(java.util.List<java.util.Map<String, java.util.Map.Entry<
            org.eclipse.daanse.olap.api.DataTypeJdbc, Object>>> rows, String session) {
        if (family instanceof WritesThrough writes) {
            writes.commit(rows, session);
            return;
        }
        throw new UnsupportedOperationException(
                "RuntimeCube.commit is not implemented by the provider: writeback needs a backend");
    }

    @Override
    public void restoreFact() {
        // nothing to restore: the provider holds no fact table
    }

    @Override
    public void modifyFact(java.util.List<java.util.Map<String, java.util.Map.Entry<
            org.eclipse.daanse.olap.api.DataTypeJdbc, Object>>> rows) {
        throw new UnsupportedOperationException(
                "RuntimeCube.modifyFact is not implemented by the provider: writeback needs a backend");
    }

    @Override
    public java.util.List<org.eclipse.daanse.olap.api.element.Hierarchy> getHierarchies() {
        java.util.List<org.eclipse.daanse.olap.api.element.Hierarchy> all = new ArrayList<>();
        for (Dimension d : dimensions) {
            all.addAll(d.getHierarchies());
        }
        return all;
    }


    private org.eclipse.daanse.olap.api.element.Catalog catalog;

    /** Attaches this cube to its catalog; called by {@link RuntimeCatalog}. */
    void catalog(org.eclipse.daanse.olap.api.element.Catalog value) {
        this.catalog = value;
        // Positions follow getHierarchies(), measures first, whatever order the cube was declared in.
        int ordinal = 0;
        for (org.eclipse.daanse.olap.api.element.Hierarchy hierarchy : getHierarchies()) {
            ((RuntimeHierarchy) hierarchy).ordinalInCube(ordinal++);
        }
    }

    @Override
    public org.eclipse.daanse.olap.api.element.Catalog getCatalog() {
        return catalog;
    }

    private org.eclipse.daanse.olap.cache.CachePolicy cachePolicy =
            new org.eclipse.daanse.olap.cache.CachePolicy(true, true, true, java.util.OptionalInt.empty());

    /** What this cube keeps: what its description declared, narrowed by what the catalog tags say. */
    public org.eclipse.daanse.olap.cache.CachePolicy cachePolicy() {
        return cachePolicy;
    }

    public void cachePolicy(org.eclipse.daanse.olap.cache.CachePolicy policy) {
        this.cachePolicy = policy;
    }

    private final java.util.Map<String, Object> meta = new java.util.LinkedHashMap<>();

    void meta(String key, Object value) {
        meta.put(key, value);
    }

    @Override
    public org.eclipse.daanse.olap.api.element.MetaData getMetaData() {
        return new org.eclipse.daanse.olap.element.OlapMetaDataBase(meta);
    }

    @Override
    public org.eclipse.daanse.olap.api.element.Member createCalculatedMember(
            org.eclipse.daanse.olap.api.query.component.Formula formula) {
        validateStandalone(formula);
        calculatedMembers.add(formula);
        return formula.getMdxMember();
    }

    @Override
    public void createNamedSet(org.eclipse.daanse.olap.api.query.component.Formula formula) {
        validateStandalone(formula);
        namedSets.add(formula);
    }

    /** Resolves and type-checks a formula against this cube, outside any query. */
    private void validateStandalone(org.eclipse.daanse.olap.api.query.component.Formula formula) {
        // the internal statement belongs to the connection: it is used here, not closed here
        org.eclipse.daanse.olap.api.execution.Statement statement =
                getCatalog().getInternalConnection().getInternalStatement();
        org.eclipse.daanse.olap.query.component.QueryImpl query =
                new org.eclipse.daanse.olap.query.component.QueryImpl(statement, this,
                        new org.eclipse.daanse.olap.api.query.component.Formula[] { formula },
                        new org.eclipse.daanse.olap.query.component.QueryAxisImpl[0], null,
                        new org.eclipse.daanse.olap.api.query.component.CellProperty[0],
                        new org.eclipse.daanse.olap.api.Parameter[0], false);
        query.createValidator().validate(formula);
    }

    /** A calculated member whose formula was resolved against this cube already. */
    void addCalculatedMember(org.eclipse.daanse.olap.api.query.component.Formula formula) {
        calculatedMembers.add(formula);
    }

    /** A named set whose formula was resolved against this cube already. */
    void addNamedSet(org.eclipse.daanse.olap.api.query.component.Formula formula) {
        namedSets.add(formula);
    }

    /** The calculated members defined on this cube that belong to the hierarchy. */
    List<Member> calculatedMembers(org.eclipse.daanse.olap.api.element.Hierarchy hierarchy) {
        List<Member> found = new ArrayList<>();
        for (org.eclipse.daanse.olap.api.query.component.Formula formula : calculatedMembers) {
            Member member = formula.getMdxMember();
            if (member != null && (hierarchy == null || member.getHierarchy() == hierarchy)) {
                found.add(member);
            }
        }
        return found;
    }

    /** A drill-through action of the catalog: what a DRILLTHROUGH without a RETURN clause gives back. */
    record Action(String name, String caption, String description, boolean isDefault,
            List<org.eclipse.daanse.olap.api.element.OlapElement> elements)
            implements org.eclipse.daanse.olap.api.element.DrillThroughAction {

        @Override
        public String getName() {
            return name;
        }

        @Override
        public String getCaption() {
            return caption == null ? name : caption;
        }

        @Override
        public String getDescription() {
            return description;
        }

        @Override
        public boolean getIsDefault() {
            return isDefault;
        }

        @Override
        public List<org.eclipse.daanse.olap.api.element.OlapElement> getOlapElements() {
            return elements;
        }
    }

    private final List<org.eclipse.daanse.olap.api.element.DrillThroughAction> actions =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    void action(org.eclipse.daanse.olap.api.element.DrillThroughAction action) {
        actions.add(action);
    }

    @Override
    public org.eclipse.daanse.olap.api.element.DrillThroughAction getDefaultDrillThroughAction() {
        return actions.stream().filter(org.eclipse.daanse.olap.api.element.DrillThroughAction::getIsDefault)
                .findFirst().orElse(null);
    }

    @Override
    public java.util.List<org.eclipse.daanse.olap.api.element.DrillThroughAction> getDrillThroughActions() {
        return List.copyOf(actions);
    }

    @SuppressWarnings("unchecked")
    public <T> T binding() {
        return (T) binding;
    }

    void binding(Object value) {
        this.binding = value;
    }

    @Override
    public org.eclipse.daanse.olap.api.catalog.CatalogReader getCatalogReader(
            org.eclipse.daanse.olap.api.access.Role role) {
        RuntimeCatalog providerCatalog = (RuntimeCatalog) getCatalog();
        // no role is no access control; a connection naming no role carries the default role itself
        return providerCatalog.reader(role == null ? providerCatalog.rootRole() : role, this);
    }

    /** Adds a key performance indicator; its fields name members of this cube. */
    RuntimeCube kpi(org.eclipse.daanse.olap.api.element.KPI kpi) {
        kpis.add(kpi);
        return this;
    }

    /**
     * The KPIs added with {@link #kpi}. Empty, not an exception, when there are none: a cube
     * without key performance indicators is an ordinary cube.
     */
    @Override
    public java.util.List<? extends org.eclipse.daanse.olap.api.element.KPI> getKPIs() {
        return java.util.List.copyOf(kpis);
    }

    /**
     * How many members a level has. Every member is present in memory, so this is a count
     * rather than an estimate, and the two hints are of no use here.
     */
    @Override
    public int getLevelCardinality(org.eclipse.daanse.olap.api.element.Level level,
            boolean approximate, boolean materialize) {
        if (approximate && level instanceof RuntimeLevel runtime && !runtime.membersRead()
                && runtime.getHierarchy() instanceof RuntimeHierarchy hierarchy && hierarchy.loader() != null) {
            // a level not read yet is counted by the source, where it can; reading it would fetch every member
            java.util.OptionalLong counted = hierarchy.loader().memberCount(runtime);
            if (counted.isPresent()) {
                return (int) Math.min(Integer.MAX_VALUE, counted.getAsLong());
            }
        }
        return level.getMembers().size();
    }

    /** The members of a level. This provider holds no calculated members in a level. */
    @Override
    public java.util.List<org.eclipse.daanse.olap.api.element.Member> getLevelMembers(
            org.eclipse.daanse.olap.api.element.Level level, boolean includeCalculated) {
        return level.getMembers();
    }

    /** No named sets are declared in the catalogue; a query may still define its own. */
    @Override
    public org.eclipse.daanse.olap.api.element.NamedSet[] getNamedSets() {
        return namedSets.stream().map(org.eclipse.daanse.olap.api.query.component.Formula::getNamedSet)
                .toArray(org.eclipse.daanse.olap.api.element.NamedSet[]::new);
    }

    /**
     * Which of these dimensions this cube does not have. The engine never asks a cube this (it asks the measure,
     * {@code Measure.dimensionsNotReached}/{@code varies}, which a catalog that groups its measures some other way
     * than by cube can answer too); a measure of this art answers from its cube through here.
     */
    @Override
    public java.util.Set<org.eclipse.daanse.olap.api.element.Dimension> nonJoiningDimensions(
            java.util.Set<org.eclipse.daanse.olap.api.element.Dimension> dimensions) {
        // the dimensions among the given ones this cube does not have, compared by unique name because a virtual cube
        // and its base cubes hold dimension objects of their own
        java.util.Set<String> own = new java.util.HashSet<>();
        for (org.eclipse.daanse.olap.api.element.Dimension dimension : getDimensions()) {
            own.add(dimension.getUniqueName());
        }
        java.util.Set<org.eclipse.daanse.olap.api.element.Dimension> nonJoining = new java.util.LinkedHashSet<>();
        for (org.eclipse.daanse.olap.api.element.Dimension dimension : dimensions) {
            if (!own.contains(dimension.getUniqueName())) {
                nonJoining.add(dimension);
            }
        }
        return nonJoining;
    }

    @Override
    public java.util.Set<org.eclipse.daanse.olap.api.element.Dimension> nonJoiningDimensions(
            org.eclipse.daanse.olap.api.element.Member[] members) {
        java.util.Set<org.eclipse.daanse.olap.api.element.Dimension> dimensions = new java.util.LinkedHashSet<>();
        for (org.eclipse.daanse.olap.api.element.Member member : members) {
            if (!member.isCalculated()) {
                dimensions.add(member.getDimension());
            }
        }
        return nonJoiningDimensions(dimensions);
    }

    /**
     * What a source family's attachment does when the family keeps written values itself, beside the facts (a
     * writeback table the facts union in, rows allocated over the facts): whether the cube takes writes, the
     * bracket a query of a scenario runs in, the commit, the allocation. A cube whose family says nothing
     * takes writes through the context's {@code WritebackSink}.
     */
    public interface WritesThrough {
        boolean takesWrites();

        /**
         * Whether the family takes a value in a measure group beside a measure that does not add up. Analysis
         * Services write-enables only groups of sums, and a family keeps that rule unless it says otherwise;
         * one that writes rows into a writeback table may take them anyway -- a count then counts the written
         * rows.
         */
        default boolean takesWritesBeside(org.eclipse.daanse.olap.api.element.Measure nonSumming) {
            return false;
        }

        boolean isWriteEnabled();

        <T> T withPendingRows(java.util.List<java.util.Map<String,
                java.util.Map.Entry<org.eclipse.daanse.olap.api.DataTypeJdbc, Object>>> sessionValues,
                java.util.function.Supplier<T> work);

        void commit(java.util.List<java.util.Map<String, java.util.Map.Entry<
                org.eclipse.daanse.olap.api.DataTypeJdbc, Object>>> rows, String session);

        java.util.List<java.util.Map<String, java.util.Map.Entry<org.eclipse.daanse.olap.api.DataTypeJdbc, Object>>>
                getAllocationValues(String measureName, Object newValue,
                        org.eclipse.daanse.olap.api.result.AllocationPolicy policy,
                        org.eclipse.daanse.olap.api.access.Role role);
    }

    /** What a source family's attachment may say about the cube's atomic cells: the measure that counts them. */
    public interface CountsAtomicCells {
        java.util.Optional<org.eclipse.daanse.olap.api.element.Member> atomicCellCountMeasure();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Asked of the family's attachment; without one that says, every cell counts as one. A what-if overlay
     * spreads a value written above the leaves by it.
     */
    @Override
    public java.util.Optional<org.eclipse.daanse.olap.api.element.Member> atomicCellCountMeasure() {
        return family instanceof CountsAtomicCells counts ? counts.atomicCellCountMeasure()
                : java.util.Optional.empty();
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
