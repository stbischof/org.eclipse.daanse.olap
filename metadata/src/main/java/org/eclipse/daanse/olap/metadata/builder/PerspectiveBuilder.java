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
package org.eclipse.daanse.olap.metadata.builder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.eclipse.daanse.olap.metadata.model.PerspectiveDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveDimensionDef;
import org.eclipse.daanse.olap.metadata.model.PerspectiveMeasureGroupDef;

/**
 * A perspective of one cube: what it shows of the cube's dimensions, measure groups, calculated members, sets, KPIs and
 * actions, and the measure it defaults to. What is not named is not shown, as in SSAS; naming no dimension or no
 * measure group shows all of them.
 */
public final class PerspectiveBuilder extends ElementBuilder<PerspectiveBuilder> {

    private String cube;
    private String defaultMeasure;
    private final List<PerspectiveDimensionDef> dimensions = new ArrayList<>();
    private final List<PerspectiveMeasureGroupDef> measureGroups = new ArrayList<>();
    private final List<String> calculatedMembers = new ArrayList<>();
    private final List<String> namedSets = new ArrayList<>();
    private final List<String> kpis = new ArrayList<>();
    private final List<String> actions = new ArrayList<>();

    PerspectiveBuilder(String perspectiveName) {
        super(perspectiveName);
    }

    /** The cube the perspective shows, by name. */
    public PerspectiveBuilder cube(String cubeName) {
        this.cube = cubeName;
        return this;
    }

    /** The measure a query on the perspective defaults to; without it, the cube's. */
    public PerspectiveBuilder defaultMeasure(String measureName) {
        this.defaultMeasure = measureName;
        return this;
    }

    /** A dimension usage with all its hierarchies. */
    public PerspectiveBuilder dimension(String usage) {
        return dimension(usage, d -> {
        });
    }

    /** A dimension usage with the hierarchies the consumer names; naming none shows them all. */
    public PerspectiveBuilder dimension(String usage, Consumer<Dimension> dimension) {
        Dimension builder = new Dimension();
        dimension.accept(builder);
        dimensions.add(new PerspectiveDimensionDef(usage, builder.hierarchies, builder.defaultMembers));
        return this;
    }

    /** A measure group with all its measures. */
    public PerspectiveBuilder measureGroup(String group) {
        measureGroups.add(new PerspectiveMeasureGroupDef(group, List.of()));
        return this;
    }

    /** A measure group with the named measures of it. */
    public PerspectiveBuilder measureGroup(String group, String... measures) {
        measureGroups.add(new PerspectiveMeasureGroupDef(group, List.of(measures)));
        return this;
    }

    public PerspectiveBuilder calculatedMember(String memberName) {
        calculatedMembers.add(memberName);
        return this;
    }

    public PerspectiveBuilder namedSet(String setName) {
        namedSets.add(setName);
        return this;
    }

    public PerspectiveBuilder kpi(String kpiName) {
        kpis.add(kpiName);
        return this;
    }

    public PerspectiveBuilder action(String actionName) {
        actions.add(actionName);
        return this;
    }

    PerspectiveDef build() {
        return new PerspectiveDef(name, cube, info(), defaultMeasure, dimensions, measureGroups, calculatedMembers,
                namedSets, kpis, actions);
    }

    /** What a perspective shows of one dimension usage. */
    public static final class Dimension {

        private final List<String> hierarchies = new ArrayList<>();
        private final Map<String, String> defaultMembers = new LinkedHashMap<>();

        private Dimension() {
        }

        /** A hierarchy of the usage, by name. */
        public Dimension hierarchy(String hierarchyName) {
            hierarchies.add(hierarchyName);
            return this;
        }

        /** The default member of a shown hierarchy within the perspective, as a unique name. */
        public Dimension defaultMember(String hierarchyName, String memberUniqueName) {
            defaultMembers.put(hierarchyName, memberUniqueName);
            return this;
        }
    }
}
