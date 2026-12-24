 /*
 * This software is subject to the terms of the Eclipse Public License v1.0
 * Agreement, available at the following URL:
 * http://www.eclipse.org/legal/epl-v10.html.
 * You must accept the terms of that agreement to use this software.
 *
 * Copyright (c) 2016-2017 Hitachi Vantara.
 * All Rights Reserved.
 *
 * ---- All changes after Fork in 2023 ------------------------
 *
 * Project: Eclipse daanse
 *
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 */

package org.eclipse.daanse.olap.format;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Unit Test for {@link DefaultFormatter}.
 */
class DefaultFormatterTest {

    // property values and their expected formatted values
    private static final Map<Object, String> VALUES =
            new HashMap<>() {{
                // string
                put("String", "String");

                // integer
                put(1234567, "1234567");
                put(0, "0");
                put(-0, "0");
                put(-1234567890, "-1234567890");

                // long
                put(1234567L, "1234567");
                put(0L, "0");
                put(-1234567890123456L, "-1234567890123456");
                put(1200000000000000000L, "1200000000000000000");

                // float
                put(1234567f, "1234567");
                put(1234567.0f, "1234567");
                put(123.4567f, "123.4567");
                put(0f, "0");
                put(0.0f, "0");
                put(1.234567e-1f, "0.1234567");
                put(1.234567e-23f, "0.00000000000000000000001234567");
                put(1.234567e20f, "123456700000000000000");

                // double
                put(123.4567, "123.4567");
                put(1.234567e2, "123.4567");
                put(1.234567e25, "12345670000000000000000000");
                put(0.1234567, "0.1234567");
                put(1.234567e-1, "0.1234567");
                put(1200000000000000000.0, "1200000000000000000");
                put(
                    0.00000000000000000001234567,
                    "0.00000000000000000001234567");
                put(1.234567e-20, "0.00000000000000000001234567");
                put(12E2, "1200");
                put(12E20, "1200000000000000000000");
                put(1.2E21, "1200000000000000000000");
                put(1.2E-20, "0.000000000000000000012");
                put(-1.2E-20, "-0.000000000000000000012");

                // a float shows its own digits, not those of the double next to it
                put(0.1f, "0.1");
                put(3.3f, "3.3");

                // big decimal, a negative scale written out
                put(new BigDecimal("1.50"), "1.5");
                put(new BigDecimal("1.2E+3"), "1200");
                put(new BigDecimal(BigInteger.valueOf(12), -20), "1200000000000000000000");
                put(new BigInteger("123456789012345678901234567890"), "123456789012345678901234567890");

                // what no big decimal can hold is shown as text
                put(Double.NaN, "NaN");
                put(Double.POSITIVE_INFINITY, "Infinity");
                put(Double.NEGATIVE_INFINITY, "-Infinity");
                put(Float.NaN, "NaN");
            }};

    private DefaultFormatter formatter = new DefaultFormatter();

    /**
     * <p>
     * Given that the value to format is a number.
     * </p>
     * When the formatted value is requested, then the output should not contain
     * any unwanted decimal digits due to floating point representation,
     * as well as scientific notations.
     */
    @Test
    void nullStaysNull() {
        assertThat(formatter.format(null)).isNull();
    }

    @Test
    void numberFormatting() {
        for (Map.Entry<Object, String> entry : VALUES.entrySet()) {
            String formatted = formatter.format(entry.getKey());

            assertThat(formatted).as("Value type: " + entry.getKey().getClass().toString()).isEqualTo(entry.getValue());
        }
    }
}