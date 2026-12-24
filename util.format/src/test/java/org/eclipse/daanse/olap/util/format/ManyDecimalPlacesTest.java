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

/** A mask with more decimal places than the value has digits pads with zeroes, never with older digits. */
class ManyDecimalPlacesTest {

    private static final String TWENTY_TWO_DECIMAL_PLACES = "0." + "0".repeat(22);

    @Nested
    class WhenTheValueWasRoundedBeforeItWasWritten {

        @Test
        void thePlacesBehindTheValueArePaddedWithZeroes() {
            FormatProbe.formats(1.2345678901234568E-5, TWENTY_TWO_DECIMAL_PLACES, FormatLocales.ENGLISH,
                    "0.0000123456789012345680");
        }
    }
}
