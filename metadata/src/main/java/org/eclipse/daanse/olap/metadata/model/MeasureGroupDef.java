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
package org.eclipse.daanse.olap.metadata.model;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.eclipse.daanse.olap.metadata.relational.CubeFacts;
import java.util.function.Predicate;
import org.eclipse.daanse.olap.metadata.relational.UsageJoin;

/**
 * Measures that share their facts, and with them the dimensions they vary by.
 *
 * @param name       the name a client is told; it stands beside every measure of the group
 * @param measures   the measures read from those facts
 * @param dimensions the dimension usages the group varies by, each with the level its facts reach.
 *                   Empty means all of them, as finely as they go, which is what a cube with one group
 *                   says. A usage that is not named is one the group does not vary by: what a cell of such
 *                   a measure shows there is {@code ignoreUnrelatedDimensions}'
 * @param ignoreUnrelatedDimensions whether a member of a usage the group does not vary by is read as
 *                   the whole of it (the builders' default, as SSAS) instead of leaving the cell empty anywhere but
 *                   at the default member of that usage
 * @param facts      where the group's facts lie in tables, for an art that reads tables, where they are not the
 *                   cube's (a measure group per fact table); {@code null} for the cube's
 * @param factSet    the set of facts the group reads, for an art that is handed its facts, where it is not the
 *                   cube's; {@code null} for the cube's
 * @param factFilter which facts of that set the group reads; {@code null} for all of them. Only read where the group
 *                   names facts of its own -- otherwise the cube's filter stands
 * @param info       what a client sees of the group beyond its name: its caption and description, also in other
 *                   languages (SSAS MeasureGroup Translations)
 */
public record MeasureGroupDef(String name, List<MeasureDef> measures, List<MeasureGroupDimensionDef> dimensions,
        boolean ignoreUnrelatedDimensions, CubeFacts facts,
        String factSet, Predicate<FactRow> factFilter, ElementInfo info) {

    public MeasureGroupDef {
        measures = List.copyOf(measures);
        dimensions = List.copyOf(dimensions);
        info = info == null ? ElementInfo.DEFAULT : info;
    }

    /** A group that reads the facts of its cube. */
    public MeasureGroupDef(String name, List<MeasureDef> measures, List<MeasureGroupDimensionDef> dimensions,
            boolean ignoreUnrelatedDimensions) {
        this(name, measures, dimensions, ignoreUnrelatedDimensions, null, null, null, ElementInfo.DEFAULT);
    }

    /**
     * Whether the group names facts of its own -- in tables, or as a set of facts -- rather than reading the
     * cube's. A cube whose groups all do is a cube over several fact tables.
     */
    public boolean hasFactsOfItsOwn() {
        return facts != null || factSet != null;
    }

    /**
     * How the group's facts reach the dimension of that usage, where the group says so: its own foreign key in its
     * own fact table. Nothing means the cube usage's join stands (SSAS: a measure group dimension carries its own
     * attribute binding to its fact table).
     */
    public Optional<UsageJoin> joinOf(String usage) {
        return dimensions.stream().filter(d -> d.usage().equals(usage)).map(MeasureGroupDimensionDef::join)
                .filter(Objects::nonNull).findFirst();
    }

    /** The group whose facts bridge this one's to the usage of that name, for a many-to-many dimension. */
    public Optional<String> bridgeOf(String usage) {
        return dimensions.stream().filter(d -> d.usage().equals(usage)).map(MeasureGroupDimensionDef::throughGroup)
                .filter(Objects::nonNull).findFirst();
    }

    /** Whether this group varies by the usage of that name; a group that names none varies by all. */
    public boolean varies(String usage) {
        return dimensions.isEmpty() || dimensions.stream().anyMatch(d -> d.usage().equals(usage));
    }

    /** The levels of that usage finer than the group's granularity there, {@code Hierarchy.Level}. */
    public List<String> finerLevelsOf(String usage) {
        return dimensions.stream().filter(d -> d.usage().equals(usage)).findFirst()
                .map(MeasureGroupDimensionDef::finerLevels).orElse(List.of());
    }

    /** Whether the group reaches a usage only above some of its levels. */
    public boolean reachesEveryLevel() {
        return dimensions.stream().allMatch(d -> d.finerLevels().isEmpty());
    }

    /** The level the facts of this group reach in that usage, where named; nothing: as finely as the dimension goes. */
    public Optional<String> granularityOf(String usage) {
        return dimensions.stream().filter(d -> d.usage().equals(usage)).map(MeasureGroupDimensionDef::granularity)
                .filter(Objects::nonNull).findFirst();
    }
}
