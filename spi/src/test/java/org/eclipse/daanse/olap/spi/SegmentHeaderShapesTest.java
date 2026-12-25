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
import static org.eclipse.daanse.olap.spi.SegmentAssert.assertThatHeader;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderOverColumns;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderWithEveryPartFilled;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.afterJavaSerialization;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.column;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.coordinates;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.header;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.region;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.wildcardColumn;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

class SegmentHeaderShapesTest {

    private static final SegmentColumn YEAR = column("year", 2023, 2024);
    private static final SegmentColumn REGION = column("region", "North", "South");

    private static SegmentHeader aHeaderOfYearAndRegion() {
        return aHeaderOverColumns(YEAR, REGION);
    }

    @Test
    void headersBuiltFromTheSamePartsShareTheirIdentity() {
        SegmentHeader one = aHeaderOfYearAndRegion();
        SegmentHeader other = aHeaderOfYearAndRegion();

        assertThat(one).isEqualTo(other).hasSameHashCodeAs(other);
        assertThat(one.getUniqueID()).isEqualTo(other.getUniqueID());
        assertThat(one.identity()).isEqualTo(other.identity());
        assertThat(one.getArity()).isEqualTo(2);
    }

    @Test
    void aHeaderComesBackFromSerializationWithTheSameIdentity() {
        SegmentHeader header = aHeaderWithEveryPartFilled();

        SegmentHeader travelled = afterJavaSerialization(header);

        assertThat(travelled).isEqualTo(header).hasSameHashCodeAs(header);
        assertThat(travelled.getUniqueID()).isEqualTo(header.getUniqueID());
        assertThat(travelled.identity()).isEqualTo(header.identity());
        assertThat(travelled.factKey()).isEqualTo(header.factKey());
        assertThat(travelled.getConstrainedColumns()).isEqualTo(header.getConstrainedColumns());
        assertThat(travelled.getExcludedRegions()).isEqualTo(header.getExcludedRegions());
    }

    @Test
    void aNumberAndItsTextAreTwoDifferentValues() {
        SegmentHeader asNumber = aHeaderOverColumns(column("year", 1));
        SegmentHeader asText = aHeaderOverColumns(column("year", "1"));

        assertThat(asNumber.getUniqueID()).isNotEqualTo(asText.getUniqueID());
    }

    @Test
    void oneValueWithACommaIsNotTwoValues() {
        SegmentHeader oneValue = aHeaderOverColumns(column("city", "Jena,Weimar"));
        SegmentHeader twoValues = aHeaderOverColumns(column("city", "Jena", "Weimar"));

        assertThat(oneValue.getUniqueID()).isNotEqualTo(twoValues.getUniqueID());
    }

    @Test
    void theOrderOfTheColumnsChangesNeitherIdentityNorHashCode() {
        SegmentHeader oneOrder = aHeaderOverColumns(YEAR, REGION);
        SegmentHeader otherOrder = aHeaderOverColumns(REGION, YEAR);

        assertThat(oneOrder.getUniqueID()).isEqualTo(otherOrder.getUniqueID());
        assertThat(oneOrder).hasSameHashCodeAs(otherOrder);
    }

    @Test
    void regionsExcludedInTheOtherOrderGiveTheSameIdentity() {
        SegmentRegion flushedFirst = region(column("year", 2023));
        SegmentRegion flushedSecond = region(column("region", "North"));

        assertThat(headerWithRegions(List.of(flushedFirst, flushedSecond)).getUniqueID())
                .isEqualTo(headerWithRegions(List.of(flushedSecond, flushedFirst)).getUniqueID());
    }

    @Test
    @Disabled("""
            Expected: a column that carries no value set at all covers its whole axis and is a \
            different key from a column whose value set is empty, so the two headers get different \
            identities. Today: neither contributes any value to the digest, the identities come out \
            equal, and two headers that are not equal share one key in the store.""")
    void aColumnWithoutAValueSetIsNotAColumnWithAnEmptyOne() {
        SegmentHeader wildcard = aHeaderOverColumns(wildcardColumn("year", 2));
        SegmentHeader empty = aHeaderOverColumns(column("year"));

        assertThat(wildcard).isNotEqualTo(empty);
        assertThat(wildcard.getUniqueID()).isNotEqualTo(empty.getUniqueID());
    }

    @Test
    void theDescriptionNamesAxesRegionsPredicatesAndIdentityEvenForAnEmptyValueSet() {
        SegmentHeader header = header(SegmentFixtures.MEASURE_NAME, SegmentFixtures.FACT_TABLE_NAME,
                List.of(YEAR, column("day")), List.of(new SegmentPredicate.Literal(true)),
                List.of(region(column("year", 2023))));

        assertThat(header.getDescription()).contains("Axes:[").contains("year").contains("Excluded Regions:[")
                .contains("Compound Predicates:[").contains("true").contains("ID:[");
        assertThat(header.toString()).isEqualTo(header.getDescription());
    }

    @Test
    void aWideHeaderFindsItsColumnsLikeANarrowOne() {
        List<SegmentColumn> three = new ArrayList<>();
        List<SegmentColumn> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            SegmentColumn column = column("column" + i, i);
            ten.add(column);
            if (i < 3) {
                three.add(column);
            }
        }

        assertThat(aHeaderOverColumns(three.toArray(new SegmentColumn[0])).getConstrainedColumn("column2"))
                .isEqualTo(three.get(2));
        assertThat(aHeaderOverColumns(ten.toArray(new SegmentColumn[0])).getConstrainedColumn("column2"))
                .isEqualTo(ten.get(2));
        assertThat(aHeaderOverColumns(ten.toArray(new SegmentColumn[0])).getConstrainedColumn("column2"))
                .as("asked twice, once from the cached lookup").isEqualTo(ten.get(2));
        assertThat(aHeaderOverColumns(ten.toArray(new SegmentColumn[0])).getConstrainedColumn("nothing")).isNull();
    }

    @Test
    void aBoxWithoutAValueColumnOrOverAWholeAxisConstrainsNothing() {
        SegmentHeader header = aHeaderOfYearAndRegion();

        assertThat(header.canConstrain(new SegmentColumn[] { wildcardColumn("year", 2) }))
                .as("a box that covers the whole axis").isFalse();
        assertThat(header.canConstrain(new SegmentColumn[] { column("year", 2023, 2024) }))
                .as("a box that names every value of the axis").isFalse();
        assertThat(header.canConstrain(new SegmentColumn[] { column("day", 1) }))
                .as("a box on a column the header does not have").isFalse();
        assertThat(header.canConstrain(new SegmentColumn[] { column("year", 2023) }))
                .as("a box over part of one axis").isTrue();
        assertThat(header.canConstrain(new SegmentColumn[] { column("year", 2023), column("region", "North") }))
                .as("a box over part of two axes").isTrue();
    }

    @Test
    void constrainKeepsOnlyTheMatchedColumnsThatRestrictValues() {
        SegmentHeader header = aHeaderOfYearAndRegion();

        SegmentHeader flushed = header.constrain(
                new SegmentColumn[] { column("year", 2023), wildcardColumn("region", 2), column("day", 1) });

        assertThatHeader(flushed).hasExcludedRegionCount(1)
                .excludesTheCell(coordinates("year", 2023, "region", "North"))
                .servesTheCell(coordinates("year", 2024, "region", "North"));
        assertThat(flushed.getExcludedRegions().get(0).columns()).containsExactly(column("year", 2023));
    }

    @Test
    void constrainWithABoxThatIsAlreadyExcludedGivesTheSameHeaderBack() {
        SegmentHeader flushed = aHeaderOfYearAndRegion().constrain(new SegmentColumn[] { column("year", 2023) });

        assertThat(flushed.constrain(new SegmentColumn[] { column("year", 2023) })).isSameAs(flushed);
    }

    private static SegmentHeader headerWithRegions(List<SegmentRegion> regions) {
        return header(SegmentFixtures.MEASURE_NAME, SegmentFixtures.FACT_TABLE_NAME, List.of(YEAR, REGION), List.of(),
                regions);
    }
}
