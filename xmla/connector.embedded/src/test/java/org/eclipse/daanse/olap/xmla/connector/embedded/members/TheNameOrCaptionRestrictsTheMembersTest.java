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
 * MEMBER_NAME and MEMBER_CAPTION find a member by what it is called, in every hierarchy that has one so called.
 */
class TheNameOrCaptionRestrictsTheMembersTest {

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
    void aCityByItsName() {
        assertThat(Members.names(Members.of(shop, "MEMBER_NAME", "Jena")))
                .containsExactlyInAnyOrder("[Store].[City].[Jena]", "[Store].[Geography].[Germany].[Jena]");
    }

    @Test
    void aCityByItsCaption() {
        assertThat(Members.names(Members.of(shop, "MEMBER_CAPTION", "Jena")))
                .containsExactlyInAnyOrder("[Store].[City].[Jena]", "[Store].[Geography].[Germany].[Jena]");
    }
}
