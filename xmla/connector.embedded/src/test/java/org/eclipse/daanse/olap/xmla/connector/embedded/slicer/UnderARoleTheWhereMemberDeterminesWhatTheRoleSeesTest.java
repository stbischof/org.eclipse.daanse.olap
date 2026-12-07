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
 * A WHERE member determines the members above it for a caller with a role as for one without, where the role
 * sees them: the lookups are the role's own.
 */
class UnderARoleTheWhereMemberDeterminesWhatTheRoleSeesTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static final String JENA = "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE [Store].[City].[Jena]";

    @Test
    void theCityDeterminesItsCountryForTheKiosk() {
        SlicerView slicer = SlicerView.of(shop.datasetAs(ShopWorld.KIOSK_ROLE, JENA));

        assertThat(slicer.memberOf("[Store].[Country]")).contains("[Store].[Country].[Germany]");
        assertThat(slicer.memberOf("[Store].[Geography]")).contains("[Store].[Geography].[Germany].[Jena]");
    }

    @Test
    void theKioskSeesWhatACallerWithoutRoleSees() {
        SlicerView kiosk = SlicerView.of(shop.datasetAs(ShopWorld.KIOSK_ROLE, JENA));
        SlicerView anyone = SlicerView.of(shop.dataset(JENA));

        assertThat(kiosk.memberOf("[Store].[Geography]")).isEqualTo(anyone.memberOf("[Store].[Geography]"));
        assertThat(kiosk.memberOf("[Store].[Country]")).isEqualTo(anyone.memberOf("[Store].[Country]"));
    }
}
