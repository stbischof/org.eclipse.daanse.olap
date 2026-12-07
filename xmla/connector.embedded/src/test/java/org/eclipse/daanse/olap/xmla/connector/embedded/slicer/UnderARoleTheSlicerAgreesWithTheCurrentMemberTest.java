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
 * Under a role whose grant leaves out the default member, the slicer names the member the statement was
 * evaluated at for that role: the member CurrentMember gives, never the default the role may not see.
 */
class UnderARoleTheSlicerAgreesWithTheCurrentMemberTest {

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static final String VERSION = "WITH MEMBER [Measures].[Version] AS "
            + "[Version].[Version].CurrentMember.UniqueName SELECT {[Measures].[Version]} ON 0 FROM [Shop]";

    @Test
    void theSlicerNamesTheMemberTheCellsWereReadAt() {
        MdDataset answer = shop.datasetAs(ShopWorld.KIOSK_ROLE, VERSION);
        String evaluatedAt = answer.getCellData().getCell().getFirst().getValue().getValue();

        assertThat(SlicerView.of(answer).memberOf("[Version].[Version]")).contains(evaluatedAt);
    }

    @Test
    void theDefaultTheRoleMayNotSeeIsNotNamed() {
        MdDataset answer = shop.datasetAs(ShopWorld.KIOSK_ROLE, VERSION);

        assertThat(SlicerView.of(answer).memberOf("[Version].[Version]")).contains("[Version].[Version].[Forecast]");
    }
}
