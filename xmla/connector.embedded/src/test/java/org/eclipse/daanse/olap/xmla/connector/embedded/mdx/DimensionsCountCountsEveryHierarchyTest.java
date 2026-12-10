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
package org.eclipse.daanse.olap.xmla.connector.embedded.mdx;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.eclipse.daanse.olap.xmla.connector.embedded.slicer.ShopWorld;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Dimensions.Count counts the hierarchies of the cube, the measures and the hidden ones included, as Analysis
 * Services counts them: Dimensions(i) runs over the same hierarchies.
 */
class DimensionsCountCountsEveryHierarchyTest {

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
    void theCountIsTheNumberOfHierarchies() {
        int hierarchies = shop.discover("MDSCHEMA_HIERARCHIES",
                Map.of("CUBE_NAME", ShopWorld.CUBE, "HIERARCHY_VISIBILITY", "3")).size();

        Cells cell = Cells.first(shop.dataset(
                "WITH MEMBER [Measures].[Count] AS Dimensions.Count SELECT {[Measures].[Count]} ON 0 FROM [Shop]"));

        assertThat(cell.error()).as("the error of the cell").isNull();
        assertThat(Double.valueOf(cell.value())).isEqualTo(hierarchies);
    }
}
