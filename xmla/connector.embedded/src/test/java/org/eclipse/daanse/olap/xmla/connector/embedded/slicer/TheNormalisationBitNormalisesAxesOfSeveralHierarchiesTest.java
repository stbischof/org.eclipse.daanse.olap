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

import java.util.List;

import org.eclipse.daanse.xmla.model.io.NormalisedAxes;
import org.eclipse.daanse.xmla.model.mddataset.Axis;
import org.eclipse.daanse.xmla.model.mddataset.CellProperty;
import org.eclipse.daanse.xmla.model.mddataset.MdDataset;
import org.eclipse.daanse.xmla.model.mddataset.SetType;
import org.eclipse.daanse.xmla.model.mddataset.TuplesType;
import org.eclipse.daanse.xmla.model.msxmla.NormTupleSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Bit 0x01 of DbpropMsmdOptimizeResponse, which a spreadsheet client sends as part of 9, writes every axis of more
 * than one hierarchy, the slicer included, as a NormTupleSet, as Analysis Services does: the same tuples, the
 * members once per position without their display information. An axis of one hierarchy and an empty axis stay
 * Tuples, and bit 0x02 still empties the slicer.
 */
class TheNormalisationBitNormalisesAxesOfSeveralHierarchiesTest {

    private static final String CITIES_BY_YEAR = "SELECT {[Measures].[Revenue]} ON 0, "
            + "CrossJoin([Store].[City].[City].Members, [Ordered].[Year].[Year].Members) ON 1 FROM [Shop] "
            + "WHERE [Product].[Category].[Bikes]";

    private static ShopWorld shop;

    @BeforeAll
    static void open() {
        shop = ShopWorld.open();
    }

    @AfterAll
    static void close() {
        shop.close();
    }

    private static MdDataset answer(long bits) {
        return shop.dataset(CITIES_BY_YEAR, properties -> properties.setDbpropMsmdOptimizeResponse(bits));
    }

    private static SetType setOf(MdDataset dataset, String axis) {
        Axis found = dataset.getAxes().getAxis().stream().filter(candidate -> axis.equals(candidate.getName()))
                .findFirst().orElseThrow(() -> new AssertionError("no axis " + axis));
        assertThat(found.getSetType()).as("the sets of " + axis).hasSize(1);
        return found.getSetType().getFirst();
    }

    @Test
    void anAxisOfTwoHierarchiesIsNormalised() {
        assertThat(setOf(answer(1), "Axis1")).isInstanceOf(NormTupleSet.class);
        assertThat(setOf(answer(9), "Axis1")).as("with the bit a spreadsheet client adds").isInstanceOf(NormTupleSet.class);
    }

    @Test
    void anAxisOfOneHierarchyStaysTuples() {
        assertThat(setOf(answer(1), "Axis0")).isInstanceOf(TuplesType.class);
    }

    @Test
    void theSlicerIsNormalised() {
        assertThat(setOf(answer(1), "SlicerAxis")).isInstanceOf(NormTupleSet.class);
    }

    @Test
    void theTuplesAreTheTuplesOfTheAnswerWithoutTheBit() {
        MdDataset plain = answer(0);
        MdDataset normalised = NormalisedAxes.withTuples(EcoreUtil.copy(answer(1)));

        for (String axis : List.of("Axis1", "SlicerAxis")) {
            List<List<List<String>>> expected = contentOf((TuplesType) setOf(plain, axis));
            assertThat(contentOf((TuplesType) setOf(normalised, axis))).as("the tuples of " + axis).isEqualTo(expected);
        }
    }

    @Test
    void theLookupMembersCarryNoDisplayInformation() {
        NormTupleSet rows = (NormTupleSet) setOf(answer(1), "Axis1");

        assertThat(rows.getMembersLookup().getMembers()).as("one list per hierarchy").hasSize(2);
        assertThat(rows.getMembersLookup().getMembers().getFirst().getMember()).as("the cities once each").hasSize(3)
                .allSatisfy(member -> assertThat(member.getAny()).extracting(CellProperty::getTagName)
                        .doesNotContain("DisplayInfo"));
        assertThat(rows.getNormTuples().getNormTuple()).as("a tuple per city and year").hasSize(6);
    }

    @Test
    void theEmptySlicerBitStillEmptiesTheSlicer() {
        SetType slicer = setOf(answer(3), "SlicerAxis");

        assertThat(slicer).isInstanceOf(TuplesType.class);
        assertThat(((TuplesType) slicer).getTuple()).isEmpty();
    }

    @Test
    void anEmptyAxisStaysTuples() {
        MdDataset dataset = shop.dataset("SELECT {[Measures].[Revenue]} ON 0, "
                + "CrossJoin({}, [Ordered].[Year].[Year].Members) ON 1 FROM [Shop]",
                properties -> properties.setDbpropMsmdOptimizeResponse(1L));

        assertThat(setOf(dataset, "Axis1")).isInstanceOf(TuplesType.class);
    }

    /** Every tuple as its members, every member as its elements and their values. */
    private static List<List<List<String>>> contentOf(TuplesType tuples) {
        return tuples.getTuple().stream().map(tuple -> tuple.getMember().stream().map(member -> member.getAny()
                .stream().map(property -> property.getTagName() + "=" + property.getValue()).toList()).toList())
                .toList();
    }
}
