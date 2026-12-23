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
package org.eclipse.daanse.olap.function.def.vba.ddb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.eclipse.daanse.olap.function.TestCatalogExpressions.thatExpr;

import java.util.stream.Stream;

import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.calc.base.constant.ConstantDoubleCalc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * DDB writes an asset down by a fixed share of the book value still left, and never past the salvage value.
 */
class DDBDepreciatesTheBookValueTest {

    private static final double COST = 2400.0;
    private static final double SALVAGE = 300.0;
    private static final double LIFE = 10.0;
    private static final double FACTOR = 2.0;

    @Test
    void theFirstPeriodTakesTheFactorShareOfTheWholeCost() {
        assertThat(depreciationOf(1.0)).isCloseTo(480.0, within(1.0e-6));
    }

    @Test
    void theSecondPeriodTakesTheFactorShareOfWhatIsLeft() {
        assertThat(depreciationOf(2.0)).isCloseTo(384.0, within(1.0e-6));
    }

    @ParameterizedTest(name = "period {0} writes off {1}")
    @MethodSource
    void everyPeriodWritesDownTheBookValueThatIsLeft(double period, double expected) {
        assertThat(depreciationOf(period)).isCloseTo(expected, within(1.0e-6));
    }

    static Stream<Arguments> everyPeriodWritesDownTheBookValueThatIsLeft() {
        return Stream.of(Arguments.of(1.0, 480.0), Arguments.of(2.0, 384.0), Arguments.of(3.0, 307.2),
                Arguments.of(4.0, 245.76), Arguments.of(5.0, 196.608), Arguments.of(6.0, 157.2864),
                Arguments.of(7.0, 125.82912), Arguments.of(8.0, 100.663296), Arguments.of(9.0, 80.5306368),
                Arguments.of(10.0, 22.1225472));
    }

    @Test
    void theLastPeriodStopsAtTheSalvageValue() {
        assertThat(depreciationOf(10.0)).isCloseTo(22.1225472, within(1.0e-6));
    }

    @Test
    void thePeriodsTogetherWriteOffCostMinusSalvage() {
        double written = 0.0;
        for (int period = 1; period <= (int) LIFE; period++) {
            written += depreciationOf(period);
        }
        assertThat(written).isCloseTo(COST - SALVAGE, within(1.0e-6));
    }

    @Test
    void theFactorIsTwoWhenTheFifthArgumentIsLeftOut() {
        thatExpr("DDB(2400, 300, 10, 1)").is(480.0);
    }

    private static Double depreciationOf(double period) {
        return new DDBCalc(NumericType.INSTANCE, amount(COST), amount(SALVAGE), amount(LIFE), amount(period),
                amount(FACTOR)).evaluate(null);
    }

    private static ConstantDoubleCalc amount(double value) {
        return new ConstantDoubleCalc(NumericType.INSTANCE, value);
    }
}
