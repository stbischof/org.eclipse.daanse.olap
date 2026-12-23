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
package org.eclipse.daanse.olap.function.def.vba.fv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatExpr;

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
 * FV compounds a present value and a series of equal payments up to the end of the last period.
 */
class FVIsTheEndValueOfAnAnnuityTest {

    @ParameterizedTest(name = "rate {0}, {1} periods, payment {2}, present value {3}, at the start {4} gives {5}")
    @MethodSource
    void theEndValueFollowsTheAnnuityFormula(double rate, double periods, double payment, double presentValue,
            boolean atTheStartOfThePeriod, double expected) {
        assertThat(endValue(rate, periods, payment, presentValue, atTheStartOfThePeriod)).isCloseTo(expected,
                within(1.0e-9));
    }

    static Stream<Arguments> theEndValueFollowsTheAnnuityFormula() {
        return Stream.of(Arguments.of(0.0, 10.0, -100.0, -1000.0, false, 2000.0),
                Arguments.of(0.0, 10.0, -100.0, -1000.0, true, 2000.0),
                Arguments.of(0.05, 10.0, -100.0, 0.0, false, 1257.789253554884),
                Arguments.of(0.05, 10.0, -100.0, 0.0, true, 1320.6787162326282),
                Arguments.of(0.05, 10.0, -100.0, -1000.0, false, 2886.683880332326),
                Arguments.of(0.08, 5.0, 0.0, -1000.0, false, 1469.3280768000006),
                Arguments.of(0.1, 1.0, 0.0, -100.0, false, 110.00000000000001));
    }

    @Test
    void withoutInterestTheEndValueIsThePresentValueAndEveryPaymentTurnedAround() {
        assertThat(endValue(0.0, 10.0, -100.0, -1000.0, false)).isCloseTo(-(-1000.0 + 10.0 * -100.0), within(1.0e-9));
    }

    @Test
    void withoutInterestPayingAtTheStartOfThePeriodChangesNothing() {
        assertThat(endValue(0.0, 10.0, -100.0, -1000.0, true))
                .isCloseTo(endValue(0.0, 10.0, -100.0, -1000.0, false), within(1.0e-9));
    }

    @Test
    void payingAtTheStartOfThePeriodEarnsOneMorePeriodOfInterestOnEveryPayment() {
        assertThat(endValue(0.05, 10.0, -100.0, 0.0, true)).isCloseTo(endValue(0.05, 10.0, -100.0, 0.0, false) * 1.05,
                within(1.0e-9));
    }

    @Test
    void threeArgumentsMeanNoPresentValueAndPaymentAtTheEndOfThePeriod() {
        thatExpr("FV(0.05, 10, -100) = FV(0.05, 10, -100, 0, (1 = 0))").isTrue();
    }

    @Test
    void fourArgumentsMeanPaymentAtTheEndOfThePeriod() {
        thatExpr("FV(0.05, 10, -100, -1000) = FV(0.05, 10, -100, -1000, (1 = 0))").isTrue();
    }

    @Test
    void anEmptyFlagForPaymentAtTheStartLeavesTheResultEmpty() {
        assertThat(new FVCalc(NumericType.INSTANCE, amount(0.05), amount(10.0), amount(-100.0), amount(0.0),
                new ConstantBooleanCalc(BooleanType.INSTANCE, null)).evaluate(null)).isNull();
    }

    private static Double endValue(double rate, double periods, double payment, double presentValue,
            boolean atTheStartOfThePeriod) {
        return new FVCalc(NumericType.INSTANCE, amount(rate), amount(periods), amount(payment), amount(presentValue),
                new ConstantBooleanCalc(BooleanType.INSTANCE, atTheStartOfThePeriod)).evaluate(null);
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
