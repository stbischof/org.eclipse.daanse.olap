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
import static org.eclipse.daanse.olap.spi.SegmentAssert.assertThatBody;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.afterJavaSerialization;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.axis;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.axisWithANullMember;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.cell;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.denseDoubleBody;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.denseIntBody;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.denseObjectBody;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.nullsAt;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.sparseBody;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.valuesOf;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.SortedSet;

import org.eclipse.daanse.olap.key.CellKey;
import org.eclipse.daanse.olap.spi.body.AbstractSegmentBody;
import org.eclipse.daanse.olap.spi.body.DenseDoubleSegmentBody;
import org.eclipse.daanse.olap.spi.body.DenseIntSegmentBody;
import org.eclipse.daanse.olap.spi.body.DenseObjectSegmentBody;
import org.eclipse.daanse.olap.spi.body.SparseSegmentBody;
import org.eclipse.daanse.olap.util.Pair;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

class SegmentBodyShapesTest {

    private static final List<Pair<SortedSet<Comparable>, Boolean>> ONE_AXIS_OF_FOUR =
            List.of(axis(2021, 2022, 2023, 2024));

    private static final List<Pair<SortedSet<Comparable>, Boolean>> TWO_AXES =
            List.of(axis(2023, 2024), axisWithANullMember("Jena", "Weimar"));

    @Test
    void aDenseDoubleBodyIsEmptyOnlyWhereTheValueIsZeroAndTheNullBitIsSet() {
        DenseDoubleSegmentBody body = denseDoubleBody(ONE_AXIS_OF_FOUR, nullsAt(0, 2, 3), 0d, 0d, 5d, -0.0d);

        assertThat(body.getObject(0)).as("zero with the null bit").isNull();
        assertThat(body.getObject(1)).as("a true zero without the null bit").isEqualTo(0d);
        assertThat(body.getObject(2)).as("a value other than zero, null bit or not").isEqualTo(5d);
        assertThat(body.getObject(3)).as("negative zero counts as zero").isNull();
    }

    @Test
    void aDenseIntBodyIsEmptyOnlyWhereTheValueIsZeroAndTheNullBitIsSet() {
        DenseIntSegmentBody body = denseIntBody(ONE_AXIS_OF_FOUR, nullsAt(0, 2, 3), 0, 0, 5, 0);

        assertThat(body.getObject(0)).isNull();
        assertThat(body.getObject(1)).isEqualTo(0);
        assertThat(body.getObject(2)).isEqualTo(5);
        assertThat(body.getObject(3)).isNull();
    }

    @Test
    @Disabled("""
            Expected: the effective size counts exactly the places that serve a value, so that a \
            counter or a cache weigher can trust it without walking the body. \
            Today: it subtracts every set null bit, so a place whose value is not zero is served \
            although it is not counted, and the count comes out one too low.""")
    void theEffectiveSizeCountsExactlyThePlacesThatServeAValue() {
        DenseDoubleSegmentBody body = denseDoubleBody(ONE_AXIS_OF_FOUR, nullsAt(0, 2, 3), 0d, 0d, 5d, -0.0d);

        assertThatBody(body).hasPopulatedCellCount(2).servesCellCount(2);
    }

    @Test
    void aDenseObjectBodyHasNoNullBitsToShow() {
        DenseObjectSegmentBody body = denseObjectBody(List.of(axis("Jena", "Weimar", "Erfurt")), "a", null, null);

        assertThatThrownBy(body::getNullValueIndicators).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("dense segments of native values");
    }

    @Test
    @Disabled("""
            Expected: a dense body of objects counts and walks only the places that carry an object, \
            so that its cell count and the size of its value map agree with what the map yields. \
            Today: both count the empty places as well, and the map reports three entries while it \
            yields one.""")
    void aDenseObjectBodyCountsOnlyThePlacesThatCarryAnObject() {
        DenseObjectSegmentBody body = denseObjectBody(List.of(axis("Jena", "Weimar", "Erfurt")), "a", null, null);

        assertThatBody(body).hasPopulatedCellCount(1).servesCellCount(1);
    }

    @Test
    void theValueMapWalksTheLastAxisFastestAndSkipsTheEmptyPlaces() {
        DenseIntSegmentBody body = denseIntBody(TWO_AXES, nullsAt(4), 10, 20, 30, 40, 0, 60);
        List<CellKey> walked = new ArrayList<>();

        body.getValueMap().forEach((place, value) -> walked.add(place));

        assertThat(walked).containsExactly(cell(0, 0), cell(0, 1), cell(0, 2), cell(1, 0), cell(1, 2));
        assertThatBody(body).servesAt(cell(0, 2), 30).servesNothingAt(cell(1, 1)).servesCellCount(5)
                .hasPopulatedCellCount(5);
    }

    @Test
    void walkingPastTheEndThrowsAndTheWalkRemovesNothing() {
        DenseIntSegmentBody body = denseIntBody(List.of(axis(2023, 2024)), nullsAt(), 10, 20);
        Iterator<Map.Entry<CellKey, Object>> walk = body.getValueMap().entrySet().iterator();
        walk.next();
        walk.next();

        assertThat(walk.hasNext()).isFalse();
        assertThatThrownBy(walk::next).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(walk::remove).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aBodyThatKeepsItsValuesToItselfSaysSoWithAMessage() {
        ProbeBody body = new ProbeBody(List.of(axis(2023, 2024)), 10, 20);

        assertThatThrownBy(body::getValueArray).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("dense segments");
        assertThatThrownBy(body::getNullValueIndicators).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("dense segments of native values");
    }

    @Test
    @Disabled("""
            Expected: a body without any axis is the grand total and serves its single place. \
            Today: walking it reaches past the front of the empty ordinal array and fails with an \
            ArrayIndexOutOfBoundsException.""")
    void aBodyWithoutAnAxisServesItsSinglePlace() {
        ProbeBody body = new ProbeBody(List.of(), 42);

        assertThatBody(body).servesAt(cell(), 42).servesCellCount(1);
    }

    @Test
    void aSparseBodyGivesBackTheMapItWasBuiltFrom() {
        Map<CellKey, Object> cells = new LinkedHashMap<>();
        cells.put(cell(0, 0), 10);
        cells.put(cell(1, 1), null);
        cells.put(cell(1, 2), 60);
        SparseSegmentBody body = sparseBody(TWO_AXES, cells);

        assertThat(body.getValueMap()).isEqualTo(cells);
        assertThat(body.getValueMap()).as("a fresh map on every call").isNotSameAs(body.getValueMap());
        assertThat(body.cellCount()).isEqualTo(3);
        assertThatThrownBy(() -> body.getObject(0)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(body::getValueArray).isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("dense segments");
    }

    @Test
    @Disabled("""
            Expected: the decoder that takes ready-made place and value arrays refuses arrays of \
            different length and refuses the same place twice, naming what is wrong, because either \
            makes the body count more cells than it can serve. \
            Today: neither is checked, the body is built, and its cell count is larger than its \
            value map.""")
    void theDecoderRefusesArraysThatDoNotDescribeABody() {
        assertThatThrownBy(() -> new SparseSegmentBody(new CellKey[] { cell(0, 0), cell(0, 1), cell(1, 0) },
                new Object[] { 10, 20 }, TWO_AXES)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SparseSegmentBody(new CellKey[] { cell(0, 0), cell(0, 0) },
                new Object[] { 10, 20 }, TWO_AXES)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aBodyThatOnlyKnowsItsValueMapCountsThatMap() {
        SegmentBody body = new MapOnlyBody(Map.of(cell(0), 10, cell(1), 20));

        assertThat(body.cellCount()).isEqualTo(2);
    }

    @Test
    void everyBodyShapeComesBackFromJavaSerializationUnchanged() {
        Map<CellKey, Object> cells = new LinkedHashMap<>();
        cells.put(cell(0, 0), 10);
        cells.put(cell(1, 2), 60);

        assertThatBody(afterJavaSerialization(denseDoubleBody(TWO_AXES, nullsAt(4), 10d, 20d, 30d, 40d, 0d, 60d)))
                .servesAt(cell(0, 1), 20d).servesNothingAt(cell(1, 1));
        assertThatBody(afterJavaSerialization(denseIntBody(TWO_AXES, nullsAt(4), 10, 20, 30, 40, 0, 60)))
                .servesAt(cell(0, 1), 20).servesNothingAt(cell(1, 1));
        assertThatBody(afterJavaSerialization(denseObjectBody(TWO_AXES, 10, 20, 30, 40, null, 60)))
                .servesAt(cell(0, 1), 20).servesNothingAt(cell(1, 1));
        assertThatBody(afterJavaSerialization(sparseBody(TWO_AXES, cells))).servesAt(cell(1, 2), 60);

        DenseIntSegmentBody travelled = afterJavaSerialization(denseIntBody(TWO_AXES, nullsAt(4), 10, 20, 30, 40, 0,
                60));
        assertThat(travelled.getNullValueIndicators()).isEqualTo(nullsAt(4));
        assertThat(travelled.getAxisValueSets()).containsExactly(valuesOf(2023, 2024), valuesOf("Jena", "Weimar"));
        assertThat(travelled.getNullAxisFlags()).containsExactly(false, true);
    }

    /** A body that answers from an object array and leaves everything else to the base. */
    private static final class ProbeBody extends AbstractSegmentBody {

        private static final long serialVersionUID = 1L;

        private final Object[] values;

        ProbeBody(List<Pair<SortedSet<Comparable>, Boolean>> axes, Object... values) {
            super(axes);
            this.values = values;
        }

        @Override
        public int getSize() {
            return values.length;
        }

        @Override
        public Object getObject(int i) {
            return values[i];
        }
    }

    /** A body that knows nothing but its value map, as a foreign implementation may. */
    private record MapOnlyBody(Map<CellKey, Object> cells) implements SegmentBody {

        private static final long serialVersionUID = 1L;

        @Override
        public Map<CellKey, Object> getValueMap() {
            return cells;
        }

        @Override
        public Object getValueArray() {
            throw new UnsupportedOperationException("this body has no dense value array");
        }

        @Override
        public BitSet getNullValueIndicators() {
            throw new UnsupportedOperationException("this body has no null bits");
        }

        @Override
        @SuppressWarnings("unchecked")
        public SortedSet<Comparable>[] getAxisValueSets() {
            return new SortedSet[0];
        }

        @Override
        public boolean[] getNullAxisFlags() {
            return new boolean[0];
        }
    }
}
