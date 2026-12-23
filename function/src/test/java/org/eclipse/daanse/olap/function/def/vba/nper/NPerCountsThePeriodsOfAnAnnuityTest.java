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
package org.eclipse.daanse.olap.function.def.vba.nper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantBooleanCalc;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.eclipse.daanse.olap.function.def.vba.pmt.PmtCalc;
import org.junit.jupiter.api.Test;

/**
 * NPer answers how many equal payments it takes to settle an annuity at a given interest rate.
 */
class NPerCountsThePeriodsOfAnAnnuityTest {

    private static final double RATE = 0.1;
    private static final double LOAN = 1000.0;
    private static final double PAYMENT_AT_THE_END = -146.76331510028726;
    private static final double PAYMENT_AT_THE_START = -133.42119554571568;

    @Test
    void twelvePaymentsAtTheEndOfThePeriodSettleTheLoan() {
        assertThat(periodsOf(RATE, PAYMENT_AT_THE_END, LOAN, false)).isCloseTo(12.0, within(1.0e-9));
    }

    @Test
    void twelveSmallerPaymentsAtTheStartOfThePeriodSettleTheSameLoan() {
        assertThat(periodsOf(RATE, PAYMENT_AT_THE_START, LOAN, true)).isCloseTo(12.0, within(1.0e-9));
    }

    @Test
    void withoutInterestTheCountIsTheAmountOwedDividedByThePayment() {
        assertThat(periodsOf(0.0, -100.0, LOAN, false)).isCloseTo(10.0, within(1.0e-9));
    }

    @Test
    void thePaymentForTheCountItFoundIsThePaymentItStartedFrom() {
        double periods = periodsOf(RATE, PAYMENT_AT_THE_END, LOAN, false);

        assertThat(PmtCalc.pmt(RATE, periods, LOAN, 0.0, false)).isCloseTo(PAYMENT_AT_THE_END, within(1.0e-9));
    }

    private static Double periodsOf(double rate, double payment, double presentValue,
            boolean atTheStartOfThePeriod) {
        return new NPerCalc(NumericType.INSTANCE, amount(rate), amount(payment), amount(presentValue), amount(0.0),
                new ConstantBooleanCalc(BooleanType.INSTANCE, atTheStartOfThePeriod)).evaluate(null);
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
