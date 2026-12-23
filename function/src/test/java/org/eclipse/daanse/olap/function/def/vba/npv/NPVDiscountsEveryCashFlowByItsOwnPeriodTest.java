/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.vba.npv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.stream.DoubleStream;

import org.eclipse.daanse.olap.api.calc.Calc;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.junit.jupiter.api.Test;

/**
 * NPV discounts the first cash flow by one period, the second by two, and so on to the end of the series.
 */
class NPVDiscountsEveryCashFlowByItsOwnPeriodTest {

    @Test
    void theSeriesIsWorthTheSumOfItsDiscountedCashFlows() {
        assertThat(netPresentValueOf(0.1, -1000.0, 300.0, 400.0, 500.0)).isCloseTo(-19.124376750222126,
                within(1.0e-9));
    }

    @Test
    void eachCashFlowIsDiscountedByOneMorePeriodThanTheOneBeforeIt() {
        double expected = -1000.0 / 1.1 + 300.0 / (1.1 * 1.1) + 400.0 / (1.1 * 1.1 * 1.1)
                + 500.0 / (1.1 * 1.1 * 1.1 * 1.1);

        assertThat(netPresentValueOf(0.1, -1000.0, 300.0, 400.0, 500.0)).isCloseTo(expected, within(1.0e-9));
    }

    @Test
    void aSeriesWithoutAnyCashFlowIsWorthNothing() {
        assertThat(netPresentValueOf(0.1)).isCloseTo(0.0, within(1.0e-9));
    }

    @Test
    void anArgumentThatIsNotASeriesOfNumbersIsRefusedWithAMessage() {
        assertThatThrownBy(() -> new NPVCalc(NumericType.INSTANCE, amount(0.1), text("not a series")).evaluate(null))
                .isNotInstanceOf(ClassCastException.class).hasMessageContaining("NPV");
    }

    @Test
    void anEmptyCashFlowInsideTheSeriesLeavesTheResultEmpty() {
        assertThat(new NPVCalc(NumericType.INSTANCE, amount(0.1), seriesWithAGap()).evaluate(null)).isNull();
    }

    @SuppressWarnings("unchecked")
    private static Calc<Object> seriesWithAGap() {
        Calc<Object> calc = mock(Calc.class);
        when(calc.evaluate(null)).thenReturn(new Double[] { -1000.0, null, 400.0 });
        return calc;
    }

    private static Double netPresentValueOf(double rate, double... cashFlows) {
        return new NPVCalc(NumericType.INSTANCE, amount(rate), series(cashFlows)).evaluate(null);
    }

    @SuppressWarnings("unchecked")
    private static Calc<Object> series(double... cashFlows) {
        Calc<Object> calc = mock(Calc.class);
        when(calc.evaluate(null)).thenReturn(DoubleStream.of(cashFlows).boxed().toArray(Double[]::new));
        return calc;
    }

    @SuppressWarnings("unchecked")
    private static Calc<Object> text(String value) {
        Calc<Object> calc = mock(Calc.class);
        when(calc.evaluate(null)).thenReturn(value);
        return calc;
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
