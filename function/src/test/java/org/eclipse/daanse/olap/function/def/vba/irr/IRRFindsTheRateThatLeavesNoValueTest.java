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
package org.eclipse.daanse.olap.function.def.vba.irr;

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
 * IRR is the rate at which a series of cash flows discounts to nothing.
 */
class IRRFindsTheRateThatLeavesNoValueTest {

    @Test
    void anInvestmentThatSlowlyPaysOffRevealsItsRateOfReturn() {
        assertThat(rateOfReturn(0.1, -1000.0, 300.0, 400.0, 500.0)).isCloseTo(0.08896339469335002, within(1.0e-6));
    }

    @Test
    void theFirstGuessDoesNotChangeTheRateThatIsFound() {
        assertThat(rateOfReturn(0.5, -1000.0, 300.0, 400.0, 500.0))
                .isCloseTo(rateOfReturn(0.1, -1000.0, 300.0, 400.0, 500.0), within(1.0e-6));
    }

    @Test
    void aRateOfReturnAboveOneHundredPerCentIsFoundAsWell() {
        assertThat(rateOfReturn(0.1, -100.0, 300.0)).isCloseTo(2.0, within(1.0e-6));
    }

    @Test
    void aNegativeRateOfReturnIsFoundAsWell() {
        assertThat(rateOfReturn(0.1, -1000.0, 200.0, 300.0, 300.0)).isCloseTo(-0.09830912569159395, within(1.0e-6));
    }

    @Test
    void aSeriesWithoutASignChangeSaysSoInsteadOfAnsweringANumber() {
        assertThatThrownBy(() -> rateOfReturn(0.1, 100.0, 200.0, 300.0)).hasMessageContaining("IRR");
    }

    @Test
    void aSingleCashFlowSaysSoInsteadOfAnsweringANumber() {
        assertThatThrownBy(() -> rateOfReturn(0.1, -100.0)).hasMessageContaining("IRR");
    }

    private static Double rateOfReturn(double firstGuess, double... cashFlows) {
        return new IRRCalc(NumericType.INSTANCE, series(cashFlows),
                new ConstantDoubleCalc(NumericType.INSTANCE, firstGuess)).evaluate(null);
    }

    @SuppressWarnings("unchecked")
    private static Calc<Object> series(double... cashFlows) {
        Calc<Object> calc = mock(Calc.class);
        when(calc.evaluate(null)).thenReturn(DoubleStream.of(cashFlows).boxed().toArray(Double[]::new));
        return calc;
    }
}
