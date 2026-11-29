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
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Locale;

import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.connection.ConnectionProps;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.junit.jupiter.api.Test;

/** The locale a connection formats in comes from the properties it was opened with. */
class ConnectionLocaleTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop").cube("Sales", c -> c.measure("Amount")).build();

    private static ProviderContext context() {
        return OlapProvider.context(CATALOG).members(mock(MemberSource.class)).cells(mock(CellSource.class)).start();
    }

    @Test
    void aConnectionOpenedWithALocaleAnswersThatLocale() {
        try (ProviderContext context = context()) {
            Connection connection = context.getConnection(new ConnectionProps(List.of(), Locale.GERMANY));

            assertThat(connection.getLocale()).isEqualTo(Locale.GERMANY);
        }
    }

    @Test
    void aConnectionOpenedWithoutPropertiesFormatsInTheLocaleOfTheMachine() {
        try (ProviderContext context = context()) {
            assertThat(context.getConnectionWithDefaultRole().getLocale()).isEqualTo(Locale.getDefault());
            assertThat(context.getConnection(null).getLocale()).isEqualTo(Locale.getDefault());
            assertThat(context.getConnection(new ConnectionProps()).getLocale()).isEqualTo(Locale.getDefault());
        }
    }

    @Test
    void twoConnectionsOfOneContextKeepTheirOwnLocale() {
        try (ProviderContext context = context()) {
            Connection french = context.getConnection(new ConnectionProps(List.of(), Locale.FRANCE));
            Connection japanese = context.getConnection(new ConnectionProps(List.of(), Locale.JAPAN));

            assertThat(french.getLocale()).isEqualTo(Locale.FRANCE);
            assertThat(japanese.getLocale()).isEqualTo(Locale.JAPAN);
        }
    }
}
