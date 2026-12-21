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
package org.eclipse.daanse.olap.nullsemantics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.olap.api.result.CellValue;
import org.eclipse.daanse.olap.api.result.ErrorValue;
import org.eclipse.daanse.olap.api.result.NotLoaded;
import org.eclipse.daanse.olap.api.result.NullValue;
import org.eclipse.daanse.olap.api.result.ObjectValue;
import org.junit.jupiter.api.Test;

/**
 * The four states of a cell value and how they translate to and from the legacy objects.
 */
class CellValueStatesTest {

    @Test
    void eachLegacyObjectBecomesItsStateAndBackUnchanged() {
        IllegalStateException failure = new IllegalStateException("broken");
        assertThat(CellValue.fromLegacyValue(null)).isSameAs(NullValue.INSTANCE);
        assertThat(CellValue.fromLegacyValue(NotLoaded.INSTANCE)).isSameAs(NotLoaded.INSTANCE);
        assertThat(CellValue.fromLegacyValue(failure)).isEqualTo(new ErrorValue(failure));
        assertThat(CellValue.fromLegacyValue(3.5)).isEqualTo(new ObjectValue(3.5));
        for (Object legacy : new Object[] { null, NotLoaded.INSTANCE, failure, 3.5, "text" }) {
            assertThat(CellValue.fromLegacyValue(legacy).toLegacyValue()).isSameAs(legacy);
        }
    }

    @Test
    void aStateIsNotWrappedTwice() {
        CellValue value = new ObjectValue(1);
        assertThat(CellValue.fromLegacyValue(value)).isSameAs(value);
    }

    @Test
    void anErrorOrObjectWithoutContentIsRefusedWithAMessage() {
        assertThatThrownBy(() -> new ErrorValue(null)).hasMessageContaining("cause");
        assertThatThrownBy(() -> new ObjectValue(null)).hasMessageContaining("NullValue.INSTANCE");
    }

    @Test
    void theMarkersSayWhatTheyAreAndAFreshMarkerIsEqualButNotTheSame() {
        assertThat(NullValue.INSTANCE.toString()).isEqualTo("NULL");
        assertThat(NotLoaded.INSTANCE.toString()).isEqualTo("NOT_LOADED");
        NotLoaded fresh = new NotLoaded();
        assertThat(fresh).isEqualTo(NotLoaded.INSTANCE).isNotSameAs(NotLoaded.INSTANCE);
    }
}
