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
package org.eclipse.daanse.olap.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A SQL type name is read as its JDBC type, whatever its spelling, spacing and the JVM's default locale. */
class DataTypeJdbcTest {

    @ParameterizedTest
    @CsvSource({ "CHAR, VARCHAR", "nvarchar, VARCHAR", "Clob, VARCHAR", "TEXT, VARCHAR", "int, INTEGER",
            "TINYINT, SMALLINT", "BIT, BOOLEAN", "'double   precision', DOUBLE", "'  Date ', DATE",
            "'TIME WITH TIME ZONE', TIME", "'timestamp with time zone', TIMESTAMP", "'TIMESTAMP WITH TIMEZONE', TIMESTAMP",
            "Varchar, VARCHAR", "nonsense, NUMERIC" })
    void aSqlTypeNameIsReadAsItsJdbcType(String sqlName, DataTypeJdbc expected) {
        assertThat(DataTypeJdbc.fromValue(sqlName)).isEqualTo(expected);
    }

    @Test
    void underATurkishDefaultLocaleAnIntIsStillAnInteger() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertThat(DataTypeJdbc.fromValue("int")).isEqualTo(DataTypeJdbc.INTEGER);
            assertThat(DataTypeJdbc.fromValue("bigint")).isEqualTo(DataTypeJdbc.BIGINT);
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void everyConstantReadsBackFromItsValue() {
        for (DataTypeJdbc type : DataTypeJdbc.values()) {
            assertThat(DataTypeJdbc.fromValue(type.getValue())).isEqualTo(type);
        }
    }
}
