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
 * A dimension used twice has two sets of hierarchies with the same names. The slicer matches its members to the
 * hierarchy itself, so the member the WHERE clause names stands at its own use and the other use keeps its
 * default.
 */
class EachUseOfADimensionKeepsItsOwnMemberTest {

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
    void theOtherUseKeepsItsDefault() {
        SlicerView slicer = SlicerView
                .of(shop.dataset("SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE [Ordered].[Year].[2025]"));

        assertThat(slicer.memberOf("[Ordered].[Year]")).contains("[Ordered].[Year].[2025]");
        assertThat(slicer.memberOf("[Paid].[Year]")).contains("[Paid].[Year].[All Years]");
    }

    @Test
    void everyHierarchyIsNamedOnce() {
        SlicerView slicer = SlicerView
                .of(shop.dataset("SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE [Paid].[Year].[2024]"));

        assertThat(slicer.axis()).doesNotHaveDuplicates();
        assertThat(slicer.memberOf("[Ordered].[Year]")).contains("[Ordered].[Year].[All Years]");
    }
}
