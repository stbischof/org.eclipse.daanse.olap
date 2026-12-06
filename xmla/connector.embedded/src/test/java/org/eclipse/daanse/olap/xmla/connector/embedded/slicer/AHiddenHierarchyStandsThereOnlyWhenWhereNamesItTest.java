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
 * A hidden hierarchy is not on the slicer, unless the WHERE clause names a member of it: then the cells were read
 * at that member, and the slicer says so.
 */
class AHiddenHierarchyStandsThereOnlyWhenWhereNamesItTest {

    private static final String REVENUE = "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop]";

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
    void aHiddenHierarchyIsLeftOut() {
        assertThat(SlicerView.of(shop.dataset(REVENUE)).info()).doesNotContain("[Product].[Code]");
    }

    @Test
    void aHiddenHierarchyTheWhereClauseNamesIsThere() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + " WHERE [Product].[Code].[G-300]"));

        assertThat(slicer.info()).contains("[Product].[Code]");
        assertThat(slicer.memberOf("[Product].[Code]")).contains("[Product].[Code].[G-300]");
    }
}
