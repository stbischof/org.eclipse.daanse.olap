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

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.result.DrillThroughRows;
import org.junit.jupiter.api.Test;

/**
 * Drill-through rows read as a result set, which is how a client over JDBC meets them.
 *
 * <pre>
 * Name    Wert
 * one     1
 * two     (none)
 * </pre>
 *
 * Two rows, a text column and a number column with one row carrying no number, which is what makes the
 * difference between "no value" and "zero" visible.
 */
class RowsAsAResultSetTest {

    /** The rows this test reads, and a note of how often they were closed. */
    private static final class TwoRows implements DrillThroughRows {

        private final List<Object[]> values = List.of(new Object[] { "one", 1 }, new Object[] { "two", null });
        private int at = -1;
        private int closed;

        @Override
        public List<String> getColumnNames() {
            return List.of("Name", "Wert");
        }

        @Override
        public boolean next() {
            at++;
            return at < values.size();
        }

        @Override
        public Object getValue(int columnIndex) {
            return values.get(at)[columnIndex];
        }

        @Override
        public void close() {
            closed++;
        }
    }

    /** Walking the rows ends, and after closing it ends at once however often it is asked. */
    @Test
    void walkingEndsAndClosingEndsItAtOnce() throws SQLException {
        TwoRows rows = new TwoRows();
        ResultSet set = RowsResultSet.over(rows);

        assertThat(set.next()).isTrue();
        assertThat(set.next()).isTrue();
        assertThat(set.next()).isFalse();
        set.close();
        assertThat(set.next()).isFalse();
        assertThat(set.isClosed()).isTrue();
    }

    /** Closing twice closes the rows once: a client that closes in a finally block must not be punished. */
    @Test
    void closingTwiceClosesTheRowsOnce() throws SQLException {
        TwoRows rows = new TwoRows();
        ResultSet set = RowsResultSet.over(rows);

        set.close();
        set.close();

        assertThat(rows.closed).isEqualTo(1);
    }

    /** A value is read by its place, counted from one, or by its name whatever its case. */
    @Test
    void aValueIsReadByPlaceOrByName() throws SQLException {
        ResultSet set = RowsResultSet.over(new TwoRows());
        set.next();

        assertThat(set.getString(1)).isEqualTo("one");
        assertThat(set.getInt(2)).isEqualTo(1);
        assertThat(set.getString("Name")).isEqualTo("one");
        assertThat(set.getString("name")).isEqualTo("one");
        assertThat(set.getInt("WERT")).isEqualTo(1);
        assertThat(set.findColumn("wert")).isEqualTo(2);
    }

    /** Whether the last value read was absent is its own question, and it follows that reading. */
    @Test
    void whetherTheLastValueWasAbsentFollowsTheReading() throws SQLException {
        ResultSet set = RowsResultSet.over(new TwoRows());
        set.next();
        set.getInt(2);

        assertThat(set.wasNull()).isFalse();

        set.next();
        assertThat(set.getInt(2)).isZero();
        assertThat(set.wasNull()).isTrue();
        assertThat(set.getString(1)).isEqualTo("two");
        assertThat(set.wasNull()).isFalse();
    }

    /** A value that is no number cannot be read as one, and the refusal shows the value. */
    @Test
    void aValueThatIsNoNumberCannotBeReadAsOne() throws SQLException {
        ResultSet set = RowsResultSet.over(new TwoRows());
        set.next();

        assertThatThrownBy(() -> set.getInt(1)).isInstanceOf(SQLException.class).hasMessageContaining("one");
    }

    /** A name no column carries is refused, and the refusal lists the columns there are. */
    @Test
    void aNameNoColumnCarriesIsRefusedWithTheColumnsThereAre() throws SQLException {
        ResultSet set = RowsResultSet.over(new TwoRows());
        set.next();

        assertThatThrownBy(() -> set.getString("Nothing")).isInstanceOf(SQLException.class)
                .hasMessageContaining("Nothing").hasMessageContaining("Name").hasMessageContaining("Wert");
    }

    /** A number is also readable as an exact decimal, and an absent one stays absent. */
    @Test
    void aNumberIsAlsoReadableAsAnExactDecimal() throws SQLException {
        ResultSet set = RowsResultSet.over(new TwoRows());
        set.next();

        assertThat(set.getBigDecimal(2)).isEqualByComparingTo(BigDecimal.ONE);

        set.next();
        assertThat(set.getBigDecimal(2)).isNull();
    }

    /** The columns are named in order, and how many there are is said. */
    @Test
    void theColumnsAreNamedInOrder() throws SQLException {
        ResultSet set = RowsResultSet.over(new TwoRows());

        assertThat(set.getMetaData().getColumnCount()).isEqualTo(2);
        assertThat(set.getMetaData().getColumnLabel(1)).isEqualTo("Name");
        assertThat(set.getMetaData().getColumnLabel(2)).isEqualTo("Wert");
    }

    /** The rows behind the set are reachable through it, and nothing else is. */
    @Test
    void theRowsBehindItAreReachableThroughIt() throws SQLException {
        TwoRows rows = new TwoRows();
        ResultSet set = RowsResultSet.over(rows);

        assertThat(set.isWrapperFor(DrillThroughRows.class)).isTrue();
        assertThat(set.unwrap(DrillThroughRows.class)).isSameAs(rows);
        assertThat(set.isWrapperFor(List.class)).isFalse();
        assertThatThrownBy(() -> set.unwrap(List.class)).isInstanceOf(SQLException.class);
    }

    /** Walking only forwards, reading only: a client is told so rather than finding out. */
    @Test
    void itWalksForwardsAndReadsOnly() throws SQLException {
        ResultSet set = RowsResultSet.over(new TwoRows());

        assertThat(set.getType()).isEqualTo(ResultSet.TYPE_FORWARD_ONLY);
        assertThat(set.getConcurrency()).isEqualTo(ResultSet.CONCUR_READ_ONLY);
    }

    /** What it does not do, it says by name instead of answering something wrong. */
    @Test
    void whatItDoesNotDoItSaysByName() throws SQLException {
        ResultSet set = RowsResultSet.over(new TwoRows());
        set.next();

        assertThatThrownBy(set::previous).isInstanceOf(SQLFeatureNotSupportedException.class)
                .hasMessageContaining("previous");
        assertThatThrownBy(() -> set.updateInt(1, 5)).isInstanceOf(SQLFeatureNotSupportedException.class)
                .hasMessageContaining("updateInt");
    }
}
