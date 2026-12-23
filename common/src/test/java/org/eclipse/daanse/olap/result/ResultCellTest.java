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
 *   SmartCity Jena - initial
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.result;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.junit.jupiter.api.Test;

/**
 * The result's own cell offers neither drill-through nor writeback: only a provider's cell does.
 */
class ResultCellTest {

    final ResultImpl result = mock(ResultImpl.class, RETURNS_DEEP_STUBS);
    final ResultCell cell = new ResultCell(result, new int[] { 0 }, new CellInfo(0L));

    @Test
    void itCannotBeDrilledThroughAndSaysSoWhenAsked() {
        when(result.getQuery().getConnection().getContext().getConfig().enableDrillThrough()).thenReturn(false);
        assertThat(cell.canDrillThrough()).isFalse();
        assertThat(cell.getDrillThroughCount()).isEqualTo(-1);
        assertThatThrownBy(() -> cell.drillThroughInternal(10, 0, List.of(), false, null))
                .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("drill-through");
    }

    @Test
    void itTakesNoWriteback() {
        assertThatThrownBy(() -> cell.setValue(null, 1, AllocationPolicy.EQUAL_ALLOCATION))
                .isInstanceOf(UnsupportedOperationException.class).hasMessageContaining("writeback");
    }
}
