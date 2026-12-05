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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.Property.StandardCellProperty;

/**
 * What one cell showed when the result was read, for example
 * {@code view.cell(Coord.of(0, 1)).formattedValue()} is {@code "1,234.50"}.
 *
 * @param coord          the position of the cell on each axis
 * @param ordinal        the number of the cell in reading order, COLUMNS counting fastest
 * @param state          value, empty or error
 * @param value          the raw value, null for an empty or an error cell
 * @param formattedValue the formatted value, never null
 * @param formatString   the format string, null when the cell gives none
 * @param errorText      the message of the error of an error cell, null otherwise
 * @param errorType      the simple class name of the error of an error cell, null otherwise
 * @param properties     the standard cell properties and {@code DRILLTHROUGH_COUNT}, as the cell answers them
 */
public record CellView(Coord coord, int ordinal, CellState state, Object value, String formattedValue,
        String formatString, String errorText, String errorType, Map<String, Object> properties) {

    static final List<String> READ_PROPERTIES = readProperties();

    public CellView {
        properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
    }

    private static List<String> readProperties() {
        List<String> names = new ArrayList<>();
        for (StandardCellProperty property : StandardCellProperty.values()) {
            names.add(property.getName());
        }
        names.add("DRILLTHROUGH_COUNT");
        return List.copyOf(names);
    }

    static CellView of(Coord coord, int ordinal, Cell cell) {
        Object raw = cell.getValue();
        boolean error = cell.isError();
        CellState state = error ? CellState.ERROR : cell.isNull() || raw == null ? CellState.EMPTY : CellState.VALUE;
        Map<String, Object> properties = new LinkedHashMap<>();
        for (String name : READ_PROPERTIES) {
            try {
                properties.put(name, cell.getPropertyValue(name));
            } catch (RuntimeException unanswered) {
                properties.remove(name);
            }
        }
        Object format = properties.get("FORMAT_STRING");
        String formatString = format != null ? format.toString() : cell.getCachedFormatString();
        String formatted = cell.getFormattedValue();
        String errorText = null;
        String errorType = null;
        if (error) {
            errorText = raw instanceof Throwable t ? t.getMessage() : formatted;
            errorType = raw instanceof Throwable t ? t.getClass().getSimpleName() : null;
        }
        return new CellView(coord, ordinal, state, state == CellState.VALUE ? raw : null,
                formatted == null ? "" : formatted, formatString, errorText, errorType, properties);
    }

    public boolean isEmpty() {
        return state == CellState.EMPTY;
    }

    public boolean isError() {
        return state == CellState.ERROR;
    }

    /**
     * @return the value of a cell property as the cell answered it, null when it is not in the snapshot
     */
    public Object property(String name) {
        return properties.get(name);
    }

    /**
     * @return a short text of what the cell holds: the formatted value, the raw value, {@code (empty)} or
     *         {@code #ERR}
     */
    public String shortText() {
        return switch (state) {
        case ERROR -> "#ERR";
        case EMPTY -> formattedValue.isEmpty() ? "(empty)" : "(empty) " + formattedValue;
        case VALUE -> formattedValue.isEmpty() ? Values.show(value) : formattedValue;
        };
    }

    /**
     * @return the full text of what the cell holds, with type and formatted value
     */
    public String describe() {
        return switch (state) {
        case ERROR -> "ERROR \"" + errorText + "\"" + (errorType == null ? "" : " (" + errorType + ")");
        case EMPTY -> "EMPTY (formatted \"" + formattedValue + "\")";
        case VALUE -> Values.show(value) + " (" + value.getClass().getSimpleName() + ", formatted \"" + formattedValue
                + "\")";
        };
    }
}
