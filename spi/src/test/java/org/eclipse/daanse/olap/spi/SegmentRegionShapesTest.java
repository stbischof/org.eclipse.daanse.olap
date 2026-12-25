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
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.column;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.coordinates;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.region;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.valuesOf;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.wildcardColumn;

import java.util.List;
import java.util.SortedSet;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

class SegmentRegionShapesTest {

    private static final SegmentRegion NORTH_IN_2023 = region(column("year", 2023), column("region", "North"));

    @Test
    void aRegionHoldsACellOnlyWhenEveryOneOfItsColumnsHoldsIt() {
        assertThat(NORTH_IN_2023.contains(coordinates("year", 2023, "region", "North")))
                .as("the flushed combination").isTrue();
        assertThat(NORTH_IN_2023.contains(coordinates("year", 2023, "region", "South")))
                .as("the same year, another region").isFalse();
        assertThat(NORTH_IN_2023.contains(coordinates("year", 2024, "region", "North")))
                .as("another year, the same region").isFalse();
    }

    @Test
    void aCoordinateTheCellDoesNotCarryCountsAsInside() {
        assertThat(NORTH_IN_2023.contains(coordinates("year", 2023))).isTrue();
        assertThat(NORTH_IN_2023.contains(coordinates("region", "North"))).isTrue();
    }

    @Test
    void aColumnWithoutAValueSetHoldsEveryCell() {
        SegmentRegion everyYearInTheNorth = region(wildcardColumn("year", 2), column("region", "North"));

        assertThat(everyYearInTheNorth.contains(coordinates("year", 2024, "region", "North"))).isTrue();
        assertThat(everyYearInTheNorth.contains(coordinates("year", 2024, "region", "South"))).isFalse();
    }

    @Test
    void theColumnsOfARegionAreSortedSoThatTheSameBoxIsTheSameRegion() {
        SegmentRegion oneOrder = region(column("year", 2023), column("region", "North"));
        SegmentRegion otherOrder = region(column("region", "North"), column("year", 2023));

        assertThat(oneOrder.columns()).extracting(SegmentColumn::getColumnExpression).containsExactly("region",
                "year");
        assertThat(oneOrder).isEqualTo(otherOrder).hasSameHashCodeAs(otherOrder);
    }

    @Test
    void aRegionSpansAtLeastOneColumn() {
        assertThatThrownBy(() -> new SegmentRegion(List.of())).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one column");
    }

    @Test
    void columnsAreTheSameOverExpressionAndValuesAlone() {
        assertThat(new SegmentColumn("year", 2, valuesOf(2023, 2024)))
                .isEqualTo(new SegmentColumn("year", 4000, valuesOf(2023, 2024)))
                .hasSameHashCodeAs(new SegmentColumn("year", 4000, valuesOf(2023, 2024)));
        assertThat(column("year", 2023)).isNotEqualTo(column("month", 2023));
        assertThat(wildcardColumn("year", 2)).as("no value set is not the empty value set")
                .isNotEqualTo(column("year"));
        assertThat(column("year")).isNotEqualTo(wildcardColumn("year", 2));
    }

    @Test
    @Disabled("""
            Expected: a column keeps the values it was built with, so that changing the set \
            afterwards changes neither what the column is equal to nor what it hashes to. \
            Today: the set is stored as it was handed in, so a later change moves the column \
            inside any map that already holds it, while the hash stays the one from the \
            constructor.""")
    void changingTheValueSetAfterwardsChangesNothingAboutTheColumn() {
        SortedSet<Comparable> values = valuesOf(2023, 2024);
        SegmentColumn column = new SegmentColumn("year", 2, values);

        values.add(2025);

        assertThat(column).isEqualTo(new SegmentColumn("year", 2, valuesOf(2023, 2024)));
        assertThat(column).hasSameHashCodeAs(new SegmentColumn("year", 2, valuesOf(2023, 2024)));
    }
}
