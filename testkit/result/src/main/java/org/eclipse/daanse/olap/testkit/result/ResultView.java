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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.Axis;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.CellSetAxis;
import org.eclipse.daanse.olap.api.result.IAxis;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Result;

/**
 * A result read once and then kept unchanged: its axes, its slicer and every cell with coordinate, state, value,
 * formatted value, format string and cell properties, for example
 * {@code ResultView.of(result).cell(Coord.of(0, 1)).value()}.
 */
public final class ResultView {

    static final String SLICER = "SLICER";

    private final List<AxisView> axes;
    private final AxisView slicer;
    private final List<CellView> cells;
    private final Map<Coord, CellView> cellsByCoord;

    private ResultView(List<AxisView> axes, AxisView slicer, List<CellView> cells) {
        this.axes = List.copyOf(axes);
        this.slicer = slicer;
        this.cells = List.copyOf(cells);
        Map<Coord, CellView> byCoord = new LinkedHashMap<>();
        for (CellView cell : cells) {
            byCoord.put(cell.coord(), cell);
        }
        this.cellsByCoord = byCoord;
    }

    /**
     * @return the snapshot of a result from {@code Connection.execute(Query)}
     */
    public static ResultView of(Result result) {
        Axis[] resultAxes = result.getAxes();
        List<AxisView> axes = new ArrayList<>();
        for (int i = 0; i < resultAxes.length; i++) {
            axes.add(new AxisView(IAxis.Factory.forOrdinal(i).name(), i, positions(resultAxes[i].getPositions())));
        }
        Axis slicerAxis = result.getSlicerAxis();
        AxisView slicer = new AxisView(SLICER, -1,
                slicerAxis == null ? List.of() : positions(slicerAxis.getPositions()));
        List<CellView> cells = new ArrayList<>();
        for (Coord coord : allCoords(sizes(axes))) {
            cells.add(CellView.of(coord, cells.size(), result.getCell(coord.toArray())));
        }
        return new ResultView(axes, slicer, cells);
    }

    /**
     * @return the snapshot of a cell set from {@code Statement.executeQuery(String)}
     */
    public static ResultView of(CellSet cellSet) {
        List<AxisView> axes = new ArrayList<>();
        int index = 0;
        for (CellSetAxis axis : cellSet.getAxes()) {
            IAxis ordinal = axis.getAxisOrdinal();
            String name = ordinal == null ? IAxis.Factory.forOrdinal(index).name() : ordinal.name();
            axes.add(new AxisView(name, index, positions(axis.getPositions())));
            index++;
        }
        CellSetAxis filter = cellSet.getFilterAxis();
        AxisView slicer = new AxisView(SLICER, -1, filter == null ? List.of() : positions(filter.getPositions()));
        List<CellView> cells = new ArrayList<>();
        for (Coord coord : allCoords(sizes(axes))) {
            cells.add(CellView.of(coord, cells.size(), cellSet.getCell(coord.positions())));
        }
        return new ResultView(axes, slicer, cells);
    }

    private static List<PositionView> positions(List<Position> positions) {
        List<PositionView> read = new ArrayList<>();
        for (Position position : positions) {
            List<MemberView> members = new ArrayList<>();
            for (Member member : position) {
                members.add(MemberView.of(member));
            }
            read.add(new PositionView(members));
        }
        return read;
    }

    private static int[] sizes(List<AxisView> axes) {
        return axes.stream().mapToInt(AxisView::size).toArray();
    }

    static List<Coord> allCoords(int[] sizes) {
        List<List<Integer>> allowed = new ArrayList<>();
        for (int size : sizes) {
            allowed.add(IntStream.range(0, size).boxed().toList());
        }
        return coords(allowed);
    }

    static List<Coord> coords(List<List<Integer>> allowedPerAxis) {
        List<Coord> result = new ArrayList<>();
        int axisCount = allowedPerAxis.size();
        if (allowedPerAxis.stream().anyMatch(List::isEmpty)) {
            return result;
        }
        int[] index = new int[axisCount];
        while (true) {
            int[] positions = new int[axisCount];
            for (int i = 0; i < axisCount; i++) {
                positions[i] = allowedPerAxis.get(i).get(index[i]);
            }
            result.add(Coord.of(positions));
            int axis = 0;
            while (axis < axisCount && ++index[axis] == allowedPerAxis.get(axis).size()) {
                index[axis] = 0;
                axis++;
            }
            if (axis == axisCount) {
                return result;
            }
        }
    }

    /**
     * @return the axes in the order of their ordinals, without the slicer
     */
    public List<AxisView> axes() {
        return axes;
    }

    public int axisCount() {
        return axes.size();
    }

    /**
     * @return the axis of this ordinal, empty when the result has no such axis
     */
    public Optional<AxisView> axis(int ordinal) {
        return ordinal >= 0 && ordinal < axes.size() ? Optional.of(axes.get(ordinal)) : Optional.empty();
    }

    /**
     * @return the slicer (filter axis), with no position when the query has none
     */
    public AxisView slicer() {
        return slicer;
    }

    /**
     * @return all cells in reading order, COLUMNS counting fastest
     */
    public List<CellView> cells() {
        return cells;
    }

    /**
     * @return the cell at this coordinate, empty when the coordinate lies outside the result
     */
    public Optional<CellView> cell(Coord coord) {
        return Optional.ofNullable(cellsByCoord.get(coord));
    }

    int[] sizes() {
        return sizes(axes);
    }

    /**
     * @return the cell named by its members and its coordinates, as {@code [Store=Berlin, Measures=Amount] (axes 0,1)}
     */
    public String describe(Coord coord) {
        List<String> parts = new ArrayList<>();
        for (int ordinal : readingOrderOfAxes()) {
            for (MemberView member : axes.get(ordinal).position(coord.on(ordinal)).members()) {
                parts.add(member.hierarchyName() + "=" + member.name());
            }
        }
        return "[" + String.join(", ", parts) + "] (axes " + coord + ")";
    }

    private List<Integer> readingOrderOfAxes() {
        List<Integer> order = new ArrayList<>();
        if (axes.size() > 1) {
            order.add(1);
        }
        if (!axes.isEmpty()) {
            order.add(0);
        }
        for (int i = 2; i < axes.size(); i++) {
            order.add(i);
        }
        return order;
    }

    CellAddress.Located select(List<MemberRef> refs) {
        List<List<Integer>> allowed = new ArrayList<>();
        for (AxisView axis : axes) {
            allowed.add(IntStream.range(0, axis.size()).boxed().collect(Collectors.toCollection(ArrayList::new)));
        }
        for (MemberRef ref : refs) {
            Resolved hierarchy = hierarchyOf(ref);
            if (hierarchy.problem != null) {
                return CellAddress.Located.problem(hierarchy.problem);
            }
            boolean onAnAxis = false;
            for (AxisView axis : axes) {
                if (!axis.hierarchies().contains(hierarchy.uniqueName)) {
                    continue;
                }
                onAnAxis = true;
                List<Integer> matching = new ArrayList<>();
                for (int p = 0; p < axis.size(); p++) {
                    if (memberOf(axis.position(p), hierarchy.uniqueName).filter(ref::isMatchedBy).isPresent()) {
                        matching.add(p);
                    }
                }
                if (matching.isEmpty()) {
                    return CellAddress.Located.problem("no member " + ref + " of " + hierarchy.uniqueName + " on "
                            + axis.name() + "; there are " + membersOf(axis, hierarchy.uniqueName));
                }
                allowed.get(axis.ordinal()).retainAll(matching);
            }
            if (!onAnAxis && slicer.members().stream()
                    .noneMatch(m -> hierarchy.uniqueName.equals(m.hierarchyUniqueName()) && ref.isMatchedBy(m))) {
                return CellAddress.Located.problem(ref + " is neither on an axis nor in the slicer "
                        + slicer.uniqueNames());
            }
        }
        List<Coord> found = coords(allowed);
        if (found.isEmpty()) {
            return CellAddress.Located.problem("no cell has all of " + refs);
        }
        return CellAddress.Located.at(found);
    }

    CellAddress.Located selectByNames(String row, String column) {
        if (axes.size() != 2) {
            return CellAddress.Located.problem("a cell by row and column name needs 2 axes, the result has "
                    + axes.size() + " " + axisNames());
        }
        Optional<String> rowProblem = uniquePosition(axes.get(1), row).problem();
        if (rowProblem.isPresent()) {
            return CellAddress.Located.problem(rowProblem.get());
        }
        Optional<String> columnProblem = uniquePosition(axes.get(0), column).problem();
        if (columnProblem.isPresent()) {
            return CellAddress.Located.problem(columnProblem.get());
        }
        return CellAddress.Located.at(List.of(Coord.of(uniquePosition(axes.get(0), column).index(),
                uniquePosition(axes.get(1), row).index())));
    }

    CellAddress.Located selectPosition(int axisOrdinal, String name) {
        if (axisOrdinal >= axes.size()) {
            return CellAddress.Located.problem("the result has no axis " + IAxis.Factory.forOrdinal(axisOrdinal).name()
                    + ", it has " + axisNames());
        }
        PositionIndex found = uniquePosition(axes.get(axisOrdinal), name);
        if (found.problem().isPresent()) {
            return CellAddress.Located.problem(found.problem().get());
        }
        List<List<Integer>> allowed = new ArrayList<>();
        for (AxisView axis : axes) {
            allowed.add(axis.ordinal() == axisOrdinal ? List.of(found.index())
                    : IntStream.range(0, axis.size()).boxed().toList());
        }
        return CellAddress.Located.at(coords(allowed));
    }

    private record PositionIndex(int index, Optional<String> problem) {
    }

    private static PositionIndex uniquePosition(AxisView axis, String name) {
        List<Integer> matching = IntStream.range(0, axis.size()).filter(p -> axis.position(p).isCalled(name)).boxed()
                .toList();
        if (matching.isEmpty()) {
            return new PositionIndex(-1, Optional.of("no position \"" + name + "\" on " + axis.name()
                    + "; there are " + axis.names()));
        }
        if (matching.size() > 1) {
            return new PositionIndex(-1, Optional.of("\"" + name + "\" names " + matching.size() + " positions on "
                    + axis.name() + " " + matching.stream().map(p -> axis.position(p).uniqueNames()).toList()));
        }
        return new PositionIndex(matching.get(0), Optional.empty());
    }

    String ambiguity(List<Coord> coords) {
        String shown = coords.stream().limit(5).map(this::describe).collect(Collectors.joining(", "));
        return "ambiguous: " + coords.size() + " cells match: " + shown + (coords.size() > 5 ? ", ..." : "");
    }

    List<String> axisNames() {
        return axes.stream().map(AxisView::name).toList();
    }

    private record Resolved(String uniqueName, String problem) {
    }

    private Resolved hierarchyOf(MemberRef ref) {
        List<MemberView> everyMember = new ArrayList<>();
        axes.forEach(axis -> everyMember.addAll(axis.members()));
        everyMember.addAll(slicer.members());
        if (ref.isByUniqueName()) {
            Set<String> hierarchies = everyMember.stream().filter(ref::isMatchedBy)
                    .map(MemberView::hierarchyUniqueName).collect(Collectors.toCollection(LinkedHashSet::new));
            if (hierarchies.isEmpty()) {
                return new Resolved(null, "no member " + ref + " on any axis or in the slicer");
            }
            return new Resolved(hierarchies.iterator().next(), null);
        }
        for (HierarchyMatch match : HierarchyMatch.values()) {
            Set<String> hierarchies = everyMember.stream().filter(m -> match.matches(m, ref.hierarchy()))
                    .map(MemberView::hierarchyUniqueName).collect(Collectors.toCollection(LinkedHashSet::new));
            if (hierarchies.size() == 1) {
                return new Resolved(hierarchies.iterator().next(), null);
            }
            if (hierarchies.size() > 1) {
                return new Resolved(null, "ambiguous: \"" + ref.hierarchy() + "\" names the hierarchies "
                        + hierarchies + "; name one by its unique name");
            }
        }
        Set<String> present = everyMember.stream().map(MemberView::hierarchyUniqueName)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new Resolved(null, "no hierarchy \"" + ref.hierarchy() + "\" in the result; there are " + present);
    }

    private static Optional<MemberView> memberOf(PositionView position, String hierarchyUniqueName) {
        return position.members().stream().filter(m -> hierarchyUniqueName.equals(m.hierarchyUniqueName()))
                .findFirst();
    }

    private static List<String> membersOf(AxisView axis, String hierarchyUniqueName) {
        return axis.positions().stream().map(p -> memberOf(p, hierarchyUniqueName)).flatMap(Optional::stream)
                .map(MemberView::name).distinct().toList();
    }

    @Override
    public String toString() {
        return Matrix.render(this, Map.of());
    }
}
