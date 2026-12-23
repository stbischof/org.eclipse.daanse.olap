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
package org.eclipse.daanse.olap.function.def.vba.rate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatExpr;

import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantBooleanCalc;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.eclipse.daanse.olap.function.def.vba.fv.FVCalc;
import org.junit.jupiter.api.Test;

/**
 * Rate searches for the interest rate at which a series of equal payments settles an annuity.
 */
class RateSearchesTheInterestOfAnAnnuityTest {

    private static final double FIRST_GUESS = 0.1;

    @Test
    void twelvePaymentsAgainstALoanRevealTheRateThatWasCharged() {
        assertThat(rateOf(12.0, -146.76331510028726, 1000.0)).isCloseTo(0.1, within(1.0e-6));
    }

    @Test
    void payingBackLessThanWasBorrowedRevealsANegativeRate() {
        assertThat(rateOf(10.0, -100.0, 1200.0)).isCloseTo(-0.031846346315302754, within(1.0e-6));
    }

    @Test
    void theRateItFoundLeavesNothingOverAtTheEndOfTheAnnuity() {
        double found = rateOf(10.0, -100.0, 1200.0);

        assertThat(FVCalc.fV(found, 10.0, -100.0, 1200.0, false)).isCloseTo(0.0, within(1.0e-6));
    }

    @Test
    void anAnnuityWithoutPeriodsNamesTheOffendingArgument() {
        assertThatThrownBy(() -> rateOf(0.0, -100.0, 1000.0)).hasMessageContaining("payment periods");
    }

    @Test
    void threeArgumentsMeanNoRemainingValuePaymentAtTheEndAndAGuessOfOneTenth() {
        thatExpr("Rate(12, -146.76331510028726, 1000) = Rate(12, -146.76331510028726, 1000, 0, (1 = 0), 0.1)")
                .isTrue();
    }

    private static Double rateOf(double periods, double payment, double presentValue) {
        return new RateCalc(NumericType.INSTANCE, amount(periods), amount(payment), amount(presentValue), amount(0.0),
                new ConstantBooleanCalc(BooleanType.INSTANCE, false), amount(FIRST_GUESS)).evaluate(null);
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
