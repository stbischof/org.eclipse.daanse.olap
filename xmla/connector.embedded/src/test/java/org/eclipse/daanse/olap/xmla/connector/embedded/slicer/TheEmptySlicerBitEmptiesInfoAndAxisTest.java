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

import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Bit 0x02 of DbpropMsmdOptimizeResponse asks for an empty slicer: an AxisInfo without hierarchies and an Axis with
 * an empty set of tuples, also when the WHERE clause names members. A WHERE set still leaves no slicer at all.
 */
class TheEmptySlicerBitEmptiesInfoAndAxisTest {

    private static final String REVENUE = "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop]";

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
    void withoutWhereBothAreEmpty() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE, list -> list.setDbpropMsmdOptimizeResponse(2L)));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isTrue();
        assertThat(slicer.info()).as("its hierarchies").isEmpty();
        assertThat(slicer.hasAxis()).as("an Axis named SlicerAxis").isTrue();
        assertThat(slicer.sets()).as("the sets of the Axis: one, without tuples").containsExactly(List.of());
    }

    @Test
    void aMemberInTheWhereClauseDoesNotFillThem() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + " WHERE [Store].[City].[Jena]",
                list -> list.setDbpropMsmdOptimizeResponse(2L)));

        assertThat(slicer.info()).as("the hierarchies of the AxisInfo").isEmpty();
        assertThat(slicer.sets()).as("the sets of the Axis").containsExactly(List.of());
    }

    @Test
    void aWhereSetStillLeavesNoSlicer() {
        SlicerView slicer = SlicerView.of(shop.dataset(
                REVENUE + " WHERE {[Store].[City].[Jena], [Store].[City].[Lyon]}",
                list -> list.setDbpropMsmdOptimizeResponse(2L)));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isFalse();
        assertThat(slicer.hasAxis()).as("an Axis named SlicerAxis").isFalse();
    }

    @Test
    void theOtherBitsLeaveTheSlicerFull() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE, list -> list.setDbpropMsmdOptimizeResponse(8L)));

        assertThat(slicer.info()).contains("[Store].[City]");
    }
}
