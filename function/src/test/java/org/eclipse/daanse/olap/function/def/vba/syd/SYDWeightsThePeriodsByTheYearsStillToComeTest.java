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
package org.eclipse.daanse.olap.function.def.vba.syd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * SYD gives a period the share of cost minus salvage value that matches the years of life still ahead of it.
 */
class SYDWeightsThePeriodsByTheYearsStillToComeTest {

    private static final double COST = 10000.0;
    private static final double SALVAGE = 1000.0;
    private static final double LIFE = 5.0;

    @Test
    void theFirstPeriodTakesTheLargestShare() {
        assertThat(depreciationOf(1.0)).isCloseTo(3000.0, within(1.0e-9));
    }

    @ParameterizedTest(name = "period {0} wears off {1}")
    @MethodSource
    void everyPeriodTakesTheShareOfTheYearsStillAheadOfIt(double period, double expected) {
        assertThat(depreciationOf(period)).isCloseTo(expected, within(1.0e-9));
    }

    static Stream<Arguments> everyPeriodTakesTheShareOfTheYearsStillAheadOfIt() {
        return Stream.of(Arguments.of(1.0, 3000.0), Arguments.of(2.0, 2400.0), Arguments.of(3.0, 1800.0),
                Arguments.of(4.0, 1200.0), Arguments.of(5.0, 600.0));
    }

    @Test
    void thePeriodsTogetherWearOffCostMinusSalvage() {
        double written = 0.0;
        for (int period = 1; period <= (int) LIFE; period++) {
            written += depreciationOf(period);
        }

        assertThat(written).isCloseTo(COST - SALVAGE, within(1.0e-9));
    }

    private static Double depreciationOf(double period) {
        return new SYDCalc(NumericType.INSTANCE, amount(COST), amount(SALVAGE), amount(LIFE), amount(period))
                .evaluate(null);
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
