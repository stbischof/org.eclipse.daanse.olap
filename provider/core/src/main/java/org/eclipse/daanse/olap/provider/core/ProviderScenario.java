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
package org.eclipse.daanse.olap.provider.core;

import org.eclipse.daanse.olap.runtime.RuntimeCatalog;
import org.eclipse.daanse.olap.runtime.RuntimeCube;
import org.eclipse.daanse.olap.runtime.RuntimeHierarchy;
import org.eclipse.daanse.olap.runtime.RuntimeMeasure;
import org.eclipse.daanse.olap.runtime.RuntimeMember;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Cube;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CubeRef;
import org.eclipse.daanse.olap.provider.api.spi.HierarchyRef;
import org.eclipse.daanse.olap.provider.api.spi.LevelRef;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.writeback.AllocationShares;
import org.eclipse.daanse.olap.writeback.ScenarioBase;
import org.eclipse.daanse.olap.writeback.WritebackCellBase;

/**
 * A stand a client tries values out in, held by one connection of this provider. Writing a cell does not
 * touch the source: the value is spread over the leaf cells below it and each of them is remembered here,
 * so a query under this stand reads what was written while every other query keeps reading the source.
 *
 * <p>Remembering the <em>leaves</em> rather than the written cell is what lets this art do without counting
 * atomic cells: a leaf is read as written, and a cell above it adds up the differences of the leaves it
 * covers, which is the same arithmetic the other way round.
 *
 * <p>What a commit writes is kept beside it: the same leaves, in the shape the source takes them.
 */
public class ProviderScenario extends ScenarioBase {

    /** A leaf write, in the shape the sink takes it. */
    record LeafWrite(CubeRef cube, List<MemberRef> coordinate, MeasureRef measure, Object value) {
    }

    private static final long MAX_WRITTEN_LEAVES = 10_000L;

    private final ProviderContext context;

    private final List<LeafWrite> writes = new ArrayList<>();

    /**
     * What each leaf holds under this stand, for the leaves this stand has written. A second write starts
     * from what the leaves hold <em>now</em>, and the source cannot say that: it does not know this stand.
     */
    private final Map<List<RuntimeMember>, Double> asThisStandHasIt = new LinkedHashMap<>();

    ProviderScenario(ProviderContext context) {
        this.context = context;
    }

    /**
     * Publishes a member for this stand on every cube that has a stand hierarchy, so that a query can be
     * read under it. The member carries the overlay of this stand as its calculation.
     *
     * @param catalog the catalog whose cubes are given the member
     */
    void register(RuntimeCatalog catalog) {
        for (Cube cube : catalog.getCubes()) {
            for (Hierarchy hierarchy : cube.getHierarchies()) {
                if (!hierarchy.isScenario() || !(hierarchy instanceof RuntimeHierarchy own)) {
                    continue;
                }
                RuntimeMember published = (RuntimeMember) own.createMember(null,
                        own.getLevels().getFirst(), getId(), null);
                published.compiled(overlay());
                member(published);
            }
        }
    }

    /** The leaf writes this stand holds, in the order they were written. */
    List<LeafWrite> writes() {
        return List.copyOf(writes);
    }

    /** Forgets the leaf writes, once they have been made permanent or dropped. */
    void forgetWrites() {
        writes.clear();
        asThisStandHasIt.clear();
    }

    /**
     * {@inheritDoc}
     *
     * <p>This art keeps what it holds as leaf writes, so it hands them to its sink itself: every leaf it
     * wrote, then one commit. Afterwards the stand holds nothing -- what was tried out is now what the
     * source says.
     */
    @Override
    public boolean makePermanent(String userId) {
        if (context.writebackSink() == null) {
            return false;
        }
        for (LeafWrite write : writes) {
            context.writebackSink().write(write.coordinate(), write.measure(), write.value(),
                    QueryContext.UNBOUNDED);
        }
        context.writebackSink().commit();
        if (!writes.isEmpty()) {
            context.invalidation().cellsChanged(writes.getFirst().cube(), new CellFilter.All());
        }
        forgetWrites();
        clear();
        return true;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Nothing was written, so there is nothing to undo in the source: the stand forgets what it held, and
     * the sink is told so that a sink which is not the source can forget it too.
     */
    @Override
    public boolean takeBack() {
        if (context.writebackSink() == null) {
            return false;
        }
        context.writebackSink().rollback();
        forgetWrites();
        clear();
        return true;
    }

    @Override
    public void setCellValue(Connection connection, List<Member> members, Object newValue, Object currentValue,
            AllocationPolicy allocationPolicy, Object[] allocationArgs) {
        if (!(newValue instanceof Number number)) {
            throw new IllegalArgumentException("A cell takes a number, not " + newValue);
        }
        RuntimeMeasure measure = measureOf(members);
        Cube cube = measure.getDimension().getCube();
        // The facts of a measure a virtual cube shows live in the cube it comes from, and that is where a
        // written value goes; the virtual cube keeps no facts of its own.
        MeasureRef measureRef = new MeasureRef(
                cube instanceof RuntimeCube own ? measure.originCube(own) : cube.getName(),
                measure.originMeasure());

        List<List<RuntimeMember>> leaves = leafCoordinates(members);
        Map<List<RuntimeMember>, Object> held = new LinkedHashMap<>();
        for (List<RuntimeMember> leaf : leaves) {
            Double alreadyWritten = asThisStandHasIt.get(leaf);
            held.put(leaf, alreadyWritten != null ? alreadyWritten : leafValue(measureRef, leaf));
        }
        // A measure that counts whole things takes whole shares; the measure says which it is, the same
        // way a client reads it, and the shares are then handed out so that they still add up.
        boolean wholeThings = "Integer".equalsIgnoreCase(String.valueOf(
                measure.getPropertyValue(StandardProperty.DATATYPE.getName())));
        AllocationShares.Shares<List<RuntimeMember>> shares =
                AllocationShares.of(held, number.doubleValue(), allocationPolicy, wholeThings);
        shares.additions().forEach((leaf, shouldHold) -> {
            // what the allocation hands back is what the leaf is to hold, not what to add to it
            double before = held.get(leaf) instanceof Number n ? n.doubleValue() : 0d;
            record(WritebackCellBase.of(cube, coordinateOf(members, leaf), shouldHold, before,
                    allocationPolicy, 1d));
            asThisStandHasIt.put(leaf, shouldHold);
            writes.add(new LeafWrite(new CubeRef(cube.getName()), refsOf(leaf), measureRef, shouldHold));
        });
    }

    private static RuntimeMeasure measureOf(List<Member> members) {
        for (Member member : members) {
            if (member instanceof RuntimeMeasure measure) {
                return measure;
            }
        }
        throw new IllegalStateException("This cell names no measure, so there is nothing to write");
    }

    /**
     * The coordinate of a leaf cell as members: the cell's own coordinate with every hierarchy that has
     * leaves below it replaced by the leaf, so that the overlay can tell the cells apart.
     */
    private static List<Member> coordinateOf(List<Member> cell, List<RuntimeMember> leaf) {
        List<Member> coordinate = new ArrayList<>(cell);
        for (RuntimeMember member : leaf) {
            for (int i = 0; i < coordinate.size(); i++) {
                if (coordinate.get(i).getHierarchy() == member.getHierarchy()) {
                    coordinate.set(i, member);
                }
            }
        }
        return coordinate;
    }

    private static List<MemberRef> refsOf(List<RuntimeMember> leaf) {
        List<MemberRef> refs = new ArrayList<>();
        for (RuntimeMember member : leaf) {
            refs.add(((RuntimeHierarchy) member.getHierarchy()).loader().ref(member));
        }
        return refs;
    }

    /** Every combination of leaf members below this cell; an All member counts with all its leaves. */
    private static List<List<RuntimeMember>> leafCoordinates(List<Member> members) {
        List<List<RuntimeMember>> coordinates = new ArrayList<>();
        coordinates.add(new ArrayList<>());
        for (Member member : members) {
            if (!(member instanceof RuntimeMember own) || member instanceof RuntimeMeasure
                    || !(own.getHierarchy() instanceof RuntimeHierarchy h) || h.loader() == null) {
                continue;
            }
            List<RuntimeMember> leaves = own.stored().leaves();
            if ((long) coordinates.size() * leaves.size() > MAX_WRITTEN_LEAVES) {
                throw new IllegalStateException("Writing this cell would touch more than " + MAX_WRITTEN_LEAVES
                        + " leaf cells; write further down");
            }
            List<List<RuntimeMember>> next = new ArrayList<>();
            for (List<RuntimeMember> soFar : coordinates) {
                for (RuntimeMember leaf : leaves) {
                    if (leaf.isAll()) {
                        continue;
                    }
                    List<RuntimeMember> extended = new ArrayList<>(soFar);
                    extended.add(leaf);
                    next.add(extended);
                }
            }
            coordinates = next;
        }
        if (coordinates.isEmpty()) {
            throw new IllegalStateException("There is no leaf cell below this cell to write to");
        }
        return coordinates;
    }

    private double leafValue(MeasureRef measure, List<RuntimeMember> leaf) {
        List<CellFilter> filters = new ArrayList<>();
        for (MemberRef member : refsOf(leaf)) {
            HierarchyRef hierarchy = member.hierarchy();
            filters.add(new CellFilter.In(hierarchy, List.of(member)));
        }
        double[] value = new double[1];
        context.cellSource().fetch(
                new CellQuery(new CubeRef(measure.cube()), List.of(measure), List.<LevelRef>of(),
                        filters.size() == 1 ? filters.get(0) : new CellFilter.And(filters)),
                QueryContext.UNBOUNDED, (coordinate, m, v) -> {
                    if (v instanceof Number n) {
                        value[0] = n.doubleValue();
                    }
                });
        return value[0];
    }
}
