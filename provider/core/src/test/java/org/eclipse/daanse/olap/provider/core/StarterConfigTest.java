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
package org.eclipse.daanse.olap.provider.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.mockito.Mockito.mock;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.junit.jupiter.api.Test;

class StarterConfigTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount")).build();

    private static OlapProvider.Starter starter() {
        return OlapProvider.context(CATALOG).members(mock(MemberSource.class)).cells(mock(CellSource.class));
    }

    @Test
    void aSettingGivenToTheStarterIsReadByTheStartedContext() {
        try (ProviderContext context = starter().config("resultLimit", 7).config("caseSensitive", true).start()) {
            assertThat(context.getConfig().resultLimit()).isEqualTo(7);
            assertThat(context.getConfig().caseSensitive()).isTrue();
        }
    }

    @Test
    void theLastValueForAKeyWins() {
        try (ProviderContext context = starter().config("resultLimit", 7).config("resultLimit", 9).start()) {
            assertThat(context.getConfig().resultLimit()).isEqualTo(9);
        }
    }

    @Test
    void withoutASettingTheContextKeepsItsDefault() {
        try (ProviderContext context = starter().start()) {
            assertThat(context.getConfig().resultLimit()).isZero();
            assertThat(context.getConfigValue("resultLimit", -1, Integer.class)).isEqualTo(-1);
        }
    }

    @Test
    void aSettingWithoutKeyOrValueIsRefused() {
        assertThatNullPointerException().isThrownBy(() -> starter().config(null, 1)).withMessage("key");
        assertThatNullPointerException().isThrownBy(() -> starter().config("resultLimit", null)).withMessage("value");
    }
}
