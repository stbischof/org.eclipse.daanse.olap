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
package org.eclipse.daanse.olap.aggregator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;

import org.eclipse.daanse.olap.api.DataTypeJdbc;
import org.eclipse.daanse.olap.api.exception.OlapRuntimeException;
import org.junit.jupiter.api.Test;

class StandardAggregatorsTest {

    private static final List<Object> INTS = Arrays.asList(3, null, 5, -1);
    private static final List<Object> DOUBLES = Arrays.asList(1.5, null, 2.5);
    private static final List<Object> NULLS = Arrays.asList(null, null);

    @Test
    void sumMinMaxRollUpRawNumbers() {
        assertThat(SumAggregator.INSTANCE.aggregate(INTS, DataTypeJdbc.INTEGER)).isEqualTo(7);
        assertThat(MinAggregator.INSTANCE.aggregate(INTS, DataTypeJdbc.INTEGER)).isEqualTo(-1);
        assertThat(MaxAggregator.INSTANCE.aggregate(INTS, DataTypeJdbc.INTEGER)).isEqualTo(5);
        assertThat(SumAggregator.INSTANCE.aggregate(DOUBLES, DataTypeJdbc.NUMERIC)).isEqualTo(4.0);
        assertThat(MinAggregator.INSTANCE.aggregate(DOUBLES, DataTypeJdbc.NUMERIC)).isEqualTo(1.5);
        assertThat(MaxAggregator.INSTANCE.aggregate(DOUBLES, DataTypeJdbc.NUMERIC)).isEqualTo(2.5);
    }

    @Test
    void onlyNullsRollUpToNull() {
        assertThat(SumAggregator.INSTANCE.aggregate(NULLS, DataTypeJdbc.NUMERIC)).isNull();
        assertThat(MinAggregator.INSTANCE.aggregate(NULLS, DataTypeJdbc.INTEGER)).isNull();
        assertThat(MaxAggregator.INSTANCE.aggregate(NULLS, DataTypeJdbc.NUMERIC)).isNull();
    }

    @Test
    void rawRollupIsLimitedToNumbers() {
        assertThat(SumAggregator.INSTANCE.supportsFastAggregates(DataTypeJdbc.INTEGER)).isTrue();
        assertThat(SumAggregator.INSTANCE.supportsFastAggregates(DataTypeJdbc.VARCHAR)).isFalse();
        assertThatThrownBy(() -> SumAggregator.INSTANCE.aggregate(INTS, DataTypeJdbc.VARCHAR))
                .isInstanceOf(OlapRuntimeException.class);
    }

    @Test
    void averageNeverRollsUpFromRawValues() {
        assertThat(AvgAggregator.INSTANCE.supportsFastAggregates(DataTypeJdbc.NUMERIC)).isFalse();
        assertThat(AvgAggregator.INSTANCE.getRollup()).isSameAs(AvgAggregator.INSTANCE);
        assertThatThrownBy(() -> AvgAggregator.INSTANCE.aggregate(DOUBLES, DataTypeJdbc.NUMERIC))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void countsRollUpAsSum() {
        assertThat(CountAggregator.INSTANCE.getRollup()).isSameAs(SumAggregator.INSTANCE);
        assertThat(DistinctCountAggregator.INSTANCE.getRollup()).isSameAs(SumAggregator.INSTANCE);
        assertThat(DistinctCountAggregator.INSTANCE.isDistinct()).isTrue();
        assertThat(DistinctCountAggregator.INSTANCE.getNonDistinctAggregator()).isSameAs(CountAggregator.INSTANCE);
        assertThat(DistinctCountAggregator.INSTANCE.supportsFastAggregates(DataTypeJdbc.INTEGER)).isFalse();
    }

    /**
     * A value that happens to equal the bound a comparison starts from is a value, not the absence of one.
     * Min begins its walk at the largest number it can hold and Max at the smallest, so a cell whose only
     * fact carries exactly that number must still read as that number.
     */
    @Test
    void aValueAtTheBoundIsAValue() {
        assertThat(MinAggregator.INSTANCE.aggregate(List.of(Integer.MAX_VALUE), DataTypeJdbc.INTEGER))
                .isEqualTo(Integer.MAX_VALUE);
        assertThat(MaxAggregator.INSTANCE.aggregate(List.of(Integer.MIN_VALUE), DataTypeJdbc.INTEGER))
                .isEqualTo(Integer.MIN_VALUE);
        assertThat(MinAggregator.INSTANCE.aggregate(List.of(Double.MAX_VALUE), DataTypeJdbc.NUMERIC))
                .isEqualTo(Double.MAX_VALUE);
        assertThat(MaxAggregator.INSTANCE.aggregate(List.of(Double.NEGATIVE_INFINITY), DataTypeJdbc.NUMERIC))
                .isEqualTo(Double.NEGATIVE_INFINITY);
    }

    /** The bound a comparison starts from is also reachable from the other side, where it is unremarkable. */
    @Test
    void theOtherBoundIsOrdinary() {
        assertThat(MaxAggregator.INSTANCE.aggregate(List.of(Integer.MAX_VALUE), DataTypeJdbc.INTEGER))
                .isEqualTo(Integer.MAX_VALUE);
        assertThat(MinAggregator.INSTANCE.aggregate(List.of(Integer.MIN_VALUE), DataTypeJdbc.INTEGER))
                .isEqualTo(Integer.MIN_VALUE);
        assertThat(MaxAggregator.INSTANCE.aggregate(List.of(Double.POSITIVE_INFINITY), DataTypeJdbc.NUMERIC))
                .isEqualTo(Double.POSITIVE_INFINITY);
    }

    /** Zero is a value like any other, and it is not the absence of one. */
    @Test
    void zeroIsAValue() {
        List<Object> withZero = Arrays.asList(0, 4);

        assertThat(SumAggregator.INSTANCE.aggregate(withZero, DataTypeJdbc.INTEGER)).isEqualTo(4);
        assertThat(MinAggregator.INSTANCE.aggregate(withZero, DataTypeJdbc.INTEGER)).isEqualTo(0);
        assertThat(MaxAggregator.INSTANCE.aggregate(withZero, DataTypeJdbc.INTEGER)).isEqualTo(4);
    }

    /** All values negative: the answer is among them, and Max picks the largest negative one. */
    @Test
    void onlyNegativeValuesStillHaveAMaximum() {
        List<Object> negatives = Arrays.asList(-3, -1);

        assertThat(MaxAggregator.INSTANCE.aggregate(negatives, DataTypeJdbc.INTEGER)).isEqualTo(-1);
        assertThat(MinAggregator.INSTANCE.aggregate(negatives, DataTypeJdbc.INTEGER)).isEqualTo(-3);
        assertThat(SumAggregator.INSTANCE.aggregate(negatives, DataTypeJdbc.INTEGER)).isEqualTo(-4);
    }

    /** A list with no values at all breaks the precondition: there is nothing to roll up. */
    @Test
    void anEmptyListBreaksThePrecondition() {
        assertThatThrownBy(() -> SumAggregator.INSTANCE.aggregate(List.of(), DataTypeJdbc.INTEGER))
                .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> MinAggregator.INSTANCE.aggregate(List.of(), DataTypeJdbc.NUMERIC))
                .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> MaxAggregator.INSTANCE.aggregate(List.of(), DataTypeJdbc.NUMERIC))
                .isInstanceOf(AssertionError.class);
    }

    /** A refusal names the aggregator and the datatype as two things, so a reader can tell them apart. */
    @Test
    void aRefusalNamesTheAggregatorAndTheTypeApart() {
        assertThatThrownBy(() -> MinAggregator.INSTANCE.aggregate(INTS, DataTypeJdbc.VARCHAR))
                .isInstanceOf(OlapRuntimeException.class)
                .hasMessageContaining("min")
                .hasMessageContaining("datatype " + DataTypeJdbc.VARCHAR.getValue());
    }
}
