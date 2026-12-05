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
package org.eclipse.daanse.olap.testkit.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.Axis;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.testkit.result.AxisView;
import org.eclipse.daanse.olap.testkit.result.CellView;
import org.eclipse.daanse.olap.testkit.result.MemberView;
import org.eclipse.daanse.olap.testkit.result.PositionView;
import org.eclipse.daanse.olap.testkit.result.QueryOutcome;
import org.eclipse.daanse.olap.testkit.result.ResultView;

/**
 * The result of a statement in words, in one line, so that the answers of a quiz can be told apart and a reader sees
 * what each gives:
 * <ul>
 * <li>a statement that fails: {@code fails};</li>
 * <li>every axis empty: {@code (none)};</li>
 * <li>some axes empty, others not (names only): the captions of the positions, {@code Berlin; Jena; Paris};</li>
 * <li>no axis of more than one position: the one row with its cell, {@code DE 30}, where the statement has rows; the
 * cell alone, {@code 70}, where it has none;</li>
 * <li>one axis of several positions: caption and cell of each, {@code DE 30; FR 40} -- the columns marked
 * {@code (across) } where the result has rows as well;</li>
 * <li>several such axes: a row per combination of all but the first, {@code DE: Amount 30, Double 60; FR: ...};</li>
 * <li>more than five entries: the first five, then {@code ; … (n more)}.</li>
 * </ul>
 * A cell reads as its formatted value, {@code (empty)} or {@code #ERR}; a position as the captions of its members joined
 * by {@code " / "}, leaving out a member that is the same in every position of its axis. A question of structure
 * ({@link Ask#byUniqueName}) reads its positions by the unique names of their members instead, in the form a statement
 * writes them, the names from the top level down ({@code [Store].[Store].[DE].[Berlin]}), the same in every art: which
 * members an answer gives is its result, and a caption may stand under two parents.
 */
public final class AnswerText {

    /** Entries shown before the rest is counted. */
    public static final int ROWS = 5;
    /** The result of a statement that fails. */
    public static final String FAILS = "fails";

    private static final String CONTEXT_STACK = "; context stack is";

    private AnswerText() {
    }

    /** A member of a position: what tells it apart, and what a reader sees. */
    private record Name(String uniqueName, String caption) {
    }

    /** A result read once: per axis its positions, per position its members; the cells in reading order. */
    private record Grid(List<List<List<Name>>> axes, List<String> cells) {
    }

    /**
     * The result of the right answer in words, read from the engine's result: captions, unique names and cells only,
     * so that no member property is asked and nothing runs that a test counts.
     */
    public static String of(Result result) {
        return of(result, false);
    }

    /** The result of the right answer in words, its members by unique name where {@code uniqueNames} says so. */
    static String of(Result result, boolean uniqueNames) {
        Axis[] axes = result.getAxes();
        List<List<List<Name>>> read = new ArrayList<>();
        int[] sizes = new int[axes.length];
        for (int i = 0; i < axes.length; i++) {
            List<List<Name>> positions = new ArrayList<>();
            for (Position position : axes[i].getPositions()) {
                List<Name> members = new ArrayList<>();
                for (Member member : position) {
                    members.add(new Name(member.getUniqueName(), uniqueNames ? path(member) : member.getCaption()));
                }
                positions.add(members);
            }
            sizes[i] = positions.size();
            read.add(positions);
        }
        List<String> cells = new ArrayList<>();
        long count = 1;
        for (int size : sizes) {
            count *= size;
        }
        int[] at = new int[axes.length];
        for (long n = 0; n < count; n++) {
            cells.add(cell(result.getCell(at.clone())));
            for (int i = 0; i < at.length; i++) {
                if (++at[i] < sizes[i]) {
                    break;
                }
                at[i] = 0;
            }
        }
        return words(new Grid(read, cells));
    }

    /** The result of an answer run apart from the test ({@code MdxRun}) in words. */
    public static String of(ResultView view) {
        return of(view, false);
    }

    private static String of(ResultView view, boolean uniqueNames) {
        List<List<List<Name>>> read = new ArrayList<>();
        for (AxisView axis : view.axes()) {
            List<List<Name>> positions = new ArrayList<>();
            for (PositionView position : axis.positions()) {
                List<Name> members = new ArrayList<>();
                for (MemberView member : position.members()) {
                    members.add(new Name(member.uniqueName(),
                            uniqueNames ? member.pathName(member.isAll()) : member.caption()));
                }
                positions.add(members);
            }
            read.add(positions);
        }
        List<String> cells = new ArrayList<>();
        for (CellView cell : view.cells()) {
            cells.add(cell(cell));
        }
        return words(new Grid(read, cells));
    }

    /**
     * The unique name of a member in the form a statement writes it: its hierarchy, then the names from the
     * top level down, the All member's only where it is the member ({@link MemberView#pathName}); the arts
     * each form a unique name their own way, the path is the same in both.
     */
    private static String path(Member member) {
        List<String> names = new ArrayList<>();
        for (Member m = member; m != null; m = m.getParentMember()) {
            if (m.isAll() && m != member) {
                break;
            }
            names.add(0, m.getName());
        }
        StringBuilder path = new StringBuilder(member.getHierarchy().getUniqueName());
        for (String name : names) {
            path.append(".[").append(name.replace("]", "]]")).append(']');
        }
        return path.toString();
    }

    /** {@link #FAILS} for a statement that failed, else its result in words. */
    public static String of(QueryOutcome outcome) {
        return of(outcome, false);
    }

    /** {@link #FAILS} for a statement that failed, else its result in words, by unique name where so told. */
    static String of(QueryOutcome outcome, boolean uniqueNames) {
        return outcome.view().map(view -> of(view, uniqueNames)).orElse(FAILS);
    }

    /**
     * The message a failure gives a reader: the innermost throwable that has one, without the context stack the
     * engine appends.
     */
    public static String message(Throwable failure) {
        String message = null;
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable t = failure; t != null && seen.add(t); t = t.getCause()) {
            if (t.getMessage() != null && !t.getMessage().isBlank()) {
                message = t.getMessage();
            }
        }
        if (message == null) {
            return failure == null ? "" : failure.getClass().getSimpleName();
        }
        int stack = message.indexOf(CONTEXT_STACK);
        return (stack < 0 ? message : message.substring(0, stack)).strip();
    }

    private static String cell(Cell cell) {
        if (cell.isError()) {
            return "#ERR";
        }
        Object value = cell.getValue();
        if (cell.isNull() || value == null) {
            return "(empty)";
        }
        String formatted = cell.getFormattedValue();
        return formatted == null || formatted.isBlank() ? show(value) : formatted;
    }

    private static String cell(CellView cell) {
        if (cell.isError()) {
            return "#ERR";
        }
        if (cell.isEmpty()) {
            return "(empty)";
        }
        return cell.formattedValue().isBlank() ? show(cell.value()) : cell.formattedValue();
    }

    private static String show(Object value) {
        return value instanceof String text ? "\"" + text + "\"" : String.valueOf(value);
    }

    private static String words(Grid grid) {
        List<List<List<Name>>> axes = grid.axes();
        if (axes.isEmpty()) {
            return grid.cells().isEmpty() ? "(none)" : grid.cells().get(0);
        }
        List<Integer> empty = new ArrayList<>();
        List<Integer> varying = new ArrayList<>();
        for (int i = 0; i < axes.size(); i++) {
            if (axes.get(i).isEmpty()) {
                empty.add(i);
            } else if (axes.get(i).size() > 1) {
                varying.add(i);
            }
        }
        if (empty.size() == axes.size()) {
            return "(none)";
        }
        if (!empty.isEmpty()) {
            // names only: the positions of the axes that have any
            List<String> names = new ArrayList<>();
            for (int i = 0; i < axes.size(); i++) {
                List<String> captions = captions(axes.get(i));
                names.addAll(captions);
            }
            return shortened(names);
        }
        if (varying.isEmpty()) {
            // one row keeps its name: a question of which one is answered by the name as much as by the value
            return axes.size() > 1 ? captions(axes.get(1)).get(0) + " " + grid.cells().get(0) : grid.cells().get(0);
        }
        if (varying.size() == 1) {
            int axis = varying.get(0);
            List<String> captions = captions(axes.get(axis));
            List<String> entries = new ArrayList<>();
            int[] sizes = sizes(axes);
            for (int p = 0; p < captions.size(); p++) {
                int[] at = new int[axes.size()];
                at[axis] = p;
                entries.add(captions.get(p) + " " + grid.cells().get(ordinal(at, sizes)));
            }
            String across = axis == 0 && axes.size() > 1 ? "(across) " : "";
            return across + shortened(entries);
        }
        // a grid: the first varying axis inside a row, the others make the rows, the lower axis turning fastest
        int inner = varying.get(0);
        List<Integer> outer = varying.subList(1, varying.size());
        int[] sizes = sizes(axes);
        List<String> innerCaptions = captions(axes.get(inner));
        List<List<String>> outerCaptions = new ArrayList<>();
        for (int axis : outer) {
            outerCaptions.add(captions(axes.get(axis)));
        }
        List<String> rows = new ArrayList<>();
        int[] at = new int[axes.size()];
        boolean more = true;
        while (more) {
            List<String> rowName = new ArrayList<>();
            for (int k = 0; k < outer.size(); k++) {
                rowName.add(outerCaptions.get(k).get(at[outer.get(k)]));
            }
            List<String> parts = new ArrayList<>();
            for (int c = 0; c < innerCaptions.size(); c++) {
                at[inner] = c;
                parts.add(innerCaptions.get(c) + " " + grid.cells().get(ordinal(at, sizes)));
            }
            at[inner] = 0;
            rows.add(String.join(" / ", rowName) + ": " + String.join(", ", parts));
            more = false;
            for (int axis : outer) {
                if (++at[axis] < sizes[axis]) {
                    more = true;
                    break;
                }
                at[axis] = 0;
            }
        }
        return shortened(rows);
    }

    private static int[] sizes(List<List<List<Name>>> axes) {
        return axes.stream().mapToInt(List::size).toArray();
    }

    /** The number of the cell at {@code at} in reading order, the first axis turning fastest. */
    private static int ordinal(int[] at, int[] sizes) {
        int ordinal = 0;
        int factor = 1;
        for (int i = 0; i < at.length; i++) {
            ordinal += at[i] * factor;
            factor *= sizes[i];
        }
        return ordinal;
    }

    /**
     * The captions of an axis' positions; a member that is the same in every position is left out, unless nothing
     * would be left.
     */
    private static List<String> captions(List<List<Name>> positions) {
        if (positions.isEmpty()) {
            return List.of();
        }
        int slots = positions.get(0).size();
        List<Integer> kept = new ArrayList<>();
        for (int s = 0; s < slots; s++) {
            String first = positions.get(0).get(s).uniqueName();
            final int slot = s;
            boolean same = positions.size() > 1
                    && positions.stream().allMatch(p -> p.size() > slot && p.get(slot).uniqueName().equals(first));
            if (!same) {
                kept.add(s);
            }
        }
        if (kept.isEmpty()) {
            for (int s = 0; s < slots; s++) {
                kept.add(s);
            }
        }
        List<String> captions = new ArrayList<>();
        for (List<Name> position : positions) {
            List<String> names = new ArrayList<>();
            for (int s : kept) {
                if (s < position.size()) {
                    names.add(position.get(s).caption());
                }
            }
            captions.add(String.join(" / ", names));
        }
        return captions;
    }

    private static String shortened(List<String> entries) {
        if (entries.size() <= ROWS) {
            return String.join("; ", entries);
        }
        return String.join("; ", entries.subList(0, ROWS)) + "; … (" + (entries.size() - ROWS) + " more)";
    }
}
