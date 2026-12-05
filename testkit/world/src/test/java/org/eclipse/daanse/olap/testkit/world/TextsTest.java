/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class TextsTest {

    @Test
    void wholeNumbersLoseTheirDecimals() {
        assertThat(Texts.value(10.0)).isEqualTo("10");
        assertThat(Texts.value(10.5)).isEqualTo("10.5");
        assertThat(Texts.value(null)).isEmpty();
    }

    @Test
    void aMismatchShowsBothSidesOneValuePerLine() {
        assertThat(Texts.mismatch("names", List.of("Berlin"), List.of("Berlin", 2.0)))
                .hasMessage("names\nexpected:\n  Berlin\nactual:\n  Berlin\n  2\n");
    }
}
