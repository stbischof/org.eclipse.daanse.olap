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

import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.eclipse.daanse.xmla.model.rowset.multidimensional.MdschemaLevelsRow;
import org.junit.jupiter.api.Test;

/**
 * LEVEL_CARDINALITY of a level nobody has read yet: a source that can count it answers the count, and the level stays
 * unread. A level read already is counted from its members, and a source that cannot count leaves it to them.
 */
class ALevelIsCountedWithoutReadingItsMembersTest {

    @Test
    void aSourceThatCountsAnswersAndTheLevelStaysUnread() {
        CountingSource[] source = new CountingSource[1];
        try (ShopWorld shop = ShopWorld.open(store -> source[0] = new CountingSource(store, "Store.City.City"))) {
            int opened = source[0].opened(shop);
            assertThat(cardinality(shop, "[Store].[City].[City]")).isEqualTo(3L);

            assertThat(source[0].counted()).containsExactly("Store.City.City");
            assertThat(source[0].readSince(opened)).doesNotContain("Store.City.City");
        }
    }

    @Test
    void aLevelReadAlreadyIsCountedFromItsMembers() {
        CountingSource[] source = new CountingSource[1];
        try (ShopWorld shop = ShopWorld.open(store -> source[0] = new CountingSource(store, "Store.City.City"))) {
            assertThat(Members.of(shop, "LEVEL_UNIQUE_NAME", "[Store].[City].[City]")).hasSize(3);

            assertThat(cardinality(shop, "[Store].[City].[City]")).isEqualTo(3L);
            assertThat(source[0].counted()).isEmpty();
        }
    }

    @Test
    void aSourceThatCannotCountLeavesTheCountToTheMembers() {
        try (ShopWorld shop = ShopWorld.open()) {
            assertThat(cardinality(shop, "[Store].[City].[City]")).isEqualTo(3L);
        }
    }

    private static long cardinality(ShopWorld shop, String level) {
        List<MdschemaLevelsRow> rows = shop.discover("MDSCHEMA_LEVELS", Map.of("CATALOG_NAME", ShopWorld.CATALOG,
                "CUBE_NAME", ShopWorld.CUBE, "LEVEL_UNIQUE_NAME", level)).stream()
                .map(MdschemaLevelsRow.class::cast).toList();
        assertThat(rows).as("the rows of %s", level).hasSize(1);
        return rows.get(0).getLevelCardinality();
    }
}
