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
package org.eclipse.daanse.olap.api.action;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** The coordinate type of an action is read by the content of its name, not by the identity of the text. */
class CoordinateTypeEnumTest {

    @Test
    void aTextBuiltAtRunTimeNamesItsConstant() {
        assertThat(CoordinateTypeEnum.fromValue(new String("CUBE"))).isEqualTo(CoordinateTypeEnum.CUBE);
        assertThat(CoordinateTypeEnum.fromValue(new StringBuilder("CE").append("LL").toString()))
                .isEqualTo(CoordinateTypeEnum.CELL);
    }

    @Test
    void anUnknownNameIsRefusedNamingIt() {
        assertThatThrownBy(() -> CoordinateTypeEnum.fromValue("XYZ")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("XYZ");
    }
}
