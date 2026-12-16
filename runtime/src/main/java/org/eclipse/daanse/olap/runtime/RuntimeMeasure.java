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

import org.eclipse.daanse.olap.aggregator.SumAggregator;
import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.element.Measure;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.common.StandardProperty;

/**
 * A member of the measures hierarchy, stored or calculated. The engine tells a measure from any
 * other member by this type, not by the dimension it sits in.
 */
public class RuntimeMeasure extends RuntimeMember
        implements org.eclipse.daanse.olap.api.element.VirtualCubeMeasure {

    /**
     * The cube this measure's facts are read from: in a virtual cube the base cube of its usage, else the
     * cube it is declared in; a calculated measure reads no facts and names none. ValidMeasure and the
     * emptiness rules of a virtual cube ask.
     */
    @Override
    public org.eclipse.daanse.olap.api.element.Cube getCube() {
        if (isCalculated()) {
            return null;
        }
        if (binding() instanceof org.eclipse.daanse.olap.metadata.model.MeasureUsageDef usage
                && getDimension().getCube() instanceof RuntimeCube own && own.getCatalog() != null) {
            java.util.Optional<? extends org.eclipse.daanse.olap.api.element.Cube> base = own.getCatalog().lookupCube(usage.cube().name());
            return base.isPresent() ? base.get() : own;
        }
        return getDimension().getCube();
    }

    /**
     * The name of the runtime aggregator, as the relational art answers it ("sum", "count",
     * "distinct-count"): the wire and the checks map these names, not the enum constants of the description.
     */
    @Override
    public String getAggregateFunction() {
        return getPropertyValue(StandardProperty.AGGREGATION_TYPE.getName()) instanceof Aggregator aggregator
                ? aggregator.getName() : null;
    }


    RuntimeMeasure(String name, RuntimeLevel level, RuntimeMember parent, Member.MemberType memberType) {
        super(name, level, parent, memberType);
        if (memberType == Member.MemberType.MEASURE) {
            aggregator(SumAggregator.INSTANCE);
        }
    }

    private Object binding;
    private org.eclipse.daanse.olap.metadata.model.MeasureGroupDef measureGroup;
    private org.eclipse.daanse.olap.cellformatter.FormatStringCellFormatter formatter;

    /** Turns the value of a cell of this measure into text, when a format string is not enough. */
    public org.eclipse.daanse.olap.cellformatter.FormatStringCellFormatter formatter() {
        return formatter;
    }

    void formatter(org.eclipse.daanse.olap.cellformatter.FormatStringCellFormatter value) {
        this.formatter = value;
    }

    @SuppressWarnings("unchecked")
    public <T> T binding() {
        return (T) binding;
    }

    /**
     * The name of the measure group this measure belongs to.
     *
     * <p>The group is the granularity its measures share, and with it the facts they are read from.
     */
    @Override
    public java.util.Optional<String> measureGroup() {
        return java.util.Optional.ofNullable(measureGroup != null ? measureGroup : baseGroup()).map(
                org.eclipse.daanse.olap.metadata.model.MeasureGroupDef::name);
    }

    /** For a measure a virtual cube takes over: the group of its base cube it is read in, else null. */
    private org.eclipse.daanse.olap.metadata.model.MeasureGroupDef baseGroup() {
        if (!(binding() instanceof org.eclipse.daanse.olap.metadata.model.MeasureUsageDef usage)
                || usage.cube() == null) {
            return null;
        }
        return usage.cube().measureGroups().stream().filter(group -> group.measures().contains(usage.measure()))
                .findFirst().orElse(null);
    }

    void measureGroup(org.eclipse.daanse.olap.metadata.model.MeasureGroupDef group) {
        this.measureGroup = group;
    }

    /** The group as the description wrote it, or null when the catalog speaks of no group. */
    org.eclipse.daanse.olap.metadata.model.MeasureGroupDef groupDef() {
        return measureGroup;
    }

    /**
     * {@inheritDoc}
     *
     * <p>What this measure reaches is what its group varies by: a dimension the group does not name is
     * one this measure says nothing about. A group that names none varies by all of them, which is what a
     * cube with a single group means.
     */
    @Override
    public java.util.Set<org.eclipse.daanse.olap.api.element.Dimension> dimensionsNotReached(
            org.eclipse.daanse.olap.api.element.Member[] tuple) {
        if (tuple == null) {
            return java.util.Set.of();
        }
        if (measureGroup == null || measureGroup.dimensions().isEmpty()) {
            // A group that names no dimensions varies by every dimension of its cube, and by no other: the base cube
            // decides. Answering nothing here would let a measure of the other base cube of a virtual cube count where
            // ignoreMeasureForNonJoiningDimension has to leave it out.
            return getCube() instanceof RuntimeCube base ? base.nonJoiningDimensions(tuple) : java.util.Set.of();
        }
        java.util.Set<org.eclipse.daanse.olap.api.element.Dimension> beyond = new java.util.LinkedHashSet<>();
        for (org.eclipse.daanse.olap.api.element.Member member : tuple) {
            org.eclipse.daanse.olap.api.element.Dimension dimension = member.getDimension();
            if (!dimension.isMeasures() && !measureGroup.varies(dimension.getName())) {
                beyond.add(dimension);
            }
        }
        return beyond;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The group says which usages it varies by; a group that names none varies by all of them, and the
     * measures dimension is not one a group could leave out.
     */
    @Override
    public boolean varies(org.eclipse.daanse.olap.api.element.Dimension dimension) {
        if (dimension.isMeasures()) {
            return true;
        }
        if (measureGroup == null || measureGroup.dimensions().isEmpty()) {
            // a group that names no dimensions varies by the dimensions of its base cube, and by no other -- the
            // same answer dimensionsNotReached gives; answering yes to everything let ValidMeasure and the
            // shortening of a virtual cube treat a measure of one base cube as varying by the other's dimensions
            return !(getCube() instanceof RuntimeCube base) || base.nonJoiningDimensions(java.util.Set.of(dimension)).isEmpty();
        }
        return measureGroup.varies(dimension.getName());
    }

    /**
     * {@inheritDoc}
     *
     * <p>The group names the level its facts reach in a usage; the level itself is looked up in that
     * dimension. A group that names none reaches as deep as the dimension goes, and answers with nothing.
     */
    @Override
    public java.util.Optional<org.eclipse.daanse.olap.api.element.Level> granularityIn(
            org.eclipse.daanse.olap.api.element.Dimension dimension) {
        org.eclipse.daanse.olap.metadata.model.MeasureGroupDef group =
                measureGroup != null ? measureGroup : baseGroup();
        java.util.Optional<String> named = group == null ? java.util.Optional.empty()
                : group.granularityOf(dimension.getName());
        if (named.isEmpty() && binding() instanceof org.eclipse.daanse.olap.metadata.model.MeasureUsageDef usage
                && usage.cube() != null) {
            // a measure a virtual cube takes over reaches what it reaches in its base cube: the level the base
            // cube's usage of that name joins at
            named = usage.cube().dimensions().stream().filter(d -> d.name().equals(dimension.getName())).findFirst()
                    .map(org.eclipse.daanse.olap.metadata.model.DimensionUsageDef::join)
                    .map(org.eclipse.daanse.olap.metadata.relational.UsageJoin::level);
        }
        if (named.isEmpty() && dimension instanceof RuntimeDimension provider) {
            // a catalog that keeps its tables names the level the facts join to on the usage itself
            named = provider.usage().map(org.eclipse.daanse.olap.metadata.model.DimensionUsageDef::join)
                    .map(org.eclipse.daanse.olap.metadata.relational.UsageJoin::level);
        }
        return named.flatMap(name -> levelNamed(dimension, name));
    }

    /** The level of that name in any hierarchy of the dimension. */
    private static java.util.Optional<org.eclipse.daanse.olap.api.element.Level> levelNamed(
            org.eclipse.daanse.olap.api.element.Dimension dimension, String name) {
        java.util.List<? extends org.eclipse.daanse.olap.api.element.Hierarchy> hierarchies =
                dimension.getHierarchies() == null ? java.util.List.of() : dimension.getHierarchies();
        for (org.eclipse.daanse.olap.api.element.Hierarchy hierarchy : hierarchies) {
            for (org.eclipse.daanse.olap.api.element.Level level : hierarchy.getLevels()) {
                if (name.equals(level.getName())) {
                    return java.util.Optional.of(level);
                }
            }
        }
        return java.util.Optional.empty();
    }

    void binding(Object value) {
        this.binding = value;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Two things decide it, and both are about the group: there has to be somewhere that takes the
     * values of this group, and every measure of the group has to add up -- a difference kept beside the
     * facts of a group means nothing for a measure that counts or takes a minimum.
     */
    @Override
    public boolean takesWrites() {
        if (derived || !(getDimension().getCube() instanceof RuntimeCube cube)) {
            return false;
        }
        // a family that keeps written values itself answers for the cube the facts of this measure live in: a virtual
        // cube showing it takes writes through it
        if (factCube().orElse(null) instanceof RuntimeCube facts
                && facts.family() instanceof RuntimeCube.WritesThrough writes) {
            // beside a measure of its group that does not add up the family decides
            RuntimeMeasure blocking = addsUp() ? sibling(cube) : this;
            return writes.takesWrites() && (blocking == null || writes.takesWritesBeside(blocking));
        }
        org.eclipse.daanse.olap.provider.api.spi.WritebackSink sink = cube.sink();
        return sink != null && sink.takes(new org.eclipse.daanse.olap.provider.api.spi.CubeRef(originCube(cube)),
                originGroup(cube)) && sibling(cube) == null;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A measure a formula works out reads no facts. One that does reads them where they live: its own
     * cube, or, for a measure taken over into another cube, the cube it was taken from.
     */
    @Override
    public java.util.Optional<org.eclipse.daanse.olap.api.element.Cube> factCube() {
        if (isCalculated() || !(getDimension().getCube() instanceof RuntimeCube cube)) {
            return java.util.Optional.empty();
        }
        String named = originCube(cube);
        if (named.equals(cube.getName())) {
            return java.util.Optional.of(cube);
        }
        return cube.getCatalog().lookupCube(named).map(org.eclipse.daanse.olap.api.element.Cube.class::cast);
    }

    /**
     * The cube a written value belongs to: the one the facts of this measure live in. A virtual cube shows
     * measures of other cubes, and a value written through it lands where the measure comes from.
     */
    public String originCube(RuntimeCube cube) {
        return binding() instanceof org.eclipse.daanse.olap.metadata.model.MeasureUsageDef usage
                ? usage.cube().name() : cube.getName();
    }

    /** The name this measure has in the cube the facts live in; a virtual cube may rename it. */
    public String originMeasure() {
        return binding() instanceof org.eclipse.daanse.olap.metadata.model.MeasureUsageDef usage
                ? usage.measure().name() : getName();
    }

    /** The measure group a written value belongs to, in the cube the facts live in. */
    String originGroup(RuntimeCube cube) {
        if (binding() instanceof org.eclipse.daanse.olap.metadata.model.MeasureUsageDef usage) {
            return usage.cube().measureGroups().stream()
                    .filter(g -> g.measures().contains(usage.measure())).findFirst()
                    .map(org.eclipse.daanse.olap.metadata.model.MeasureGroupDef::name)
                    .orElse(usage.cube().name());
        }
        return measureGroup().orElse(cube.getName());
    }

    /** The measure of this group that does not add up, or null when every one of them does. */
    RuntimeMeasure sibling(RuntimeCube cube) {
        for (org.eclipse.daanse.olap.api.element.Member member : cube.getMeasures()) {
            if (member instanceof RuntimeMeasure other && !other.isCalculated()
                    && java.util.Objects.equals(other.measureGroup(), measureGroup()) && !other.addsUp()) {
                return other;
            }
        }
        return null;
    }

    /** A measure adds up when the way it aggregates can be taken apart again; summing can. */
    @Override
    public boolean addsUp() {
        return getPropertyValue(StandardProperty.AGGREGATION_TYPE.getName()) instanceof SumAggregator;
    }

    private boolean derived;

    /**
     * Marks the measure as derived from the other values of each fact: it has no value of its own a
     * write could change, so it takes none.
     */
    public RuntimeMeasure derived() {
        this.derived = true;
        return this;
    }

    /** Whether each fact derives this measure's value from its other values. */
    public boolean isDerived() {
        return derived;
    }

    /**
     * How the engine rolls this measure up when it aggregates over a set, as {@code Aggregate}
     * and a compound slicer do. A stored measure sums unless told otherwise.
     */
    public RuntimeMeasure aggregator(Aggregator aggregator) {
        setProperty(StandardProperty.AGGREGATION_TYPE.getName(), aggregator);
        return this;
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
