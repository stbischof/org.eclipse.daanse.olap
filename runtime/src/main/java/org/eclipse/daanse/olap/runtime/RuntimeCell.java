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

import java.util.*;

import org.eclipse.daanse.olap.api.aggregator.Aggregator;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.access.Role;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.eclipse.daanse.olap.api.result.Axis;
import org.eclipse.daanse.olap.api.result.DrillThroughRows;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.provider.api.spi.WritebackSink;
import org.eclipse.daanse.olap.result.CellInfo;
import org.eclipse.daanse.olap.result.DrillThroughCubeChoice;
import org.eclipse.daanse.olap.result.ResultCell;
import org.slf4j.Logger;

/**
 * A cell of a provider result. With a {@link DrillThroughSource} it shows the rows behind it, with
 * a {@link WritebackSink} it takes a new value; without them it is the plain cell of the engine.
 */
public class RuntimeCell extends ResultCell {

    private final RuntimeResult providerResult;

    RuntimeCell(RuntimeResult result, int[] pos, CellInfo ci) {
        super(result, pos, ci);
        this.providerResult = result;
    }

    private RuntimeContext context() {
        return providerResult.context();
    }

    /**
     * The stored measure this cell's rows are asked for.
     *
     * <p>A cell's rows are the facts of the cube restricted by its coordinates, and the measure only says
     * which store to ask. A measure worked out from stored ones by arithmetic therefore stands for the same
     * facts as those: the first of them addresses the same rows. A formula that does more than combine them
     * names no rows at all, and the shared reading of the expression says which is which.
     */
    private RuntimeMeasure measure() {
        Member[] coordinates = drillThroughCoordinates();
        for (Member member : coordinates) {
            if (member instanceof RuntimeMeasure measure && !measure.isCalculated()) {
                return measure;
            }
        }
        for (Member behind : DrillThroughCubeChoice
                .storedMeasuresBehind(coordinates)) {
            if (behind instanceof RuntimeMeasure stored && !stored.isCalculated()) {
                return stored;
            }
        }
        return null;
    }

    /**
     * The members of this cell that restrict it: every stored member that is no All member.
     *
     * <p>Read off the coordinates a drill-through uses, not off the cell as it stands: a coordinate that is
     * only another name for a member has become that member there, and it restricts the rows as the member
     * would.
     */
    private List<RuntimeMember> restricting() {
        List<RuntimeMember> members = new ArrayList<>();
        for (Member member : drillThroughCoordinates()) {
            if (member instanceof RuntimeMember pm && !(member instanceof RuntimeMeasure) && !pm.isAll()
                    && !pm.isCalculated()) {
                members.add(pm.stored());
            }
        }
        return members;
    }

    /**
     * What a slicer of several positions restricts the rows to: the facts below any one of its positions.
     *
     * <p>A cell under such a slicer is the total over those positions, and its coordinates cannot say so --
     * one member per hierarchy is all they hold, and what stands there is a stand-in worked out for the
     * whole set. The positions themselves are therefore asked for, as tuples, because a slicer over two
     * hierarchies selects pairs and not their product: {@code WHERE {(A1, X), (B, Y)}} does not reach the
     * facts of A1 under Y.
     */
    private Optional<CellFilter> slicerPositions() {
        Axis slicer = result.getSlicerAxis();
        if (slicer == null || slicer.getPositions().size() <= 1) {
            return Optional.empty();
        }
        List<List<MemberRef>> tuples = new ArrayList<>();
        for (Position position : slicer.getPositions()) {
            List<MemberRef> tuple = new ArrayList<>();
            for (Member member : position) {
                if (member instanceof RuntimeMember pm && !(member instanceof RuntimeMeasure) && !pm.isAll()
                        && !pm.isCalculated()) {
                    tuple.add(((RuntimeHierarchy) pm.getHierarchy()).loader().ref(pm.stored()));
                }
            }
            if (tuple.isEmpty()) {
                // a position of only default (All), calculated or measure members restricts nothing, and the
                // union of the positions is then every fact; skipping it would read the other positions only
                return Optional.empty();
            }
            tuples.add(tuple);
        }
        return Optional.of(new CellFilter.AnyTuple(tuples));
    }

    /**
     * Where the rows are read, and under which restrictions.
     *
     * <p>The cube asked is the one the facts of the measure's group live in, not the one the statement named: a
     * group a fold made reads the facts of its base cube, and the rows behind a cell of it lie there. The shared rule that works that cube out is the same one that decided the cell has rows
     * at all.
     */
    private CellQuery address(RuntimeMeasure measure) {
        // the group behind the cell names the facts: its own cube's, or the base cube's for a group a fold made
        String cube = groupBehind(drillThroughCoordinates())
                .map(group -> group instanceof RuntimeMeasureGroup own ? own.origin().name()
                        : group.getCube().getName())
                .orElseGet(() -> providerResult.getCube().getName());
        List<CellFilter> filters = new ArrayList<>();
        for (RuntimeMember member : restricting()) {
            MemberLoader loader = ((RuntimeHierarchy) member.getHierarchy()).loader();
            filters.add(new CellFilter.In(loader.ref(), List.of(loader.ref(member))));
        }
        slicerPositions().ifPresent(filters::add);
        CellFilter filter = filters.isEmpty() ? new CellFilter.All()
                : filters.size() == 1 ? filters.get(0) : new CellFilter.And(filters);
        return new CellQuery(new CubeRef(cube), List.of(new MeasureRef(cube, measure.getName())), List.of(), filter);
    }

    /**
     * Rows lie behind a cell when someone can deliver them, the cell's measure is stored, and a cube can
     * be named for the rows -- the last is the shared rule, which a cube drawing on several sets of facts
     * can leave unanswered. Whether the cell may be looked behind at all, and whether one of its other
     * coordinates is worked out from a formula and so names no fact, the shared frame asks.
     */
    @Override
    protected boolean rowsLieBehind(Member[] coordinates) {
        if (family() != null) {
            return groupBehind(coordinates).isPresent();
        }
        return context().drillThroughSource() != null && measure() != null && groupBehind(coordinates).isPresent();
    }

    /** The family of the queried cube when it delivers the rows behind a cell by itself, else {@code null}. */
    private RowsBehindCells family() {
        return providerResult.getCube() instanceof RuntimeCube cube && cube.family() instanceof RowsBehindCells rows
                ? rows : null;
    }

    private RowsBehindCells.Ask ask(List<OlapElement> fields, boolean extendedContext, int maxRows, int firstRow) {
        return new RowsBehindCells.Ask(drillThroughCoordinates(), result.getSlicerAxis(), providerResult.getCube(),
                providerResult.getExecution(), fields == null ? List.of() : fields, extendedContext, maxRows, firstRow);
    }

    /**
     * The statement a family that reads rows by SQL would send for this cell's drill-through, or {@code null} when
     * the cell has no such family. Drill-through refused by the context fails here as the drill-through would.
     */
    public String drillThroughStatement(List<OlapElement> fields, boolean extendedContext) {
        RowsBehindCells family = family();
        return family == null ? null : family.statement(ask(fields, extendedContext, 0, 0));
    }

    @Override
    public int getDrillThroughCount() {
        if (family() != null) {
            return family().count(ask(List.of(), false, 0, 0));
        }
        if (!canDrillThrough()) {
            return -1;
        }
        long count = context().drillThroughSource().count(address(measure()), QueryContext.UNBOUNDED);
        return (int) Math.min(Integer.MAX_VALUE, count);
    }

    @Override
    public DrillThroughRows drillThroughInternal(int maxRowCount, int firstRowOrdinal, List<OlapElement> fields,
            boolean extendedContext, Logger logger) {
        if (family() != null) {
            if (!canDrillThrough()) {
                throw new UnsupportedOperationException("Cannot do DrillThrough operation on the cell");
            }
            return family().rows(ask(fields, extendedContext, maxRowCount, firstRowOrdinal));
        }
        if (!canDrillThrough()) {
            throw new UnsupportedOperationException("This cell has no rows behind it: "
                    + (context().drillThroughSource() == null ? "the context has no drill-through source"
                            : "its measure is calculated"));
        }
        List<String> returns = fields == null ? List.of() : fields.stream().map(OlapElement::getUniqueName).toList();
        int skip = Math.max(0, firstRowOrdinal - 1);
        // The limit counts the rows handed back, not the rows looked at. The ones skipped over have to be
        // fetched as well, or asking for ten rows from the sixth would hand back four.
        int fetch = maxRowCount <= 0 ? 0 : maxRowCount + skip;
        DrillThroughSource.Rows rows = context().drillThroughSource().rows(address(measure()), returns, fetch,
                QueryContext.UNBOUNDED);
        for (int i = 0; i < skip && rows.next(); i++) {
            // a client that pages starts further down
        }
        return new DrillThroughRows() {
            @Override
            public List<String> getColumnNames() {
                return rows.columns();
            }

            @Override
            public boolean next() {
                return rows.next();
            }

            @Override
            public Object getValue(int columnIndex) {
                return rows.value(columnIndex);
            }

            @Override
            public void close() {
                rows.close();
            }
        };
    }

    /**
     * Writes a new value. How the value is spread over the leaf cells below this cell is worked out
     * where every art works it out; what is left here is where the shares go. The scenario plays no
     * part: what is written is what the sink keeps.
     */
    @Override
    public void setValue(Scenario scenario, Object newValue, AllocationPolicy allocationPolicy,
            Object... allocationArgs) {
        if (allocationPolicy == null) {
            throw new IllegalArgumentException("Allocation policy must not be null");
        }
        Role role = providerResult.getQuery().getConnection().getRole();
        if (role != null && !role.canWrite(providerResult.getCube())) {
            // SSAS: writing takes the cube permission Write; reading the cube is not enough
            throw new UnsupportedOperationException("Cannot write to cell: the role may not write to the cube "
                    + providerResult.getCube().getName());
        }
        List<Member> coordinate = new ArrayList<>();
        Scenario named = null;
        for (Member member : result.getCellMembers(pos)) {
            // a scenario the slicer names is the one written to, over the connection's, as
            // ResultCell.prepareForWriteback has it
            if (member.getHierarchy().isScenario() && member.getPropertyValue(
                    StandardProperty.SCENARIO.getName()) instanceof Scenario inSlicer) {
                named = inSlicer;
            }
            if (member.isCalculated() && !member.getHierarchy().isScenario()) {
                throw new IllegalArgumentException("Cannot write to cell: one of the coordinates ("
                        + member.getUniqueName() + ") is a calculated member");
            }
            // the stand a query is read under is not part of the cell that is written
            coordinate.add(member.getHierarchy().isScenario()
                    ? member.getHierarchy().getAllMember()
                    : member);
        }
        refuseUnlessTheSlicerNamesOneStoredMember();
        Scenario stand = named != null ? named
                : scenario != null ? scenario : providerResult.getQuery().getConnection().getScenario();
        if (stand == null) {
            throw new IllegalArgumentException("No active scenario");
        }
        RuntimeMeasure written = measure();
        if (written == null) {
            throw new UnsupportedOperationException("A calculated cell takes no value");
        }
        refuseUnlessTheGroupOnlySums(written);
        stand.setCellValue(providerResult.getQuery().getConnection(), coordinate, newValue, getValue(), allocationPolicy,
                allocationArgs == null ? new Object[0] : allocationArgs);
        // a family that writes through keeps its caches itself; the context's cells are told otherwise
        if (!writesThrough()) {
            context().invalidation().cellsChanged(new CubeRef(providerResult.getCube().getName()),
                    new CellFilter.All());
        }
    }

    /** Whether the queried cube's family writes through by itself, keeping its own rules and caches. */
    private boolean writesThrough() {
        return providerResult.getCube() instanceof RuntimeCube cube && cube.family() instanceof RuntimeCube.WritesThrough;
    }

    /**
     * A cell only takes a value when the slicer leaves it one coordinate per hierarchy.
     *
     * <p>The members of a cell say nothing about this: a hierarchy that the slicer names with several
     * members, or with a member worked out by a formula, stands at its All member in the cell -- and a
     * value written there would be spread over everything below, which is not what was asked for. The
     * slicer is therefore read as it was written.
     */
    private void refuseUnlessTheSlicerNamesOneStoredMember() {
        Map<Hierarchy, Set<Member>> named =
                new LinkedHashMap<>();
        for (Position position : providerResult.getSlicerAxis().getPositions()) {
            for (Member member : position) {
                named.computeIfAbsent(member.getHierarchy(),
                        h -> Collections.newSetFromMap(new IdentityHashMap<>())).add(member);
            }
        }
        for (var entry : named.entrySet()) {
            if (entry.getKey().isScenario()) {
                continue;
            }
            if (entry.getValue().size() > 1) {
                throw new IllegalArgumentException("Cannot write to cell: the slicer names more than one member of "
                        + entry.getKey().getUniqueName() + ", so the cell has no one coordinate to write at");
            }
            Member only = entry.getValue().iterator().next();
            if (only.isCalculated()) {
                throw new IllegalArgumentException("Cannot write to cell: the slicer names " + only.getUniqueName()
                        + ", which a formula works out, so the cell has no stored coordinate to write at");
            }
        }
    }

    /**
     * A cell only takes a value when every measure of its measure group sums.
     *
     * <p>A written value is kept as a difference and read back on top of what the source says; that only
     * adds up for a sum. A group whose measures share their facts therefore either takes writes as a
     * whole or not at all, and the message names the measure that decides it -- putting that measure in
     * a group of its own is what makes the rest writable.
     */
    private void refuseUnlessTheGroupOnlySums(RuntimeMeasure written) {
        RuntimeCube cube = (RuntimeCube) providerResult.getCube();
        String group = written.measureGroup().orElse(cube.getName());
        // The measure that decides it is the written one when it does not add up itself, else whichever
        // measure of its group does not: a value kept as a difference beside the facts of a group only makes
        // a cell show the new value when every measure read from those facts adds up. The metadata says the
        // same in UPDATEABLE.
        if (written.isDerived()) {
            throw new UnsupportedOperationException("Cannot write to cell: the measure " + written.getName()
                    + " is derived from the other values of each fact and has no value of its own to change");
        }
        RuntimeMeasure blocking = written.addsUp() ? written.sibling(cube) : written;
        // a family that writes rows may take values beside a measure that does not add up
        // (WritesThrough.takesWritesBeside)
        if (blocking != null && written.factCube().orElse(null) instanceof RuntimeCube facts
                && facts.family() instanceof RuntimeCube.WritesThrough writes && writes.takesWritesBeside(blocking)) {
            blocking = null;
        }
        if (blocking != null) {
            throw new UnsupportedOperationException("Cannot write to cell: the measure group " + group
                    + " holds " + blocking.getName() + ", which is worked out with " + aggregatorOf(blocking)
                    + " and does not add up");
        }
        // a family that writes through keeps what a scenario holds even without a place for committed values; without
        // one the sink must take the group
        if (!writesThrough() && !written.takesWrites()) {
            throw new UnsupportedOperationException("Cannot write to cell: there is nowhere to put the values"
                    + " of the measure group " + written.originGroup(cube) + " of cube "
                    + written.originCube(cube));
        }
    }

    /** How a measure is worked out, as the catalog names it. */
    private static String aggregatorOf(RuntimeMeasure measure) {
        Object aggregator = measure.getPropertyValue(
                StandardProperty.AGGREGATION_TYPE.getName());
        return aggregator instanceof Aggregator named ? named.getName()
                : "something other than a sum";
    }

}
