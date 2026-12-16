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

import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.Axis;
import org.eclipse.daanse.olap.api.result.Position;
import org.eclipse.daanse.olap.api.result.Result;

/**
 * The result of an MDX query as a table, for code that wants the data and not the axes. A row is
 * a position of the ROWS axis: first a column per hierarchy on it, named like the hierarchy and
 * holding the member name, then a column per position of the COLUMNS axis, named by its members
 * and holding the cell value. A query without a ROWS axis gives one row.
 *
 * <pre>{@code
 * QueryTable table = QueryTable.of(connection, "SELECT {[Measures].[Amount]} ON 0, [Store].[City].Members ON 1 FROM [Sales]");
 * List<CitySales> sales = table.as(CitySales.class);   // record CitySales(String store, double amount)
 * }</pre>
 */
public final class QueryTable {

    private final List<String> columns;
    private final List<List<Object>> rows;

    private QueryTable(List<String> columns, List<List<Object>> rows) {
        this.columns = List.copyOf(columns);
        this.rows = rows;
    }

    /** Runs the query and lays its result out as a table. */
    public static QueryTable of(Connection connection, String mdx) {
        Result result = connection.execute(connection.parseQuery(mdx));
        try {
            return of(result);
        } finally {
            result.close();
        }
    }

    public static QueryTable of(Result result) {
        Axis[] axes = result.getAxes();
        if (axes.length > 2) {
            throw new IllegalArgumentException("A table has two axes, the query has " + axes.length);
        }
        List<Position> across = axes.length == 0 ? List.of() : axes[0].getPositions();
        List<Position> down = axes.length < 2 ? List.of() : axes[1].getPositions();
        List<String> columns = new ArrayList<>();
        if (!down.isEmpty()) {
            for (Member member : down.get(0)) {
                columns.add(member.getHierarchy().getName());
            }
        }
        for (Position position : across) {
            columns.add(String.join(" / ", position.stream().map(Member::getName).toList()));
        }
        List<List<Object>> rows = new ArrayList<>();
        int rowCount = axes.length < 2 ? 1 : down.size();
        for (int r = 0; r < rowCount; r++) {
            List<Object> row = new ArrayList<>();
            if (axes.length == 2) {
                for (Member member : down.get(r)) {
                    row.add(member.getName());
                }
            }
            for (int c = 0; c < across.size(); c++) {
                Object value = result.getCell(axes.length == 2 ? new int[] { c, r } : new int[] { c }).getValue();
                row.add(value instanceof Throwable ? null : value);
            }
            if (axes.length == 0) {
                row.add(result.getCell(new int[0]).getValue());
            }
            rows.add(row);
        }
        if (axes.length == 0) {
            columns.add("value");
        }
        return new QueryTable(columns, rows);
    }

    public List<String> columns() {
        return columns;
    }

    /** Every row as a map from column name to value, in the order of the columns. */
    public List<Map<String, Object>> rows() {
        List<Map<String, Object>> maps = new ArrayList<>();
        for (List<Object> row : rows) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (int i = 0; i < columns.size(); i++) {
                map.put(columns.get(i), row.get(i));
            }
            maps.add(map);
        }
        return maps;
    }

    /**
     * Every row as a record. A component takes the column of its name, compared without case, spaces
     * and punctuation, so that {@code orderDate} finds "Order Date"; numbers are converted to the
     * number type of the component.
     */
    public <R extends Record> List<R> as(Class<R> type) {
        RecordComponent[] components = type.getRecordComponents();
        int[] index = new int[components.length];
        Class<?>[] types = new Class<?>[components.length];
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            index[i] = -1;
            for (int c = 0; c < columns.size(); c++) {
                if (plain(columns.get(c)).equals(plain(components[i].getName()))) {
                    index[i] = c;
                }
            }
            if (index[i] < 0) {
                throw new IllegalArgumentException("No column for " + type.getSimpleName() + "." + components[i].getName()
                        + "; the columns are " + columns);
            }
        }
        List<R> records = new ArrayList<>();
        try {
            var constructor = type.getDeclaredConstructor(types);
            constructor.setAccessible(true);
            for (List<Object> row : rows) {
                Object[] arguments = new Object[components.length];
                for (int i = 0; i < components.length; i++) {
                    arguments[i] = convert(row.get(index[i]), types[i]);
                }
                records.add(constructor.newInstance(arguments));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("Cannot build " + type.getName(), e);
        }
        return records;
    }

    private static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static Object convert(Object value, Class<?> type) {
        if (value == null) {
            if (type == double.class || type == float.class) {
                return type == double.class ? (Object) Double.NaN : (Object) Float.NaN;
            }
            return type.isPrimitive() ? (type == boolean.class ? (Object) Boolean.FALSE : zero(type)) : null;
        }
        if (value instanceof Number number) {
            if (type == double.class || type == Double.class) {
                return number.doubleValue();
            }
            if (type == long.class || type == Long.class) {
                return number.longValue();
            }
            if (type == int.class || type == Integer.class) {
                return number.intValue();
            }
            if (type == BigDecimal.class) {
                return new BigDecimal(number.toString());
            }
        }
        return type == String.class ? String.valueOf(value) : value;
    }

    private static Object zero(Class<?> type) {
        return type == long.class ? (Object) 0L : type == int.class ? (Object) 0 : (Object) (short) 0;
    }

    /** The table as CSV with a header line; a field with a comma, a quote or a line break is quoted. */
    public String csv() {
        StringBuilder out = new StringBuilder();
        out.append(String.join(",", columns.stream().map(QueryTable::csvField).toList())).append('\n');
        for (List<Object> row : rows) {
            out.append(String.join(",", row.stream().map(v -> v == null ? "" : csvField(String.valueOf(v))).toList()))
                    .append('\n');
        }
        return out.toString();
    }

    private static String csvField(String text) {
        return text.matches("(?s).*[,\"\n\r].*") ? '"' + text.replace("\"", "\"\"") + '"' : text;
    }

    /** The table as a JSON array of objects. */
    public String json() {
        StringBuilder out = new StringBuilder("[");
        for (int r = 0; r < rows.size(); r++) {
            out.append(r == 0 ? "" : ",").append('{');
            for (int c = 0; c < columns.size(); c++) {
                Object value = rows.get(r).get(c);
                out.append(c == 0 ? "" : ",").append(jsonText(columns.get(c))).append(':')
                        .append(value == null ? "null"
                                : value instanceof Number || value instanceof Boolean ? String.valueOf(value)
                                        : jsonText(String.valueOf(value)));
            }
            out.append('}');
        }
        return out.append(']').toString();
    }

    private static String jsonText(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
            case '"' -> out.append("\\\"");
            case '\\' -> out.append("\\\\");
            case '\n' -> out.append("\\n");
            case '\r' -> out.append("\\r");
            case '\t' -> out.append("\\t");
            default -> {
                if (c < 0x20) {
                    out.append(String.format("\\u%04x", (int) c));
                } else {
                    out.append(c);
                }
            }
            }
        }
        return out.append('"').toString();
    }

    /** The table for a console: columns padded to their widest value. */
    @Override
    public String toString() {
        int[] width = new int[columns.size()];
        List<List<String>> text = new ArrayList<>();
        text.add(columns);
        for (List<Object> row : rows) {
            text.add(row.stream().map(v -> v == null ? "" : String.valueOf(v)).toList());
        }
        for (List<String> line : text) {
            for (int i = 0; i < line.size(); i++) {
                width[i] = Math.max(width[i], line.get(i).length());
            }
        }
        StringBuilder out = new StringBuilder();
        for (List<String> line : text) {
            for (int i = 0; i < line.size(); i++) {
                out.append(i == 0 ? "" : "  ").append(String.format("%-" + width[i] + "s", line.get(i)));
            }
            out.append('\n');
        }
        return out.toString();
    }
}
