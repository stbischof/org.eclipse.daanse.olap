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
package org.eclipse.daanse.olap.runtime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.MeasureGroup;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.metadata.model.MeasureGroupDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.metadata.relational.CubeFacts;

/**
 * A measure group of the runtime tree: the measures of a cube read from one set of facts.
 *
 * <p>The facts are named by where the description puts them: the cube that holds them ({@link #origin()}) and
 * the group of that cube ({@link #def()}). For a cube of its own both are its own. A cube that draws its
 * measures from others is folded into one group per group of a base cube it takes measures from, named like
 * that group, reaching what the base cube reaches, and leaving unrelated dimensions standing where the cube
 * usage says so -- not where the base group does.
 */
public final class RuntimeMeasureGroup implements MeasureGroup {

    private final RuntimeCube cube;
    private final String name;
    private final PhysicalCubeDef origin;
    private final MeasureGroupDef def;
    private final boolean ignoreUnrelatedDimensions;
    private final List<Member> measures = new ArrayList<>();

    RuntimeMeasureGroup(RuntimeCube cube, String name, PhysicalCubeDef origin, MeasureGroupDef def,
            boolean ignoreUnrelatedDimensions) {
        this.cube = cube;
        this.name = name;
        this.origin = origin;
        this.def = def;
        this.ignoreUnrelatedDimensions = ignoreUnrelatedDimensions;
    }

    @Override
    public String getName() {
        return name;
    }

    /**
     * Whether a fact of this group belongs to many members of that dimension, through the facts of a bridge group
     * (a many-to-many dimension); such a dimension is still one the group reaches.
     */
    public boolean reachesThroughMany(Dimension dimension) {
        return def != null && def.bridgeOf(dimension.getName()).isPresent();
    }

    /** The group whose facts bridge this one's to that dimension, for a many-to-many dimension. */
    public Optional<RuntimeMeasureGroup> bridgeOf(Dimension dimension) {
        return def == null ? Optional.empty()
                : def.bridgeOf(dimension.getName()).flatMap(name -> cube.getMeasureGroups().stream()
                        .filter(g -> g.getName().equals(name)).findFirst())
                        .filter(RuntimeMeasureGroup.class::isInstance).map(RuntimeMeasureGroup.class::cast);
    }

    @Override
    public String getCaption() {
        return def == null || def.info().caption() == null || def.info().caption().text() == null ? name
                : def.info().caption().text();
    }

    @Override
    public String getDescription() {
        return def == null || def.info().description() == null ? null : def.info().description().text();
    }

    @Override
    public String getLocalized(OlapElement.LocalizedProperty property,
            Locale locale) {
        return RuntimeTexts.in(def == null ? null
                : property == OlapElement.LocalizedProperty.CAPTION
                        ? def.info().caption()
                        : property == OlapElement.LocalizedProperty.DESCRIPTION
                                ? def.info().description() : null,
                locale, () -> MeasureGroup.super.getLocalized(property, locale));
    }

    @Override
    public Cube getCube() {
        return cube;
    }

    @Override
    public List<Member> getMeasures() {
        return Collections.unmodifiableList(measures);
    }

    void add(RuntimeMeasure measure) {
        measures.add(measure);
    }

    /** The description of the cube whose facts this group reads. */
    public PhysicalCubeDef origin() {
        return origin;
    }

    /** The group of {@link #origin()} as the description wrote it. */
    public MeasureGroupDef def() {
        return def;
    }

    /** The runtime cube whose facts this group reads: the cube that shows it, or the base cube of a fold. */
    public Cube originCube() {
        if (origin.name().equals(cube.getName())) {
            return cube;
        }
        return cube.getCatalog().lookupCube(origin.name()).map(Cube.class::cast).orElse(cube);
    }

    @Override
    public boolean ignoreUnrelatedDimensions() {
        return ignoreUnrelatedDimensions;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A group that names its dimensions reaches those; one that names none reaches the dimensions of the
     * cube whose facts it reads, and no other, compared by unique name because a folded cube and its base
     * cubes hold dimension objects of their own.
     */
    @Override
    public boolean reaches(Dimension dimension) {
        if (dimension.isMeasures()) {
            return true;
        }
        if (def != null && !def.dimensions().isEmpty()) {
            return def.varies(dimension.getName());
        }
        return !(originCube() instanceof RuntimeCube facts) || facts.nonJoiningDimensions(Set.of(dimension)).isEmpty();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Two groups read the same rows where they read the facts of the same cube, or where the descriptions
     * of the two cubes read the same fact source; without the relational half only the facts of the same cube
     * are the same.
     */
    @Override
    public boolean standsForTheSameFactsAs(MeasureGroup other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RuntimeMeasureGroup group)) {
            return false;
        }
        if (origin == group.origin && !hasFactsOfItsOwn() && !group.hasFactsOfItsOwn()) {
            return true;
        }
        // a group over facts of its own reads its table, not its cube's: two groups match by their tables
        var mine = facts();
        var theirs = group.facts();
        return mine != null && theirs != null && mine.source().equals(theirs.source());
    }

    /** Whether the group names facts of its own in its description rather than reading its cube's. */
    public boolean hasFactsOfItsOwn() {
        return def != null && def.hasFactsOfItsOwn();
    }

    /**
     * Where the group's facts lie in tables: its own, where its description names them, else its cube's; {@code null}
     * without the relational half.
     */
    public CubeFacts facts() {
        if (def != null && def.facts() != null) {
            return def.facts();
        }
        return origin.facts().orElse(null);
    }

    /** What a source family attached to this group; the runtime never looks inside. */
    private Object family;

    /** The family's attachment (the SQL family keeps the star the group reads here). */
    @SuppressWarnings("unchecked")
    public <T> T family() {
        return (T) family;
    }

    public void family(Object value) {
        this.family = value;
    }

    @Override
    public String toString() {
        return "measure group " + name + " of " + cube.getName();
    }
}
