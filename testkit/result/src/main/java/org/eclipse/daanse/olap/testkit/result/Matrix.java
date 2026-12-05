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
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.testkit.result.ComparisonReport.Verdict;

/**
 * Renders a result as text matrices, rows down and columns across, one matrix per position of the higher axes,
 * each cell marked as passed, failed or not checked, for example {@code Matrix.render(view, marks)}.
 */
final class Matrix {

    static final int MAX_ROWS = 50;
    static final int MAX_COLUMNS = 12;
    static final int MAX_PAGES = 10;
    static final int MAX_FIELD = 40;

    record Mark(Verdict verdict, String expected) {
    }

    private Matrix() {
    }

    static String render(ResultView view, Map<Coord, Mark> marks) {
        int[] sizes = view.sizes();
        if (Arrays.stream(sizes).anyMatch(size -> size == 0)) {
            return "(no cells: " + view.axisNames() + " have sizes " + Arrays.toString(sizes) + ")\n";
        }
        StringBuilder out = new StringBuilder();
        int higher = Math.max(0, sizes.length - 2);
        List<Coord> pages = ResultView.allCoords(Arrays.copyOfRange(sizes, Math.min(2, sizes.length), sizes.length));
        int shown = 0;
        int hidden = 0;
        for (Coord page : pages) {
            if (higher > 0 && !marks.isEmpty() && !pageHasMarks(page, marks)) {
                hidden++;
                continue;
            }
            if (shown == MAX_PAGES) {
                hidden++;
                continue;
            }
            if (higher > 0) {
                out.append(pageTitle(view, page)).append('\n');
            }
            out.append(renderPage(view, page, marks, sizes));
            shown++;
        }
        if (hidden > 0) {
            out.append("(").append(hidden).append(" more pages not shown)\n");
        }
        return out.toString();
    }

    private static boolean pageHasMarks(Coord page, Map<Coord, Mark> marks) {
        return marks.keySet().stream().anyMatch(c -> c.positions().subList(2, c.size()).equals(page.positions()));
    }

    private static String pageTitle(ResultView view, Coord page) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < page.size(); i++) {
            AxisView axis = view.axes().get(i + 2);
            parts.add(axis.name() + " = " + axis.position(page.on(i)).names());
        }
        return String.join(", ", parts);
    }

    private static String renderPage(ResultView view, Coord page, Map<Coord, Mark> marks, int[] sizes) {
        int columns = sizes.length == 0 ? 1 : sizes[0];
        int rows = sizes.length < 2 ? 1 : sizes[1];
        List<List<String>> lines = new ArrayList<>();
        List<String> header = new ArrayList<>();
        header.add("");
        for (int c = 0; c < Math.min(columns, MAX_COLUMNS); c++) {
            header.add(sizes.length == 0 ? "" : view.axes().get(0).position(c).names());
        }
        lines.add(header);
        for (int r = 0; r < Math.min(rows, MAX_ROWS); r++) {
            List<String> line = new ArrayList<>();
            line.add(sizes.length < 2 ? "" : view.axes().get(1).position(r).names());
            for (int c = 0; c < Math.min(columns, MAX_COLUMNS); c++) {
                Coord coord = coordOf(c, r, page, sizes.length);
                line.add(field(view.cell(coord).orElseThrow(), marks.get(coord), marks.isEmpty()));
            }
            lines.add(line);
        }
        StringBuilder out = new StringBuilder(table(lines));
        if (columns > MAX_COLUMNS) {
            out.append("  (").append(columns - MAX_COLUMNS).append(" more columns not shown)\n");
        }
        if (rows > MAX_ROWS) {
            out.append("  (").append(rows - MAX_ROWS).append(" more rows not shown)\n");
        }
        return out.toString();
    }

    private static Coord coordOf(int column, int row, Coord page, int axisCount) {
        int[] positions = new int[axisCount];
        if (axisCount > 0) {
            positions[0] = column;
        }
        if (axisCount > 1) {
            positions[1] = row;
        }
        for (int i = 2; i < axisCount; i++) {
            positions[i] = page.on(i - 2);
        }
        return Coord.of(positions);
    }

    private static String field(CellView cell, Mark mark, boolean plain) {
        String actual = cut(cell.shortText());
        if (plain) {
            return actual;
        }
        if (mark == null) {
            return "· " + actual;
        }
        return switch (mark.verdict()) {
        case PASSED -> "✓ " + actual;
        case FAILED -> "✗ exp=" + cut(mark.expected()) + " act=" + actual;
        case SKIPPED -> "· " + actual;
        };
    }

    private static String cut(String text) {
        return text.length() <= MAX_FIELD ? text : text.substring(0, MAX_FIELD - 1) + "…";
    }

    private static String table(List<List<String>> lines) {
        int[] width = new int[lines.get(0).size()];
        for (List<String> line : lines) {
            for (int i = 0; i < line.size(); i++) {
                width[i] = Math.max(width[i], line.get(i).length());
            }
        }
        StringBuilder out = new StringBuilder();
        for (List<String> line : lines) {
            StringBuilder text = new StringBuilder("  ");
            for (int i = 0; i < line.size(); i++) {
                text.append(i == 0 ? "" : "   ").append(pad(line.get(i), width[i]));
            }
            out.append(text.toString().stripTrailing()).append('\n');
        }
        return out.toString();
    }

    private static String pad(String text, int width) {
        return text + " ".repeat(Math.max(0, width - text.length()));
    }
}
