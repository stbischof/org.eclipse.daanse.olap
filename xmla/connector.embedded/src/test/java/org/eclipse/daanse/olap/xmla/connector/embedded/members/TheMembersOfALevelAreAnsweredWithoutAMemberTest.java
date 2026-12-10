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
package org.eclipse.daanse.olap.xmla.connector.embedded.members;

import static org.assertj.core.api.Assertions.assertThat;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * MDSCHEMA_MEMBERS restricted by a level, and no member, answers every member of that level, whatever its size.
 */
class TheMembersOfALevelAreAnsweredWithoutAMemberTest {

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
    void theCitiesOfTheCityLevel() {
        assertThat(Members.names(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]")))
                .containsExactlyInAnyOrder("[Store].[City].[Berlin]", "[Store].[City].[Jena]", "[Store].[City].[Lyon]");
    }

    @Test
    void theSubcategoriesOfALevelInTheMiddle() {
        assertThat(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Product].[Range].[Subcategory]")).hasSize(4)
                .allSatisfy(row -> assertThat(row.getLevelNumber()).isEqualTo(2L));
    }

    @Test
    void aLevelOfNoCubeAnswersNoRowsAndNoError() {
        assertThat(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[Nowhere]")).isEmpty();
    }
}
