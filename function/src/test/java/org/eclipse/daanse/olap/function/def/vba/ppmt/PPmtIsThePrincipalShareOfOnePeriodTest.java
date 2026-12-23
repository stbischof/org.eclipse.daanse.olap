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
package org.eclipse.daanse.olap.function.def.vba.ppmt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantBooleanCalc;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.eclipse.daanse.olap.function.def.vba.ipmt.IPmtCalc;
import org.eclipse.daanse.olap.function.def.vba.pmt.PmtCalc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * PPmt is the part of a payment that reduces the debt, so it is the payment less its interest share.
 */
class PPmtIsThePrincipalShareOfOnePeriodTest {

    private static final double RATE = 0.1;
    private static final double PERIODS = 12.0;
    private static final double LOAN = 1000.0;

    @ParameterizedTest(name = "period {0}")
    @ValueSource(doubles = { 1.0, 2.0, 6.0, 12.0 })
    void theInterestShareAndThePrincipalShareTogetherMakeUpThePayment(double period) {
        double principal = principalOf(period);
        double interest = IPmtCalc.iPmt(RATE, period, PERIODS, LOAN, 0.0, false);

        assertThat(principal + interest).isCloseTo(PmtCalc.pmt(RATE, PERIODS, LOAN, 0.0, false), within(1.0e-9));
    }

    @Test
    void aPeriodRepaysThePaymentLessTheInterestOnTheDebtStillOutstanding() {
        assertThat(principalOf(2.0)).isCloseTo(-51.43964661031599, within(1.0e-9));
    }

    @Test
    void thePrincipalSharesOfAllPeriodsRepayTheWholeLoan() {
        double repaid = 0.0;
        for (int period = 1; period <= (int) PERIODS; period++) {
            repaid += principalOf(period);
        }

        assertThat(repaid).isCloseTo(-LOAN, within(1.0e-9));
    }

    private static Double principalOf(double period) {
        return new PPmtCalc(NumericType.INSTANCE, amount(RATE), amount(period), amount(PERIODS), amount(LOAN),
                amount(0.0), new ConstantBooleanCalc(BooleanType.INSTANCE, false)).evaluate(null);
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
