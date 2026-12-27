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
package org.eclipse.daanse.olap.util.format.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import org.eclipse.daanse.olap.util.format.Format;
import org.junit.jupiter.api.Test;

/**
 * A compound format writes its parts in turn for a number, a long, a text and a date; a literal writes its text for
 * every type; a compound of fewer than two parts is refused with a message.
 */
class CompoundFormatTest {

    @Test
    void everyPartWritesInTurnForEveryKindOfValue() {
        CompoundFormat compound = new CompoundFormat(List.of(new LiteralFormat("a"), new LiteralFormat("b")));
        StringBuilder sb = new StringBuilder();
        compound.format(1.5, sb);
        compound.format(2L, sb);
        compound.format("x", sb);
        compound.format(LocalDateTime.of(2024, 3, 15, 0, 0), sb);
        assertThat(sb.toString()).isEqualTo("abababab");
    }

    @Test
    void literalsAndTokensMixForANumberAndForADate() {
        assertThat(Format.get("\"x\"0.0", Locale.US).format(5)).isEqualTo("x5.0");
        assertThat(Format.get("\"on \"yyyy", Locale.US).format(LocalDateTime.of(2024, 3, 15, 0, 0)))
                .isEqualTo("on 2024");
    }

    @Test
    void fewerThanTwoPartsAreRefusedWithAMessage() {
        assertThatThrownBy(() -> new CompoundFormat(List.of(new LiteralFormat("a"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("two parts");
        assertThatThrownBy(() -> new CompoundFormat(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CompoundFormat(null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("none");
    }
}
