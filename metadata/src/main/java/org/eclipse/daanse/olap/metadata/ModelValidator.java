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
package org.eclipse.daanse.olap.metadata;

import java.util.*;
import java.util.function.Function;

import org.eclipse.daanse.olap.findings.Finding;
import org.eclipse.daanse.olap.findings.FindingPolicy;
import org.eclipse.daanse.olap.findings.Findings;
import org.eclipse.daanse.olap.findings.Layer;
import org.eclipse.daanse.olap.findings.Place;
import org.eclipse.daanse.olap.findings.Rule;
import org.eclipse.daanse.olap.metadata.model.ActionDef;
import org.eclipse.daanse.olap.metadata.model.AggregatorDef;
import org.eclipse.daanse.olap.metadata.model.CalculatedMemberDef;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.metadata.model.CubeDef;
import org.eclipse.daanse.olap.metadata.model.CubeUsageDef;
import org.eclipse.daanse.olap.metadata.model.DimensionDef;
import org.eclipse.daanse.olap.metadata.model.DimensionKind;
import org.eclipse.daanse.olap.metadata.model.DimensionUsageDef;
import org.eclipse.daanse.olap.metadata.model.ElementInfo;
import org.eclipse.daanse.olap.metadata.model.HierarchyDef;
import org.eclipse.daanse.olap.metadata.model.KpiDef;
import org.eclipse.daanse.olap.metadata.model.LevelDef;
import org.eclipse.daanse.olap.metadata.model.LevelKind;
import org.eclipse.daanse.olap.metadata.model.MeasureDef;
import org.eclipse.daanse.olap.metadata.model.MeasureExpressionDef;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDimensionDef;
import org.eclipse.daanse.olap.metadata.model.MeasureUsageDef;
import org.eclipse.daanse.olap.metadata.model.NamedSetDef;
import org.eclipse.daanse.olap.metadata.model.ParentChildHierarchyDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveDimensionDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveMeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.metadata.model.RoleDef;
import org.eclipse.daanse.olap.metadata.model.ScriptCommandDef;
import org.eclipse.daanse.olap.metadata.model.VirtualCubeDef;
import org.eclipse.daanse.olap.metadata.relational.AggregationTableDef;
import org.eclipse.daanse.olap.metadata.relational.ColumnDef;
import org.eclipse.daanse.olap.metadata.relational.HierarchyRows;
import org.eclipse.daanse.olap.metadata.relational.PhysicalColumnDef;
import org.eclipse.daanse.olap.metadata.relational.ReferenceJoin;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.eclipse.daanse.olap.metadata.relational.TableDef;
import org.eclipse.daanse.olap.metadata.relational.UsageJoin;

/** Holds a catalog description to the {@link DescriptionRules}; finds every breach, never stops at the first. */
final class ModelValidator {

    private static final String MEASURES = "Measures";

    /** The rule of a name used twice, by the kind of what is named. */
    private static final Map<String, Rule> TWICE = Map.ofEntries(Map.entry("shared dimension", DescriptionRules.M016),
            Map.entry("cube", DescriptionRules.M017), Map.entry("named set", DescriptionRules.M018),
            Map.entry("role", DescriptionRules.M019), Map.entry("parameter", DescriptionRules.M020),
            Map.entry("function", DescriptionRules.M021), Map.entry("perspective", DescriptionRules.M022),
            Map.entry("hierarchy", DescriptionRules.M023), Map.entry("member property", DescriptionRules.M024),
            Map.entry("dimension", DescriptionRules.O15), Map.entry("measure", DescriptionRules.M025),
            Map.entry("KPI", DescriptionRules.M026), Map.entry("measure group", DescriptionRules.M027),
            Map.entry("action", DescriptionRules.M028));

    private final List<Finding> findings = new ArrayList<>();
    /** The server the catalog is to be valid for beside Daanse: its own, or the one the caller has in force. */
    private Compatibility compatibility;

    private ModelValidator(Compatibility compatibility) {
        this.compatibility = compatibility;
    }

    static List<Finding> validate(CatalogDef catalog, Compatibility fallback) {
        ModelValidator validator = new ModelValidator(fallback);
        Optional<String> said = Compatibility.wordOf(catalog);
        if (said.isPresent()) {
            Optional<Compatibility> named = Compatibility.named(said.get());
            if (named.isPresent()) {
                validator.compatibility = named.get();
            } else {
                validator.problem(DescriptionRules.M008, Place.of("catalog", catalog.name()),
                        "names the compatibility " + said.get()
                        + ", which is none of " + Arrays.stream(Compatibility.values())
                                .map(Compatibility::word).toList());
            }
        }
        validator.catalog(catalog);
        return List.copyOf(validator.findings);
    }

    private void catalog(CatalogDef catalog) {
        Place path = Place.of("catalog", catalog.name());
        name(path, catalog.name(), NameRules.Kind.CATALOG);
        unique(path, "shared dimension", catalog.sharedDimensions(), DimensionDef::name);
        unique(path, "cube", catalog.cubes(), CubeDef::name);
        unique(path, "named set", catalog.namedSets(), NamedSetDef::name);
        for (NamedSetDef set : catalog.namedSets()) {
            mdxName(path.then("named set", set.name()), set.name());
            text(DescriptionRules.M010, path.then("named set", set.name()), "formula", set.formula());
        }
        unique(path, "role", catalog.roles(), RoleDef::name);
        unique(path, "parameter", catalog.parameters(), p -> p.name());
        unique(path, "function", catalog.functions(), f -> f.name());
        catalog.functions().forEach(f -> {
            name(path.then("function", f.name()), f.name());
            if (f.body() == null) {
                problem(DescriptionRules.M011, path.then("function", f.name()), "has no body");
            }
        });
        Set<DimensionDef> seen = new HashSet<>();
        for (DimensionDef dimension : catalog.sharedDimensions()) {
            dimension(path, dimension, seen);
        }
        for (CubeDef cube : catalog.cubes()) {
            cube(path, cube, catalog, seen);
        }
        // without regard to case, as the check of duplicate role names and the lookup of a role
        if (catalog.defaultRole() != null
                && catalog.roles().stream().noneMatch(r -> r.name().equalsIgnoreCase(catalog.defaultRole()))) {
            problem(DescriptionRules.O8, path,
                    "default role " + catalog.defaultRole() + " is not a role of the catalog");
        }
        unique(path, "perspective", catalog.perspectives(), PerspectiveDef::name);
        for (PerspectiveDef perspective : catalog.perspectives()) {
            perspective(path, perspective, catalog);
        }
        for (RoleDef role : catalog.roles()) {
            Place rolePath = path.then("role", role.name());
            name(rolePath, role.name(), NameRules.Kind.OTHER);
            if (!role.unionOf().isEmpty() && !role.cubeGrants().isEmpty()) {
                problem(DescriptionRules.M040, rolePath,
                        "combines other roles and has grants of its own; it is one or the other");
            }
            for (RoleDef part : role.unionOf()) {
                if (!catalog.roles().contains(part)) {
                    problem(DescriptionRules.O8, rolePath,
                            "combines role " + part.name() + ", which is not a role of the catalog");
                }
            }
        }
    }

    private void dimension(Place parent, DimensionDef dimension, Set<DimensionDef> seen) {
        if (!seen.add(dimension)) {
            return; // a shared dimension is checked once, however often it is used
        }
        Place path = parent.then("dimension", dimension.name());
        name(path, dimension.name(), NameRules.Kind.DIMENSION);
        if (dimension.hierarchies().isEmpty()) {
            problem(DescriptionRules.M031, path, "has no hierarchy");
        }
        unique(path, "hierarchy", dimension.hierarchies(), HierarchyDef::name);
        for (HierarchyDef hierarchy : dimension.hierarchies()) {
            Place hierarchyPath = path.then("hierarchy", hierarchy.name());
            name(hierarchyPath, hierarchy.name(), NameRules.Kind.HIERARCHY);
            if (hierarchy instanceof ParentChildHierarchyDef parentChild && parentChild.level() == null) {
                problem(DescriptionRules.M032, hierarchyPath, "a parent-child hierarchy has exactly one level");
            } else if (hierarchy.levels().isEmpty()) {
                // in Mondrian's words
                problem(DescriptionRules.M033, hierarchyPath, "Hierarchy '" + hierarchyUniqueName(dimension, hierarchy)
                        + "' must have at least one level.");
            }
            // a level name twice in one hierarchy, in Mondrian's words
            Set<String> levelNames = new HashSet<>();
            Set<String> reportedLevels = new HashSet<>();
            for (LevelDef level : hierarchy.levels()) {
                String key = level.name() == null ? null : level.name().toLowerCase(Locale.ROOT);
                if (key != null && !levelNames.add(key) && reportedLevels.add(key)) {
                    problem(DescriptionRules.M029, hierarchyPath,
                            "Level names within hierarchy '" + hierarchyUniqueName(dimension, hierarchy)
                            + "' are not unique; there is more than one level with name '" + level.name() + "'.");
                }
            }
            for (LevelDef level : hierarchy.levels()) {
                Place levelPath = hierarchyPath.then("level", level.name());
                name(levelPath, level.name(), NameRules.Kind.LEVEL);
                if (level.kind() != LevelKind.REGULAR && dimension.kind() != DimensionKind.TIME) {
                    problem(DescriptionRules.M034, levelPath,
                            "is of kind " + level.kind() + ", but its dimension is not a time dimension");
                }
                unique(levelPath, "member property", level.properties(), p -> p.name());
                level.properties().forEach(p -> profiled(levelPath.then("member property", p.name()), p.name(),
                        NameRules.Kind.MEMBER_PROPERTY));
            }
        }
    }

    /**
     * A perspective names its cube and, of that cube, only what is there: dimension usages, their hierarchies, measure
     * groups (for a cube that draws from others, the groups of its base cubes it takes measures from, as the runtime
     * folds them), their stored measures, calculated members, sets (the cube's and the catalog's), KPIs and actions.
     * Its name is a cube name to a client, so no cube and no other perspective has it; its default measure is one it
     * shows. A default member is given only for a hierarchy it shows.
     */
    private void perspective(Place parent, PerspectiveDef perspective, CatalogDef catalog) {
        Place path = parent.then("perspective", perspective.name());
        name(path, perspective.name(), NameRules.Kind.OTHER);
        if (perspective.name() != null
                && catalog.cubes().stream().anyMatch(c -> perspective.name().equalsIgnoreCase(c.name()))) {
            problem(DescriptionRules.M030, path,
                    "has the name of a cube of the catalog; a client queries both by name");
        }
        CubeDef cube = catalog.cube(perspective.cube()).orElse(null);
        if (cube == null) {
            problem(DescriptionRules.M069, path,
                    "shows cube " + perspective.cube() + ", which is not a cube of the catalog");
            return;
        }
        Map<String, DimensionUsageDef> usages = new HashMap<>();
        cube.dimensions().forEach(u -> usages.put(u.name(), u));
        Set<String> shownHierarchies = new HashSet<>();
        for (PerspectiveDimensionDef shown : perspective.dimensions()) {
            Place at = path.then("dimension", shown.usage());
            DimensionUsageDef usage = usages.get(shown.usage());
            if (usage == null) {
                problem(DescriptionRules.M070, at, "is not a dimension of cube " + cube.name());
                continue;
            }
            List<String> hierarchies = usage.dimension().hierarchies().stream().map(HierarchyDef::name).toList();
            for (String hierarchy : shown.hierarchies()) {
                if (!hierarchies.contains(hierarchy)) {
                    problem(DescriptionRules.M071, at,
                            "shows hierarchy " + hierarchy + ", which dimension " + shown.usage() + " does not have");
                }
            }
            List<String> visible = shown.hierarchies().isEmpty() ? hierarchies : shown.hierarchies();
            for (Map.Entry<String, String> defaultMember : shown.defaultMembers().entrySet()) {
                if (!visible.contains(defaultMember.getKey())) {
                    problem(DescriptionRules.M072, at, "gives a default member to hierarchy " + defaultMember.getKey()
                            + ", which the perspective does not show");
                }
                text(DescriptionRules.M015, at.then("hierarchy", defaultMember.getKey()), "default member",
                        defaultMember.getValue());
            }
            visible.forEach(shownHierarchies::add);
        }

        Map<String, List<String>> groups = measureGroups(cube);
        Set<String> shownMeasures = new HashSet<>();
        for (PerspectiveMeasureGroupDef shown : perspective.measureGroups()) {
            Place at = path.then("measure group", shown.group());
            List<String> measures = groups.get(shown.group());
            if (measures == null) {
                problem(DescriptionRules.M073, at, "is not a measure group of cube " + cube.name());
                continue;
            }
            for (String measure : shown.measures()) {
                if (!measures.contains(measure)) {
                    problem(DescriptionRules.M074, at,
                            "shows measure " + measure + ", which is not a measure of the group");
                }
            }
            shownMeasures.addAll(shown.measures().isEmpty() ? measures : shown.measures());
        }
        if (perspective.measureGroups().isEmpty()) {
            groups.values().forEach(shownMeasures::addAll);
        }

        List<String> calculated = cube.calculatedMembers().stream().map(CalculatedMemberDef::name).toList();
        names(path, "calculated member", perspective.calculatedMembers(), calculated, cube);
        List<String> sets = new ArrayList<>(cube.namedSets().stream().map(NamedSetDef::name).toList());
        catalog.namedSets().forEach(s -> sets.add(s.name()));
        names(path, "named set", perspective.namedSets(), sets, cube);
        names(path, "KPI", perspective.kpis(), cube.kpis().stream().map(KpiDef::name).toList(), cube);
        List<String> actions = cube instanceof PhysicalCubeDef physical
                ? physical.actions().stream().map(ActionDef::name).toList()
                : List.of();
        names(path, "action", perspective.actions(), actions, cube);

        if (perspective.defaultMeasure() != null) {
            String measure = perspective.defaultMeasure();
            boolean shownCalculated = cube.calculatedMembers().stream()
                    .anyMatch(m -> isMeasures(m.hierarchy()) && m.name().equals(measure)
                            && (perspective.calculatedMembers().isEmpty()
                                    || perspective.calculatedMembers().contains(measure)));
            if (!shownMeasures.contains(measure) && !shownCalculated) {
                problem(DescriptionRules.M076, path,
                        "defaults to measure " + measure + ", which the perspective does not show");
            }
        }
    }

    /** Each name a perspective shows of one kind is a name of that kind in its cube. */
    private void names(Place path, String what, List<String> shown, List<String> known, CubeDef cube) {
        for (String name : shown) {
            if (!known.contains(name)) {
                problem(DescriptionRules.M075, path,
                        "shows " + what + " " + name + ", which is not a " + what + " of cube " + cube.name());
            }
        }
    }

    /**
     * The measure groups of a cube with their stored measures, by name. A cube that draws from others has one
     * group per group of a base cube it takes measures from, named like that group, as the runtime folds
     * them.
     */
    private static Map<String, List<String>> measureGroups(CubeDef cube) {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        if (cube instanceof PhysicalCubeDef physical) {
            physical.measureGroups().forEach(
                    g -> groups.put(g.name(), g.measures().stream().map(MeasureDef::name).toList()));
        } else if (cube instanceof VirtualCubeDef virtual) {
            for (MeasureUsageDef usage : virtual.measures()) {
                usage.cube().measureGroups().stream().filter(g -> g.measures().contains(usage.measure())).findFirst()
                        .ifPresent(g -> groups.computeIfAbsent(g.name(), k -> new ArrayList<>()).add(usage.name()));
            }
        }
        return groups;
    }

    /** [Dimension].[Hierarchy], as a message about the hierarchy names it. */
    private static String hierarchyUniqueName(DimensionDef dimension, HierarchyDef hierarchy) {
        return "[" + dimension.name() + "].[" + hierarchy.name() + "]";
    }

    /**
     * The script's commands: a scope and a freeze name sets, an assignment a formula; an assignment to {@code This}
     * stands in a scope, which chooses its cells.
     */
    private void script(Place path, List<ScriptCommandDef> commands,
            boolean inScope) {
        for (var command : commands) {
            switch (command) {
            case ScriptCommandDef.Scope scope -> {
                if (scope.sets().isEmpty() || scope.sets().stream().anyMatch(s -> s == null || s.isBlank())) {
                    problem(DescriptionRules.M064, path, "a scope names no set, or an empty one");
                }
                script(path, scope.body(), true);
            }
            case ScriptCommandDef.Assignment assignment -> {
                if (assignment.formula() == null || assignment.formula().isBlank()) {
                    problem(DescriptionRules.M065, path, "an assignment has no formula");
                }
                if (assignment.toThis() && !inScope) {
                    problem(DescriptionRules.M066, path, "an assignment to This stands in no scope");
                }
            }
            case ScriptCommandDef.Freeze freeze -> {
                if (freeze.sets().isEmpty() && !inScope) {
                    problem(DescriptionRules.M067, path, "a freeze names no set and stands in no scope");
                }
            }
            case ScriptCommandDef.If condition -> {
                if (condition.condition() == null || condition.condition().isBlank()) {
                    problem(DescriptionRules.M068, path, "a condition is empty");
                }
                script(path, condition.then(), inScope);
            }
            }
        }
    }

    private void cube(Place parent, CubeDef cube, CatalogDef catalog, Set<DimensionDef> seen) {
        Place path = parent.then("cube", cube.name());
        name(path, cube.name(), NameRules.Kind.OTHER);
        script(path.then("script", cube.name()), cube.script(), false);
        unique(path, "dimension", cube.dimensions(), DimensionUsageDef::name);
        for (DimensionUsageDef usage : cube.dimensions()) {
            Place usagePath = path.then("dimension", usage.name());
            name(usagePath, usage.name(), NameRules.Kind.DIMENSION);
            usageHierarchies(path, usage);
            // the name under which the cube uses the dimension is the one a query writes
            if (MEASURES.equalsIgnoreCase(usage.name())) {
                problem(DescriptionRules.M035, usagePath, "the name Measures is taken by the measures every cube has");
            }
            if (usage.dimension() == null) {
                problem(DescriptionRules.M036, usagePath, "names no dimension");
            } else {
                dimension(path, usage.dimension(), seen);
            }
        }
        List<String> measureNames = new ArrayList<>(cube.measureNames());
        for (CalculatedMemberDef member : cube.calculatedMembers()) {
            Place memberPath = path.then("calculated member", member.name());
            mdxName(memberPath, member.name());
            // in Mondrian's words
            if (member.formula() == null || member.formula().isBlank()) {
                problem(DescriptionRules.M012, memberPath,
                        "The calculated member '" + member.name() + "' in cube '" + cube.name()
                        + "' has no formula");
            }
            text(DescriptionRules.M013, memberPath, "hierarchy", member.hierarchy());
            if (isMeasures(member.hierarchy()) && member.parent() == null) {
                measureNames.add(member.name());
            }
        }
        duplicates(path, "measure", measureNames);
        // a cube needs a stored measure; a catalog may declare no cube and describe a database only
        if (cube.measureNames().isEmpty()) {
            problem(DescriptionRules.M039, path, "has no measure");
        }
        if (cube.defaultMeasure() != null
                && measureNames.stream().noneMatch(m -> cube.defaultMeasure().equalsIgnoreCase(m))) {
            problem(DescriptionRules.O4, path,
                    "default measure " + cube.defaultMeasure() + " is not a measure of the cube");
        }
        if (cube instanceof PhysicalCubeDef physical) {
            for (MeasureGroupDef group : physical.measureGroups()) {
                for (MeasureGroupDimensionDef varies : group.dimensions()) {
                    Place groupPath = path.then("measure group", group.name());
                    DimensionUsageDef used = cube.dimensions().stream()
                            .filter(u -> u.name().equals(varies.usage())).findFirst().orElse(null);
                    if (used == null) {
                        problem(DescriptionRules.O5, groupPath,
                                "varies by " + varies.usage() + ", which the cube does not use");
                    } else if (varies.granularity() != null && !hasLevel(used, varies.granularity())) {
                        problem(DescriptionRules.O3, groupPath,
                                "reaches " + varies.granularity() + " in " + varies.usage()
                                + ", which is no level of it");
                    }
                    if (varies.isManyToMany()) {
                        bridge(groupPath, physical, group, varies);
                    }
                }
                List<String> distinct = group.measures().stream()
                        .filter(m -> m.aggregator() == AggregatorDef.Standard.DISTINCT_COUNT)
                        .map(MeasureDef::name).toList();
                if (distinct.size() > 1) {
                    problem(DescriptionRules.M041, path.then("measure group", group.name()),
                            "counts distinct values more than once ("
                            + String.join(", ", distinct) + "); measures that count distinct values each need"
                            + " a group of their own");
                }
                for (MeasureDef measure : group.measures()) {
                    Place measurePath = path.then("measure group", group.name()).then("measure", measure.name());
                    if (measure.aggregator() instanceof AggregatorDef.OverTime overTime && cube.dimensions().stream()
                            .noneMatch(u -> u.dimension() != null && u.dimension().kind() == DimensionKind.TIME
                                    && group.varies(u.name()))) {
                        problem(DescriptionRules.M042, measurePath,
                                "aggregates " + overTime.name().toLowerCase(Locale.ROOT)
                                + " over time, but its group varies by no time dimension");
                    }
                    measure.expression().ifPresent(expression -> expression(measurePath, physical, group, expression));
                }
                for (MeasureGroupDimensionDef varies : group.dimensions()) {
                    if (!varies.directSlice().isEmpty() && !varies.isManyToMany()) {
                        problem(DescriptionRules.M043, path.then("measure group", group.name()),
                                "reads " + varies.usage() + " directly at a slice, but reaches it by no bridge group");
                    }
                }
            }
        }
        if (cube instanceof PhysicalCubeDef physical) {
            relational(path, physical);
            // a calculated measure or a KPI is shown with a group of the cube (Analysis Services' associated measure
            // group)
            Set<String> groups = new HashSet<>();
            physical.measureGroups().forEach(group -> groups.add(group.name()));
            for (CalculatedMemberDef member : cube.calculatedMembers()) {
                if (member.measureGroup() != null && !groups.contains(member.measureGroup())) {
                    problem(DescriptionRules.O9, path.then("calculated member", member.name()),
                            "is shown with measure group " + member.measureGroup() + ", which the cube does not have");
                }
            }
            for (KpiDef kpi : cube.kpis()) {
                if (kpi.measureGroup() != null && !groups.contains(kpi.measureGroup())) {
                    problem(DescriptionRules.M044, path.then("KPI", kpi.name()),
                            "is shown with measure group " + kpi.measureGroup() + ", which the cube does not have");
                }
            }
        }
        unique(path, "named set", cube.namedSets(), NamedSetDef::name);
        for (NamedSetDef set : cube.namedSets()) {
            mdxName(path.then("named set", set.name()), set.name());
            text(DescriptionRules.M010, path.then("named set", set.name()), "formula", set.formula());
            measureNames.stream().filter(measure -> measure.equalsIgnoreCase(set.name())).findFirst()
                    .ifPresent(measure -> problem(DescriptionRules.M115, path.then("named set", set.name()),
                            "is named like the measure " + measure + "; an unqualified name could mean either"));
        }
        unique(path, "KPI", cube.kpis(), KpiDef::name);
        for (KpiDef kpi : cube.kpis()) {
            Place kpiPath = path.then("KPI", kpi.name());
            name(kpiPath, kpi.name(), NameRules.Kind.OTHER);
            text(DescriptionRules.M014, kpiPath, "value", kpi.value());
            if (kpi.parentKpi() != null && cube.kpis().stream().noneMatch(k -> k.name().equals(kpi.parentKpi()))) {
                problem(DescriptionRules.M045, kpiPath, "parent KPI " + kpi.parentKpi() + " is not a KPI of the cube");
            }
        }
        kpiRings(path, cube.kpis());
        switch (cube) {
        case PhysicalCubeDef physical -> physical(path, physical);
        case VirtualCubeDef virtual -> virtual(path, virtual, catalog);
        }
    }

    private void physical(Place path, PhysicalCubeDef cube) {
        unique(path, "measure group", cube.measureGroups(), MeasureGroupDef::name);
        cube.measureGroups().forEach(g -> profiled(path.then("measure group", g.name()), g.name(),
                NameRules.Kind.OTHER));
        cube.measures().forEach(m -> {
            name(path.then("measure", m.name()), m.name(), NameRules.Kind.OTHER);
            if (m.aggregator() == null) {
                problem(DescriptionRules.M047, path.then("measure", m.name()), "has no aggregator");
            }
        });
        // one default where a cell is offered drill-throughs: on the cells of a group, or on every cell -- a cube may
        // have a default per measure group
        Map<String, Long> defaults = new LinkedHashMap<>();
        cube.actions().stream()
                .filter(a -> a instanceof ActionDef.DrillThrough d
                        && d.isDefault())
                .map(a -> Objects.toString(
                        ((ActionDef.DrillThrough) a).measureGroup(), ""))
                .forEach(group -> defaults.merge(group, 1L, Long::sum));
        defaults.forEach((group, count) -> {
            if (count > 1) {
                problem(DescriptionRules.M048, path, "has " + count + " default drill-through actions"
                        + (group.isEmpty() ? "" : " on the cells of measure group " + group)
                        + "; at most one is the default");
            }
        });
        unique(path, "action", cube.actions(), a -> a.name());
        for (ActionDef action : cube.actions()) {
            Place at = path.then("action", action.name());
            name(at, action.name(), NameRules.Kind.OTHER);
            if (action instanceof ActionDef.DrillThrough drill) {
                drillThroughReturns(at, drill, cube);
                drillThroughTarget(at, drill, cube);
                actionCaption(at, drill.captionIsMdx(), drill.info());
            } else if (action instanceof ActionDef.Standard standard) {
                actionTarget(at, standard.target());
                if (standard.type() == null) {
                    problem(DescriptionRules.M056, at, "says not what its content is");
                }
                if (standard.expression() == null || standard.expression().isBlank()) {
                    problem(DescriptionRules.M057, at, "has no expression for its content");
                }
                actionCaption(at, standard.captionIsMdx(), standard.info());
            } else if (action instanceof ActionDef.Report report) {
                actionTarget(at, report.target());
                if (report.server() == null || report.server().isBlank()) {
                    problem(DescriptionRules.M058, at, "names no report server");
                }
                if (report.path() == null || report.path().isBlank()) {
                    problem(DescriptionRules.M059, at, "names no report path");
                }
                for (ActionDef.Parameter parameter : report.parameters()) {
                    if (parameter.name() == null || parameter.name().isBlank() || parameter.value() == null) {
                        problem(DescriptionRules.M060, at, "has a report parameter without a name or a value");
                    }
                }
                actionCaption(at, report.captionIsMdx(), report.info());
            }
        }
    }

    /** An action is offered on something it names, each name a name; only the cube needs none. */
    private void actionTarget(Place at, ActionDef.Target target) {
        if (target == null || target.type() == null) {
            problem(DescriptionRules.M061, at, "is offered on nothing");
        } else if (target.type() != ActionDef.TargetType.CUBE
                && (target.targets().isEmpty() || target.targets().stream().anyMatch(t -> t == null || t.isBlank()))) {
            problem(DescriptionRules.M062, at, "is offered on a " + target.type() + " it does not name");
        }
    }

    /**
     * A drill-through offered on the cells of a measure group names a group of the cube, returns no measure of
     * another group -- its rows are the group's facts -- and bounds its rows by a positive number.
     */
    private void drillThroughTarget(Place at, ActionDef.DrillThrough drill,
            PhysicalCubeDef cube) {
        if (drill.maximumRows() != null && drill.maximumRows() <= 0) {
            problem(DescriptionRules.M053, at, "returns at most " + drill.maximumRows() + " rows; a bound is a positive number");
        }
        String group = drill.measureGroup();
        if (group == null) {
            return;
        }
        Optional<MeasureGroupDef> named = cube.measureGroups()
                .stream().filter(g -> group.equals(g.name())).findFirst();
        if (named.isEmpty()) {
            problem(DescriptionRules.M054, at, "is offered on the cells of measure group " + group + ", which the cube does not have");
            return;
        }
        if (drill.returns() == null) {
            return;
        }
        for (String mdx : drill.returns()) {
            List<String> segments = mdx == null ? List.of() : segments(mdx);
            if (segments.size() == 2 && "Measures".equalsIgnoreCase(segments.get(0))
                    && cube.measures().stream().anyMatch(m -> segments.get(1).equalsIgnoreCase(m.name()))
                    && named.get().measures().stream().noneMatch(m -> segments.get(1).equalsIgnoreCase(m.name()))) {
                problem(DescriptionRules.M055, at, "returns " + mdx + " of another measure group than " + group
                        + ", on whose cells it is offered");
            }
        }
    }

    private void actionCaption(Place at, boolean captionIsMdx,
            ElementInfo info) {
        // a caption without text is none
        if (captionIsMdx && (info == null || info.caption() == null || info.caption().text() == null
                || info.caption().text().isBlank())) {
            problem(DescriptionRules.M063, at, "computes its caption with MDX but has none");
        }
    }

    /**
     * What a drill-through returns is checked here, every problem at once and with its path, rather than
     * when the cube is bound: a stored measure, a level or a level property of the cube.
     */
    private void drillThroughReturns(Place at,
            ActionDef.DrillThrough drill, PhysicalCubeDef cube) {
        if (drill.returns() == null) {
            problem(DescriptionRules.M049, at, "has no list of what it returns");
            return;
        }
        for (String mdx : drill.returns()) {
            if (mdx == null) {
                problem(DescriptionRules.M050, at, "returns a null entry");
                continue;
            }
            List<String> segments = segments(mdx);
            if (segments.size() == 2 && "Measures".equalsIgnoreCase(segments.get(0))) {
                String measure = segments.get(1);
                if (cube.measures().stream().anyMatch(m -> measure.equalsIgnoreCase(m.name()))) {
                    continue;
                }
                if (cube.calculatedMembers().stream().anyMatch(c -> measure.equalsIgnoreCase(c.name()))) {
                    problem(DescriptionRules.M051, at,
                            "returns the calculated measure " + mdx + "; a drill-through returns stored measures only");
                    continue;
                }
            } else if (segments.size() == 3 || segments.size() == 4) {
                if (levelOrProperty(cube, segments)) {
                    continue;
                }
            }
            problem(DescriptionRules.M052, at,
                    "returns " + mdx + ", which is no level, level property or stored measure of this cube");
        }
    }

    /** [Dimension].[Hierarchy].[Level] or [Dimension].[Hierarchy].[Level].[Property], names without case. */
    private static boolean levelOrProperty(PhysicalCubeDef cube, List<String> segments) {
        for (DimensionUsageDef usage : cube.dimensions()) {
            if (!segments.get(0).equalsIgnoreCase(usage.name()) || usage.dimension() == null) {
                continue;
            }
            for (var hierarchy : usage.dimension().hierarchies()) {
                String hierarchyName = hierarchy.name() == null ? usage.name() : hierarchy.name();
                if (!segments.get(1).equalsIgnoreCase(hierarchyName)) {
                    continue;
                }
                for (var level : hierarchy.levels()) {
                    if (!segments.get(2).equalsIgnoreCase(level.name())) {
                        continue;
                    }
                    if (segments.size() == 3) {
                        return true;
                    }
                    return level.properties().stream().anyMatch(p -> segments.get(3).equalsIgnoreCase(p.name()));
                }
            }
        }
        return false;
    }

    /** The names of an identifier like [A].[B].[C], a doubled ] read as one. */
    private static List<String> segments(String mdx) {
        List<String> names = new ArrayList<>();
        int i = 0;
        while (i < mdx.length()) {
            if (mdx.charAt(i) != '[') {
                i++;
                continue;
            }
            StringBuilder name = new StringBuilder();
            i++;
            while (i < mdx.length()) {
                char ch = mdx.charAt(i);
                if (ch == ']' && i + 1 < mdx.length() && mdx.charAt(i + 1) == ']') {
                    name.append(']');
                    i += 2;
                } else if (ch == ']') {
                    i++;
                    break;
                } else {
                    name.append(ch);
                    i++;
                }
            }
            names.add(name.toString());
        }
        return names;
    }

    /** KPIs whose parents lead back to one of themselves; a client can draw none of them. */
    private void kpiRings(Place path, List<KpiDef> kpis) {
        Map<String, KpiDef> byName = new LinkedHashMap<>();
        kpis.forEach(kpi -> byName.putIfAbsent(kpi.name(), kpi));
        Set<Set<String>> reported = new HashSet<>();
        for (KpiDef start : kpis) {
            List<String> walked = new ArrayList<>();
            KpiDef current = start;
            while (current != null && !walked.contains(current.name())) {
                walked.add(current.name());
                current = current.parentKpi() == null ? null : byName.get(current.parentKpi());
            }
            if (current == null) {
                continue;
            }
            List<String> ring = walked.subList(walked.indexOf(current.name()), walked.size());
            if (reported.add(new HashSet<>(ring))) {
                problem(DescriptionRules.M046, path,
                        "the KPIs " + String.join(", ", ring) + " name each other as parent in a ring");
            }
        }
    }

    private void virtual(Place path, VirtualCubeDef cube, CatalogDef catalog) {
        if (cube.cubes().isEmpty()) {
            problem(DescriptionRules.O10, path, "a virtual cube draws from at least one cube");
        }
        for (CubeUsageDef usage : cube.cubes()) {
            if (!catalog.cubes().contains(usage.cube())) {
                problem(DescriptionRules.M077, path,
                        "draws from cube " + usage.cube().name() + ", which is not a cube of the catalog");
            }
        }
        for (MeasureUsageDef usage : cube.measures()) {
            Place usagePath = path.then("measure", usage.name());
            if (cube.cubes().stream().noneMatch(c -> c.cube() == usage.cube())) {
                problem(DescriptionRules.M078, usagePath,
                        "comes from cube " + usage.cube().name() + ", which the virtual cube does not draw from");
            } else if (!usage.cube().measures().contains(usage.measure())) {
                problem(DescriptionRules.O10, usagePath, "is not a measure of cube " + usage.cube().name());
            }
        }
        for (DimensionUsageDef usage : cube.dimensions()) {
            boolean shared = usage.dimension() != null && cube.cubes().stream().anyMatch(
                    c -> c.cube().dimensions().stream().anyMatch(d -> d.dimension() == usage.dimension()));
            if (!shared) {
                problem(DescriptionRules.M079, path.then("dimension", usage.name()),
                        "is a dimension of none of the cubes drawn from");
            }
        }
    }

    private static boolean isMeasures(String hierarchy) {
        return hierarchy != null && hierarchy.replace("[", "").replace("]", "").trim().equalsIgnoreCase(MEASURES);
    }

    /** The name of a function of the catalog, as {@link NameRules} has it for every object. */
    private void name(Place path, String name) {
        NameRules.Breach wrong = NameRules.objectNameBreach(name);
        if (wrong != null) {
            problem(wrong.rule(), path, wrong.message());
        }
    }

    /**
     * The name of an object of the catalog -- a cube, a dimension, a level, a measure, a role -- as {@link NameRules}
     * has it for every catalog and for the server the catalog is meant for. A closing bracket is no error: MDX
     * addresses it by doubling that bracket.
     */
    private void name(Place path, String name, NameRules.Kind kind) {
        NameRules.Breach wrong = NameRules.objectNameBreach(name);
        if (wrong != null) {
            problem(wrong.rule(), path, wrong.message());
        } else {
            profiled(path, name, kind);
        }
    }

    /** What the server the catalog is meant for refuses in a name, else what is worth knowing about it. */
    private void profiled(Place path, String name, NameRules.Kind kind) {
        NameRules.Breach refused = NameRules.underProfileBreach(kind, name, compatibility);
        if (refused != null) {
            problem(refused.rule(), path, refused.message());
            return;
        }
        String remark = NameRules.remark(name);
        if (remark != null) {
            problem(DescriptionRules.M009, path, remark);
        }
    }

    /** The name of a calculated member or a named set, an object of the MDX script, as {@link NameRules} has it. */
    private void mdxName(Place path, String name) {
        NameRules.Breach wrong = NameRules.mdxNameBreach(name);
        if (wrong != null) {
            problem(wrong.rule(), path, wrong.message());
        }
    }

    private void text(Rule rule, Place path, String what, String mdx) {
        if (mdx == null || mdx.isBlank()) {
            problem(rule, path, "has no " + what);
        }
    }

    private <T> void unique(Place path, String what, List<T> elements, Function<T, String> name) {
        duplicates(path, what, elements.stream().map(name).toList());
    }

    /** One clash is one problem, however many elements of that name follow the first. */
    private void duplicates(Place path, String what, List<String> names) {
        Set<String> seen = new HashSet<>();
        Set<String> reported = new HashSet<>();
        for (String name : names) {
            String key = name == null ? null : name.toLowerCase(Locale.ROOT);
            if (key != null && !seen.add(key) && reported.add(key)) {
                // a parameter in Mondrian's words, the rest in ours
                problem(Objects.requireNonNull(TWICE.get(what), what), path,
                        "parameter".equals(what) ? "Duplicate parameter '" + name + "' in schema"
                        : "has more than one " + what + " named " + name);
            }
        }
    }

    /**
     * The relational half of a cube: every column it names lies in a table of the source that reads it -- the cube's
     * facts for measures and foreign keys, a hierarchy's rows (or the facts, where the hierarchy names none) for its
     * levels, properties and parent column. A source of SQL text is not checked; its columns are what the SQL says.
     * A cube without any binding reads no tables and is not checked.
     */
    /**
     * What a usage says about the hierarchies of its dimension names hierarchies the dimension has, and leaves at least
     * one of them in the cube.
     */
    private void usageHierarchies(Place path, DimensionUsageDef usage) {
        if (usage.dimension() == null || usage.hierarchies().isEmpty()) {
            return;
        }
        Set<String> names = new HashSet<>();
        usage.dimension().hierarchies().forEach(hierarchy -> names.add(hierarchy.name()));
        for (String named : usage.hierarchies().keySet()) {
            if (!names.contains(named)) {
                problem(DescriptionRules.O11, path.then("dimension", usage.name()), "says how to show hierarchy "
                        + named + ", which dimension " + usage.dimension().name() + " does not have");
            }
            usage.hierarchy(named).filter(h -> !h.enabled() && h.defaultMember() != null)
                    .ifPresent(h -> problem(DescriptionRules.M037, path.then("dimension", usage.name()),
                            "stands at a member of hierarchy " + named + ", which it leaves out of the cube"));
        }
        if (usage.dimension().hierarchies().stream()
                .allMatch(hierarchy -> usage.hierarchy(hierarchy.name()).filter(h -> !h.enabled()).isPresent())) {
            problem(DescriptionRules.M038, path.then("dimension", usage.name()),
                    "leaves every hierarchy of its dimension out of the cube");
        }
    }

    private void relational(Place path, PhysicalCubeDef cube) {
        Set<TableDef> facts = cube.facts().map(f -> tablesOf(f.source())).orElse(null);
        boolean factsNamed = cube.facts().isPresent();
        for (DimensionUsageDef usage : cube.dimensions()) {
            Place usagePath = path.then("dimension", usage.name());
            if (usage.join() != null) {
                // a cube without facts of its own is read through groups with fact tables of their own:
                // only a group that reads the cube's facts needs the cube to name a table
                if (!factsNamed && cube.measureGroups().stream()
                        .anyMatch(group -> group.facts() == null && group.varies(usage.name()))) {
                    problem(DescriptionRules.M080, usagePath,
                            "joins by a foreign key, but the cube names no fact table");
                }
                usage.join().foreignKeyColumn().ifPresent(key -> inTables(usagePath, "foreign key", key, facts));
            }
            if (usage.dimension() == null) {
                continue;
            }
            for (HierarchyDef hierarchy : usage.dimension().hierarchies()) {
                Place hierarchyPath = usagePath.then("hierarchy", hierarchy.name());
                var own = hierarchy.rows().flatMap(HierarchyRows::ownSource);
                // not own.map(tablesOf): SQL text has no known tables (null), which must not fall back to the facts
                Set<TableDef> rows = own.isPresent() ? tablesOf(own.get()) : facts;
                boolean rowsNamed = own.isPresent() || factsNamed;
                if (hierarchy instanceof ParentChildHierarchyDef parentChild) {
                    parentChild.columns().ifPresent(c -> inTables(hierarchyPath, "parent column", c.parent(), rows));
                }
                for (LevelDef level : hierarchy.levels()) {
                    Place levelPath = hierarchyPath.then("level", level.name());
                    if (level.columns().isPresent() && !rowsNamed) {
                        problem(DescriptionRules.M081, levelPath,
                                "reads columns, but neither its hierarchy nor the cube names a table");
                        continue;
                    }
                    level.columns().ifPresent(columns -> {
                        columns.keys().forEach(key -> inTables(levelPath, "key column", key, rows));
                        if (columns.keyedBySeveral() && columns.name() == null) {
                            // Analysis Services: an attribute with KeyColumns of more than one column needs a NameColumn
                            problem(DescriptionRules.M082, levelPath,
                                    "is keyed by several columns, but names no name column");
                        }
                        columns.nameColumn().ifPresent(c -> inTables(levelPath, "name column", c, rows));
                        columns.captionColumn().ifPresent(c -> inTables(levelPath, "caption column", c, rows));
                        columns.valueColumn().ifPresent(c -> inTables(levelPath, "value column", c, rows));
                    });
                    for (var property : level.properties()) {
                        if (property.column() != null) {
                            inTables(levelPath.then("member property", property.name()), "column", property.column(),
                                    rows);
                        }
                    }
                }
            }
        }
        for (MeasureGroupDef group : cube.measureGroups()) {
            Set<TableDef> source = group.facts() == null ? facts
                    : tablesOf(group.facts().source());
            for (MeasureDef measure : group.measures()) {
                measure.column().ifPresent(c -> inTables(path.then("measure", measure.name()), "column", c, source));
            }
            if (group.facts() == null) {
                continue;
            }
            // a dimension whose rows are the fact table of another group (a degenerate dimension of that group)
            // is not one this group can vary by, unless the group names foreign keys of its own into those rows
            // (Analysis Services: a regular relationship to a fact dimension, as a bridge group has to its order lines)
            for (DimensionUsageDef usage : cube.dimensions()) {
                if (!group.varies(usage.name()) || usage.join() != null || usage.dimension() == null
                        || group.joinOf(usage.name()).isPresent()) {
                    continue;
                }
                for (HierarchyDef hierarchy : usage.dimension().hierarchies()) {
                    var own = hierarchy.rows().flatMap(HierarchyRows::ownSource)
                            .orElse(null);
                    if (own == null || own.equals(group.facts().source())) {
                        continue;
                    }
                    cube.measureGroups().stream()
                            .filter(other -> other != group && other.facts() != null
                                    && other.facts().source().equals(own))
                            .findFirst()
                            .ifPresent(owner -> problem(DescriptionRules.M084,
                                    path.then("measure group", group.name()).then("dimension",
                                    usage.name()), "varies by a dimension that lies in the fact table of measure group "
                                    + owner.name() + ", not in its own"));
                }
            }
            // a group over a fact table of its own reaches each dimension it varies by from that table: by a foreign
            // key of its own, or by the cube usage's where that column lies in the group's table as well, as Analysis
            // Services binds the attributes of a measure group dimension
            Place groupPath = path.then("measure group", group.name());
            for (DimensionUsageDef usage : cube.dimensions()) {
                if (!group.varies(usage.name())) {
                    continue;
                }
                UsageJoin join = group.joinOf(usage.name())
                        .orElse(usage.join());
                if (join != null) {
                    join.foreignKeyColumn().ifPresent(
                            key -> inTables(groupPath.then("dimension", usage.name()), "foreign key", key, source));
                    join.reference().ifPresent(through -> checkReference(groupPath.then("dimension", usage.name()),
                            cube, group, through));
                }
            }
        }
        cube.facts().ifPresent(f -> {
            for (var table : f.aggregationTables()) {
                if (table instanceof AggregationTableDef.ByName byName
                        && (byName.columns() == null || byName.columns().factCount() == null)) {
                    problem(DescriptionRules.M085, path.then("aggregation table", String.valueOf(byName.table())),
                            "has no fact count column");
                }
            }
            f.writebackTable().ifPresent(writeback -> {
                Place writebackPath = path.then("writeback table", writeback.name());
                for (var attribute : writeback.attributes()) {
                    if (cube.dimensions().stream().noneMatch(u -> u.name().equalsIgnoreCase(attribute.usage()))) {
                        problem(DescriptionRules.M086, writebackPath,
                                "writes " + attribute.usage() + ", which the cube does not use");
                    }
                }
                for (var measure : writeback.measures()) {
                    if (cube.measureNames().stream().noneMatch(m -> m.equalsIgnoreCase(measure.measure()))) {
                        problem(DescriptionRules.M087, writebackPath,
                                "writes " + measure.measure() + ", which is no measure of the cube");
                    }
                }
            });
        });
    }

    /** The tables a source reads; {@code null} for SQL text, whose tables are not known. */
    private static Set<TableDef> tablesOf(RelationalSource source) {
        Set<TableDef> tables = new HashSet<>();
        return collect(source, tables) ? tables : null;
    }

    private static boolean collect(RelationalSource source, Set<TableDef> tables) {
        return switch (source) {
        case RelationalSource.Table t -> tables.add(t.table()) || true;
        case RelationalSource.Inline i -> tables.add(i.table().table()) || true;
        case RelationalSource.Join j -> collect(j.left().source(), tables) && collect(j.right().source(), tables);
        case RelationalSource.SqlSelect s -> false;
        };
    }

    /** A column of a table must lie in one of the tables; an expression or a field without table is not checked. */
    /**
     * A reference dimension: the intermediate is a dimension the group varies by and reaches by a foreign key of its
     * own, and the link column lies in the rows of the intermediate.
     */
    private void checkReference(Place path, PhysicalCubeDef cube, MeasureGroupDef group,
            ReferenceJoin through) {
        DimensionUsageDef intermediate = cube.dimensions().stream().filter(u -> u.name().equals(through.usage()))
                .findFirst().orElse(null);
        if (intermediate == null || !group.varies(intermediate.name())) {
            problem(DescriptionRules.M088, path,
                    "is reached through " + through.usage() + ", which the group does not vary by");
            return;
        }
        var join = group.joinOf(intermediate.name()).orElse(intermediate.join());
        if (join == null || join.foreignKey() == null) {
            problem(DescriptionRules.M089, path,
                    "is reached through " + through.usage() + ", which the group reaches by no foreign key");
            return;
        }
        Set<TableDef> rows = new HashSet<>();
        if (intermediate.dimension() != null) {
            for (HierarchyDef hierarchy : intermediate.dimension().hierarchies()) {
                var own = hierarchy.rows().flatMap(HierarchyRows::ownSource);
                if (own.isPresent()) {
                    var tables = tablesOf(own.get());
                    if (tables == null) {
                        // rows of SQL text have no known tables: the link is what the SQL says
                        return;
                    }
                    rows.addAll(tables);
                }
            }
        }
        inTables(path, "link column", through.link(), rows);
    }

    private void inTables(Place path, String what, ColumnDef column, Set<TableDef> tables) {
        if (tables != null && column instanceof PhysicalColumnDef physical && physical.table() != null
                && !tables.contains(physical.table())) {
            // a level's column outside its hierarchy's tables, in Mondrian's words too
            String mondrian = what.endsWith(" column") && path.passes("level")
                    ? ": Table '" + physical.table().name() + "' not found" : "";
            problem(DescriptionRules.M083, path, what + " " + physical + " lies in none of the tables it is read from ("
                    + tables.stream().map(Object::toString).sorted().toList() + ")" + mondrian);
        }
    }

    private void problem(Rule rule, Place path, String message) {
        findings.add(Findings.of(FindingPolicy.NONE, rule, Layer.DESCRIPTION, path, message));
    }

    /**
     * A many-to-many dimension of a group: the bridge is another group of the cube that varies by the dimension
     * itself, and shares a dimension with this group -- the one whose members the bridge ties to the dimension's.
     */
    private void bridge(Place groupPath, PhysicalCubeDef cube, MeasureGroupDef group,
            MeasureGroupDimensionDef varies) {
        String bridgeName = varies.throughGroup();
        if (varies.join() != null || varies.granularity() != null) {
            problem(DescriptionRules.M090, groupPath, "reaches " + varies.usage() + " through group " + bridgeName
                    + " and by a join or granularity of its own; it is one or the other");
        }
        MeasureGroupDef bridge = cube.measureGroups().stream().filter(g -> g.name().equals(bridgeName)).findFirst()
                .orElse(null);
        if (bridge == null) {
            problem(DescriptionRules.M091, groupPath, "reaches " + varies.usage() + " through group " + bridgeName
                    + ", which the cube does not have");
            return;
        }
        if (bridge == group) {
            problem(DescriptionRules.M092, groupPath, "reaches " + varies.usage() + " through itself");
            return;
        }
        boolean bridgeVaries = bridge.dimensions().stream()
                .anyMatch(d -> d.usage().equals(varies.usage()) && !d.isManyToMany());
        if (!bridgeVaries) {
            problem(DescriptionRules.M093, groupPath, "reaches " + varies.usage() + " through group " + bridgeName
                    + ", which does not vary by it");
        }
        boolean shared = group.dimensions().stream().filter(d -> !d.isManyToMany())
                .anyMatch(d -> bridge.dimensions().stream()
                        .anyMatch(b -> !b.isManyToMany() && b.usage().equals(d.usage())
                                && !b.usage().equals(varies.usage())));
        if (!shared) {
            problem(DescriptionRules.M094, groupPath, "reaches " + varies.usage() + " through group " + bridgeName
                    + ", which shares no dimension with it");
        }
    }

    /**
     * A measure expression: the other measure is a stored measure of the bridge group of a many-to-many dimension of
     * the measure's own group, and the two groups share exactly one dimension besides it -- the one whose leaves the
     * expression runs over.
     */
    private void expression(Place measurePath, PhysicalCubeDef cube, MeasureGroupDef group,
            MeasureExpressionDef expression) {
        if (expression.scale() != null && expression.scale() < 0) {
            problem(DescriptionRules.M095, measurePath, "cuts its expression to " + expression.scale() + " decimals");
        }
        MeasureGroupDef other = cube.measureGroups().stream()
                .filter(g -> g.measures().stream().anyMatch(m -> m.name().equals(expression.measure()))).findFirst()
                .orElse(null);
        if (other == null) {
            problem(DescriptionRules.M096, measurePath,
                    "is worked out by " + expression.measure() + ", which is no stored measure of the cube");
            return;
        }
        MeasureGroupDimensionDef bridged = group.dimensions().stream()
                .filter(d -> other.name().equals(d.throughGroup())).findFirst().orElse(null);
        if (bridged == null) {
            problem(DescriptionRules.M097, measurePath, "is worked out by " + expression.measure() + " of group "
                    + other.name() + ", which bridges no dimension of its own group");
            return;
        }
        long shared = group.dimensions().stream().filter(d -> !d.isManyToMany())
                .filter(d -> other.dimensions().stream().anyMatch(o -> !o.isManyToMany() && o.usage().equals(d.usage())
                        && !o.usage().equals(bridged.usage())))
                .count();
        if (shared != 1) {
            problem(DescriptionRules.M098, measurePath, "is worked out by " + expression.measure() + " of group "
                    + other.name() + ", which shares " + shared + " dimensions with its own group; an expression runs over the leaves"
                    + " of one");
        }
    }

    /** Whether the dimension a cube uses has a level of that name, in any of its hierarchies. */
    private static boolean hasLevel(DimensionUsageDef usage, String level) {
        return usage.dimension() != null && usage.dimension().hierarchies().stream()
                .flatMap(h -> h.levels().stream()).anyMatch(l -> level.equals(l.name()));
    }
}
