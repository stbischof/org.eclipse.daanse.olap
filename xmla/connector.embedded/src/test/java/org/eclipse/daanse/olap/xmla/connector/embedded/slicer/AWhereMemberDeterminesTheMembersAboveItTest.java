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
package org.eclipse.daanse.olap.xmla.connector.embedded.slicer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A WHERE member determines, for a hierarchy at its default, the member above it that it belongs to: the country
 * of a city, the year of a month; and a user hierarchy that holds the named level shows the member at that level.
 * A hierarchy no hierarchy relates to the named level stays at its default, as Analysis Services answers it.
 */
class AWhereMemberDeterminesTheMembersAboveItTest {

    private static final String REVENUE = "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE ";

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    @Test
    void aCityDeterminesItsCountry() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Store].[City].[Jena]"));

        assertThat(slicer.memberOf("[Store].[Country]")).contains("[Store].[Country].[Germany]");
    }

    @Test
    void theUserHierarchyShowsTheCityUnderItsCountry() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Store].[City].[Jena]"));

        assertThat(slicer.memberOf("[Store].[Geography]")).contains("[Store].[Geography].[Germany].[Jena]");
    }

    @Test
    void aHierarchyBesideTheCityStaysAtItsDefault() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Store].[City].[Jena]"));

        assertThat(slicer.memberOf("[Store].[Format]")).contains("[Store].[Format].[All Formats]");
    }

    @Test
    void aMonthDeterminesItsYear() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Ordered].[Calendar].[2025].[2025-07]"));

        assertThat(slicer.memberOf("[Ordered].[Year]")).contains("[Ordered].[Year].[2025]");
    }

    @Test
    void aMemberOfTheUserHierarchyDeterminesItsAttributes() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Store].[Geography].[France].[Lyon]"));

        assertThat(slicer.memberOf("[Store].[Country]")).contains("[Store].[Country].[France]");
        assertThat(slicer.memberOf("[Store].[City]")).contains("[Store].[City].[Lyon]");
    }
}
