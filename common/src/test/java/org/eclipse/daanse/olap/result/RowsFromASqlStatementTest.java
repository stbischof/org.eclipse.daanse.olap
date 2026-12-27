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
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.List;

import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.eclipse.daanse.olap.api.relational.SqlStatementI;
import org.junit.jupiter.api.Test;

/**
 * Drill-through rows that come from a SQL statement, read through the rows they promise to be.
 *
 * <p>The columns a client sees are the labels the statement gives them, which need not be the names of the
 * columns behind them -- a query that renames one says so in its label. Values are asked for from zero while
 * a result set counts from one, so the two countings have to meet exactly once.
 */
class RowsFromASqlStatementTest {

    /** A result set of two columns whose labels differ from their names, and one row. */
    private static ResultSet resultSet(boolean failing) {
        ResultSetMetaData metaData = (ResultSetMetaData) Proxy.newProxyInstance(
                RowsFromASqlStatementTest.class.getClassLoader(), new Class<?>[] { ResultSetMetaData.class },
                (proxy, method, args) -> switch (method.getName()) {
                case "getColumnCount" -> 2;
                case "getColumnLabel" -> (Integer) args[0] == 1 ? "Shown" : "Also shown";
                case "getColumnName" -> (Integer) args[0] == 1 ? "behind_one" : "behind_two";
                case "toString" -> "two columns";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
                });
        int[] at = { 0 };
        return (ResultSet) Proxy.newProxyInstance(RowsFromASqlStatementTest.class.getClassLoader(),
                new Class<?>[] { ResultSet.class }, (proxy, method, args) -> switch (method.getName()) {
                case "getMetaData" -> metaData;
                case "next" -> {
                    if (failing) {
                        throw new SQLException("the database let go");
                    }
                    at[0]++;
                    yield at[0] <= 1;
                }
                case "getObject" -> "column " + args[0];
                case "close" -> null;
                case "toString" -> "one row";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    /** A statement that hands out the result set it was given, and nothing before it has run. */
    private static SqlStatementI statement(ResultSet set) {
        return new SqlStatementI() {

            @Override
            public void execute() {
                // already done, or never: the test hands in what there is
            }

            @Override
            public void close() {
                // nothing of its own to let go of
            }

            @Override
            public ResultSet getResultSet() {
                return set;
            }

            @Override
            public ResultSet getWrappedResultSet() {
                return set;
            }
        };
    }

    /** The columns a client sees are the labels, in order, and not the names behind them. */
    @Test
    void theColumnsAreTheLabelsInOrder() {
        assertThat(statement(resultSet(false)).getColumnNames()).containsExactly("Shown", "Also shown");
    }

    /** A value is asked for from zero and read from one, so the first value is the first column. */
    @Test
    void aValueAskedForFromZeroIsReadFromOne() {
        SqlStatementI rows = statement(resultSet(false));

        assertThat(rows.getValue(0)).isEqualTo("column 1");
        assertThat(rows.getValue(1)).isEqualTo("column 2");
    }

    /** Walking the rows reaches the one row and then ends. */
    @Test
    void walkingReachesTheRowAndEnds() {
        SqlStatementI rows = statement(resultSet(false));

        assertThat(rows.next()).isTrue();
        assertThat(rows.next()).isFalse();
    }

    /** Where the database refuses, the refusal is carried on with what it said still inside. */
    @Test
    void aRefusalOfTheDatabaseIsCarriedOn() {
        SqlStatementI rows = statement(resultSet(true));

        assertThatThrownBy(rows::next).isInstanceOf(OlapRuntimeException.class)
                .hasRootCauseInstanceOf(SQLException.class).rootCause().hasMessageContaining("the database let go");
    }

    /**
     * Asking a statement that has not run yet says so. It has no rows, and reaching into the nothing where
     * they would be is a failure without a word about what went wrong.
     */
    @Test
    void askingAStatementThatHasNotRunSaysSo() {
        SqlStatementI rows = statement(null);

        assertThatThrownBy(rows::getColumnNames).isInstanceOf(OlapRuntimeException.class)
                .hasMessageContaining("execute");
        assertThatThrownBy(rows::next).isInstanceOf(OlapRuntimeException.class).hasMessageContaining("execute");
        assertThatThrownBy(() -> rows.getValue(0)).isInstanceOf(OlapRuntimeException.class)
                .hasMessageContaining("execute");
    }
}
