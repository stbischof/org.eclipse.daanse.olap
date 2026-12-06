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
 * A member determines what lies above it, not what lies below: a country with two cities determines no city, a
 * category with two subcategories no subcategory. The user hierarchy then shows the member at the named level.
 */
class OnlyWhatFollowsUniquelyIsDeterminedTest {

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
    void aCountryDeterminesNoCity() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Store].[Country].[Germany]"));

        assertThat(slicer.memberOf("[Store].[City]")).contains("[Store].[City].[All Cities]");
        assertThat(slicer.memberOf("[Store].[Geography]")).contains("[Store].[Geography].[Germany]");
    }

    @Test
    void aCategoryDeterminesNoSubcategory() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "[Product].[Category].[Bikes]"));

        assertThat(slicer.memberOf("[Product].[Subcategory]")).contains("[Product].[Subcategory].[All Subcategories]");
        assertThat(slicer.memberOf("[Product].[Range]")).contains("[Product].[Range].[Bikes]");
    }
}
