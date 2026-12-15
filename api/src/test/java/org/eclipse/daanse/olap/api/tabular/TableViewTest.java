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
package org.eclipse.daanse.olap.api.tabular;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class TableViewTest {

    @Test
    void theContextIsSetToAViewByItsValueTheDimensionsWithoutOne() {
        assertThat(TableView.of("Classes")).isEqualTo(TableView.CLASS_TABLES);
        assertThat(TableView.of("dimensions")).as("ignoring case").isEqualTo(TableView.DIMENSION_TABLES);
        assertThat(TableView.of(null)).isEqualTo(TableView.DIMENSION_TABLES);
        assertThat(TableView.of(" ")).isEqualTo(TableView.DIMENSION_TABLES);
        assertThat(TableView.CLASS_TABLES.settingValue()).isEqualTo("Classes");
        assertThatIllegalArgumentException().isThrownBy(() -> TableView.of("Cubes"))
                .withMessageContaining("Dimensions").withMessageContaining("Classes");
    }
}
