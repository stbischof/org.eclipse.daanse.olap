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
 * A WHERE member of a dimension the measure's group does not relate to, where the group ignores unrelated
 * dimensions, leaves no slicer, as Analysis Services answers it: the cell was not read at that member. Where the
 * group does not ignore them, or the measure relates to the dimension, the slicer stays.
 */
class AWhereMemberTheMeasureIgnoresLeavesNoSlicerTest {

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
    void anUnrelatedMemberOfAGroupThatIgnoresItLeavesNoSlicer() {
        // the goals are kept per year and store, not per product
        SlicerView slicer = SlicerView
                .of(shop.dataset("SELECT {[Measures].[Goal]} ON 0 FROM [Shop] WHERE [Product].[Category].[Bikes]"));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isFalse();
        assertThat(slicer.hasAxis()).as("an Axis named SlicerAxis").isFalse();
    }

    @Test
    void theMeasureInTheWhereClauseDecidesToo() {
        SlicerView slicer = SlicerView.of(shop.dataset(
                "SELECT {[Store].[Country].[France]} ON 0 FROM [Shop] WHERE ([Product].[Category].[Bikes], [Measures].[Goal])"));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isFalse();
        assertThat(slicer.hasAxis()).as("an Axis named SlicerAxis").isFalse();
    }

    @Test
    void anUnrelatedMemberOfAGroupThatDoesNotIgnoreItKeepsTheSlicer() {
        // the stock is kept per product and store, not per year, and its group ignores no unrelated dimension
        SlicerView slicer = SlicerView
                .of(shop.dataset("SELECT {[Measures].[Units]} ON 0 FROM [Shop] WHERE [Ordered].[Year].[2024]"));

        assertThat(slicer.memberOf("[Ordered].[Year]")).contains("[Ordered].[Year].[2024]");
        assertThat(slicer.memberOf("[Store].[City]")).as("a hierarchy at its default").isPresent();
    }

    @Test
    void aRelatedMemberKeepsTheSlicer() {
        SlicerView slicer = SlicerView
                .of(shop.dataset("SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE [Product].[Category].[Bikes]"));

        assertThat(slicer.memberOf("[Product].[Category]")).contains("[Product].[Category].[Bikes]");
    }
}
