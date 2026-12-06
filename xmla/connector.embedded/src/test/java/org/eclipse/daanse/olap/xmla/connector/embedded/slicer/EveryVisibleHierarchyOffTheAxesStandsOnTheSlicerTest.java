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

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The slicer axis holds every visible hierarchy that stands on no other axis, one member each, and the rule works
 * per hierarchy: a sister of a hierarchy on an axis, in the same dimension, stays on the slicer.
 */
class EveryVisibleHierarchyOffTheAxesStandsOnTheSlicerTest {

    private static final String CATEGORIES_BY_REVENUE = "SELECT {[Measures].[Revenue]} ON 0, "
            + "[Product].[Category].[Category].Members ON 1 FROM [Shop]";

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
    void everyVisibleHierarchyOnNoAxisIsThereAndNoOther() {
        SlicerView slicer = SlicerView.of(shop.dataset(CATEGORIES_BY_REVENUE));

        // the scenario a value could be written into is a hierarchy of the cube like any other
        assertThat(slicer.info()).as("the slicer's AxisInfo").containsExactlyInAnyOrder("[Ordered].[Calendar]",
                "[Ordered].[Year]", "[Paid].[Calendar]", "[Paid].[Year]", "[Product].[Range]",
                "[Product].[Subcategory]", "[Store].[Geography]", "[Store].[Country]", "[Store].[City]",
                "[Store].[Format]", "[Version].[Version]", "[Currency].[Currency]", "[Scenario].[Scenario]");
    }

    @Test
    void theSistersOfAnAxisHierarchyStay() {
        SlicerView slicer = SlicerView.of(shop.dataset(CATEGORIES_BY_REVENUE));

        assertThat(slicer.axis()).as("the product hierarchies beside the category on the rows")
                .contains("[Product].[Range]", "[Product].[Subcategory]").doesNotContain("[Product].[Category]");
    }

    @Test
    void eachStandsAtItsDefaultMember() {
        SlicerView slicer = SlicerView.of(shop.dataset(CATEGORIES_BY_REVENUE));

        assertThat(slicer.memberOf("[Ordered].[Calendar]")).as("a hierarchy with an All member")
                .contains("[Ordered].[Calendar].[All Periods]");
        assertThat(slicer.memberOf("[Version].[Version]")).as("a hierarchy without an All member")
                .contains("[Version].[Version].[Actual]");
        assertThat(slicer.memberOf("[Currency].[Currency]")).as("a hierarchy whose default is not the All member")
                .contains("[Currency].[Currency].[EUR]");
    }

    @Test
    void theAxisInfoAndTheAxisNameTheSameHierarchiesInTheSameOrder() {
        SlicerView withoutWhere = SlicerView.of(shop.dataset(CATEGORIES_BY_REVENUE));
        SlicerView withWhere = SlicerView
                .of(shop.dataset(CATEGORIES_BY_REVENUE + " WHERE ([Store].[City].[Jena], [Ordered].[Year].[2025])"));

        assertThat(withoutWhere.axis()).as("without WHERE").isEqualTo(withoutWhere.info());
        assertThat(withWhere.axis()).as("with WHERE").isEqualTo(withWhere.info());
    }

    @Test
    void theMemberTheWhereClauseNamesStandsInsteadOfTheDefault() {
        SlicerView slicer = SlicerView.of(shop.dataset(CATEGORIES_BY_REVENUE + " WHERE [Store].[City].[Jena]"));

        assertThat(slicer.memberOf("[Store].[City]")).contains("[Store].[City].[Jena]");
        assertThat(slicer.memberOf("[Store].[Format]")).contains("[Store].[Format].[All Formats]");
    }
}
