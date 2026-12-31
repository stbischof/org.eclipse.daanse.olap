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

import java.sql.Types;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.eclipse.daanse.olap.access.RoleBinder;
import org.eclipse.daanse.olap.aggregator.AvgAggregator;
import org.eclipse.daanse.olap.aggregator.CountAggregator;
import org.eclipse.daanse.olap.aggregator.DistinctCountAggregator;
import org.eclipse.daanse.olap.aggregator.MaxAggregator;
import org.eclipse.daanse.olap.aggregator.MinAggregator;
import org.eclipse.daanse.olap.aggregator.NoneAggregator;
import org.eclipse.daanse.olap.aggregator.SumAggregator;
import org.eclipse.daanse.olap.api.DataType;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.HideMemberCondition;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.LeafWise;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.LevelType;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.NamedSet;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.element.Property;
import org.eclipse.daanse.olap.api.element.TargetedAction;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.formatter.CellFormatter;
import org.eclipse.daanse.olap.api.formatter.MemberFormatter;
import org.eclipse.daanse.olap.api.formatter.MemberPropertyFormatter;
import org.eclipse.daanse.olap.api.function.FunctionService;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.Segment;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.cellformatter.UserDefinedCellFormatter;
import org.eclipse.daanse.olap.common.ParameterTypes;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.common.Util;
import org.eclipse.daanse.olap.element.CatalogNamedSet;
import org.eclipse.daanse.olap.element.KPIImpl;
import org.eclipse.daanse.olap.element.OlapMetaDataBase;
import org.eclipse.daanse.olap.element.SetBase;
import org.eclipse.daanse.olap.function.core.resolver.ParametersCheckingFunctionDefinitionResolver;
import org.eclipse.daanse.olap.metadata.model.ActionDef;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CalculatedMemberDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.CubeDef;
import org.eclipse.daanse.olap.metadata.model.CubeUsageDef;
import org.eclipse.daanse.olap.metadata.model.DimensionKind;
import org.eclipse.daanse.olap.metadata.model.DimensionUsageDef;
import org.eclipse.daanse.olap.metadata.model.ElementInfo;
import org.eclipse.daanse.olap.metadata.model.ExplicitHierarchyDef;
import org.eclipse.daanse.olap.metadata.model.FormatterSpec;
import org.eclipse.daanse.olap.metadata.model.FunctionDef;
import org.eclipse.daanse.olap.metadata.model.HideMember;
import org.eclipse.daanse.olap.metadata.model.HierarchyDef;
import org.eclipse.daanse.olap.metadata.model.KpiDef;
import org.eclipse.daanse.olap.metadata.model.LevelDef;
import org.eclipse.daanse.olap.metadata.model.LocalizedText;
import org.eclipse.daanse.olap.metadata.model.MeasureDef;
import org.eclipse.daanse.olap.metadata.model.MeasureExpressionDef;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDimensionDef;
import org.eclipse.daanse.olap.metadata.model.MeasureUsageDef;
import org.eclipse.daanse.olap.metadata.model.MemberPropertyDef;
import org.eclipse.daanse.olap.metadata.model.MetaItem;
import org.eclipse.daanse.olap.metadata.model.NamedSetDef;
import org.eclipse.daanse.olap.metadata.model.ParameterDef;
import org.eclipse.daanse.olap.metadata.model.ParentChildHierarchyDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveMeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.metadata.model.RoleDef;
import org.eclipse.daanse.olap.metadata.model.UsageHierarchy;
import org.eclipse.daanse.olap.metadata.model.ValueKind;
import org.eclipse.daanse.olap.metadata.model.VirtualCubeDef;
import org.eclipse.daanse.olap.metadata.relational.ColumnDef;
import org.eclipse.daanse.olap.metadata.relational.PhysicalColumnDef;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.query.component.StringLiteralImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns a catalog description into the runtime elements the engine works with, and attaches to each what it
 * was made from. The elements keep no reference to how they were loaded.
 *
 * <p>Every usage of a dimension gets hierarchies, levels and members of its own: "Order Date" and "Ship Date"
 * take two places in the context of the evaluator, however much they share in the description.
 *
 * <p>Two steps. {@link #bind} builds the elements without reading anything. {@link #compile}, once a
 * connection exists, parses all the MDX of the description, so that a formula that does not resolve fails
 * when the catalog starts and not in somebody's query. A description that does not resolve fails the start
 * with the message Mondrian gives for the same mistake.
 */
public class RuntimeBinder {

    private static final Logger LOGGER = LoggerFactory.getLogger(RuntimeBinder.class);

    private static final String ALL_LEVEL = "(All)";
    private static final String MEASURES = "Measures";

    protected final CatalogDef catalogDef;
    protected final MemberSource memberSource;
    protected final Supplier<QueryContext> queryContext;

    private boolean invalidMembersPassOver;
    private final Map<String, Aggregator> customAggregators = new LinkedHashMap<>();

    /** An aggregator a measure names with {@code AggregatorDef.Custom}; the cell source has to know it too. */
    public void aggregator(String name, Aggregator aggregator) {
        customAggregators.put(name, aggregator);
    }

    public RuntimeBinder(CatalogDef catalogDef, MemberSource memberSource, Supplier<QueryContext> queryContext) {
        this.catalogDef = catalogDef;
        this.memberSource = memberSource;
        this.queryContext = queryContext;
    }

    private final AtomicReference<RuntimeCatalog> bound =
            new AtomicReference<>();
    /** The members the loaders of the bound catalog may hold together, read from its context when enforced. */
    private final MemberBudget budget = new MemberBudget(() -> {
        RuntimeCatalog catalog = bound.get();
        return catalog == null || catalog.context() == null ? 0
                : catalog.context().getConfig().memberListCacheMaxWeight();
    });

    public RuntimeCatalog bind() {
        RuntimeCatalogBuilder builder = RuntimeCatalog.builder(catalogDef.name());
        for (CubeDef cubeDef : catalogDef.cubes()) {
            switch (cubeDef) {
            case PhysicalCubeDef physical -> bindCube(cube(builder, physical), physical);
            case VirtualCubeDef virtual -> bindVirtualCube(cube(builder, virtual), virtual);
            }
        }
        RuntimeCatalog catalog = builder.build();
        for (PerspectiveDef perspective : catalogDef.perspectives()) {
            // the validator has checked that the cube is there
            catalog.lookupCube(perspective.cube()).ifPresent(cube -> catalog.perspective(new RuntimePerspective(
                    perspective, cube, storedMeasuresShown(perspective, cubeDef(cube.getName())))));
        }
        catalog.knowledge(catalogDef.knowledge());
        bound.set(catalog);
        catalog.memberBudget(budget);
        annotations(catalogDef.info(), catalog::meta);
        caption(catalogDef.info().caption(), plain -> { }, catalog::meta);
        catalog.description(catalogDef.info().description());
        for (ParameterDef parameter : catalogDef.parameters()) {
            catalog.parameter(new RuntimeCatalogParameter(parameter.name(), parameter.defaultValue(),
                    parameter.info().description() == null ? null : parameter.info().description().text(),
                    // the rule every art shares (common), member parameter included
                    ParameterTypes.of(parameter.kind()), parameter.modifiable(),
                    parameter.hierarchy()));
        }
        return catalog;
    }

    /** The functions shared by all, with the functions of this catalog on top. */
    public FunctionService functions(
            FunctionService shared) {
        if (shared == null || catalogDef.functions().isEmpty()) {
            return shared;
        }
        LayeredFunctionService layered = new LayeredFunctionService(shared);
        for (FunctionDef function : catalogDef.functions()) {
            layered.addResolver(new ParametersCheckingFunctionDefinitionResolver(new LambdaFunctionDefinition(function)));
        }
        return layered;
    }

    /** The runtime cube, carrying what its description says a client shows of it. */
    private static RuntimeCube cube(RuntimeCatalogBuilder builder, CubeDef def) {
        RuntimeCube cube = builder.cube(def.name(), text(def.info().caption(), def.name()), def.info().visible(),
                text(def.info().description(), null));
        annotations(def.info(), cube::meta);
        // the captions per locale reach the cube as they reach its dimensions and measures
        caption(def.info().caption(), plain -> { }, cube::meta);
        return cube;
    }

    private static String text(LocalizedText localized, String fallback) {
        return localized == null ? fallback : localized.text();
    }

    protected void bindCube(RuntimeCube cube, PhysicalCubeDef def) {
        cube.binding(def);
        // a group per group of the description, in its order; each reads the cube's own facts
        for (MeasureGroupDef group : def.measureGroups()) {
            cube.measureGroup(group.name(), def, group, group.ignoreUnrelatedDimensions());
        }
        RuntimeHierarchy measures = cube.measures().hierarchy(MEASURES, false);
        measures.level("MeasuresLevel");
        // the measures in the order their ordinals give (MEMBER_ORDINAL), the others where the description puts them
        List<Map.Entry<MeasureGroupDef, MeasureDef>> ordered =
                new ArrayList<>();
        for (MeasureGroupDef group : def.measureGroups()) {
            for (MeasureDef measureDef : group.measures()) {
                ordered.add(Map.entry(group, measureDef));
            }
        }
        List<Map.Entry<MeasureGroupDef, MeasureDef>> declared =
                List.copyOf(ordered);
        ordered.sort(Comparator.comparingInt(e -> e.getValue().ordinal() != null ? e.getValue().ordinal()
                : declared.indexOf(e)));
        for (var entry : ordered) {
            {
                MeasureGroupDef group = entry.getKey();
                MeasureDef measureDef = entry.getValue();
                RuntimeMeasure measure = (RuntimeMeasure) measures.member(measureDef.name());
                if (measureDef.ordinal() != null) {
                    measure.setProperty(StandardProperty.MEMBER_ORDINAL.getName(), measureDef.ordinal());
                }
                measure.binding(measureDef);
                measure.group(cube.measureGroup(group.name(), def, group, group.ignoreUnrelatedDimensions()));
                bindMeasure(measure, measureDef);
                caption(measure, measureDef.info().caption() == null ? null : measureDef.info().caption().text());
                caption(measureDef.info().caption(), plain -> { }, measure::meta);
            }
        }
        if (def.defaultMeasure() != null) {
            measures.getLevels().get(0).getMembers().stream()
                    .filter(m -> m.getName().equalsIgnoreCase(def.defaultMeasure())).findFirst()
                    .ifPresent(measures::defaultMember);
        }
        for (DimensionUsageDef usage : def.dimensions()) {
            bindUsage(cube, usage);
        }
    }

    /** What a runtime measure takes from its description: aggregator, format, folder. */
    protected void bindMeasure(RuntimeMeasure measure, MeasureDef measureDef) {
        Aggregator aggregator = aggregator(measureDef.aggregator());
        measure.aggregator(aggregator);
        if (measureDef.derived() != null) {
            measure.derived();
        }
        measure.setProperty(StandardProperty.DATATYPE.getName(),
                datatypeText(datatypeOf(measureDef.kind(), aggregator)));
        // A measure without a format string has the empty format, which prints a number as it is;
        // a calculated member derives its format from the measures of its formula.
        String format = measureDef.formatString() == null ? "" : measureDef.formatString();
        if (measureDef.formatString() != null) {
            measure.setProperty(StandardProperty.FORMAT_STRING.getName(), format);
        }
        measure.setProperty(StandardProperty.FORMAT_EXP_PARSED.getName(), StringLiteralImpl.create(format));
        measure.setProperty(StandardProperty.FORMAT_EXP.getName(), format);
        if (measureDef.displayFolder() != null) {
            if (measureDef.displayFolder().text() != null) {
                measure.setProperty(StandardProperty.DISPLAY_FOLDER.getName(), measureDef.displayFolder().text());
            }
            // its translations where the engine looks a localized text up, as a caption's
            measureDef.displayFolder().translations().forEach((locale, folder) ->
                    measure.meta("display_folder." + locale.toString(), folder));
        }
        if (measureDef.formatter() instanceof FormatterSpec.ByInstance byInstance) {
            measure.formatter((value, formatString) -> value == null ? "" : byInstance.formatter().apply(value));
        } else if (measureDef.formatter() instanceof FormatterSpec.ByName byName) {
            measure.formatter(new UserDefinedCellFormatter(
                    cellFormatterNamed(byName.name(), measureDef.name())));
        }
        if (!measureDef.info().visible()) {
            measure.setProperty(StandardProperty.VISIBLE.getName(), Boolean.FALSE);
        }
        // the description and the annotations the measure declares; both were dropped
        if (measureDef.info().description() != null && measureDef.info().description().text() != null) {
            measure.setProperty(StandardProperty.DESCRIPTION_PROPERTY.getName(),
                    measureDef.info().description().text());
        }
        annotations(measureDef.info(), measure::meta);
    }

    /**
     * What a measure holds when its description does not say: whole numbers when it counts rows,
     * numbers otherwise. The same rule the relational route follows, so both answer alike.
     */
    private static ValueKind datatypeOf(ValueKind declared, Aggregator aggregator) {
        if (declared != null) {
            return declared;
        }
        return aggregator == CountAggregator.INSTANCE || aggregator == DistinctCountAggregator.INSTANCE
                ? ValueKind.INTEGER
                : ValueKind.NUMERIC;
    }

    /**
     * How the datatype of a cell is spelled: the first letter upper case, the rest lower, as
     * {@code Numeric} or {@code Integer}. Every reader of the property gets the same text whatever
     * built the catalog.
     */
    private static String datatypeText(ValueKind kind) {
        String name = kind.name();
        return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    /**
     * A virtual cube has dimensions and members of its own, like any cube; its measures point at the
     * measures they take over, and the cell reader fetches each from the cube it comes from.
     */
    protected void bindVirtualCube(RuntimeCube cube, VirtualCubeDef def) {
        cube.binding(def);
        RuntimeHierarchy measures = cube.measures().hierarchy(MEASURES, false);
        measures.level("MeasuresLevel");
        for (MeasureUsageDef usage : def.measures()) {
            RuntimeMeasure measure = (RuntimeMeasure) measures.member(usage.name());
            measure.binding(usage);
            // the measure keeps the group of its facts: XMLA knows no virtual cube, Analysis Services shows one cube
            // with a group per set of facts, so MDSCHEMA_MEASUREGROUPS lists the groups of the base cubes, not one
            // named like this cube. The cube is folded into a group per group of a base cube it takes measures from,
            // leaving unrelated dimensions standing where the cube usage says so, not where the base group does
            measure.group(foldedGroup(cube, def, usage));
            bindMeasure(measure, usage.measure());
            // the caption is the base measure's (its own caption, else its name), also under another usage name
            caption(measure, usage.measure().info().caption() == null ? usage.measure().name()
                    : usage.measure().info().caption().text());
            caption(usage.measure().info().caption(), plain -> { }, measure::meta);
            if (usage.hidden()) {
                measures.formulaOnly(usage.name());
                // A formula taken over from a base cube names that cube's stored measures, and a name is resolved in
                // this cube: the measures come along as members that no client sees; the formula finds them, MDSCHEMA
                // and a client's measure list do not.
                measure.setProperty(StandardProperty.VISIBLE.getName(), Boolean.FALSE);
            }
        }
        if (def.defaultMeasure() != null) {
            measures.getLevels().get(0).getMembers().stream()
                    .filter(m -> m.getName().equalsIgnoreCase(def.defaultMeasure())).findFirst()
                    .ifPresent(measures::defaultMember);
        }
        warnIfItDrawsOnSeveralCubes(cube, def);
        Set<String> named = new LinkedHashSet<>();
        for (DimensionUsageDef usage : def.dimensions()) {
            named.add(usage.name());
            bindUsage(cube, usage);
        }
        // What the cubes it draws from show, it shows: their dimensions under their own names, and
        // their members are read from them, because that is where the facts are.
        for (CubeUsageDef source : def.cubes()) {
            for (DimensionUsageDef usage : source.cube().dimensions()) {
                if (named.add(usage.name())) {
                    bindUsage(cube, usage, source.cube().name());
                    // a dimension the cube does not declare restricts none of its cells: it stands at its All member --
                    // the hidden one where it shows none -- and a query may still name it
                    {
                        for (Dimension drawn : cube.getDimensions()) {
                            if (drawn.getName().equals(usage.name())) {
                                for (Hierarchy h : drawn.getHierarchies()) {
                                    ((RuntimeHierarchy) h).defaultMember(h.getAllMember());
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** The group of the folded cube that reads the facts of this measure: its base cube's group of it. */
    private static RuntimeMeasureGroup foldedGroup(RuntimeCube cube, VirtualCubeDef def, MeasureUsageDef usage) {
        MeasureGroupDef base = groupOf(usage).orElse(null);
        boolean ignore = def.cubes().stream()
                .anyMatch(c -> c.cube() == usage.cube() && c.ignoreUnrelatedDimensions());
        return cube.measureGroup(base != null ? base.name() : usage.cube().name(), usage.cube(), base, ignore);
    }

    /** The group the base cube keeps a measure in, if the base cube's description names it. */
    private static Optional<MeasureGroupDef> groupOf(
            MeasureUsageDef usage) {
        return usage.cube().measureGroups().stream()
                .filter(group -> group.measures().stream().anyMatch(m -> m == usage.measure()))
                .findFirst()
                .or(() -> usage.cube().measureGroups().stream()
                        .filter(group -> group.measures().contains(usage.measure())).findFirst());
    }

    /**
     * Says once, while the catalog is built, that this cube takes measures from more than one cube --
     * because a cell whose measure names no facts, a constant or purely computed measure, then has no rows
     * a client could be shown. Whether two of the groups deliver the same rows is asked at the cell
     * ({@link org.eclipse.daanse.olap.api.element.MeasureGroup#standsForTheSameFactsAs}).
     */
    private void warnIfItDrawsOnSeveralCubes(RuntimeCube cube, VirtualCubeDef def) {
        List<String> drawnFrom = new ArrayList<>();
        for (MeasureUsageDef usage : def.measures()) {
            String name = usage.cube().name();
            if (!drawnFrom.contains(name)) {
                drawnFrom.add(name);
            }
        }
        if (drawnFrom.size() > 1) {
            LOGGER.warn(
                    "Cube '{}': its measures come from {} cubes ({}). A cell whose measure names no fact"
                            + " -- a constant or purely computed one -- offers no drill-through.",
                    cube.getName(), drawnFrom.size(), String.join(", ", drawnFrom));
        }
    }

    /** The engine's type of a dimension of that kind: time and the SSAS types, which act as a standard dimension. */
    private static DimensionType dimensionType(DimensionKind kind) {
        return switch (kind) {
        case STANDARD -> DimensionType.STANDARD_DIMENSION;
        case TIME -> DimensionType.TIME_DIMENSION;
        case QUANTITATIVE -> DimensionType.QUANTITATIVE_DIMENSION;
        case ACCOUNTS -> DimensionType.ACCOUNTS_DIMENSION;
        case CUSTOMERS -> DimensionType.CUSTOMERS_DIMENSION;
        case PRODUCTS -> DimensionType.PRODUCTS_DIMENSION;
        case SCENARIO -> DimensionType.SCENARIO_DIMENSION;
        case UTILITY -> DimensionType.UTILITY_DIMENSION;
        case CURRENCY -> DimensionType.CURRENCY_DIMENSION;
        case RATES -> DimensionType.RATES_DIMENSION;
        case CHANNEL -> DimensionType.CHANNEL_DIMENSION;
        case PROMOTION -> DimensionType.PROMOTION_DIMENSION;
        case ORGANIZATION -> DimensionType.ORGANIZATION_DIMENSION;
        case BILL_OF_MATERIALS -> DimensionType.BILL_OF_MATERIALS_DIMENSION;
        case GEOGRAPHY -> DimensionType.GEOGRAPHY_DIMENSION;
        };
    }

    protected void bindUsage(RuntimeCube cube, DimensionUsageDef usage) {
        bindUsage(cube, usage, cube.getName());
    }

    /**
     * Binds a dimension on a cube, reading its members from {@code memberCube}. The two differ for a
     * cube that draws from others: it shows their dimensions, and their members live where the facts do.
     */
    protected void bindUsage(RuntimeCube cube, DimensionUsageDef usage, String memberCube) {
        RuntimeDimension dimension = cube.dimension(usage.name(),
                dimensionType(usage.dimension().kind()));
        // A usage that describes itself shows its own caption, description and visibility instead of the
        // shared dimension's; without, the dimension's own hold.
        ElementInfo own = usage.dimension().info();
        ElementInfo said = usage.info() == null
                ? ElementInfo.DEFAULT : usage.info();
        caption(said.caption() != null ? said.caption() : own.caption(), dimension::setCaption, dimension::meta);
        annotations(own, dimension::meta);
        annotations(said, dimension::meta);
        // What the model says about a dimension it shows or hides, and about what it is: the cube
        // carries both, and so does every dimension, hierarchy and level of it.
        dimension.usage(usage);
        dimension.describeAs(text(said.description() != null ? said.description() : own.description(), null));
        dimension.showTo(own.visible() && said.visible());
        for (HierarchyDef hierarchyDef : usage.dimension().hierarchies()) {
            // a hierarchy the usage leaves out is not part of the cube (SSAS: a cube dimension's hierarchy not
            // enabled): no rowset lists it, no MDX finds it
            var shown = usage.hierarchy(hierarchyDef.name());
            if (shown.filter(h -> !h.enabled()).isPresent()) {
                continue;
            }
            // a usage keeps the hierarchy's own name: [Ship Date].[Time].[2023], not [Ship Date].[Ship Date]; a
            // hierarchy without a name of its own takes the usage's; the member source still knows it by the
            // description's name, which the loader's HierarchyRef below keeps
            RuntimeHierarchy hierarchy = dimension.hierarchy(
                    hierarchyDef.namedAfterUsage() ? usage.name() : hierarchyDef.name(), hierarchyDef.hasAll());
            hierarchy.binding(hierarchyDef);
            // a hierarchy without a caption of its own shows a name, not a dimension's caption -- its own, or for the
            // dimension's unnamed hierarchy the usage's: a client sees the usage there ([Hired].[Time] shows "Hired")
            if (hierarchyDef.info().caption() == null && hierarchyDef.name().equals(usage.dimension().name())) {
                hierarchy.setCaption(usage.name());
            }
            caption(hierarchyDef.info().caption(), hierarchy::setCaption, hierarchy::meta);
            annotations(hierarchyDef.info(), hierarchy::meta);
            hierarchy.describeAs(text(hierarchyDef.info().description(), null));
            // hidden where the hierarchy hides itself or the usage hides it in this cube (SSAS: per cube dimension)
            hierarchy.showTo(hierarchyDef.info().visible() && shown.map(h -> h.visible()).orElse(true));
            hierarchy.ragged(hierarchyDef instanceof ExplicitHierarchyDef e
                    && e.ragged());
            RuntimeLevel level = null;
            if (hierarchyDef.hasAll()) {
                level = hierarchy.level(hierarchyDef.allLevelName() == null ? ALL_LEVEL : hierarchyDef.allLevelName());
            }
            for (LevelDef levelDef : hierarchyDef.levels()) {
                LevelType type = LevelType.valueOf(levelDef.kind().name());
                level = level == null ? hierarchy.level(levelDef.name(), type) : level.level(levelDef.name(), type);
                level.binding(levelDef);
                level.declaredUnique(levelDef.uniqueMembers());
                level.keyType(datatype(levelDef.keyKind()));
                level.keyColumnType(keyColumnType(levelDef));
                level.ordered(levelDef.ordered());
                level.hideMemberCondition(hideCondition(levelDef.hideMember()));
                annotations(levelDef.info(), level::meta);
                if (levelDef.memberFormatter() instanceof FormatterSpec.ByInstance byInstance) {
                    level.memberFormatter(member -> byInstance.formatter().apply(member.getName()));
                } else if (levelDef.memberFormatter() instanceof FormatterSpec.ByName byName) {
                    level.memberFormatter(memberFormatterNamed(byName.name(), levelDef.name()));
                }
                level.properties(levelDef.properties().stream()
                        .map(p -> new RuntimeProperty(p.name(), datatype(p.kind()),
                                p.info().description() == null ? null : p.info().description().text(),
                                propertyFormatter(p))
                                .captioned(p.info().caption(), p.info().description()))
                        .toArray(Property[]::new));
                caption(levelDef.info().caption(), level::setCaption, level::meta);
                level.describeAs(text(levelDef.info().description(), null));
                level.showTo(levelDef.info().visible());
            }
            MemberLoader loader = new MemberLoader(hierarchy,
                    new HierarchyRef(memberCube, usage.name(), hierarchyDef.name()), memberSource,
                    hierarchyDef instanceof ParentChildHierarchyDef, queryContext);
            loader.budget(budget);
            hierarchy.loader(loader);
            if (hierarchyDef.hasAll()) {
                RuntimeMember all = hierarchy.allMember(hierarchyDef.allMemberName());
                // in another language the All member shows its translation, as every member does
                caption(hierarchyDef.allMemberCaption(), all::setCaption, all::meta);
            }
        }
    }

    /**
     * A standard or report action with its target resolved against the cube: a dimension, hierarchy or level the cube
     * does not have, or a target of another kind, is a named error here, as for a drill-through's returns. Cells are
     * offered drill-through actions only, for now.
     */
    private static TargetedAction targetedAction(RuntimeCube cube,
            CatalogReader reader, String name,
            ActionDef.Target target, String condition, boolean captionIsMdx,
            ActionDef.Invocation invocation,
            ElementInfo info,
            TargetedAction.Content content) {
        TargetedAction.TargetType type = switch (target.type()) {
        case CUBE -> TargetedAction.TargetType.CUBE;
        case DIMENSION -> TargetedAction.TargetType.DIMENSION;
        case HIERARCHY -> TargetedAction.TargetType.HIERARCHY;
        case LEVEL -> TargetedAction.TargetType.LEVEL;
        case DIMENSION_MEMBERS -> TargetedAction.TargetType.DIMENSION_MEMBERS;
        case HIERARCHY_MEMBERS -> TargetedAction.TargetType.HIERARCHY_MEMBERS;
        case LEVEL_MEMBERS -> TargetedAction.TargetType.LEVEL_MEMBERS;
        case SET -> TargetedAction.TargetType.SET;
        case CELLS -> throw new IllegalStateException("The action " + name + " of cube " + cube.getName()
                + " is offered on cells; only a drill-through action is offered on cells");
        };
        List<OlapElement> elements = new ArrayList<>();
        List<String> sets = new ArrayList<>();
        switch (type) {
        case CUBE -> {
        }
        case SET -> sets.addAll(target.targets());
        default -> {
            DataType category = switch (type) {
            case DIMENSION, DIMENSION_MEMBERS -> DataType.DIMENSION;
            case HIERARCHY, HIERARCHY_MEMBERS -> DataType.HIERARCHY;
            default -> DataType.LEVEL;
            };
            // each target is one of the cube's: a list of levels is SSAS's AttributeMembers spelled out
            for (String each : target.targets()) {
                OlapElement found = reader.lookupCompound(cube,
                        Util.parseIdentifier(each), false, category);
                boolean fits = switch (category) {
                case DIMENSION -> found instanceof Dimension;
                case HIERARCHY -> found instanceof Hierarchy;
                default -> found instanceof Level;
                };
                if (!fits) {
                    throw new IllegalStateException("The action " + name + " of cube " + cube.getName()
                            + " is offered on " + each + ", which is no " + category.name().toLowerCase()
                            + " of the cube");
                }
                elements.add(found);
            }
        }
        }
        return new RuntimeTargetedAction(name, text(info.caption(), name), text(info.description(), null), type,
                elements, sets, Optional.ofNullable(condition), captionIsMdx, invoked(invocation), content);
    }

    private static TargetedAction.Invocation invoked(
            ActionDef.Invocation invocation) {
        return switch (invocation == null ? ActionDef.Invocation.INTERACTIVE
                : invocation) {
        case INTERACTIVE -> TargetedAction.Invocation.INTERACTIVE;
        case ON_OPEN -> TargetedAction.Invocation.ON_OPEN;
        case BATCH -> TargetedAction.Invocation.BATCH;
        };
    }

    private static TargetedAction.ContentType contentType(
            ActionDef.ContentType type) {
        return switch (type) {
        case URL -> TargetedAction.ContentType.URL;
        case HTML -> TargetedAction.ContentType.HTML;
        case STATEMENT -> TargetedAction.ContentType.STATEMENT;
        case DATASET -> TargetedAction.ContentType.DATASET;
        case ROWSET -> TargetedAction.ContentType.ROWSET;
        case COMMAND_LINE -> TargetedAction.ContentType.COMMAND_LINE;
        case PROPRIETARY -> TargetedAction.ContentType.PROPRIETARY;
        };
    }

    private static List<TargetedAction.Parameter> parameters(
            List<ActionDef.Parameter> parameters) {
        return parameters.stream()
                .map(p -> new TargetedAction.Parameter(p.name(), p.value()))
                .toList();
    }

    /** When the engine hides a member of a level, as the description asked for it. */
    private static HideMemberCondition hideCondition(
            HideMember when) {
        return switch (when == null ? HideMember.NEVER : when) {
        case NEVER -> HideMemberCondition.NEVER;
        case IF_BLANK_NAME -> HideMemberCondition.IF_BLANK_NAME;
        case IF_PARENTS_NAME -> HideMemberCondition.IF_PARENTS_NAME;
        case ONLY_CHILD_WITH_NO_NAME -> HideMemberCondition.ONLY_CHILD_WITH_NO_NAME;
        case ONLY_CHILD_WITH_PARENT_NAME ->
            HideMemberCondition.ONLY_CHILD_WITH_PARENT_NAME;
        };
    }

    /**
     * The kind a client is told a level's keys hold (LEVEL_DBTYPE): the one it says, else that of its one key column as
     * the description types it -- a whole number of 64 bits where the column's SQL type says BIGINT; nothing for a key
     * of several columns or a column of no type.
     */
    private static Property.Datatype keyColumnType(LevelDef levelDef) {
        ColumnDef key = levelDef.columns()
                .filter(columns -> columns.keys().size() == 1).map(columns -> columns.keys().get(0)).orElse(null);
        if (levelDef.keyKind() != null) {
            // a whole number said by the level, over a column of 64 bits: the column's
            return levelDef.keyKind() == ValueKind.INTEGER && key != null
                    && key.type() == ValueKind.INTEGER ? columnDatatype(key)
                            : datatype(levelDef.keyKind());
        }
        return key == null ? datatype(null) : columnDatatype(key);
    }

    /**
     * The kind a column of a level holds as a client is told it: as the description types it, a whole number of 64 bits
     * where its SQL type says BIGINT.
     */
    static Property.Datatype columnDatatype(
            ColumnDef column) {
        if (column.type() == ValueKind.INTEGER
                && column instanceof PhysicalColumnDef physical
                && (physical.jdbcType().filter(type -> type == Types.BIGINT).isPresent()
                        || physical.sqlType().filter(type -> type.equalsIgnoreCase("BIGINT")
                                || type.equalsIgnoreCase("INT8")).isPresent())) {
            return Property.Datatype.TYPE_LONG;
        }
        return datatype(column.type());
    }

    private static Property.Datatype datatype(
            ValueKind kind) {
        if (kind == null) {
            // a catalog that says nothing about its keys is not read as saying "text"
            return Property.Datatype.TYPE_OTHER;
        }
        return switch (kind) {
        case STRING -> Property.Datatype.TYPE_STRING;
        case BOOLEAN -> Property.Datatype.TYPE_BOOLEAN;
        case INTEGER -> Property.Datatype.TYPE_INTEGER;
        case NUMERIC -> Property.Datatype.TYPE_NUMERIC;
        case DATE -> Property.Datatype.TYPE_DATE;
        case TIME -> Property.Datatype.TYPE_TIME;
        case TIMESTAMP -> Property.Datatype.TYPE_TIMESTAMP;
        };
    }

    protected Aggregator aggregator(AggregatorDef def) {
        // a measure that adds up over all but time is read as a sum; the evaluator makes the leaves of time one value
        if (AggregatorDef.read(def) instanceof AggregatorDef.Standard standard) {
            return switch (standard) {
            case SUM -> SumAggregator.INSTANCE;
            case COUNT -> CountAggregator.INSTANCE;
            case MIN -> MinAggregator.INSTANCE;
            case MAX -> MaxAggregator.INSTANCE;
            case AVG -> AvgAggregator.INSTANCE;
            case DISTINCT_COUNT -> DistinctCountAggregator.INSTANCE;
            case NONE -> NoneAggregator.INSTANCE;
            };
        }
        Aggregator custom = customAggregators.get(def.name());
        if (custom == null && def instanceof AggregatorDef.OverOrderedValues) {
            // the source computes the cell over its facts; the engine pushes the aggregation to it and never rolls
            // cells up (such a value is no combination of other cells' values)
            return new SourceComputedAggregator(def.name());
        }
        if (custom == null) {
            // the message names what there is: the standard aggregators and the ones given
            List<String> known = new ArrayList<>();
            for (AggregatorDef.Standard standard : AggregatorDef.Standard.values()) {
                known.add(standard.name().toLowerCase(Locale.ROOT));
            }
            known.addAll(customAggregators.keySet());
            throw new IllegalStateException("The catalog uses the aggregator " + def.name()
                    + ", which was not given to the provider; there are " + known);
        }
        return custom;
    }

    /**
     * The caption of an element and the captions it carries per locale. The engine looks the latter
     * up as {@code caption.<locale>}, so that is where they go.
     */
    private static void caption(LocalizedText text,
            Consumer<String> plain,
            BiConsumer<String, Object> localized) {
        if (text == null) {
            return;
        }
        if (text.text() != null) {
            plain.accept(text.text());
        }
        text.translations().forEach((locale, translation) ->
                localized.accept("caption." + locale.toString(), translation));
    }

    /**
     * What a definition says about an element beyond its name and its captions: every annotation the
     * catalog declared reaches the element, so a client reads it as metadata.
     */
    private static void annotations(ElementInfo info,
            BiConsumer<String, Object> meta) {
        for (MetaItem item : info.meta()) {
            meta.accept(item.key(), item.value());
        }
    }

    /**
     * The formatter a level gave one of its properties: a function is used as it is, a class name goes to
     * {@link #propertyFormatterNamed}.
     */
    private MemberPropertyFormatter propertyFormatter(
            MemberPropertyDef def) {
        if (def.formatter() instanceof FormatterSpec.ByInstance byInstance) {
            return (member, property, value) -> byInstance.formatter().apply(value);
        }
        if (def.formatter() instanceof FormatterSpec.ByName byName) {
            return propertyFormatterNamed(byName.name(), def.name());
        }
        return null;
    }

    /**
     * The cell formatter a measure names by its class. This runtime looks none up and refuses it rather than
     * passing it over; a source family that loads classes answers it.
     */
    protected CellFormatter cellFormatterNamed(String className,
            String measureName) {
        throw new UnsupportedOperationException("The provider runtime looks up no formatter by name: " + className);
    }

    /** The member formatter a level names by its class; refused here, as {@link #cellFormatterNamed}. */
    protected MemberFormatter memberFormatterNamed(String className,
            String levelName) {
        throw new UnsupportedOperationException("The provider runtime looks up no formatter by name: " + className
                + " on level " + levelName);
    }

    /** The formatter a property names by its class; refused here, as {@link #cellFormatterNamed}. */
    protected MemberPropertyFormatter propertyFormatterNamed(String className,
            String propertyName) {
        throw new UnsupportedOperationException("The provider runtime looks up no formatter by name: " + className
                + " on property " + propertyName);
    }

    private static void caption(RuntimeMember member, String caption) {
        if (caption != null) {
            // both: the property answers getCaptionValue and MDX's Member.Caption, the field answers getCaption
            member.setProperty("CAPTION", caption);
            member.setCaption(caption);
        }
    }

    /**
     * Parses the MDX of the description against the bound catalog: calculated members, named sets,
     * KPIs and default members.
     *
     * @throws RuntimeException when some MDX does not parse or resolve; the message names the cube
     */
    public void compile(RuntimeCatalog catalog, Connection connection) {
        for (NamedSetDef set : catalogDef.namedSets()) {
            try {
                NamedSet bound =
                        CatalogNamedSet.of(connection, set.name(), set.formula());
                describe(bound, set);
                catalog.namedSet(bound);
            } catch (RuntimeException e) {
                throw new IllegalStateException("The named set " + set.name() + " of catalog " + catalog.getName()
                        + " has a formula that does not parse: " + e.getMessage(), e);
            }
        }
        compileCubes(catalog, connection);
    }

    /** The cubes' formulas, cube by cube; a source family may go on past a cube whose formulas do not resolve. */
    protected void compileCubes(RuntimeCatalog catalog, Connection connection) {
        for (CubeDef cubeDef : catalogDef.cubes()) {
            RuntimeCube cube = (RuntimeCube) catalog.lookupCube(cubeDef.name()).orElseThrow();
            compileCube(cube, cubeDef, connection);
        }
    }

    /**
     * The names of the stored measures a perspective shows: those of the measure groups it names, all of a group or the
     * ones it lists; {@code null} when it names no group, which shows them all. A cube that draws from others has the
     * groups of its base cubes it takes measures from, named like them, as it is folded (RuntimeMeasureGroup).
     */
    private static Set<String> storedMeasuresShown(
            PerspectiveDef perspective, CubeDef cube) {
        if (perspective.measureGroups().isEmpty()) {
            return null;
        }
        Map<String, List<String>> groups = new LinkedHashMap<>();
        if (cube instanceof PhysicalCubeDef physical) {
            physical.measureGroups().forEach(g -> groups.put(g.name(),
                    g.measures().stream().map(MeasureDef::name).toList()));
        } else if (cube instanceof VirtualCubeDef virtual) {
            for (MeasureUsageDef usage : virtual.measures()) {
                usage.cube().measureGroups().stream().filter(g -> g.measures().contains(usage.measure())).findFirst()
                        .ifPresent(g -> groups.computeIfAbsent(g.name(), k -> new ArrayList<>())
                                .add(usage.name()));
            }
        }
        Set<String> shown = new HashSet<>();
        for (PerspectiveMeasureGroupDef group : perspective.measureGroups()) {
            shown.addAll(group.measures().isEmpty() ? groups.getOrDefault(group.group(), List.of())
                    : group.measures());
        }
        return shown;
    }

    /** The cube's description, for a family that compiles the cubes itself. */
    protected CubeDef cubeDef(String cubeName) {
        return catalogDef.cube(cubeName).orElseThrow();
    }

    /**
     * The roles of the description as the engine enforces them (see {@link
     * org.eclipse.daanse.olap.access.RoleBinder}).
     */
    public void bindRoles(RuntimeCatalog catalog) {
        bindRoles(catalog, false);
    }

    /**
     * The roles of the description; with {@code invalidMembersPassOver} a grant on a member the catalog does
     * not have is left out instead of bringing the role down.
     */
    public void bindRoles(RuntimeCatalog catalog, boolean invalidMembersPassOver) {
        this.invalidMembersPassOver = invalidMembersPassOver;
        // the roles are bound by the binder every art shares (common), not by provider code of their own
        RoleBinder binder = new RoleBinder(catalog,
                invalidMembersPassOver);
        for (RoleDef roleDef : catalogDef.roles()) {
            catalog.role(roleDef.name(), binder.bind(roleDef));
        }
        if (catalogDef.defaultRole() != null) {
            catalog.defaultRole(catalog.lookupRole(catalogDef.defaultRole()));
        }
    }

    /** A role that is not part of the description, for an {@code AccessSource}. */
    public Role role(RuntimeCatalog catalog, RoleDef roleDef) {
        return new RoleBinder(catalog, invalidMembersPassOver).bind(roleDef);
    }

    protected void compileCube(RuntimeCube cube, CubeDef def, Connection connection) {
        // a parent that is not there fails the start; written into the MDX, the missing step would be taken for a
        // calculated member of its own and the message would speak of that
        CatalogReader parents = cube.getCatalogReader(null);
        for (CalculatedMemberDef member : def.calculatedMembers()) {
            if (member.parent() != null && !member.parent().isBlank()
                    && parents.getMemberByUniqueName(Util.parseIdentifier(member.parent()),
                            false) == null) {
                throw new OlapRuntimeException("Cannot find a parent with name '" + member.parent()
                        + "' for calculated member '" + member.name() + "' in cube '" + cube.getName() + "'");
            }
            // a parent in another hierarchy than the one the member is defined for fails the start too; written into
            // the MDX, the member would go to the parent's hierarchy and the one it was defined for would never be
            // asked
            if (member.parent() != null && !member.parent().isBlank() && member.hierarchy() != null
                    && !member.hierarchy().isBlank()) {
                Member parent = parents.getMemberByUniqueName(
                        Util.parseIdentifier(member.parent()), false);
                Hierarchy defined = hierarchyNamed(cube, member.hierarchy());
                if (defined != null && !defined.equals(parent.getHierarchy())) {
                    throw new OlapRuntimeException("The calculated member '"
                            + member.name() + "' in cube '" + cube.getName() + "' is defined for hierarchy '"
                            + defined.getUniqueName() + "' but its parent member is not part of that hierarchy");
                }
            }
        }
        List<String> clauses = new ArrayList<>();
        // a declared formula stands after everything the cube stores, in the order the catalog names them
        int afterTheStoredOnes = def.measureNames().size();
        for (CalculatedMemberDef member : def.calculatedMembers()) {
            clauses.add(memberClause(member, afterTheStoredOnes++));
        }
        if (def instanceof VirtualCubeDef virtual) {
            // a formula taken over from a base cube may name a calculated member of that cube the virtual cube does not
            // take over; the binder resolves it against the base cube's members, transitively, and keeps them out of
            // sight
            for (CalculatedMemberDef borrowed : borrowedMembers(virtual)) {
                if (cube.measures().getHierarchy() instanceof RuntimeHierarchy measures) {
                    measures.formulaOnly(borrowed.name());
                }
                String clause = memberClause(borrowed, afterTheStoredOnes++);
                clauses.add(borrowed.info().visible() ? clause + ", VISIBLE = 0" : clause);
            }
        }
        Set<String> measureNames = new LinkedHashSet<>(def.measureNames());
        def.calculatedMembers().stream().filter(m -> "[Measures]".equalsIgnoreCase(m.hierarchy().trim()))
                .forEach(m -> measureNames.add(m.name()));
        Map<String, KPIImpl> kpisByName = new LinkedHashMap<>();
        for (KpiDef kpiDef : def.kpis()) {
            KPIImpl kpi = new KPIImpl();
            kpi.setName(kpiDef.name());
            // What the description says about the indicator itself reached nobody: a client showed the name
            // where a caption was written down, and the description was dropped on the floor.
            if (kpiDef.info() != null) {
                kpi.setCaption(text(kpiDef.info().caption(), kpiDef.name()));
                kpi.setDescription(text(kpiDef.info().description(), null));
            }
            kpi.setDisplayFolder(text(kpiDef.displayFolder(), null));
            kpi.setTranslations(kpiDef.info() == null ? null : kpiDef.info().caption(),
                    kpiDef.info() == null ? null : kpiDef.info().description(), kpiDef.displayFolder());
            kpi.setMeasureGroup(kpiDef.measureGroup());
            kpi.setValue(kpiField(kpiDef, "Value", kpiDef.value(), measureNames, clauses));
            kpi.setGoal(kpiField(kpiDef, "Goal", kpiDef.goal(), measureNames, clauses));
            kpi.setStatus(kpiField(kpiDef, "Status", kpiDef.status(), measureNames, clauses));
            kpi.setTrend(kpiField(kpiDef, "Trend", kpiDef.trend(), measureNames, clauses));
            kpi.setWeight(kpiField(kpiDef, "Weight", kpiDef.weight(), measureNames, clauses));
            kpi.setCurrentTimeMember(kpiDef.currentTimeMember());
            kpi.setStatusGraphic(kpiDef.statusGraphic());
            kpi.setTrendGraphic(kpiDef.trendGraphic());
            cube.kpi(kpi);
            kpisByName.put(kpiDef.name(), kpi);
        }
        for (KpiDef kpiDef : def.kpis()) {
            if (kpiDef.parentKpi() != null) {
                kpisByName.get(kpiDef.name()).setParentKpi(kpisByName.get(kpiDef.parentKpi()));
            }
        }
        for (NamedSetDef set : def.namedSets()) {
            clauses.add("SET " + quote(set.name()) + " AS " + formula(set.formula()));
        }
        if (!clauses.isEmpty()) {
            String mdx = "WITH " + String.join("\n ", clauses) + "\nSELECT FROM " + quote(cube.getName());
            Query query;
            try {
                query = connection.parseQuery(mdx);
                query.resolve();
            } catch (RuntimeException e) {
                // naming the cube, with the cause and the MDX after it
                throw new OlapRuntimeException("Named set in cube '"
                        + cube.getName() + "' has bad formula: " + e.getMessage() + "\n" + mdx, e);
            }
            for (Formula formula : query.getFormulas()) {
                if (formula.isMember()) {
                    if (cube.measures().getHierarchy() instanceof RuntimeHierarchy measures
                            && !measures.lists(formula.getMdxMember())) {
                        // borrowed for a taken-over formula, which holds it compiled: the cube does not list it
                        continue;
                    }
                    cube.addCalculatedMember(formula);
                    formatStringOf(formula, def);
                    annotationsOf(formula, def);
                    measureGroupOf(formula, def);
                } else {
                    describe(formula, def);
                    cube.addNamedSet(formula);
                }
            }
        }
        bindCatalogSets(cube, def, connection);
        if (def instanceof PhysicalCubeDef physical) {
            CatalogReader reader = cube.getCatalogReader(null);
            for (ActionDef action : physical.actions()) {
                if (action instanceof ActionDef.DrillThrough drill) {
                    List<OlapElement> elements = new ArrayList<>();
                    for (String mdx : drill.returns()) {
                        OlapElement element = reader.lookupCompound(cube,
                                Util.parseIdentifier(mdx), false,
                                DataType.UNKNOWN);
                        if (element == null) {
                            throw new IllegalStateException("The drill-through action " + drill.name() + " of cube "
                                    + cube.getName() + " returns " + mdx + ", which the cube does not have");
                        }
                        elements.add(element);
                    }
                    oneGroupOnly(cube, drill, elements);
                    cube.action(new RuntimeCube.Action(drill.name(), text(drill.info().caption(), drill.name()),
                            text(drill.info().description(), null), drill.isDefault(), elements,
                            Optional.ofNullable(drill.measureGroup()),
                            drill.maximumRows() == null ? OptionalInt.empty()
                                    : OptionalInt.of(drill.maximumRows()),
                            Optional.ofNullable(drill.condition()), drill.captionIsMdx(),
                            invoked(drill.invocation())));
                } else if (action instanceof ActionDef.Standard standard) {
                    cube.action(targetedAction(cube, reader, standard.name(), standard.target(), standard.condition(),
                            standard.captionIsMdx(), standard.invocation(), standard.info(),
                            new TargetedAction.Content.Expression(
                                    contentType(standard.type()), standard.expression(),
                                    Optional.ofNullable(standard.application()))));
                } else if (action instanceof ActionDef.Report report) {
                    cube.action(targetedAction(cube, reader, report.name(), report.target(), report.condition(),
                            report.captionIsMdx(), report.invocation(), report.info(),
                            new TargetedAction.Content.Report(report.server(),
                                    report.path(), parameters(report.parameters()),
                                    parameters(report.formatParameters()))));
                }
            }
        }
        for (Hierarchy hierarchy : cube.getHierarchies()) {
            if (!(hierarchy instanceof RuntimeHierarchy ph) || !(ph.binding() instanceof HierarchyDef hd)) {
                continue;
            }
            // the cube's own default for the hierarchy wins over the hierarchy's (SSAS: ALTER CUBE CURRENTCUBE UPDATE
            // DIMENSION ..., DEFAULT_MEMBER = ...); another cube over the dimension keeps the hierarchy's
            String path = ph.getDimension() instanceof RuntimeDimension dimension
                    ? dimension.usage().flatMap(usage -> usage.hierarchy(hd.name()))
                            .map(UsageHierarchy::defaultMember)
                            .orElse(hd.defaultMember())
                    : hd.defaultMember();
            if (path == null) {
                continue;
            }
            Member member;
            try {
                member = defaultMemberOf(cube, ph, path);
            } catch (RuntimeException notThere) {
                // the start fails naming path, hierarchy and cube rather than falling back
                throw new IllegalStateException("Can not find Default Member with name \"" + path
                        + "\" in Hierarchy \"" + ph.getName() + "\" of cube " + cube.getName(), notThere);
            }
            ph.defaultMember(member);
        }
        // A default measure that is a formula exists only now: the stored measures were looked at while
        // binding, the calculated ones are found here (a calculated default measure acts).
        String defaultMeasure = def.defaultMeasure();
        Hierarchy measures = cube.getHierarchies().get(0);
        if (defaultMeasure != null && measures instanceof RuntimeHierarchy mh
                && (mh.getDefaultMember() == null || !mh.getDefaultMember().getName().equalsIgnoreCase(defaultMeasure))) {
            cube.getCatalogReader(null).getCalculatedMembers(measures).stream()
                    .filter(m -> m.getName().equalsIgnoreCase(defaultMeasure)).findFirst()
                    .ifPresent(mh::defaultMember);
        }
        if (def instanceof PhysicalCubeDef physical) {
            bindLeafWise(cube, physical);
        }
    }

    /**
     * The measures whose cell is worked out from the leaves of a hierarchy (Analysis Services' semiadditive measures
     * and measure expressions): one that adds up over all but time runs over the leaves of its group's time dimension,
     * one with a measure expression over the leaves of the dimension its group shares with the other measure's group,
     * at that group's granularity. The hierarchies are bound by now, the stored measures too.
     */
    private void bindLeafWise(RuntimeCube cube, PhysicalCubeDef def) {
        for (MeasureGroupDef group : def.measureGroups()) {
            for (MeasureDef measureDef : group.measures()) {
                if (!(storedMeasure(cube, measureDef.name()) instanceof RuntimeMeasure measure)) {
                    continue;
                }
                if (measureDef.aggregator() instanceof AggregatorDef.OverTime overTime) {
                    def.dimensions().stream()
                            .filter(u -> u.dimension() != null
                                    && u.dimension().kind() == DimensionKind.TIME
                                    && group.varies(u.name()))
                            .findFirst().map(time -> leafLevel(cube, group, time.name()))
                            .ifPresent(leaf -> measure.leafWise(new LeafWise.OverTime(
                                    leaf, switch (overTime) {
                                    case AVERAGE_OF_CHILDREN -> LeafWise.Combine.AVERAGE;
                                    case FIRST_NON_EMPTY -> LeafWise.Combine.FIRST;
                                    case LAST_NON_EMPTY -> LeafWise.Combine.LAST;
                                    case FIRST_CHILD -> LeafWise.Combine.FIRST_CHILD;
                                    case LAST_CHILD -> LeafWise.Combine.LAST_CHILD;
                                    })));
                }
                if (measureDef.aggregator() instanceof AggregatorDef.ByAccount byAccount) {
                    measure.leafWise(byAccount(cube, def, group, byAccount));
                }
                measureDef.expression().ifPresent(expression -> {
                    MeasureGroupDef other = def.measureGroups().stream()
                            .filter(g -> g.measures().stream().anyMatch(m -> m.name().equals(expression.measure())))
                            .findFirst().orElseThrow();
                    MeasureGroupDimensionDef bridged = group.dimensions()
                            .stream().filter(d -> other.name().equals(d.throughGroup())).findFirst().orElseThrow();
                    // the one dimension both groups vary by besides the bridged one (the validator holds it to one)
                    String shared = group.dimensions().stream().filter(d -> !d.isManyToMany())
                            .map(MeasureGroupDimensionDef::usage)
                            .filter(u -> !u.equals(bridged.usage()) && other.dimensions().stream()
                                    .anyMatch(o -> !o.isManyToMany() && o.usage().equals(u)))
                            .findFirst().orElseThrow();
                    List<Member> slice = new ArrayList<>();
                    for (String path : bridged.directSlice()) {
                        Member member = cube.getCatalogReader(null).getMemberByUniqueName(
                                Util.parseIdentifier(path), false);
                        if (member == null) {
                            // the start fails naming what it did not find, as for a default member
                            throw new IllegalStateException("Can not find the member \"" + path + "\" of the direct"
                                    + " slice of " + bridged.usage() + " in measure group " + group.name() + " of cube "
                                    + cube.getName());
                        }
                        slice.add(member);
                    }
                    measure.leafWise(new LeafWise.Expression(
                            leafLevel(cube, other, shared),
                            expression.operator() == MeasureExpressionDef.Operator.DIVIDE
                                    ? LeafWise.Operator.DIVIDE
                                    : LeafWise.Operator.MULTIPLY,
                            storedMeasure(cube, expression.measure()), expression.scale(), slice));
                });
            }
        }
    }

    /**
     * The leaf-wise form of a ByAccount measure: the time leaf of its group, the hierarchy of the account dimension
     * whose levels have the type property, and the combination of each account type that does not sum by every
     * value that stands for it.
     */
    private LeafWise.ByAccount byAccount(RuntimeCube cube, PhysicalCubeDef def,
            MeasureGroupDef group, AggregatorDef.ByAccount byAccount) {
        Level leaf = def.dimensions().stream()
                .filter(u -> u.dimension() != null
                        && u.dimension().kind() == DimensionKind.TIME
                        && group.varies(u.name()))
                .findFirst().map(time -> leafLevel(cube, group, time.name())).orElse(null);
        List<Hierarchy> accounts = new ArrayList<>();
        for (Hierarchy hierarchy : cube.getHierarchies()) {
            if (!hierarchy.getDimension().getName().equals(byAccount.accountDimension())) {
                continue;
            }
            boolean typed = hierarchy.getLevels().stream().anyMatch(level -> Arrays
                    .stream(level.getProperties()).anyMatch(p -> p.getName().equals(byAccount.typeProperty())));
            if (typed) {
                accounts.add(hierarchy);
            }
        }
        Map<String, LeafWise.Combine> combines =
                new LinkedHashMap<>();
        for (AggregatorDef.ByAccount.AccountType type : byAccount.types()) {
            if (!(type.aggregator() instanceof AggregatorDef.OverTime overTime)) {
                continue;
            }
            LeafWise.Combine combine = switch (overTime) {
            case AVERAGE_OF_CHILDREN -> LeafWise.Combine.AVERAGE;
            case FIRST_NON_EMPTY -> LeafWise.Combine.FIRST;
            case LAST_NON_EMPTY -> LeafWise.Combine.LAST;
            case FIRST_CHILD -> LeafWise.Combine.FIRST_CHILD;
            case LAST_CHILD -> LeafWise.Combine.LAST_CHILD;
            };
            combines.put(type.type(), combine);
            for (String alias : type.aliases()) {
                combines.put(alias, combine);
            }
        }
        return new LeafWise.ByAccount(leaf, accounts, byAccount.typeProperty(),
                combines);
    }

    /** The stored measure of that name; {@code null} for none. */
    private static Member storedMeasure(RuntimeCube cube, String name) {
        return cube.getHierarchies().get(0).getLevels().get(0).getMembers().stream()
                .filter(m -> m.getName().equals(name)).findFirst().orElse(null);
    }

    /**
     * The leaf level a group reaches in a dimension of the cube: the level its granularity names, else the
     * key level -- the one whose key is the primary key of the hierarchy's rows; of several, the one of the
     * hierarchy with the fewest levels (the attribute hierarchy of the key, not a calendar hierarchy's
     * dates). A description without tables has no key to tell: the lowest level of the dimension's first
     * hierarchy.
     */
    private static Level leafLevel(RuntimeCube cube, MeasureGroupDef group,
            String usage) {
        Dimension dimension = cube.getDimensions().stream()
                .filter(d -> d.getName().equals(usage)).findFirst().orElseThrow();
        String granularity = group.granularityOf(usage).orElse(null);
        Level best = null;
        int fewest = Integer.MAX_VALUE;
        Level lowest = null;
        for (Hierarchy hierarchy : dimension.getHierarchies()) {
            if (!(hierarchy instanceof RuntimeHierarchy h) || h.isParentChildHierarchy()
                    || !(h.binding() instanceof HierarchyDef hd)) {
                continue;
            }
            List<? extends Level> levels = h.getLevels();
            if (lowest == null && !levels.isEmpty()) {
                lowest = levels.get(levels.size() - 1);
            }
            for (Level level : levels) {
                if (!(level instanceof RuntimeLevel l) || !(l.binding() instanceof LevelDef ld)) {
                    continue;
                }
                boolean leaf = granularity != null ? ld.name().equals(granularity)
                        : hd.rows().filter(rows -> rows.primaryKey() != null).map(rows -> ld.columns()
                                .map(columns -> !columns.keys().isEmpty()
                                        && columns.keys().size() == rows.primaryKeys().size()
                                        && columns.keys().containsAll(rows.primaryKeys()))
                                .orElse(false)).orElse(false);
                if (leaf && levels.size() < fewest) {
                    best = level;
                    fewest = levels.size();
                }
            }
        }
        return best != null ? best : lowest;
    }

    /**
     * The sets the catalog knows above its cubes, as this cube reads them.
     *
     * <p>Each one is resolved against this cube and kept by it, so that a client is told about it here
     * and a query on this cube binds this cube's members -- a set has no cube of its own, and the names
     * in it mean whatever the cube it runs in says they mean. A set the cube already knows by that name
     * wins; one that names something this cube does not have is simply not available here.
     */
    private void bindCatalogSets(RuntimeCube cube, CubeDef def, Connection connection) {
        for (NamedSetDef set : catalogDef.namedSets()) {
            if (def.namedSets().stream().anyMatch(own -> own.name().equals(set.name()))) {
                continue;
            }
            String mdx = "WITH SET " + quote(set.name()) + " AS " + formula(set.formula()) + "\nSELECT FROM "
                    + quote(cube.getName());
            Query query;
            try {
                query = connection.parseQuery(mdx);
                query.resolve();
            } catch (RuntimeException e) {
                LOGGER.debug("The cube {} does not have what the set {} of the catalog names: {}",
                        cube.getName(), set.name(), e.getMessage());
                continue;
            }
            for (Formula formula : query.getFormulas()) {
                if (!formula.isMember()) {
                    describe(formula.getNamedSet(), set);
                    cube.addNamedSet(formula);
                }
            }
        }
    }

    /**
     * A drill-through reaches the facts of one measure group.
     *
     * <p>What it returns is read from the rows a group is made of, and two groups are two sets of rows
     * with a granularity of their own; naming measures of both would ask for rows that do not exist
     * together.
     */
    private static void oneGroupOnly(RuntimeCube cube,
            ActionDef.DrillThrough drill,
            List<OlapElement> elements) {
        Set<String> groups = new LinkedHashSet<>();
        for (OlapElement element : elements) {
            if (element instanceof RuntimeMeasure measure) {
                measure.measureGroup().ifPresent(groups::add);
            }
        }
        if (groups.size() > 1) {
            throw new IllegalStateException("The drill-through action " + drill.name() + " of cube "
                    + cube.getName() + " returns measures of more than one measure group ("
                    + String.join(", ", groups) + "); a drill-through reaches the facts of one group");
        }
    }

    /** Gives a named set of the cube the folder and the texts of its description. */
    private static void describe(Formula formula, CubeDef def) {
        if (!(formula.getNamedSet() instanceof SetBase set)) {
            return;
        }
        for (NamedSetDef setDef : def.namedSets()) {
            if (setDef.name().equals(set.getName())) {
                describe(set, setDef);
            }
        }
    }

    /**
     * The default member a hierarchy's description names, found in this cube. A shared dimension names it
     * under its own name, [D].[D].[B]; a use of it under another name, D1, has it as [D1].[D].[B]: the
     * default is resolved in the shared hierarchy and carried over to each use.
     */
    private static Member defaultMemberOf(RuntimeCube cube, RuntimeHierarchy hierarchy, String path) {
        List<Segment> segments = Util.parseIdentifier(path);
        CatalogReader reader = cube.getCatalogReader(null);
        // first among the hierarchy's own members: an unqualified name ([USA]) is one of this hierarchy's, not the
        // first USA of the cube
        Member own = reader.getMemberByUniqueName(Util.parseIdentifier(
                hierarchy.getUniqueName() + "." + Util.quoteMdxIdentifier(segments)), false);
        if (own != null && own.getHierarchy() == hierarchy) {
            return own;
        }
        String usage = hierarchy.getDimension().getName();
        if (segments.size() > 1 && segments.get(0) instanceof NameSegment first
                && !first.getName().equalsIgnoreCase(usage)) {
            String inThisUse = Util.quoteMdxIdentifier(usage) + "."
                    + Util.quoteMdxIdentifier(segments.subList(1, segments.size()));
            Member member = reader.getMemberByUniqueName(Util.parseIdentifier(inThisUse), false);
            if (member != null) {
                return ownMember(reader, hierarchy, member);
            }
        }
        return ownMember(reader, hierarchy, reader.getMemberByUniqueName(segments, true));
    }

    /**
     * The member of this hierarchy that stands for the one the lookup found. A virtual cube looks a name up
     * through the cube that owns the members and gets that cube's member back, whose hierarchy has another
     * place there; as the default of the virtual cube it would take the place of a different hierarchy in
     * every cell, and a measure of one base cube would lose its filter on its own hierarchy.
     */
    private static Member ownMember(CatalogReader reader, RuntimeHierarchy hierarchy,
            Member found) {
        if (found == null || found.getHierarchy() == hierarchy) {
            return found;
        }
        Level level = hierarchy.getLevels().get(found.getLevel().getDepth());
        for (Member member : reader.getLevelMembers(level, false)) {
            if (member.getUniqueName().equals(found.getUniqueName())) {
                return member;
            }
        }
        return found;
    }

    /** The same for a set of the catalog, once bound. */
    private static void describe(NamedSet bound, NamedSetDef setDef) {
        if (!(bound instanceof SetBase set)) {
            return;
        }
        set.setDisplayFolder(text(setDef.displayFolder(), null));
        if (setDef.info().caption() != null) {
            set.setCaption(setDef.info().caption().text());
        }
        if (setDef.info().description() != null) {
            set.setDescription(setDef.info().description().text());
        }
        // the annotations the set declares, as every other element carries them
        if (!setDef.info().meta().isEmpty()) {
            Map<String, Object> meta = new LinkedHashMap<>();
            annotations(setDef.info(), meta::put);
            set.setMetadata(new OlapMetaDataBase(meta));
        }
    }

    /** The name prefix of a hidden measure that carries the expression of a KPI field. */
    static final String KPI_HELPER = "$KPI ";

    /** Whether the member is the hidden carrier of a KPI field's expression. */
    static boolean isKpiHelper(Member member) {
        return member.isMeasure() && member.isCalculated() && member.getName().startsWith(KPI_HELPER);
    }

    /**
     * What goes into the field of the runtime KPI: the text itself when it names a measure, else the
     * name of a hidden calculated measure that carries the expression. The KPI functions return a
     * member, so that a query can move a KPI through time.
     */
    private static String kpiField(KpiDef kpi, String field, String mdx, Set<String> measureNames,
            List<String> clauses) {
        if (mdx == null || mdx.isBlank()) {
            return null;
        }
        String text = mdx.trim();
        if (text.regionMatches(true, 0, "[Measures].[", 0, 12) && text.endsWith("]")
                && measureNames.contains(text.substring(12, text.length() - 1))) {
            return text;
        }
        String hidden = "[Measures]." + quote(KPI_HELPER + kpi.name() + " " + field);
        clauses.add("MEMBER " + hidden + " AS " + formula(text) + ", VISIBLE = 0, "
                + StandardProperty.MEMBER_SCOPE.getName() + " = 'CUBE'");
        return hidden;
    }

    /**
     * The format a catalog gives a calculated member, as its FORMAT_STRING property: the formula keeps it
     * only as an expression, a stored measure answers it as text. Given as the format string or as the
     * literal of a FORMAT_STRING property.
     */
    private static void formatStringOf(Formula formula, CubeDef def) {
        if (!(formula.getMdxMember() instanceof Member member)) {
            return;
        }
        for (CalculatedMemberDef memberDef : def.calculatedMembers()) {
            if (!memberDef.name().equals(member.getName())) {
                continue;
            }
            String format = memberDef.formatString();
            if (format == null) {
                for (var property : memberDef.properties().entrySet()) {
                    String text = property.getValue().trim();
                    if (StandardProperty.FORMAT_STRING.getName().equalsIgnoreCase(property.getKey()) && text.length() > 1
                            && (text.startsWith("'") && text.endsWith("'") || text.startsWith("\"") && text.endsWith("\""))) {
                        format = text.substring(1, text.length() - 1).replace("''", "'").replace("\"\"", "\"");
                    }
                }
            }
            if (format != null) {
                member.setProperty(StandardProperty.FORMAT_STRING.getName(), format);
            }
        }
    }

    /**
     * The annotations a calculated member declares, which no MDX clause carries: set on the member once it is
     * compiled, as every other element carries its own.
     */
    private static void annotationsOf(Formula formula, CubeDef def) {
        if (!(formula.getMdxMember() instanceof RuntimeMember member)) {
            return;
        }
        for (CalculatedMemberDef memberDef : def.calculatedMembers()) {
            if (memberDef.name().equals(member.getName())) {
                annotations(memberDef.info(), member::meta);
            }
        }
    }

    /** The measure group a calculated measure is shown with, as its description names it (SSAS associated group). */
    private static void measureGroupOf(Formula formula, CubeDef def) {
        if (!(formula.getMdxMember() instanceof RuntimeMeasure measure)) {
            return;
        }
        for (CalculatedMemberDef memberDef : def.calculatedMembers()) {
            if (memberDef.name().equals(measure.getName()) && memberDef.measureGroup() != null) {
                measure.shownWith(memberDef.measureGroup());
            }
        }
        // the hidden carriers of a KPI's fields belong where the KPI is shown, as SSAS's KPI measures do
        if (isKpiHelper(measure)) {
            for (KpiDef kpi : def.kpis()) {
                if (kpi.measureGroup() != null && measure.getName().startsWith(KPI_HELPER + kpi.name() + " ")) {
                    measure.shownWith(kpi.measureGroup());
                }
            }
        }
    }

    /**
     * A formula of the catalog in the WITH text the binder compiles: an expression in single quotes, a quote
     * inside it doubled, so that a formula that is itself a string literal in single quotes stays that string
     * and is not read as quoted expression text ({@code 'an ''apos'' in apos'}).
     */
    private static String formula(String text) {
        return Util.singleQuoteString(text);
    }

    /**
     * The hierarchy of a cube a calculated member names: {@code [Dim].[Hier]}, or {@code [Dim]} for the dimension's
     * hierarchy of the same name (else its first); null when the cube has none of that name.
     */
    private static Hierarchy hierarchyNamed(RuntimeCube cube, String name) {
        List<String> names = Util.parseIdentifier(name).stream()
                .map(segment -> segment instanceof NameSegment n ? n.getName() : null)
                .toList();
        if (names.isEmpty() || names.size() > 2 || names.contains(null)) {
            return null;
        }
        Hierarchy first = null;
        for (Hierarchy hierarchy : cube.getHierarchies()) {
            if (!Util.equalName(hierarchy.getDimension().getName(), names.get(0))) {
                continue;
            }
            String wanted = names.size() == 2 ? names.get(1) : names.get(0);
            if (Util.equalName(hierarchy.getName(), wanted)) {
                return hierarchy;
            }
            if (first == null) {
                first = hierarchy;
            }
        }
        return names.size() == 1 ? first : null;
    }

    private static String memberClause(CalculatedMemberDef member, int ordinal) {
        StringBuilder clause = new StringBuilder("MEMBER ")
                .append(member.parent() != null ? member.parent() : member.hierarchy()).append('.')
                .append(quote(member.name())).append(" AS ").append(formula(member.formula()));
        if (member.formatString() != null) {
            clause.append(", FORMAT_STRING = ").append(string(member.formatString()));
        }
        if (member.solveOrder() != 0) {
            clause.append(", SOLVE_ORDER = ").append(member.solveOrder());
        }
        // the folder clients show it in, as a stored measure carries its own
        if (member.displayFolder() != null && member.displayFolder().text() != null) {
            clause.append(", ").append(StandardProperty.DISPLAY_FOLDER.getName()).append(" = ")
                    .append(string(member.displayFolder().text()));
        }
        if (!member.info().visible()) {
            clause.append(", VISIBLE = 0");
        }
        // its caption, which it otherwise lost: the member showed its name
        if (member.info().caption() != null && member.info().caption().text() != null) {
            clause.append(", CAPTION = ").append(string(member.info().caption().text()));
        }
        // and its description, which it lost the same way
        if (member.info().description() != null && member.info().description().text() != null) {
            clause.append(", ").append(StandardProperty.DESCRIPTION_PROPERTY.getName()).append(" = ")
                    .append(string(member.info().description().text()));
        }
        // the catalog declares it, so it belongs to its cube and not to whatever query reads it
        clause.append(", ").append(StandardProperty.MEMBER_SCOPE.getName()).append(" = 'CUBE'");
        // and it stands after everything the cube stores, which is what its own ordinal says
        clause.append(", ").append(StandardProperty.MEMBER_ORDINAL.getName()).append(" = ").append(ordinal);
        member.properties().forEach((name, mdx) -> clause.append(", ").append(name).append(" = ").append(mdx));
        return clause.toString();
    }

    /**
     * The calculated measures of the cubes a virtual cube draws from that a formula of it names and it does not take
     * over itself, and those they name in turn.
     */
    private static List<CalculatedMemberDef> borrowedMembers(VirtualCubeDef virtual) {
        Set<String> known = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        known.addAll(virtual.measureNames());
        virtual.calculatedMembers().forEach(m -> known.add(m.name()));
        Map<String, CalculatedMemberDef> candidates = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (CubeUsageDef usage : virtual.cubes()) {
            for (CalculatedMemberDef member : usage.cube().calculatedMembers()) {
                if ("[Measures]".equalsIgnoreCase(member.hierarchy().trim()) && !known.contains(member.name())) {
                    candidates.putIfAbsent(member.name(), member);
                }
            }
        }
        List<CalculatedMemberDef> borrowed = new ArrayList<>();
        Deque<String> formulas = new ArrayDeque<>();
        virtual.calculatedMembers().forEach(m -> formulas.add(m.formula()));
        while (!formulas.isEmpty() && !candidates.isEmpty()) {
            String formula = formulas.pop();
            for (Iterator<CalculatedMemberDef> it = candidates.values().iterator(); it.hasNext(); ) {
                CalculatedMemberDef candidate = it.next();
                if (namesMeasure(formula, candidate.name())) {
                    it.remove();
                    borrowed.add(candidate);
                    formulas.add(candidate.formula());
                }
            }
        }
        return borrowed;
    }

    /** Whether a formula names the measure, as {@code [Measures].[name]} in any case and spacing. */
    private static boolean namesMeasure(String formula, String name) {
        return Pattern.compile("\\[Measures\\]\\s*\\.\\s*\\["
                + Pattern.quote(name.replace("]", "]]")) + "\\]",
                Pattern.CASE_INSENSITIVE).matcher(formula).find();
    }

    private static String quote(String name) {
        return "[" + name.replace("]", "]]") + "]";
    }

    private static String string(String text) {
        return "'" + text.replace("'", "''") + "'";
    }
}
