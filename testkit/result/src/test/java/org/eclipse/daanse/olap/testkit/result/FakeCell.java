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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.element.OlapElement;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.DrillThroughRows;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.slf4j.Logger;

/**
 * A cell with a fixed value, formatted value and properties, for example
 * {@code FakeCell.value(10, "10.00").with("FORE_COLOR", "255")}.
 */
final class FakeCell implements Cell {

    private final Object value;
    private final boolean error;
    private final String formatted;
    private final Map<String, Object> properties = new LinkedHashMap<>();

    private FakeCell(Object value, boolean error, String formatted) {
        this.value = value;
        this.error = error;
        this.formatted = formatted;
        properties.put("VALUE", value);
        properties.put("FORMATTED_VALUE", formatted);
    }

    static FakeCell value(Object value, String formatted) {
        return new FakeCell(value, false, formatted);
    }

    static FakeCell value(Object value) {
        return new FakeCell(value, false, String.valueOf(value));
    }

    static FakeCell empty() {
        return new FakeCell(null, false, "");
    }

    static FakeCell error(String message) {
        return new FakeCell(new IllegalStateException(message), true, "#ERR: " + message);
    }

    FakeCell with(String property, Object value) {
        properties.put(property, value);
        return this;
    }

    FakeCell formatString(String formatString) {
        return with("FORMAT_STRING", formatString);
    }

    @Override
    public List<Integer> getCoordinateList() {
        return List.of();
    }

    @Override
    public Object getValue() {
        return value;
    }

    @Override
    public String getCachedFormatString() {
        return null;
    }

    @Override
    public String getFormattedValue() {
        return formatted;
    }

    @Override
    public boolean isNull() {
        return value == null;
    }

    @Override
    public boolean isError() {
        return error;
    }

    @Override
    public boolean canDrillThrough() {
        return false;
    }

    @Override
    public int getDrillThroughCount() {
        return -1;
    }

    @Override
    public Object getPropertyValue(String propertyName) {
        return properties.get(propertyName);
    }

    @Override
    public Member getContextMember(Hierarchy hierarchy) {
        return null;
    }

    @Override
    public void setValue(Scenario scenario, Object newValue, AllocationPolicy allocationPolicy,
            Object... allocationArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public DrillThroughRows drillThroughInternal(int maxRowCount, int firstRowOrdinal, List<OlapElement> fields,
            boolean extendedContext, Logger logger) {
        throw new UnsupportedOperationException();
    }
}
