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
package org.eclipse.daanse.olap.function.def.vba.now;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;

import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** NowCalc answers from the query's start, which the context's clock gives. */
class NowCalcTest {

    private static final LocalDateTime START = LocalDateTime.of(2024, 3, 15, 14, 30, 45, 250_000_000);

    private NowCalc calc;
    private Evaluator evaluator;

    @BeforeEach
    void setUp() {
        evaluator = mock(Evaluator.class);
        when(evaluator.getQueryStartTime()).thenReturn(START);
        calc = new NowCalc(DateTimeType.INSTANCE);
    }

    @Test
    void theQuerysStart() {
        assertThat(calc.evaluate(evaluator)).isEqualTo(START);
    }

    @Test
    void theSameWithinAQuery() {
        assertThat(calc.evaluate(evaluator)).isEqualTo(calc.evaluate(evaluator));
    }

    @Test
    void shouldPreserveTypeInformation() {
        assertThat(calc.getType()).isEqualTo(DateTimeType.INSTANCE);
    }
}
