/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.function.def.excel.asin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.testkit.core.Calcs;
import org.eclipse.daanse.olap.testkit.core.Fake;
import org.junit.jupiter.api.Test;

/**
 * Asinh far out: a finite, right value for arguments of large magnitude, instead of infinity, NaN or
 * cancellation -- log(x + sqrt(1 + x*x)) cancels for a large negative x and overflows for a huge one.
 */
class AsinhFarOutTest {

    private static Double asinh(double x) {
        return new AsinhCalc(NumericType.INSTANCE, Calcs.of(x)).evaluate(Fake.evaluator().build());
    }

    @Test
    void asinhOfALargeNegativeNumber() {
        assertThat(asinh(-1e8)).isCloseTo(-19.113827924512311, within(1e-9));
        assertThat(asinh(-1e4)).isCloseTo(-9.903487555036127, within(1e-12));
    }

    @Test
    void asinhOfMinusInfinity() {
        assertThat(asinh(Double.NEGATIVE_INFINITY)).isEqualTo(Double.NEGATIVE_INFINITY);
    }
}
