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
package org.eclipse.daanse.olap.function.def.vba.ipmt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantBooleanCalc;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * IPmt charges interest on the debt that is still outstanding when a period begins.
 */
class IPmtIsTheInterestShareOfOnePeriodTest {

    private static final double MONTHLY_RATE = 0.1 / 12.0;
    private static final double PERIODS = 36.0;
    private static final double LOAN = 8000.0;

    @Test
    void theFirstPeriodChargesInterestOnTheWholeLoan() {
        assertThat(interestOf(MONTHLY_RATE, 1.0, PERIODS, LOAN, false)).isCloseTo(-66.66666666666667, within(1.0e-9));
    }

    @Test
    void withoutInterestNoPeriodCarriesAnInterestShare() {
        assertThat(interestOf(0.0, 3.0, 12.0, 1200.0, false)).isCloseTo(0.0, within(1.0e-9));
    }

    @ParameterizedTest(name = "period {0} carries interest {1}")
    @MethodSource
    void everyLaterPeriodChargesInterestOnTheDebtStillOutstanding(double period, double expected) {
        assertThat(interestOf(MONTHLY_RATE, period, PERIODS, LOAN, false)).isCloseTo(expected, within(1.0e-9));
    }

    static Stream<Arguments> everyLaterPeriodChargesInterestOnTheDebtStillOutstanding() {
        return Stream.of(Arguments.of(2.0, -65.07107640929972), Arguments.of(12.0, -48.365270531095696),
                Arguments.of(36.0, -2.13336774835293));
    }

    @Test
    void aPaymentAtTheStartOfTheFirstPeriodLeavesNoInterestToCharge() {
        assertThat(interestOf(MONTHLY_RATE, 1.0, PERIODS, LOAN, true)).isCloseTo(0.0, within(1.0e-9));
    }

    @Test
    void aPaymentAtTheStartOfTheSecondPeriodChargesInterestOnTheLoanLessTheFirstPayment() {
        assertThat(interestOf(MONTHLY_RATE, 2.0, PERIODS, LOAN, true)).isCloseTo(-64.53329891831378, within(1.0e-9));
    }

    private static Double interestOf(double rate, double period, double periods, double presentValue,
            boolean atTheStartOfThePeriod) {
        return new IPmtCalc(NumericType.INSTANCE, amount(rate), amount(period), amount(periods), amount(presentValue),
                amount(0.0), new ConstantBooleanCalc(BooleanType.INSTANCE, atTheStartOfThePeriod)).evaluate(null);
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
