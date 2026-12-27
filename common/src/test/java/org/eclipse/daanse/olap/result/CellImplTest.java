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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.result.AllocationPolicy;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.api.result.CellSet;
import org.eclipse.daanse.olap.api.result.DrillThroughRows;
import org.eclipse.daanse.olap.api.result.Property;
import org.eclipse.daanse.olap.api.result.Result;
import org.eclipse.daanse.olap.api.result.Scenario;
import org.eclipse.daanse.olap.common.StandardProperty;
import org.junit.jupiter.api.Test;

/**
 * The cell of a cell set wraps the result's cell: values, states and context come from it; a value that is no
 * number says so; a value that is an error gives its message.
 */
class CellImplTest {

    final Cell inner = mock(Cell.class);
    final CellSet cellSet = mock(CellSet.class);
    final CellImpl cell = new CellImpl(mock(Result.class), new int[] { 1, 2 }, cellSet, inner);

    @Test
    void valueNullErrorAndFormattedValueComeFromTheWrappedCell() {
        when(inner.getValue()).thenReturn(2.5);
        when(inner.isNull()).thenReturn(false);
        when(inner.isError()).thenReturn(false);
        when(inner.getFormattedValue()).thenReturn("2.50");

        assertThat(cell.getValue()).isEqualTo(2.5);
        assertThat(cell.getDoubleValue()).isEqualTo(2.5);
        assertThat(cell.isNull()).isFalse();
        assertThat(cell.isError()).isFalse();
        assertThat(cell.getFormattedValue()).isEqualTo("2.50");
        assertThat(cell.getCellSet()).isSameAs(cellSet);
        assertThat(cell.getCoordinateList()).containsExactly(1, 2);
    }

    @Test
    void aValueThatIsNoNumberIsRefusedAsSuch() {
        when(inner.getValue()).thenReturn("text");
        assertThatThrownBy(cell::getDoubleValue).hasMessageContaining("not a number");
        assertThat(cell.getErrorText()).isNull();
    }

    @Test
    void anErrorValueGivesItsMessage() {
        when(inner.getValue()).thenReturn(new IllegalStateException("broken"));
        assertThat(cell.getErrorText()).isEqualTo("broken");
    }

    @Test
    void theContextMemberAndAWritebackGoToTheWrappedCell() {
        Hierarchy hierarchy = mock(Hierarchy.class);
        Member member = mock(Member.class);
        when(inner.getContextMember(hierarchy)).thenReturn(member);
        assertThat(cell.getContextMember(hierarchy)).isSameAs(member);

        Scenario scenario = mock(Scenario.class);
        cell.setValue(scenario, 7, AllocationPolicy.EQUAL_ALLOCATION);
        verify(inner).setValue(scenario, 7, AllocationPolicy.EQUAL_ALLOCATION);
    }

    @Test
    void propertiesAndTheOrdinalComeFromTheWrappedCell() {
        when(inner.getPropertyValue("FORE_COLOR")).thenReturn(255);
        when(inner.getPropertyValue(StandardProperty.CELL_ORDINAL.getName()))
                .thenReturn(7);
        Property foreColor = mock(Property.class);
        when(foreColor.getName()).thenReturn("FORE_COLOR");

        assertThat(cell.getPropertyValue("FORE_COLOR")).isEqualTo(255);
        assertThat(cell.getPropertyValue(foreColor)).isEqualTo(255);
        assertThat(cell.getOrdinal()).isEqualTo(7);
    }

    @Test
    void aCellWithoutDrillThroughGivesNullAndLeavesTheSlot() {
        when(inner.canDrillThrough()).thenReturn(false);
        int[] slot = { -1 };

        assertThat(cell.drillThroughInternal(-1, -1, List.of(), false, null, slot)).isNull();
        assertThat(cell.drillThrough()).isNull();
        assertThat(slot[0]).isEqualTo(-1);
    }

    @Test
    void aCellWithDrillThroughCountsItsRowsIntoTheSlot() {
        when(inner.canDrillThrough()).thenReturn(true);
        when(inner.getDrillThroughCount()).thenReturn(42);
        when(inner.drillThroughInternal(-1, -1, List.of(), false, null))
                .thenReturn(mock(DrillThroughRows.class));
        int[] slot = { -1 };

        assertThat(cell.drillThroughInternal(-1, -1, List.of(), false, null, slot)).isNotNull();
        assertThat(slot[0]).isEqualTo(42);
    }
}
