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
package org.eclipse.daanse.olap.api.tabular;

/**
 * How a cube is shown as tables, a setting of the context ({@code tableView}); the two are never mixed in one name
 * space.
 */
public enum TableView {

    /**
     * As Analysis Services shows a multidimensional cube: a table per dimension of the cube, whose rows are the
     * members of its key attribute and whose columns are its attributes, and a table per measure group, which holds
     * its measures; each group relates to the dimensions it reaches.
     */
    DIMENSION_TABLES("Dimensions"),

    /**
     * A table per member class (per dimension of the cube), its rows its members once each: its key, its name, its
     * value and its values as columns, and a column per class it refers to; a reference of upper bound one is a
     * relationship to the column that tells the members of the class it names apart, a group relates to the class its
     * granularity names in the same way. References of upper bound many are not shown, nor is a dimension with a
     * parent-child hierarchy.
     */
    CLASS_TABLES("Classes");

    private final String settingValue;

    TableView(String settingValue) {
        this.settingValue = settingValue;
    }

    /** @return the value of the context's setting that chooses the view */
    public String settingValue() {
        return settingValue;
    }

    /**
     * @param value the value of the context's setting, ignoring case; {@code null} or blank for the default
     * @return the view it chooses, {@link #DIMENSION_TABLES} by default
     * @throws IllegalArgumentException if it names no view
     */
    public static TableView of(String value) {
        if (value == null || value.isBlank()) {
            return DIMENSION_TABLES;
        }
        for (TableView view : values()) {
            if (view.settingValue.equalsIgnoreCase(value.strip())) {
                return view;
            }
        }
        throw new IllegalArgumentException("the table view '" + value + "' is none of Dimensions, Classes");
    }
}
