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
 * A hierarchy, a dimension or the cube alone answers all their members, level by level, the All member first;
 * nothing is refused or cut short.
 */
class AHierarchyADimensionOrTheCubeAnswerAllTheirMembersTest {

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
    void aHierarchyLevelByLevel() {
        assertThat(Members.of(shop, "HIERARCHY_UNIQUE_NAME", "[Store].[Geography]"))
                .extracting(row -> row.getLevelNumber()).containsExactly(0L, 1L, 1L, 2L, 2L, 2L);
    }

    @Test
    void aDimensionWithEveryHierarchy() {
        assertThat(Members.names(Members.of(shop, "DIMENSION_UNIQUE_NAME", "[Version]")))
                .containsExactlyInAnyOrder("[Version].[Version].[Actual]", "[Version].[Version].[Forecast]");
    }

    @Test
    void theCubeAlone() {
        assertThat(Members.names(Members.of(shop))).contains("[Store].[City].[All Cities]", "[Store].[City].[Jena]",
                "[Ordered].[Calendar].[2024].[2024-07]", "[Measures].[Revenue]");
    }

    @Test
    void aLevelNumberWithoutAHierarchyIsThatDepthInEveryHierarchy() {
        assertThat(Members.of(shop, "LEVEL_NUMBER", "0")).isNotEmpty()
                .allSatisfy(row -> assertThat(row.getLevelNumber()).isZero());
    }
}
