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
 * A WHERE clause with a set of several members, or of several tuples, or an empty set, leaves no slicer at all:
 * neither its AxisInfo nor its Axis. There is no one member a cell was read at. A set of one member or one tuple
 * is that member or tuple.
 */
class AWhereSetLeavesNoSlicerTest {

    private static final String REVENUE = "SELECT {[Measures].[Revenue]} ON 0 FROM [Shop] WHERE ";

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
    void aSetOfTwoMembersLeavesNoSlicer() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "{[Ordered].[Year].[2024], [Ordered].[Year].[2025]}"));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isFalse();
        assertThat(slicer.hasAxis()).as("an Axis named SlicerAxis").isFalse();
    }

    @Test
    void aSetOfTwoTuplesLeavesNoSlicer() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE
                + "{([Store].[Country].[France], [Ordered].[Year].[2024]), ([Store].[Country].[Germany], [Ordered].[Year].[2025])}"));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isFalse();
        assertThat(slicer.hasAxis()).as("an Axis named SlicerAxis").isFalse();
    }

    @Test
    void anEmptySetLeavesNoSlicer() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "{}"));

        assertThat(slicer.hasInfo()).as("an AxisInfo named SlicerAxis").isFalse();
        assertThat(slicer.hasAxis()).as("an Axis named SlicerAxis").isFalse();
    }

    @Test
    void aSetOfOneMemberIsThatMember() {
        SlicerView slicer = SlicerView.of(shop.dataset(REVENUE + "{[Ordered].[Year].[2024]}"));

        assertThat(slicer.memberOf("[Ordered].[Year]")).contains("[Ordered].[Year].[2024]");
        assertThat(slicer.axis()).startsWith("[Ordered].[Year]");
    }

    @Test
    void aSetOfOneTupleIsThatTuple() {
        SlicerView slicer = SlicerView
                .of(shop.dataset(REVENUE + "{([Store].[Country].[France], [Ordered].[Year].[2024])}"));

        assertThat(slicer.axis()).startsWith("[Store].[Country]", "[Ordered].[Year]");
    }
}
