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
 * A subselect narrows what the axes and the cells see without setting a member: the slicer names the defaults, and
 * where a WHERE clause is there as well, only what it names.
 */
class ASubselectLeavesTheDefaultsTest {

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
    void theSubselectedHierarchyStandsAtItsDefault() {
        SlicerView slicer = SlicerView.of(shop.dataset("SELECT {[Measures].[Revenue]} ON 0 FROM "
                + "(SELECT {[Store].[City].[Jena]} ON 0 FROM [Shop])"));

        assertThat(slicer.memberOf("[Store].[City]")).contains("[Store].[City].[All Cities]");
        assertThat(slicer.info()).contains("[Ordered].[Year]", "[Store].[Format]");
    }

    @Test
    void withAWhereClauseOnlyItsMembersStand() {
        SlicerView slicer = SlicerView.of(shop.dataset("SELECT {[Measures].[Revenue]} ON 0 FROM "
                + "(SELECT {[Store].[City].[Jena]} ON 0 FROM [Shop]) WHERE [Ordered].[Year].[2024]"));

        assertThat(slicer.memberOf("[Ordered].[Year]")).contains("[Ordered].[Year].[2024]");
        assertThat(slicer.memberOf("[Store].[City]")).contains("[Store].[City].[All Cities]");
    }
}
