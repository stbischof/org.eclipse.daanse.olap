/*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (C) 1999-2005 Julian Hyde
 * Copyright (C) 2005-2017 Hitachi Vantara and others
 * Copyright (C) 2021 Sergei Semenkov
 * All Rights Reserved.
 *
 * Contributors:
 *  SmartCity Jena - refactor, clean API
 *
 * ---- All changes after Fork in 2023 ------------------------
 *
 * Project: Eclipse daanse
 *
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 */

package org.eclipse.daanse.olap.api.element;

import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.function.Supplier;

import org.eclipse.daanse.olap.api.DataTypeJdbc;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.query.NameSegment;
import org.eclipse.daanse.olap.api.query.component.Formula;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;

/**
 * Cube.
 *
 * @author jhyde, 2 March, 1999
 */
public interface Cube extends OlapElement, MetaElement {

    Catalog getCatalog();

    /**
     * Returns the dimensions of this cube.
     */
    List<? extends Dimension> getDimensions();

    /**
     * Returns the named sets of this cube.
     */
    NamedSet[] getNamedSets();

    List<Member> getMeasures();

    /**
     * Finds a hierarchy whose name (or unique name, if unique is true) equals s.
     */
    Hierarchy lookupHierarchy(NameSegment s, boolean unique);

    /**
     * Returns a CatalogReader for which this cube is the context for looking up
     * members. If role is not null, the returned reader obeys the access-control
     * profile of that role; if role is null, it has no access control.
     */
    CatalogReader getCatalogReader(Role role);

    Member createCalculatedMember(Formula formula);

    void createNamedSet(Formula formula);

    DrillThroughAction getDefaultDrillThroughAction();

    List<DrillThroughAction> getDrillThroughActions();

    /** The cube's standard and report actions; none unless its description has some. */
    default List<TargetedAction> getTargetedActions() {
        return List.of();
    }

    /**
     * Returns the members of a level, optionally including calculated members.
     */
    List<Member> getLevelMembers(Level level, boolean includeCalculated);

    /**
     * Returns the number of members in a level, returning an approximation if
     * acceptable.
     *
     * @param level       Level
     * @param approximate Whether an approximation is acceptable
     * @param materialize Whether to go to disk if no approximation for the count is
     *                    available and the members are not in cache. If false,
     *                    returns Integer#MIN_VALUE if value is not in cache.
     */
    int getLevelCardinality(Level level, boolean approximate, boolean materialize);

    List<? extends KPI> getKPIs();

    /**
     * Returns a list of all hierarchies in this cube, in order of dimension.
     *
     *
     * TODO: Make this method return RolapCubeHierarchy, when the measures hierarchy
     * is a RolapCubeHierarchy.
     *
     * @return List of hierarchies
     */
    List<Hierarchy> getHierarchies();

    /**
     * Whether cells of this cube can be written back to.
     * <p>
     * True exactly when the cube declares a writeback table: without one there is
     * nowhere for a committed value to go, and {@link #commit} would silently do
     * nothing. This is what {@code MDSCHEMA_CUBES.IS_WRITE_ENABLED} reports, and
     * clients decide by it whether to offer writeback at all.
     */
    default boolean isWriteEnabled() {
        return false;
    }

    /**
     * Runs {@code work} with these pending writeback rows in effect on this cube.
     * <p>
     * The bracket exists because {@link #modifyFact} rewrites state the whole cube
     * shares - the fact source and the star built from it - so two callers doing it
     * at once would read each other's uncommitted values. Everything that queries a
     * writeback-enabled cube goes through here, and an implementation is free to
     * make the span exclusive; the default one, for cubes that cannot be written
     * to, only guarantees the restore.
     * <p>
     * Note that a cube with a writeback table needs this even when
     * {@code sessionValues} is empty: the rows already committed live in that table
     * and only reach a query through the rewritten fact.
     */
    default <T> T withPendingRows(List<Map<String, Entry<DataTypeJdbc, Object>>> sessionValues,
            Supplier<T> work) {
        modifyFact(sessionValues);
        try {
            return work.get();
        } finally {
            restoreFact();
        }
    }

    void modifyFact(List<Map<String, Entry<DataTypeJdbc, Object>>> sessionValues);

    void restoreFact();

    void commit(List<Map<String, Map.Entry<DataTypeJdbc, Object>>> sessionValues, String userId);

    List<Map<String, Entry<DataTypeJdbc, Object>>> getAllocationValues(String tupleString, Object value,
            AllocationPolicy allocationPolicy, Role role);

    /**
     * Returns the time hierarchy for this cube. If there is no time hierarchy,
     * throws.
     */
    Hierarchy getTimeHierarchy(String name);

    boolean isLoadInProgress();

    /**
     * Whether some stored measure of this cube does not vary by some dimension of it: a measure of a group folded
     * from another cube, or of a group that names fewer dimensions than its cube has. Only then can a cell be empty
     * because its measure says nothing about one of its coordinates, so the engine asks this before it checks cells
     * one by one. Asked of the groups, not of the way the cube is built: a group that does not reach a dimension
     * of the cube is what makes the reach partial.
     */
    default boolean hasMeasuresOfPartialReach() {
        for (MeasureGroup group : getMeasureGroups()) {
            for (Dimension dimension : getDimensions()) {
                if (!dimension.isMeasures() && !group.reaches(dimension)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether a dimension that the measure's group does not reach is left as it stands instead of emptying the
     * cell. The group says so ({@link MeasureGroup#ignoreUnrelatedDimensions()}); a measure of no group leaves
     * nothing standing.
     *
     * <p>
     * Asked with the measure itself rather than with the cube it comes from: a catalog whose measures are
     * not grouped by cube has no such cube to name, and the caller holds the measure anyway.
     */
    default boolean unrelatedDimensionsStayFor(Measure measure) {
        return measure.getMeasureGroup().map(MeasureGroup::ignoreUnrelatedDimensions).orElse(false);
    }

    /**
     * The measure groups of this cube: one for a cube over one set of facts, one per set of facts it reads
     * otherwise. Empty for a catalog that does not speak of groups.
     */
    default List<? extends MeasureGroup> getMeasureGroups() {
        return List.of();
    }

    /**
     * Whether a client may write into this cube's cells at all. A catalog that keeps nowhere to put a
     * written value says no, which is what a client is told before it tries.
     */
    default boolean takesWrites() {
        return false;
    }

    /**
     * Whether a value an UPDATE CUBE writes becomes pending fact rows of this cube ({@link #getAllocationValues},
     * the relational way), or is written through the cell of its tuple, as a write over MDX is
     * ({@code Cell.setValue}) -- the way of an art that keeps written values outside fact rows.
     */
    default boolean allocatesIntoFactRows() {
        return true;
    }

    /**
     * The measure that counts the atomic cells behind a cell of this cube, when the cube has one. A cell is
     * atomic when every dimension stands at its lowest level; where a fact table has a primary key this is
     * the same as the fact count.
     *
     * <p>A what-if overlay needs it to spread a value written above the leaves: it asks how many atomic
     * cells the cell it is evaluating covers, against how many the written cell covered. An art that cannot
     * say answers nothing, and the overlay then treats every cell as covering one.
     *
     * @return the measure, or nothing when this art does not count atomic cells
     */
    default Optional<Member> atomicCellCountMeasure() {
        return Optional.empty();
    }

    /**
     * Whether the rows behind this cube are the rows behind that one.
     *
     * <p>Two cubes may read the same facts under different names -- a cube and a second one over the
     * same table, differently dressed. A cube that cannot tell stands only for its own facts, which is
     * the careful answer: it makes the rows of another cube nobody's rather than everybody's.
     *
     * @param other the cube to compare with
     * @return true when a client shown the rows of one would be shown the rows of the other
     */
    default boolean standsForTheSameFactsAs(Cube other) {
        return this == other;
    }
}
