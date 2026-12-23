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
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A financial function called with fewer arguments answers exactly what it answers with the left out ones
 * written out: factor two, nothing owed at the end and payment at the end of the period.
 */
class LeftOutArgumentsTakeTheirStandardValuesTest {

    @ParameterizedTest(name = "{0} equals {1}")
    @MethodSource
    void theShorterCallAnswersWhatTheFullCallAnswers(String shortCall, String fullCall) {
        thatExpr(shortCall + " = " + fullCall).isTrue();
    }

    static Stream<Arguments> theShorterCallAnswersWhatTheFullCallAnswers() {
        return Stream.of(Arguments.of("DDB(2400, 300, 10, 1)", "DDB(2400, 300, 10, 1, 2)"),
                Arguments.of("FV(0.05, 10, -100)", "FV(0.05, 10, -100, 0, (1 = 0))"),
                Arguments.of("FV(0.05, 10, -100, -1000)", "FV(0.05, 10, -100, -1000, (1 = 0))"),
                Arguments.of("IPmt(0.1, 1, 36, 8000)", "IPmt(0.1, 1, 36, 8000, 0, (1 = 0))"),
                Arguments.of("IPmt(0.1, 1, 36, 8000, 0)", "IPmt(0.1, 1, 36, 8000, 0, (1 = 0))"),
                Arguments.of("PPmt(0.1, 2, 12, 1000)", "PPmt(0.1, 2, 12, 1000, 0, (1 = 0))"),
                Arguments.of("PPmt(0.1, 2, 12, 1000, 0)", "PPmt(0.1, 2, 12, 1000, 0, (1 = 0))"));
    }

    @ParameterizedTest(name = "{0} is a number")
    @ValueSource(strings = { "DDB(2400, 300, 10, 1)", "FV(0.05, 10, -100)", "IPmt(0.1, 1, 36, 8000)",
            "PPmt(0.1, 2, 12, 1000)" })
    void theShorterCallStillAnswersWithANumber(String shortCall) {
        thatExpr("IsNumeric(" + shortCall + ")").isTrue();
    }

    @Test
    void theShorterRateCallAnswersWhatTheFullRateCallAnswers() {
        thatExpr("Rate(12, -146.76331510028726, 1000) = Rate(12, -146.76331510028726, 1000, 0, (1 = 0), 0.1)")
                .isTrue();
    }
}
