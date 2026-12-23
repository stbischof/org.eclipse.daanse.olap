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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * An asset that lasts no time, an annuity without periods and a period outside the life of an asset are
 * refused with a message instead of answering with infinity or with more than there ever was to write off.
 */
class ArgumentsOutsideTheDomainAreRefusedTest {

    @ParameterizedTest(name = "{0} names {1}")
    @MethodSource
    void anAssetOrAnAnnuityWithoutAnyPeriodsIsRefused(String call, String functionName) {
        thatExpr(call).fails().withMessageContaining(functionName);
    }

    static Stream<Arguments> anAssetOrAnAnnuityWithoutAnyPeriodsIsRefused() {
        return Stream.of(Arguments.of("SLN(10000, 1000, 0)", "SLN"), Arguments.of("DDB(2400, 300, 0, 1)", "DDB"),
                Arguments.of("SYD(10000, 1000, 0, 1)", "SYD"),
                Arguments.of("Pmt(0.1, 0, 1000, 0, (1 = 0))", "Pmt"));
    }

    @ParameterizedTest(name = "{0} names {1}")
    @MethodSource
    void aPeriodOutsideTheLifeItBelongsToIsRefused(String call, String functionName) {
        thatExpr(call).fails().withMessageContaining(functionName);
    }

    static Stream<Arguments> aPeriodOutsideTheLifeItBelongsToIsRefused() {
        return Stream.of(Arguments.of("DDB(2400, 300, 10, 99)", "DDB"), Arguments.of("SYD(10000, 1000, 5, 9)", "SYD"),
                Arguments.of("SYD(10000, 1000, 5, 0)", "SYD"), Arguments.of("IPmt(0.1, 99, 12, 1000)", "IPmt"),
                Arguments.of("PPmt(0.1, 99, 12, 1000)", "PPmt"));
    }
}
