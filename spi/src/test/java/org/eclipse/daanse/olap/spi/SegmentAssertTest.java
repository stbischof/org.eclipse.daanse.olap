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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.daanse.olap.spi.SegmentAssert.assertThatBody;
import static org.eclipse.daanse.olap.spi.SegmentAssert.assertThatHeader;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aBodyOfTwoCells;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderOverColumns;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.afterJavaSerialization;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.axis;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.cell;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.column;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.coordinates;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.denseIntBody;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.nullsAt;

import java.util.List;

import org.junit.jupiter.api.Test;

class SegmentAssertTest {

    private static SegmentHeader aHeaderWithoutTheYear2023() {
        return aHeaderOverColumns(column("year", 2023, 2024), column("city", "Jena", "Weimar"))
                .constrain(new SegmentColumn[] { column("year", 2023) });
    }

    @Test
    void theHeaderAssertPassesForTheExcludedAndForTheServedCell() {
        assertThatCode(() -> assertThatHeader(aHeaderWithoutTheYear2023())
                .excludesTheCell(coordinates("year", 2023))
                .servesTheCell(coordinates("year", 2024))
                .hasExcludedRegionCount(1)).doesNotThrowAnyException();
    }

    @Test
    void theHeaderAssertNamesTheCellAndEveryRegionWhenItGoesRed() {
        assertThatThrownBy(() -> assertThatHeader(aHeaderWithoutTheYear2023())
                .excludesTheCell(coordinates("year", 2024)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected: the cell lies inside one of the excluded regions")
                .hasMessageContaining("but was: no excluded region contains it")
                .hasMessageContaining("cell").hasMessageContaining("year=2024")
                .hasMessageContaining("region 1").hasMessageContaining("year=[2023]")
                .hasMessageContaining("axes");
    }

    @Test
    void theHeaderAssertNamesTheRegionThatSwallowedAServedCell() {
        assertThatThrownBy(() -> assertThatHeader(aHeaderWithoutTheYear2023())
                .servesTheCell(coordinates("year", 2023)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("but was: an excluded region contains it");
    }

    @Test
    void theBodyAssertPassesForTheValueAndForTheEmptyCell() {
        SegmentBody body = denseIntBody(List.of(axis(2023, 2024)), nullsAt(1), 10, 0);

        assertThatCode(() -> assertThatBody(body).servesAt(cell(0), 10).servesNothingAt(cell(1))
                .hasPopulatedCellCount(1).servesCellCount(1)).doesNotThrowAnyException();
    }

    @Test
    void theBodyAssertPrintsPlaceValueAndTypeWhenItGoesRed() {
        assertThatThrownBy(() -> assertThatBody(aBodyOfTwoCells()).servesAt(cell(1), 99))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected: 99 (Integer)")
                .hasMessageContaining("but was: 20 (Integer)")
                .hasMessageContaining("place").hasMessageContaining("value").hasMessageContaining("type");
    }

    @Test
    void theBodyAssertNamesTheValueThatSitsInASupposedlyEmptyCell() {
        assertThatThrownBy(() -> assertThatBody(aBodyOfTwoCells()).servesNothingAt(cell(0)))
                .isInstanceOf(AssertionError.class).hasMessageContaining("expected: no value");
    }

    @Test
    void theBodyAssertNamesBothCountsWhenTheyDiffer() {
        assertThatThrownBy(() -> assertThatBody(aBodyOfTwoCells()).hasPopulatedCellCount(3))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected: 3 populated cell(s)")
                .hasMessageContaining("but was: 2 populated cell(s)");
    }

    @Test
    void theFixturesTravelThroughSerializationUnchanged() {
        SegmentHeader header = aHeaderOverColumns(column("year", 2023, 2024));

        assertThat(afterJavaSerialization(header)).isEqualTo(header);
        assertThatBody(afterJavaSerialization(aBodyOfTwoCells())).servesAt(cell(0), 10).servesAt(cell(1), 20);
    }
}
