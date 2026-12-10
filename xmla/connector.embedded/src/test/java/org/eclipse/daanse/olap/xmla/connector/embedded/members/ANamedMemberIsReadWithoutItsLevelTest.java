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
import org.junit.jupiter.api.Test;

/**
 * MEMBER_NAME or MEMBER_CAPTION on a level nobody has read yet: a source that can read members by what they are called
 * reads only those, and the answer is the one the whole level gives. A level read already is filtered without asking.
 */
class ANamedMemberIsReadWithoutItsLevelTest {

    @Test
    void aNameIsReadAloneIgnoringCase() {
        CountingSource[] source = new CountingSource[1];
        try (ShopWorld shop = ShopWorld.open(store -> source[0] = new CountingSource(store, "Store.City.City"))) {
            int opened = source[0].opened(shop);
            assertThat(Members.names(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]", "MEMBER_NAME",
                    "jena"))).containsExactly("[Store].[City].[Jena]");

            assertThat(source[0].called()).containsExactly("Store.City.City jena");
            assertThat(source[0].readSince(opened)).doesNotContain("Store.City.City");
        }
    }

    @Test
    void aCaptionIsReadAloneAsWell() {
        CountingSource[] source = new CountingSource[1];
        try (ShopWorld shop = ShopWorld.open(store -> source[0] = new CountingSource(store, "Store.City.City"))) {
            assertThat(Members.names(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]", "MEMBER_CAPTION",
                    "Lyon"))).containsExactly("[Store].[City].[Lyon]");

            assertThat(source[0].called()).containsExactly("Store.City.City Lyon");
        }
    }

    @Test
    void aNameThatNamesNothingAnswersNoRow() {
        CountingSource[] source = new CountingSource[1];
        try (ShopWorld shop = ShopWorld.open(store -> source[0] = new CountingSource(store, "Store.City.City"))) {
            int opened = source[0].opened(shop);
            assertThat(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]", "MEMBER_NAME", "Paris"))
                    .isEmpty();
            assertThat(source[0].readSince(opened)).doesNotContain("Store.City.City");
        }
    }

    @Test
    void aLevelReadAlreadyIsFilteredWithoutAskingTheSource() {
        CountingSource[] source = new CountingSource[1];
        try (ShopWorld shop = ShopWorld.open(store -> source[0] = new CountingSource(store, "Store.City.City"))) {
            assertThat(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]")).hasSize(3);

            assertThat(Members.names(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]", "MEMBER_NAME",
                    "Berlin"))).containsExactly("[Store].[City].[Berlin]");
            assertThat(source[0].called()).isEmpty();
        }
    }

    @Test
    void aSourceThatCannotReadByNameGivesTheSameAnswer() {
        try (ShopWorld shop = ShopWorld.open()) {
            assertThat(Members.names(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]", "MEMBER_NAME",
                    "jena"))).containsExactly("[Store].[City].[Jena]");
        }
    }
}
