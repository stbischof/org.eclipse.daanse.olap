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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.xmla.connector.embedded.testkit.RowsetAssert.assertThatRows;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class RowsetAssertTest {

    private static final Rowset CUBES = new Rowset("MDSCHEMA_CUBES", List.of(
            row("CATALOG_NAME", "Shop", "CUBE_NAME", "Sales", "CUBE_SOURCE", 1, "IS_WRITE_ENABLED", false),
            row("CATALOG_NAME", "Shop", "CUBE_NAME", "Stock", "CUBE_SOURCE", 1L, "DESCRIPTION", "what is on hand")));

    private static XmlaRow row(Object... columnsAndValues) {
        Map<String, Object> columns = new LinkedHashMap<>();
        for (int i = 0; i < columnsAndValues.length; i += 2) {
            columns.put((String) columnsAndValues[i], columnsAndValues[i + 1]);
        }
        return new XmlaRow(columns);
    }

    @Test
    void aRowWithTheColumnsIsFound() {
        assertThatRows(CUBES).hasSize(2).hasRowWith("CUBE_NAME", "Sales", "IS_WRITE_ENABLED", false)
                .hasNoRowWith("CUBE_NAME", "Returns");
    }

    @Test
    void aMissingRowFailsWithTheWholeTable() {
        assertThatThrownBy(() -> assertThatRows(CUBES).hasRowWith("CUBE_NAME", "Stock", "IS_WRITE_ENABLED", false))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected a row with {CUBE_NAME=Stock, IS_WRITE_ENABLED=false}")
                .hasMessageContaining("| CATALOG_NAME | CUBE_NAME | CUBE_SOURCE | IS_WRITE_ENABLED | DESCRIPTION")
                .hasMessageContaining("| Shop         | Stock     | 1           | .");
    }

    @Test
    void anUnwantedRowIsNamedByItsIndex() {
        assertThatThrownBy(() -> assertThatRows(CUBES).hasNoRowWith("CATALOG_NAME", "Shop"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("but rows [0, 1] have it");
    }

    @Test
    void numbersCountByTheirValue() {
        assertThatRows(CUBES).hasColumn("CUBE_SOURCE", 1, 1).hasColumn("DESCRIPTION", null, "what is on hand");
    }

    @Test
    void aWrongColumnShowsExpectedAndActual() {
        assertThatThrownBy(() -> assertThatRows(CUBES).hasColumn("CUBE_NAME", "Stock", "Sales"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected column CUBE_NAME to be [Stock, Sales]")
                .hasMessageContaining("but it is  [Sales, Stock]");
    }

    @Test
    void theSizeShowsTheRows() {
        assertThatThrownBy(() -> assertThatRows(CUBES).isEmpty()).isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected 0 rows, got 2").hasMessageContaining("MDSCHEMA_CUBES: 2 rows");
    }

    @Test
    void oneRowIsCheckedColumnByColumn() {
        assertThatRows(CUBES).row("CUBE_NAME", "Stock").has("CUBE_SOURCE", 1)
                .hasTextContaining("DESCRIPTION", "on hand").lacks("IS_WRITE_ENABLED");
    }

    @Test
    void aColumnOfOneRowFailsWithTheRow() {
        assertThatThrownBy(() -> assertThatRows(CUBES).row("CUBE_NAME", "Stock").lacks("DESCRIPTION"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected no DESCRIPTION in the row with {CUBE_NAME=Stock}")
                .hasMessageContaining("but it is \"what is on hand\"");
        assertThatThrownBy(() -> assertThatRows(CUBES).row("CUBE_NAME", "Sales").hasTextContaining("DESCRIPTION", "x"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("but it is absent");
    }

    @Test
    void aRowMustBeTheOnlyOneWithItsValues() {
        assertThatThrownBy(() -> assertThatRows(CUBES).row("CATALOG_NAME", "Shop"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected exactly one row with {CATALOG_NAME=Shop}, found 2");
    }

    @Test
    void columnsAndValuesComeInPairs() {
        assertThatThrownBy(() -> assertThatRows(CUBES).hasRowWith("CUBE_NAME"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theTableCutsLongValues() {
        Rowset wide = new Rowset("MDSCHEMA_ACTIONS", List.of(row("CONTENT", "x".repeat(100))));

        assertThat(wide.table()).contains("x".repeat(57) + "...").doesNotContain("x".repeat(58));
    }
}
