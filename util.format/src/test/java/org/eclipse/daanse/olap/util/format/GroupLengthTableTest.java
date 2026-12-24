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

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.util.Locale;
import java.util.Map;

import org.eclipse.daanse.olap.util.format.internal.NumericFormat;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The group lengths a mask was parsed into are remembered, and that memory stays as bounded as the format cache. */
class GroupLengthTableTest {

    private static final int DIFFERENT_MASKS = 10_000;

    @Nested
    class WhenManyDifferentMasksAreFormatted {

        @Test
        void theRememberedGroupLengthsStayBounded() throws ReflectiveOperationException {
            Map<?, ?> groupLengths = groupLengthTable();

            for (int mask = 0; mask < DIFFERENT_MASKS; mask++) {
                new Format("#,##0.00\"" + mask + "\"", Locale.US);
            }

            assertThat(groupLengths.size()).as("remembered group lengths after %d masks", DIFFERENT_MASKS)
                    .isLessThanOrEqualTo(Format.CACHE_LIMIT);
        }
    }

    private static Map<?, ?> groupLengthTable() throws ReflectiveOperationException {
        Field field = NumericFormat.class.getDeclaredField("thousandSeparatorTokenMap");
        field.setAccessible(true);
        return (Map<?, ?>) field.get(null);
    }
}
