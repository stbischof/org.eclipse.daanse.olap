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

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.ExtendedMetaData;

/**
 * One row of a rowset under the column names of the wire, only the columns the row carries, for example
 * {@code row.get("CUBE_NAME")} is {@code "Sales"}.
 *
 * @param columns the columns the row sends, in the order of the rowset's schema
 */
public record XmlaRow(Map<String, Object> columns) {

    public XmlaRow {
        columns = Collections.unmodifiableMap(new LinkedHashMap<>(columns));
    }

    /** The row as the connector answered it: every set feature under its element name. */
    public static XmlaRow of(EObject row) {
        Map<String, Object> columns = new LinkedHashMap<>();
        for (EStructuralFeature feature : row.eClass().getEAllStructuralFeatures()) {
            if (row.eIsSet(feature)) {
                columns.put(ExtendedMetaData.INSTANCE.getName(feature), row.eGet(feature));
            }
        }
        return new XmlaRow(columns);
    }

    public Object get(String column) {
        return columns.get(column);
    }

    public boolean has(String column) {
        return columns.containsKey(column);
    }

    /** Whether the row carries the column with this value; numbers count by value, other values by their text. */
    public boolean shows(String column, Object expected) {
        if (!has(column)) {
            return false;
        }
        return same(expected, get(column));
    }

    static boolean same(Object expected, Object actual) {
        if (expected == null || actual == null) {
            return expected == actual;
        }
        if (expected instanceof Number e && actual instanceof Number a) {
            return new BigDecimal(e.toString()).compareTo(new BigDecimal(a.toString())) == 0;
        }
        return Objects.equals(expected, actual) || expected.toString().equals(actual.toString());
    }
}
