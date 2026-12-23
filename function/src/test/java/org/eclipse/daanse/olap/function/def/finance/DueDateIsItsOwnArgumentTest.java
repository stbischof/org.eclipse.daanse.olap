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
package org.eclipse.daanse.olap.function.def.finance;

import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatExpr;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Whether a payment falls at the start or at the end of its period is an argument of its own, and an amount
 * left over at the end of the annuity is another.
 */
class DueDateIsItsOwnArgumentTest {

    private static final String PAYMENT_AT_THE_END = "(1 = 0)";
    private static final String PAYMENT_AT_THE_START = "(1 = 1)";

    @Test
    void twelvePaymentsAtTheEndOfThePeriodRepayTheLoanTheyWereWorkedOutFrom() {
        thatValueOf("Pmt(0.1, 12, 1000, 0, " + PAYMENT_AT_THE_END + ")", -146.76331510028726);
    }

    @Test
    void theLoanBehindTwelvePaymentsAtTheEndOfThePeriodIsFoundAgain() {
        thatValueOf("PV(0.1, 12, -146.76331510028726, 0, " + PAYMENT_AT_THE_END + ")", 1000.0);
    }

    @ParameterizedTest(name = "{0} is {1}")
    @MethodSource
    void theFlagForPaymentAtTheStartIsReadAndAnAmountLeftOverIsNotMistakenForIt(String call, double expected) {
        thatValueOf(call, expected);
    }

    static Stream<Arguments> theFlagForPaymentAtTheStartIsReadAndAnAmountLeftOverIsNotMistakenForIt() {
        return Stream.of(Arguments.of("Pmt(0.1, 12, 1000, 0, " + PAYMENT_AT_THE_START + ")", -133.42119554571568),
                Arguments.of("Pmt(0.1, 12, 1000, 500, " + PAYMENT_AT_THE_END + ")", -170.14497265043087),
                Arguments.of("PV(0.1, 12, -146.76331510028726, 0, " + PAYMENT_AT_THE_START + ")",
                        1100.0000000000002));
    }

    @Test
    void countingThePeriodsOfAnAnnuityAnswersTheNumberOfPayments() {
        thatValueOf("NPer(0.1, -146.76331510028726, 1000, 0, " + PAYMENT_AT_THE_END + ")", 12.0);
    }

    private static void thatValueOf(String expression, double expected) {
        thatExpr("Abs(" + expression + " - (" + expected + ")) < 0.000001").isTrue();
    }
}
