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
package org.eclipse.daanse.olap.util.format;

import java.math.BigDecimal;
import java.math.BigInteger;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** A whole number keeps every digit and its sign, however far it reaches beyond the precision of a double. */
class WideIntegerTest {

    @Nested
    class WhenTheValueReachesBeyondFifteenDigits {

        @Test
        void everyDigitAndTheSignReachTheText() {
            FormatProbe.table().in(FormatLocales.ENGLISH)
                    .with("#,##0")
                    .row(new BigInteger("12345678901234567890"), "12,345,678,901,234,567,890")
                    .row(9007199254740993L, "9,007,199,254,740,993")
                    .row(Long.MIN_VALUE, "-9,223,372,036,854,775,808")
                    .with("0")
                    .row(Long.MAX_VALUE, "9223372036854775807")
                    .with("#;(#)")
                    .row(Long.MIN_VALUE, "(9223372036854775808)")
                    .with("0.00")
                    .row(new BigDecimal("12345678901234567.89"), "12345678901234567.89")
                    .check();
        }
    }
}
