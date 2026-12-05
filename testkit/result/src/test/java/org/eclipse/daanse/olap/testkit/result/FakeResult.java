/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.olap.testkit.result;

import java.io.PrintWriter;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;

import org.eclipse.daanse.olap.api.calc.tuple.TupleList;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.execution.Execution;
import org.eclipse.daanse.olap.api.execution.Statement;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.result.Axis;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.CellSetAxis;
import org.eclipse.daanse.olap.api.result.CellSetAxisMetaData;
import org.eclipse.daanse.olap.api.result.CellSetMetaData;
import org.eclipse.daanse.olap.api.result.IAxis;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Result;

/**
 * A result of fixed axes, slicer and cells in reading order, also readable as a cell set, for example
 * {@code FakeResult.of(axis(amount), axis(berlin, jena)).cells(FakeCell.value(10), FakeCell.empty())}.
 */
final class FakeResult implements Result {

    private final List<List<Position>> axes;
    private List<Position> slicer = List.of();
    private final List<Cell> cells = new ArrayList<>();

    private FakeResult(List<List<Position>> axes) {
        this.axes = axes;
    }

    @SafeVarargs
    static FakeResult of(List<Position>... axes) {
        return new FakeResult(List.of(axes));
    }

    static List<Position> axis(Member... members) {
        List<Position> positions = new ArrayList<>();
        for (Member member : members) {
            positions.add(tuple(member));
        }
        return positions;
    }

    static List<Position> tuples(Position... tuples) {
        return List.of(tuples);
    }

    static Position tuple(Member... members) {
        return new FakePosition(List.of(members));
    }

    FakeResult slicer(Member... members) {
        this.slicer = members.length == 0 ? List.of() : List.of(tuple(members));
        return this;
    }

    FakeResult cells(Cell... inReadingOrder) {
        cells.addAll(List.of(inReadingOrder));
        return this;
    }

    private int ordinal(int[] pos) {
        int ordinal = 0;
        int factor = 1;
        for (int i = 0; i < pos.length; i++) {
            ordinal += pos[i] * factor;
            factor *= axes.get(i).size();
        }
        return ordinal;
    }

    @Override
    public Query getQuery() {
        return null;
    }

    @Override
    public Axis[] getAxes() {
        return axes.stream().map(FakeAxis::new).toArray(Axis[]::new);
    }

    @Override
    public Axis getSlicerAxis() {
        return new FakeAxis(slicer);
    }

    @Override
    public Cell getCell(int[] pos) {
        return cells.get(ordinal(pos));
    }

    @Override
    public void print(PrintWriter pw) {
    }

    @Override
    public void close() {
    }

    @Override
    public Execution getExecution() {
        return null;
    }

    @Override
    public Member[] getCellMembers(int[] coordinates) {
        return new Member[0];
    }

    CellSet asCellSet() {
        return new FakeCellSet();
    }

    private record FakeAxis(List<Position> getPositions) implements Axis {

        @Override
        public TupleList getTupleList() {
            return null;
        }
    }

    private static final class FakePosition extends AbstractList<Member> implements Position {

        private final List<Member> members;

        FakePosition(List<Member> members) {
            this.members = members;
        }

        @Override
        public Member get(int index) {
            return members.get(index);
        }

        @Override
        public int size() {
            return members.size();
        }

        @Override
        public List<Member> getMembers() {
            return members;
        }
    }

    private final class FakeCellSet implements CellSet {

        @Override
        public CellSetMetaData getMetaData() {
            return null;
        }

        @Override
        public List<CellSetAxis> getAxes() {
            List<CellSetAxis> list = new ArrayList<>();
            for (int i = 0; i < axes.size(); i++) {
                list.add(new FakeCellSetAxis(IAxis.Factory.forOrdinal(i), axes.get(i), this));
            }
            return list;
        }

        @Override
        public CellSetAxis getFilterAxis() {
            return new FakeCellSetAxis(IAxis.FILTER, slicer, this);
        }

        @Override
        public Cell getCell(List<Integer> pos) {
            return FakeResult.this.getCell(pos.stream().mapToInt(Integer::intValue).toArray());
        }

        @Override
        public Statement getStatement() {
            return null;
        }

        @Override
        public void close() {
        }

        @Override
        public void execute() {
        }
    }

    private record FakeCellSetAxis(IAxis getAxisOrdinal, List<Position> getPositions, CellSet getCellSet)
            implements CellSetAxis {

        @Override
        public CellSetAxisMetaData getAxisMetaData() {
            return null;
        }

        @Override
        public int getPositionCount() {
            return getPositions.size();
        }

        @Override
        public ListIterator<Position> iterator() {
            return getPositions.listIterator();
        }
    }
}
