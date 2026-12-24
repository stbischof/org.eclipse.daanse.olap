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

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Values that are not ordinary numbers are named, and a value that rounds to zero loses its minus sign. */
class SpecialValueTest {

    @Nested
    class WhenTheValueIsNotAFiniteNumber {

        @Test
        void itIsNamedInsteadOfCountedInDigits() {
            FormatProbe.table().in(FormatLocales.ENGLISH)
                    .with("#,##0")
                    .row(Double.NaN, "NaN")
                    .row(Double.POSITIVE_INFINITY, "Infinity")
                    .row(Double.NEGATIVE_INFINITY, "-Infinity")
                    .with("0.00")
                    .row(Double.POSITIVE_INFINITY, "Infinity")
                    .row(Double.NEGATIVE_INFINITY, "-Infinity")
                    .check();
        }

        @Test
        void aNameGetsNoDecimalPlaces() {
            FormatProbe.formats(Double.NaN, "0.00", FormatLocales.ENGLISH, "NaN");
        }
    }

    @Nested
    class WhenTheValueIsNegativeButRoundsToZero {

        @Test
        void theMinusSignIsDropped() {
            FormatProbe.table().in(FormatLocales.ENGLISH)
                    .with("#,##0")
                    .row(-0.0, "0")
                    .row(-0.001, "0")
                    .with("0.00")
                    .row(-0.0, "0.00")
                    .row(-0.001, "0.00")
                    .check();
        }
    }
}
