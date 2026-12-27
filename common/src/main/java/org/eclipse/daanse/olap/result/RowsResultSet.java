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
package org.eclipse.daanse.olap.result;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Types;
import java.util.List;

import org.eclipse.daanse.olap.api.result.DrillThroughRows;

/**
 * Drill-through rows that do not come from SQL, read through the JDBC interface the DRILLTHROUGH
 * statement hands to its clients: forward only, values by index or label, and the metadata a
 * client needs to lay out a rowset. Anything else JDBC offers is refused.
 */
public final class RowsResultSet {

    private RowsResultSet() {
    }

    public static ResultSet over(DrillThroughRows rows) {
        List<String> columns = rows.getColumnNames();
        boolean[] state = new boolean[2]; // closed, last value was null
        ResultSetMetaData metaData = (ResultSetMetaData) Proxy.newProxyInstance(
                RowsResultSet.class.getClassLoader(), new Class<?>[] { ResultSetMetaData.class },
                (proxy, method, args) -> switch (method.getName()) {
                case "getColumnCount" -> columns.size();
                case "getColumnLabel", "getColumnName" -> columns.get((Integer) args[0] - 1);
                case "getColumnType" -> Types.JAVA_OBJECT;
                case "getColumnTypeName" -> "JAVA_OBJECT";
                case "getColumnClassName" -> Object.class.getName();
                case "isNullable" -> ResultSetMetaData.columnNullableUnknown;
                case "getPrecision", "getScale", "getColumnDisplaySize" -> 0;
                case "getSchemaName", "getTableName", "getCatalogName" -> "";
                case "toString" -> "metadata of " + columns;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new SQLFeatureNotSupportedException(method.getName());
                });
        InvocationHandler handler = (proxy, method, args) -> {
            String name = method.getName();
            switch (name) {
            case "next":
                return !state[0] && rows.next();
            case "close":
                if (!state[0]) {
                    state[0] = true;
                    rows.close();
                }
                return null;
            case "isClosed":
                return state[0];
            case "wasNull":
                return state[1];
            case "getMetaData":
                return metaData;
            case "findColumn":
                return index(columns, (String) args[0]) + 1;
            case "getType":
                return ResultSet.TYPE_FORWARD_ONLY;
            case "getConcurrency":
                return ResultSet.CONCUR_READ_ONLY;
            case "getStatement", "getWarnings":
                return null;
            case "clearWarnings":
                return null;
            case "unwrap":
                if (((Class<?>) args[0]).isInstance(rows)) {
                    return rows;
                }
                throw new SQLException("Not a wrapper for " + args[0]);
            case "isWrapperFor":
                return ((Class<?>) args[0]).isInstance(rows);
            case "toString":
                return "rows of " + columns;
            case "hashCode":
                return System.identityHashCode(proxy);
            case "equals":
                return proxy == args[0];
            default:
                break;
            }
            if (name.startsWith("get") && args != null && args.length >= 1) {
                int column = args[0] instanceof String label ? index(columns, label) : (Integer) args[0] - 1;
                Object value = rows.getValue(column);
                state[1] = value == null;
                return convert(value, method.getReturnType());
            }
            throw new SQLFeatureNotSupportedException(name);
        };
        return (ResultSet) Proxy.newProxyInstance(RowsResultSet.class.getClassLoader(),
                new Class<?>[] { ResultSet.class }, handler);
    }

    private static int index(List<String> columns, String label) throws SQLException {
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).equalsIgnoreCase(label)) {
                return i;
            }
        }
        throw new SQLException("No column " + label + "; there is " + columns);
    }

    private static Object convert(Object value, Class<?> type) throws SQLException {
        if (type == Object.class || (value != null && type.isInstance(value))) {
            return value;
        }
        if (type == String.class) {
            return value == null ? null : String.valueOf(value);
        }
        Number number = value instanceof Number n ? n : null;
        if (value != null && number == null && type.isPrimitive() && type != boolean.class) {
            throw new SQLException("The value " + value + " is no number");
        }
        if (type == int.class) {
            return number == null ? 0 : number.intValue();
        }
        if (type == long.class) {
            return number == null ? 0L : number.longValue();
        }
        if (type == double.class) {
            return number == null ? 0d : number.doubleValue();
        }
        if (type == float.class) {
            return number == null ? 0f : number.floatValue();
        }
        if (type == short.class) {
            return number == null ? (short) 0 : number.shortValue();
        }
        if (type == byte.class) {
            return number == null ? (byte) 0 : number.byteValue();
        }
        if (type == boolean.class) {
            return Boolean.TRUE.equals(value);
        }
        if (type == BigDecimal.class) {
            return number == null ? null : new BigDecimal(number.toString());
        }
        throw new SQLFeatureNotSupportedException("A value as " + type.getSimpleName());
    }
}
