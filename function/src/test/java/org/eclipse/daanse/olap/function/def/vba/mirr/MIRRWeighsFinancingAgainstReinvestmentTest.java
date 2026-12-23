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
package org.eclipse.daanse.olap.function.def.vba.mirr;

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
 * MIRR discounts what is paid out at the financing rate and compounds what comes in at the reinvestment rate.
 */
class MIRRWeighsFinancingAgainstReinvestmentTest {

    private static final double[] SERIES = { -1000.0, 300.0, 400.0, 500.0, 600.0 };

    @Test
    void oneRateForBothSidesGivesTheRateOfReturnOfTheWholeSeries() {
        assertThat(modifiedRateOf(0.1, 0.1, SERIES)).isCloseTo(0.1941265793812248, within(1.0e-9));
    }

    @Test
    void differentRatesForTheTwoSidesAreWeighedOverTheSameNumberOfPeriods() {
        assertThat(modifiedRateOf(0.1, 0.12, SERIES)).isCloseTo(0.20139202041968263, within(1.0e-9));
    }

    @Test
    void aSeriesThatOnlyEverReceivesMoneySaysSoInsteadOfAnsweringANumber() {
        assertThatThrownBy(() -> modifiedRateOf(0.1, 0.12, new double[] { 100.0, 200.0, 300.0 }))
                .hasMessageContaining("MIRR");
    }

    @Test
    void aSeriesThatOnlyEverPaysOutSaysSoInsteadOfAnsweringANumber() {
        assertThatThrownBy(() -> modifiedRateOf(0.1, 0.12, new double[] { -100.0, -200.0, -300.0 }))
                .hasMessageContaining("MIRR");
    }

    @Test
    void aSingleCashFlowSaysSoInsteadOfAnsweringANumber() {
        assertThatThrownBy(() -> modifiedRateOf(0.1, 0.12, new double[] { -100.0 })).hasMessageContaining("MIRR");
    }

    private static Double modifiedRateOf(double financingRate, double reinvestmentRate, double... cashFlows) {
        return new MIRRCalc(NumericType.INSTANCE, series(cashFlows), amount(financingRate), amount(reinvestmentRate))
                .evaluate(null);
    }

    @SuppressWarnings("unchecked")
    private static Calc<Object> series(double... cashFlows) {
        Calc<Object> calc = mock(Calc.class);
        when(calc.evaluate(null)).thenReturn(DoubleStream.of(cashFlows).boxed().toArray(Double[]::new));
        return calc;
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
