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
 * MEMBER_TYPE restricts the members by their kind: 1 regular, 2 All, 3 measure, 4 calculated.
 */
class TheMemberTypeRestrictsTheMembersTest {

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
    void theAllMembersOfTheCube() {
        assertThat(Members.of(shop, "MEMBER_TYPE", "2")).isNotEmpty()
                .allSatisfy(row -> assertThat(row.getMemberUniqueName()).contains(".[All "));
    }

    @Test
    void theCalculatedMeasures() {
        assertThat(Members.names(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Measures].[MeasuresLevel]", "MEMBER_TYPE", "4")))
                .containsExactlyInAnyOrder("[Measures].[Margin]", "[Measures].[Revenue per Goal]");
    }

    @Test
    void theRegularMembersOfALevel() {
        assertThat(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]", "MEMBER_TYPE", "1")).hasSize(3);
    }
}
