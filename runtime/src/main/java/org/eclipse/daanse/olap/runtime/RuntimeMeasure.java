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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.aggregator.SumAggregator;
import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.LeafWise;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.cellformatter.FormatStringCellFormatter;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.metadata.model.DimensionUsageDef;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.MeasureUsageDef;
import org.eclipse.daanse.olap.metadata.relational.UsageJoin;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.WritebackSink;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.element.StoredMeasure;

/**
 * A member of the measures hierarchy, stored or calculated. The engine tells a measure from any
 * other member by this type, not by the dimension it sits in.
 */
public class RuntimeMeasure extends RuntimeMember
        implements StoredMeasure {

    /**
     * The cube this measure's facts are read from: in a virtual cube the base cube of its usage, else the
     * cube it is declared in; a calculated measure reads no facts and names none. ValidMeasure and the
     * emptiness rules of a virtual cube ask.
     */
    @Override
    public Cube getCube() {
        if (isCalculated()) {
            return null;
        }
        return group != null ? group.originCube() : getDimension().getCube();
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
    private RuntimeMeasureGroup group;
    private FormatStringCellFormatter formatter;

    /** Turns the value of a cell of this measure into text, when a format string is not enough. */
    public FormatStringCellFormatter formatter() {
        return formatter;
    }

    void formatter(FormatStringCellFormatter value) {
        this.formatter = value;
    }

    @SuppressWarnings("unchecked")
    public <T> T binding() {
        return (T) binding;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The group is the granularity its measures share, and with it the facts they are read from.
     */
    @Override
    public Optional<MeasureGroup> getMeasureGroup() {
        return Optional.ofNullable(group);
    }

    /** The measure group a calculated measure is shown with, where its description names one. */
    private String shownWith;

    void shownWith(String groupName) {
        this.shownWith = groupName;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A calculated measure reads no facts and has no group; it is shown with the group its description associates
     * it with (SSAS's associated measure group), if any.
     */
    @Override
    public Optional<String> measureGroup() {
        if (group == null && shownWith != null) {
            return Optional.of(shownWith);
        }
        return getMeasureGroup().map(MeasureGroup::getName);
    }

    /** The group this measure is read in, or null for a measure of no group. */
    public RuntimeMeasureGroup group() {
        return group;
    }

    void group(RuntimeMeasureGroup value) {
        this.group = value;
        value.add(this);
    }

    /** The group as the description wrote it, or null when the catalog speaks of no group. */
    MeasureGroupDef groupDef() {
        return group == null ? null : group.def();
    }

    /**
     * {@inheritDoc}
     *
     * <p>What this measure reaches is what its group varies by: a dimension the group does not name is
     * one this measure says nothing about. A group that names none varies by all of them, which is what a
     * cube with a single group means.
     */
    @Override
    public Set<Dimension> dimensionsNotReached(
            Member[] tuple) {
        if (tuple == null) {
            return Set.of();
        }
        MeasureGroupDef def = groupDef();
        if (def == null || def.dimensions().isEmpty()) {
            // A group that names no dimensions varies by every dimension of the cube its facts are in, and by no
            // other: that cube decides. Answering nothing here would let a measure of the other base cube of a
            // virtual cube count where
            // ignoreMeasureForNonJoiningDimension has to leave it out.
            return getCube() instanceof RuntimeCube base ? base.nonJoiningDimensions(tuple) : Set.of();
        }
        Set<Dimension> beyond = new LinkedHashSet<>();
        for (Member member : tuple) {
            Dimension dimension = member.getDimension();
            if (!dimension.isMeasures() && !def.varies(dimension.getName())) {
                beyond.add(dimension);
            }
        }
        return beyond;
    }

    /** {@inheritDoc} A measure is read many-to-many in a dimension its group reaches through a bridge group. */
    @Override
    public boolean isManyToMany(Dimension dimension) {
        return group != null && group.reachesThroughMany(dimension);
    }

    private Optional<LeafWise> leafWise = Optional.empty();

    /** {@inheritDoc} The binder sets it, once the cube's hierarchies and measures are bound. */
    @Override
    public Optional<LeafWise> leafWise() {
        return leafWise;
    }

    /** Works the cell out from the leaves, as the description's aggregator or measure expression says. */
    void leafWise(LeafWise value) {
        this.leafWise = Optional.of(value);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The group says which usages it varies by; a group that names none varies by all of them, and the
     * measures dimension is not one a group could leave out.
     */
    @Override
    public boolean varies(Dimension dimension) {
        if (group != null) {
            // the same answer dimensionsNotReached gives; answering yes to everything let ValidMeasure and the
            // shortening of a virtual cube treat a measure of one base cube as varying by the other's dimensions
            return group.reaches(dimension);
        }
        return dimension.isMeasures() || !(getCube() instanceof RuntimeCube base)
                || base.nonJoiningDimensions(Set.of(dimension)).isEmpty();
    }

    /**
     * {@inheritDoc}
     *
     * <p>The group names the level its facts reach in a usage; the level itself is looked up in that
     * dimension. A group that names none reaches as deep as the dimension goes, and answers with nothing.
     */
    /** Whether its group reaches every level of its dimensions. */
    @Override
    public boolean reachesEveryLevel() {
        return groupDef() == null || groupDef().reachesEveryLevel();
    }

    /**
     * Empty for a level finer than the granularity at which the group reaches the level's dimension, as the
     * description names those levels.
     */
    @Override
    public Optional<Level> levelReached(
            Level level) {
        if (level != null && groupDef() != null && !groupDef().reachesEveryLevel()) {
            List<String> finer = groupDef().finerLevelsOf(level.getDimension().getName());
            if (finer.contains(level.getHierarchy().getName() + "." + level.getName())) {
                return Optional.empty();
            }
        }
        return Optional.of(level);
    }

    @Override
    public Optional<Level> granularityIn(
            Dimension dimension) {
        Optional<String> named = groupDef() == null ? Optional.empty()
                : groupDef().granularityOf(dimension.getName());
        if (named.isEmpty() && binding() instanceof MeasureUsageDef usage
                && usage.cube() != null) {
            // a measure a virtual cube takes over reaches what it reaches in its base cube: the level the base
            // cube's usage of that name joins at
            named = usage.cube().dimensions().stream().filter(d -> d.name().equals(dimension.getName())).findFirst()
                    .map(DimensionUsageDef::join)
                    .map(UsageJoin::level);
        }
        if (named.isEmpty() && dimension instanceof RuntimeDimension provider) {
            // a catalog that keeps its tables names the level the facts join to on the usage itself
            named = provider.usage().map(DimensionUsageDef::join)
                    .map(UsageJoin::level);
        }
        return named.flatMap(name -> levelNamed(dimension, name));
    }

    /** The level of that name in any hierarchy of the dimension. */
    private static Optional<Level> levelNamed(
            Dimension dimension, String name) {
        List<? extends Hierarchy> hierarchies =
                dimension.getHierarchies() == null ? List.of() : dimension.getHierarchies();
        for (Hierarchy hierarchy : hierarchies) {
            for (Level level : hierarchy.getLevels()) {
                if (name.equals(level.getName())) {
                    return Optional.of(level);
                }
            }
        }
        return Optional.empty();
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
        WritebackSink sink = cube.sink();
        return sink != null && sink.takes(new CubeRef(originCube(cube)),
                originGroup(cube)) && sibling(cube) == null;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A measure a formula works out reads no facts. One that does reads them where they live: its own
     * cube, or, for a measure taken over into another cube, the cube it was taken from.
     */
    @Override
    public Optional<Cube> factCube() {
        if (isCalculated() || !(getDimension().getCube() instanceof RuntimeCube cube)) {
            return Optional.empty();
        }
        return Optional.of(group != null ? group.originCube() : cube);
    }

    /**
     * The cube a written value belongs to: the one the facts of this measure live in. A virtual cube shows
     * measures of other cubes, and a value written through it lands where the measure comes from.
     */
    public String originCube(RuntimeCube cube) {
        return group != null ? group.origin().name() : cube.getName();
    }

    /** The name this measure has in the cube the facts live in; a virtual cube may rename it. */
    public String originMeasure() {
        return binding() instanceof MeasureUsageDef usage
                ? usage.measure().name() : getName();
    }

    /** The measure group a written value belongs to, in the cube the facts live in. */
    String originGroup(RuntimeCube cube) {
        return measureGroup().orElse(cube.getName());
    }

    /** The measure of this group that does not add up, or null when every one of them does. */
    RuntimeMeasure sibling(RuntimeCube cube) {
        for (Member member : cube.getMeasures()) {
            if (member instanceof RuntimeMeasure other && !other.isCalculated()
                    && Objects.equals(other.measureGroup(), measureGroup()) && !other.addsUp()) {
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
