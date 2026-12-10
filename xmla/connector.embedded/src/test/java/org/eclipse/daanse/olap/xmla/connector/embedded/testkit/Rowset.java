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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.xmla.connector.embedded.testkit;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;

/**
 * The answer to one Discover as readable rows, shown as a table, for example
 * {@code xmla.discover("MDSCHEMA_CUBES", Map.of()).column("CUBE_NAME")} is {@code [Sales, Stock]}.
 *
 * @param requestType the rowset asked for
 * @param rows        the rows in the order the connector sent them
 */
public record Rowset(String requestType, List<XmlaRow> rows) {

    private static final int WIDEST_CELL = 60;

    public Rowset {
        rows = List.copyOf(rows);
    }

    static Rowset of(String requestType, List<EObject> answered) {
        return new Rowset(requestType, answered.stream().map(XmlaRow::of).toList());
    }

    public int size() {
        return rows.size();
    }

    public XmlaRow row(int index) {
        return rows.get(index);
    }

    /** The values of one column in row order, {@code null} where a row does not carry it. */
    public List<Object> column(String name) {
        List<Object> values = new ArrayList<>();
        for (XmlaRow row : rows) {
            values.add(row.get(name));
        }
        return values;
    }

    /** The columns any row carries, in the order they first appear. */
    public List<String> columnNames() {
        Set<String> names = new LinkedHashSet<>();
        rows.forEach(row -> names.addAll(row.columns().keySet()));
        return List.copyOf(names);
    }

    /** The rows as a table, a column no row carries left out and a missing value shown as a dot. */
    public String table() {
        List<String> names = columnNames();
        if (rows.isEmpty()) {
            return requestType + ": no rows";
        }
        List<List<String>> lines = new ArrayList<>();
        lines.add(names);
        for (XmlaRow row : rows) {
            List<String> line = new ArrayList<>();
            for (String name : names) {
                line.add(row.has(name) ? cut(String.valueOf(row.get(name))) : ".");
            }
            lines.add(line);
        }
        int[] widths = new int[names.size()];
        for (List<String> line : lines) {
            for (int i = 0; i < line.size(); i++) {
                widths[i] = Math.max(widths[i], line.get(i).length());
            }
        }
        StringBuilder table = new StringBuilder(requestType).append(": ").append(rows.size()).append(" rows\n");
        for (List<String> line : lines) {
            for (int i = 0; i < line.size(); i++) {
                table.append(i == 0 ? "| " : " | ").append(String.format("%-" + widths[i] + "s", line.get(i)));
            }
            table.append(" |\n");
        }
        return table.toString();
    }

    private static String cut(String text) {
        String flat = text.replace('\n', ' ');
        return flat.length() <= WIDEST_CELL ? flat : flat.substring(0, WIDEST_CELL - 3) + "...";
    }

    @Override
    public String toString() {
        return table();
    }
}
