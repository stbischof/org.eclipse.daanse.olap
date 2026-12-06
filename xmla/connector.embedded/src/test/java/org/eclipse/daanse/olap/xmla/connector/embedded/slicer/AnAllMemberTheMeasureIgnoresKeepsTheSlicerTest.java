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
 * The All member of a dimension the measures ignore names nothing they could have been read at: the slicer stays,
 * with that member on it, as Analysis Services answers it.
 */
class AnAllMemberTheMeasureIgnoresKeepsTheSlicerTest {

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
    void theAllCurrenciesKeepTheSlicer() {
        // the sales are not kept per currency and ignore it
        SlicerView slicer = SlicerView.of(shop.dataset(
                "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE [Currency].[Currency].[All Currencies]"));

        assertThat(slicer.memberOf("[Currency].[Currency]")).contains("[Currency].[Currency].[All Currencies]");
        assertThat(slicer.memberOf("[Store].[City]")).as("a hierarchy on no axis").isPresent();
    }
}
