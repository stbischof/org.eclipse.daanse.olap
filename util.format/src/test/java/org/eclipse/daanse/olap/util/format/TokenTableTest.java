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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.Locale;

import org.eclipse.daanse.olap.util.format.internal.FormatConstants;
import org.junit.jupiter.api.Test;

/**
 * The token table: the longest token wins from the back, the entry without text is skipped, a code is named by its
 * first token and the list cannot be changed from outside.
 */
class TokenTableTest {

    @Test
    void theLongerTokenWins() {
        LocalDateTime day = LocalDateTime.of(2024, 3, 15, 0, 0);
        FormatProbe.table().in(FormatLocales.ENGLISH)
                .with("yyyy").row(day, "2024")
                .with("yy").row(day, "24")
                .with("mmmmm").row(day, "March")
                .with("Ddd").row(day, "Fri")
                .check();
    }

    @Test
    void aCodeIsNamedByItsFirstTokenAndTheLiteralIsNotABlank() {
        assertThat(FormatConstants.getFormatToken(FormatConstants.FORMAT_LITERAL)).isEqualTo("-");
        assertThat(FormatConstants.getFormatToken(FormatConstants.FORMAT_NULL)).isNull();
    }

    @Test
    void theListCannotBeChangedFromOutside() {
        assertThatThrownBy(() -> Format.getTokenList().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThat(Format.getTokenList()).isNotEmpty();
        assertThat(new Format("#,##0", Locale.US).format(1234)).isEqualTo("1,234");
    }
}
