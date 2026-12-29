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
package org.eclipse.daanse.olap.metadata.builder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import org.eclipse.daanse.olap.findings.Finding;
import org.eclipse.daanse.olap.findings.Place;
import org.eclipse.daanse.olap.metadata.DescriptionRules;
import org.eclipse.daanse.olap.metadata.model.ActionDef;
import org.eclipse.daanse.olap.metadata.model.CachePolicyDef;
import org.eclipse.daanse.olap.metadata.model.DimensionDef;
import org.eclipse.daanse.olap.metadata.model.ElementInfo;
import org.eclipse.daanse.olap.metadata.model.FactRow;
import org.eclipse.daanse.olap.metadata.model.MeasureDef;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.metadata.relational.AggregationExcludeDef;
import org.eclipse.daanse.olap.metadata.relational.AggregationTableDef;
import org.eclipse.daanse.olap.metadata.relational.CubeFacts;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.WritebackTableDef;

public final class CubeBuilder extends AbstractCubeBuilder<CubeBuilder> {

    private final Map<String, List<MeasureDef>> measureGroups = new LinkedHashMap<>();
    private final Map<String, MeasureGroupBuilder> groupTraits = new LinkedHashMap<>();
    private final List<ActionDef> actions = new ArrayList<>();
    private CachePolicyDef cachePolicy = CachePolicyDef.DEFAULT;

    CubeBuilder(String name, List<Finding> problems, Place catalogPath) {
        super(name, problems, catalogPath);
    }

    /** A summed numeric measure in the measure group named like the cube. */
    public CubeBuilder measure(String measureName) {
        return measure(measureName, m -> { });
    }

    public CubeBuilder measure(String measureName, Consumer<MeasureBuilder> measure) {
        return measure(name, measureName, measure);
    }

    /** A measure in the named measure group; measures of one group share their facts. */
    public CubeBuilder measure(String groupName, String measureName, Consumer<MeasureBuilder> measure) {
        MeasureBuilder builder = new MeasureBuilder(measureName);
        measure.accept(builder);
        measureGroups.computeIfAbsent(groupName, g -> new ArrayList<>()).add(builder.build());
        return this;
    }

    /**
     * A drill-through action.
     *
     * @param returns MDX text naming the levels, properties and measures to return
     */
    public CubeBuilder drillThrough(String actionName, boolean isDefault, String... returns) {
        // a null among the returns reaches the model check, which names it
        actions.add(new ActionDef.DrillThrough(actionName, isDefault,
                returns == null ? null : Arrays.asList(returns), ElementInfo.DEFAULT));
        return this;
    }

    /** A standard action: content that MDX computes where the action is offered (SSAS StandardAction). */
    public CubeBuilder standardAction(String actionName, Consumer<TargetedActionBuilder.Standard> action) {
        TargetedActionBuilder.Standard builder = new TargetedActionBuilder.Standard(actionName);
        action.accept(builder);
        actions.add(builder.build());
        return this;
    }

    /** A report action: a report on a server, with parameters that MDX computes (SSAS ReportAction). */
    public CubeBuilder reportAction(String actionName, Consumer<TargetedActionBuilder.Report> action) {
        TargetedActionBuilder.Report builder = new TargetedActionBuilder.Report(actionName);
        action.accept(builder);
        actions.add(builder.build());
        return this;
    }

    /** A drill-through action that carries a caption and a description of its own. */
    public CubeBuilder drillThrough(String actionName, Consumer<DrillThroughBuilder> action) {
        DrillThroughBuilder builder = new DrillThroughBuilder(actionName);
        action.accept(builder);
        actions.add(builder.build());
        return this;
    }

    private String factSet;
    private Predicate<FactRow> factFilter;

    /**
     * Reads the facts of a set shared with other cubes, the rows the filter keeps -- two cubes over one set of facts,
     * each with its own rows.
     */
    public CubeBuilder facts(String factSet,
            Predicate<FactRow> filter) {
        this.factSet = factSet;
        this.factFilter = filter;
        return this;
    }

    public CubeBuilder cache(CachePolicyDef cachePolicy) {
        this.cachePolicy = cachePolicy;
        return this;
    }

    /**
     * What a measure group varies by, and what it does about the dimensions it does not.
     *
     * <p>A group that is not described this way varies by every dimension of the cube, which is what a
     * cube with one group means.
     */
    public CubeBuilder measureGroup(String groupName, Consumer<MeasureGroupBuilder> group) {
        MeasureGroupBuilder builder = groupTraits.computeIfAbsent(groupName, MeasureGroupBuilder::new);
        group.accept(builder);
        measureGroups.computeIfAbsent(groupName, g -> new ArrayList<>());
        return this;
    }

    private CubeFacts tables;
    private final List<AggregationTableDef> aggregationTables = new ArrayList<>();
    private final List<AggregationExcludeDef> aggregationExcludes = new ArrayList<>();
    private WritebackTableDef writeback;

    /** A table that holds the cube's facts already summed up, matched by name or by pattern. */
    public CubeBuilder aggregationTable(AggregationTableDef table) {
        aggregationTables.add(table);
        return this;
    }

    /** A table the pattern matching of aggregation tables leaves out. */
    public CubeBuilder aggregationExclude(AggregationExcludeDef exclude) {
        aggregationExcludes.add(exclude);
        return this;
    }

    /** The table written values go to. */
    public CubeBuilder writeback(WritebackTableDef table) {
        this.writeback = table;
        return this;
    }

    /** The facts with what the cube adds to them; aggregation tables and writeback need a fact table. */
    private CubeFacts tables() {
        boolean added = !aggregationTables.isEmpty() || !aggregationExcludes.isEmpty() || writeback != null;
        if (!added) {
            return tables;
        }
        if (tables == null) {
            problems.add(BuildFindings.of(DescriptionRules.M111, path,
                    "names aggregation tables or a writeback table, but no facts"));
            return null;
        }
        List<AggregationTableDef> allTables = new ArrayList<>(tables.aggregationTables());
        allTables.addAll(aggregationTables);
        List<AggregationExcludeDef> allExcludes = new ArrayList<>(tables.aggregationExcludes());
        allExcludes.addAll(aggregationExcludes);
        return new CubeFacts(tables.source(), allTables, allExcludes,
                writeback != null ? writeback : tables.writebackTable().orElse(null));
    }

    /** Where the cube's facts lie in tables. */
    public CubeBuilder facts(CubeFacts facts) {
        this.tables = facts;
        return this;
    }

    /** The table or join the cube's fact rows are read from. */
    public CubeBuilder facts(RelationalSource source) {
        return facts(CubeFacts.of(source));
    }

    PhysicalCubeDef build(Function<String, DimensionDef> shared) {
        List<MeasureGroupDef> groups = measureGroups.entrySet().stream()
                .map(e -> {
                    MeasureGroupBuilder traits = groupTraits.get(e.getKey());
                    return traits == null
                            ? new MeasureGroupDef(e.getKey(), e.getValue(), List.of(), true)
                            : new MeasureGroupDef(e.getKey(), e.getValue(), traits.dimensions(),
                                    traits.ignoreUnrelated(), traits.facts(), traits.factSet(), traits.factFilter(),
                                    traits.info());
                }).toList();
        return new PhysicalCubeDef(name, resolveUsages(shared), groups, calculatedMembers, namedSets, kpis, actions,
                defaultMeasure, cachePolicy, info(), factSet, factFilter, tables(), script);
    }
}
