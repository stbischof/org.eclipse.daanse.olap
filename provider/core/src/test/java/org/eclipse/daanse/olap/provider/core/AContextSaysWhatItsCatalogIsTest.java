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

import java.util.Locale;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.MemberSource;
import org.junit.jupiter.api.Test;

/**
 * A context held in code says what its catalog is, as the catalog's description gives it: the text a client reads in
 * the catalog's row (DBSCHEMA_CATALOGS); none where the catalog has none.
 */
class AContextSaysWhatItsCatalogIsTest {

    @Test
    void theContextGivesTheTextOfItsCatalog() {
        try (ProviderContext context = OlapProvider.context(Olap.catalog("Shop").description("What a shop sold.")
                .description(Locale.GERMAN, "Was ein Laden verkaufte.").cube("Sales", c -> c.measure("Amount"))
                .build()).members(mock(MemberSource.class)).cells(mock(CellSource.class)).start()) {
            assertThat(context.getDescription()).as("the text of the catalog").contains("What a shop sold.");
        }
    }

    @Test
    void theContextGivesTheTextOfItsCatalogInTheLanguageAsked() {
        try (ProviderContext context = OlapProvider.context(Olap.catalog("Shop").description("What a shop sold.")
                .description(Locale.GERMAN, "Was ein Laden verkaufte.").cube("Sales", c -> c.measure("Amount"))
                .build()).members(mock(MemberSource.class)).cells(mock(CellSource.class)).start()) {
            assertThat(context.getDescription(Locale.GERMANY)).as("the text asked for in German, as in Germany")
                    .contains("Was ein Laden verkaufte.");
            assertThat(context.getDescription(Locale.FRENCH)).as("the text asked for in a language it has none in")
                    .contains("What a shop sold.");
        }
    }

    @Test
    void aCatalogWithoutATextGivesNone() {
        try (ProviderContext context = OlapProvider.context(Olap.catalog("Shop").cube("Sales", c -> c.measure(
                "Amount")).build()).members(mock(MemberSource.class)).cells(mock(CellSource.class)).start()) {
            assertThat(context.getDescription()).as("the text of a catalog without one").isEmpty();
        }
    }
}
