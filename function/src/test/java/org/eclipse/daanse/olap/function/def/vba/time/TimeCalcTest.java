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
package org.eclipse.daanse.olap.function.def.vba.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** TimeCalc answers from the query's start, which the context's clock gives. */
class TimeCalcTest {

    private static final LocalDateTime START = LocalDateTime.of(2024, 3, 15, 14, 30, 45, 250_000_000);

    private TimeCalc calc;
    private Evaluator evaluator;

    @BeforeEach
    void setUp() {
        evaluator = mock(Evaluator.class);
        when(evaluator.getQueryStartTime()).thenReturn(START);
        calc = new TimeCalc(DateTimeType.INSTANCE);
    }

    @Test
    void theTimeOfDayOnTheOriginDay() {
        // every time-only value sits on 1970-01-01
        assertThat(calc.evaluate(evaluator)).isEqualTo(LocalDateTime.of(1970, 1, 1, 14, 30, 45, 250_000_000));
    }

    @Test
    void shouldPreserveTypeInformation() {
        assertThat(calc.getType()).isEqualTo(DateTimeType.INSTANCE);
    }
}
