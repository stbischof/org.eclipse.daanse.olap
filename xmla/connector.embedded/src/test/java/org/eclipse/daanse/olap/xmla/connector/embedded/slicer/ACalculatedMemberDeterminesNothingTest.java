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
 * A calculated member in WHERE stands there itself and determines nothing, as Analysis Services answers it.
 */
class ACalculatedMemberDeterminesNothingTest {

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
    void theCountryStaysAtItsDefault() {
        SlicerView slicer = SlicerView.of(shop.dataset("WITH MEMBER [Store].[City].[East] AS "
                + "Aggregate({[Store].[City].[Berlin], [Store].[City].[Jena]}) "
                + "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE [Store].[City].[East]"));

        assertThat(slicer.memberOf("[Store].[City]")).contains("[Store].[City].[East]");
        assertThat(slicer.memberOf("[Store].[Country]")).contains("[Store].[Country].[All Countries]");
    }
}
