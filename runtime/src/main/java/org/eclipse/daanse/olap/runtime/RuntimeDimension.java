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
import org.eclipse.daanse.olap.element.OlapMetaDataBase;
import org.eclipse.daanse.olap.metadata.model.DimensionUsageDef;
import org.eclipse.daanse.olap.metadata.model.HierarchyDef;
import org.eclipse.daanse.olap.metadata.model.PhysicalCubeDef;
import org.eclipse.daanse.olap.metadata.relational.HierarchyRows;
import org.eclipse.daanse.olap.metadata.relational.RelationalSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.api.element.Catalog;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.DimensionType;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.MetaData;
import org.eclipse.daanse.olap.element.DimensionBase;

public class RuntimeDimension extends DimensionBase {

    private static final Logger LOGGER = LoggerFactory.getLogger(RuntimeDimension.class);

    private final RuntimeCube cube;
    private final List<RuntimeHierarchy> ownHierarchies = new ArrayList<>();

    RuntimeDimension(RuntimeCube cube, String name, DimensionType dimensionType) {
        super(name, name, true, null, dimensionType);
        this.cube = cube;
        this.hierarchies = List.of();
    }
    /** The usage of the catalog this dimension stands for in its cube; null for the measures. */
    private DimensionUsageDef usage;

    void usage(DimensionUsageDef value) {
        this.usage = value;
    }

    /** The usage this dimension stands for, empty for the measures. */
    public Optional<DimensionUsageDef> usage() {
        return Optional.ofNullable(usage);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Where the description holds tables: every hierarchy reads the source the cube's facts come from, its
     * own or, without a table of its own, the facts themselves (an order number, a kind of sale is a column of the
     * sale). Without the relational half of the description
     * there is nothing to compare and the answer is no.
     */
    @Override
    public boolean isFactDimension() {
        if (isMeasures() || ownHierarchies.isEmpty()
                || !(cube.binding() instanceof PhysicalCubeDef def)
                || def.facts().isEmpty()) {
            return false;
        }
        RelationalSource facts = def.facts().get().source();
        for (RuntimeHierarchy hierarchy : ownHierarchies) {
            if (!(hierarchy.binding() instanceof HierarchyDef hierarchyDef)) {
                return false;
            }
            // a hierarchy without a table of its own reads the cube's facts (Mondrian's degenerate dimension)
            Optional<RelationalSource> own = hierarchyDef.rows()
                    .flatMap(HierarchyRows::ownSource);
            if (own.isPresent() && !facts.equals(own.get())) {
                return false;
            }
        }
        return true;
    }

    private String described;

    /**
     * What the description of the model says about this element: the base holds a text of its own
     * that only its constructor can set, so this one is kept beside it and answered in its place.
     *
     * @param text the description, or null when the model states none
     */
    void describeAs(String text) {
        this.described = text;
    }

    @Override
    public String getDescription() {
        return described != null ? described : super.getDescription();
    }

    void showTo(boolean everyone) {
        this.visible = everyone;
    }


    /** Adds the hierarchy that carries this dimension's own name, with an All member. */
    RuntimeHierarchy hierarchy() {
        return hierarchy(getName(), true);
    }

    /** Adds a hierarchy with an All member. */
    RuntimeHierarchy hierarchy(String hierarchyName) {
        return hierarchy(hierarchyName, true);
    }

    /** Adds a hierarchy, with or without an All member. */
    RuntimeHierarchy hierarchy(String hierarchyName, boolean hasAll) {
        RuntimeHierarchy h = new RuntimeHierarchy(this, hierarchyName, hasAll);
        h.ordinalInCube(cube.nextHierarchyOrdinal());
        ownHierarchies.add(h);
        // The base class reads its own field, so both have to see the same list.
        hierarchies = List.copyOf(ownHierarchies);
        return h;
    }

    @Override
    public List<? extends Hierarchy> getHierarchies() {
        return Collections.unmodifiableList(ownHierarchies);
    }

    @Override
    public Cube getCube() {
        return cube;
    }

    @Override
    protected Logger getLogger() {
        return LOGGER;
    }


    @Override
    public Catalog getCatalog() {
        return cube.getCatalog();
    }


    private final Map<String, Object> meta = new LinkedHashMap<>();

    void meta(String key, Object value) {
        meta.put(key, value);
    }

    @Override
    public MetaData getMetaData() {
        return new OlapMetaDataBase(meta);
    }

}
