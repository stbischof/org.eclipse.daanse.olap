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
 * The order of the slicer: the hierarchies the WHERE clause names come first, in the order it names them; the
 * others follow in the order of the cube, the measures first, then dimension by dimension, hierarchy by hierarchy.
 */
class TheHierarchiesWhereNamesComeFirstTest {

    private static final String ROWS = "SELECT [Product].[Category].[Category].Members ON 0 FROM [Shop]";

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
    void withoutWhereTheCubeOrderHolds() {
        assertThat(SlicerView.of(shop.dataset(ROWS)).axis()).containsExactly("[Measures]", "[Ordered].[Calendar]",
                "[Ordered].[Year]", "[Paid].[Calendar]", "[Paid].[Year]", "[Product].[Range]",
                "[Product].[Subcategory]", "[Store].[Geography]", "[Store].[Country]", "[Store].[City]",
                "[Store].[Format]", "[Version].[Version]", "[Currency].[Currency]", "[Scenario].[Scenario]");
    }

    @Test
    void theNamedHierarchiesComeFirstInTheOrderTheWhereClauseNamesThem() {
        SlicerView slicer = SlicerView
                .of(shop.dataset(ROWS + " WHERE ([Store].[City].[Lyon], [Measures].[Units], [Ordered].[Year].[2024])"));

        assertThat(slicer.axis()).startsWith("[Store].[City]", "[Measures]", "[Ordered].[Year]", "[Ordered].[Calendar]",
                "[Paid].[Calendar]");
        assertThat(slicer.info()).as("the AxisInfo in the same order").isEqualTo(slicer.axis());
    }

    @Test
    void aNamedHiddenHierarchyComesFirstToo() {
        SlicerView slicer = SlicerView.of(shop.dataset("SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] "
                + "WHERE ([Product].[Code].[P-10], [Store].[Country].[Germany])"));

        assertThat(slicer.axis()).startsWith("[Product].[Code]", "[Store].[Country]", "[Ordered].[Calendar]");
    }
}
