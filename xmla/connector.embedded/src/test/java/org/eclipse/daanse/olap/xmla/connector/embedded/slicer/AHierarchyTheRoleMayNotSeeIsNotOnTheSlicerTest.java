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

import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * A hierarchy the caller's role may not see is no part of the answer: the slicer leaves it out as it leaves out a
 * hidden one, and keeps every hierarchy the role sees.
 */
class AHierarchyTheRoleMayNotSeeIsNotOnTheSlicerTest {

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
    void theFormatsAreNotOnTheKiosksSlicer() {
        SlicerView slicer = SlicerView.of(shop.datasetAs(ShopWorld.KIOSK_ROLE,
                "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop]"));

        assertThat(slicer.memberOf("[Store].[Format]")).as("a hierarchy the role may not see").isEmpty();
        assertThat(slicer.memberOf("[Store].[City]")).as("a hierarchy the role sees in part").isPresent();
        assertThat(slicer.memberOf("[Ordered].[Year]")).as("a hierarchy the role sees whole").isPresent();
    }

    @Test
    void theFormatsAreOnTheSlicerOfACallerWithoutRole() {
        SlicerView slicer = SlicerView.of(shop.dataset("SELECT {[Measures].[Revenue]} ON 0 FROM [Shop]"));

        assertThat(slicer.memberOf("[Store].[Format]")).isPresent();
    }
}
