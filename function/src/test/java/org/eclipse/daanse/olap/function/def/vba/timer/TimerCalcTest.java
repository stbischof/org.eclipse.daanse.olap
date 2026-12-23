/*
 * Copyright (c) 2024 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.vba.timer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** TimerCalc answers from the query's start, which the context's clock gives. */
class TimerCalcTest {

    private static final LocalDateTime START = LocalDateTime.of(2024, 3, 15, 14, 30, 45, 250_000_000);

    private TimerCalc calc;
    private Evaluator evaluator;

    @BeforeEach
    void setUp() {
        evaluator = mock(Evaluator.class);
        when(evaluator.getQueryStartTime()).thenReturn(START);
        calc = new TimerCalc(NumericType.INSTANCE);
    }

    @Test
    void theSecondsSinceMidnightOfTheQuerysStart() {
        assertThat(calc.evaluate(evaluator)).isEqualTo(14 * 3600 + 30 * 60 + 45 + 0.25);
    }

    @Test
    void atMidnightItIsNought() {
        when(evaluator.getQueryStartTime()).thenReturn(LocalDateTime.of(2024, 3, 31, 0, 0));
        assertThat(calc.evaluate(evaluator)).isEqualTo(0.0);
    }

    @Test
    void shouldPreserveTypeInformation() {
        assertThat(calc.getType()).isEqualTo(NumericType.INSTANCE);
    }
}
