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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

import org.eclipse.daanse.olap.key.BitKey;
import org.eclipse.daanse.olap.key.CellKey;
import org.eclipse.daanse.olap.spi.body.DenseDoubleSegmentBody;
import org.eclipse.daanse.olap.spi.body.DenseIntSegmentBody;
import org.eclipse.daanse.olap.spi.body.DenseObjectSegmentBody;
import org.eclipse.daanse.olap.spi.body.SparseSegmentBody;
import org.eclipse.daanse.olap.util.ByteString;
import org.eclipse.daanse.olap.util.Pair;

/**
 * Headers, bodies, axes and coordinates a segment test needs, each built by one
 * named call, for example
 * {@code aHeaderOverColumns(column("year", 2023, 2024))}.
 */
public final class SegmentFixtures {

    /** The catalog and the cube every fixture header belongs to. */
    public static final String CATALOG_NAME = "Sales";

    /** The fact table a fixture header belongs to unless another one is named. */
    public static final String FACT_TABLE_NAME = "FACT_A";

    /** The measure a fixture header carries unless another one is named. */
    public static final String MEASURE_NAME = "Amount";

    private SegmentFixtures() {
    }

    /** A checksum that differs for differing text, without hashing anything. */
    public static ByteString checksumOf(String text) {
        return new ByteString(text.getBytes(StandardCharsets.UTF_8));
    }

    /** The sorted value set of a constrained column; no argument means the empty set. */
    public static SortedSet<Comparable> valuesOf(Comparable... values) {
        SortedSet<Comparable> sorted = new TreeSet<>();
        sorted.addAll(Arrays.asList(values));
        return sorted;
    }

    /** A column constrained to the given values. */
    public static SegmentColumn column(String columnExpression, Comparable... values) {
        return new SegmentColumn(columnExpression, values.length, valuesOf(values));
    }

    /** A column that carries no value set at all and so covers its whole axis. */
    public static SegmentColumn wildcardColumn(String columnExpression, long valueCount) {
        return new SegmentColumn(columnExpression, valueCount, null);
    }

    /** A region box over the given columns. */
    public static SegmentRegion region(SegmentColumn... columns) {
        return new SegmentRegion(List.of(columns));
    }

    /** A bit key of the given width with the given bits set. */
    public static BitKey bitKeyOfWidth(int width, int... setBits) {
        BitKey key = BitKey.Factory.makeBitKey(width);
        for (int bit : setBits) {
            key.set(bit);
        }
        return key;
    }

    /** The default header: measure Amount of fact table FACT_A over the given columns. */
    public static SegmentHeader aHeaderOverColumns(SegmentColumn... columns) {
        return header(MEASURE_NAME, FACT_TABLE_NAME, List.of(columns), List.of(), List.of());
    }

    /** The default header of one column, told apart from others by its measure. */
    public static SegmentHeader aHeaderOfMeasure(String measureName) {
        return header(measureName, FACT_TABLE_NAME, List.of(column("year", 2023, 2024)), List.of(), List.of());
    }

    /** The default header of one column, told apart from others by its fact table. */
    public static SegmentHeader aHeaderOfStar(String factTableName) {
        return header(MEASURE_NAME, factTableName, List.of(column("year", 2023, 2024)), List.of(), List.of());
    }

    /** Every part of a header filled at once: typed values, a wildcard, predicates, a region, a wide bit key. */
    public static SegmentHeader aHeaderWithEveryPartFilled() {
        return new SegmentHeader(CATALOG_NAME, checksumOf(CATALOG_NAME), CATALOG_NAME, MEASURE_NAME,
                List.of(column("year", 2023, 2024), column("city", "Jena", "Weimar"),
                        column("share", 0.5d, 1.5d), wildcardColumn("day", 366)),
                List.of(new SegmentPredicate.And(List.of(new SegmentPredicate.Value("year", 2023),
                                new SegmentPredicate.Not(new SegmentPredicate.Values("city", List.of("Jena"))))),
                        new SegmentPredicate.Range("share", 0.5d, true, 1.5d, false),
                        new SegmentPredicate.Opaque("city like 'J%'")),
                FACT_TABLE_NAME, bitKeyOfWidth(300, 0, 1, 2, 299),
                List.of(region(column("year", 2023), column("city", "Jena"))));
    }

    /** A header built from exactly the given parts. */
    public static SegmentHeader header(String measureName, String factTableName, List<SegmentColumn> columns,
            List<SegmentPredicate> predicates, List<SegmentRegion> regions) {
        int[] bits = new int[columns.size()];
        for (int i = 0; i < bits.length; i++) {
            bits[i] = i;
        }
        return new SegmentHeader(CATALOG_NAME, checksumOf(CATALOG_NAME), CATALOG_NAME, measureName, columns,
                predicates, factTableName, bitKeyOfWidth(Math.max(8, columns.size()), bits), regions);
    }

    /** One axis of a body, without a place for the null member. */
    public static Pair<SortedSet<Comparable>, Boolean> axis(Comparable... values) {
        return Pair.of(valuesOf(values), Boolean.FALSE);
    }

    /** One axis of a body, with one place more than it has values: the null member. */
    public static Pair<SortedSet<Comparable>, Boolean> axisWithANullMember(Comparable... values) {
        return Pair.of(valuesOf(values), Boolean.TRUE);
    }

    /** The null indicators of a dense body, set at the given offsets. */
    public static BitSet nullsAt(int... offsets) {
        BitSet nulls = new BitSet();
        for (int offset : offsets) {
            nulls.set(offset);
        }
        return nulls;
    }

    /** A dense body of double precision numbers. */
    public static DenseDoubleSegmentBody denseDoubleBody(List<Pair<SortedSet<Comparable>, Boolean>> axes,
            BitSet nullValues, double... values) {
        return new DenseDoubleSegmentBody(nullValues, values, axes);
    }

    /** A dense body of integers. */
    public static DenseIntSegmentBody denseIntBody(List<Pair<SortedSet<Comparable>, Boolean>> axes, BitSet nullValues,
            int... values) {
        return new DenseIntSegmentBody(nullValues, values, axes);
    }

    /** A dense body of Java objects, where a null entry is an empty cell. */
    public static DenseObjectSegmentBody denseObjectBody(List<Pair<SortedSet<Comparable>, Boolean>> axes,
            Object... values) {
        return new DenseObjectSegmentBody(values, axes);
    }

    /** A sparse body over the cells of the given map. */
    public static SparseSegmentBody sparseBody(List<Pair<SortedSet<Comparable>, Boolean>> axes,
            Map<CellKey, Object> cells) {
        return new SparseSegmentBody(cells, axes);
    }

    /** The place of a cell inside a body. */
    public static CellKey cell(int... ordinals) {
        return CellKey.Generator.newCellKey(ordinals);
    }

    /** The coordinates of one cell of a segment, as a flush region reads them. */
    public static Map<String, Comparable> coordinates(String columnExpression, Comparable value) {
        Map<String, Comparable> coordinates = new LinkedHashMap<>();
        coordinates.put(columnExpression, value);
        return coordinates;
    }

    /** The coordinates of one cell of a segment on two columns. */
    public static Map<String, Comparable> coordinates(String firstColumn, Comparable firstValue, String secondColumn,
            Comparable secondValue) {
        Map<String, Comparable> coordinates = coordinates(firstColumn, firstValue);
        coordinates.put(secondColumn, secondValue);
        return coordinates;
    }

    /** A body of two populated cells on one axis. */
    public static SegmentBody aBodyOfTwoCells() {
        return denseIntBody(List.of(axis(2023, 2024)), nullsAt(), 10, 20);
    }

    /** Another body of two populated cells on one axis, telling itself apart by its values. */
    public static SegmentBody anotherBodyOfTwoCells() {
        return denseIntBody(List.of(axis(2023, 2024)), nullsAt(), 30, 40);
    }

    /** The value after a trip through Java serialization, as a remote store would deliver it. */
    @SuppressWarnings("unchecked")
    public static <T extends Serializable> T afterJavaSerialization(T value) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(value);
            }
            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                return (T) in.readObject();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
