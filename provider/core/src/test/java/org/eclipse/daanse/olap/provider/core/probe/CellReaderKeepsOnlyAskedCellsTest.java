/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.provider.core.probe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.daanse.olap.provider.core.testkit.CellSourceAssert.assertThatCells;

import java.util.List;

import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.MeasureRef;
import org.eclipse.daanse.olap.provider.api.spi.MemberRef;
import org.eclipse.daanse.olap.provider.core.testkit.ProviderProbe;
import org.eclipse.daanse.olap.provider.core.testkit.Shop;
import org.junit.jupiter.api.Test;

/**
 * Of what a source answers, the reader keeps the cells that were asked for and drops the rest; a cell
 * that was asked for and not delivered is empty, and so is a measure without a single fact.
 */
class CellReaderKeepsOnlyAskedCellsTest {

    private static ProviderProbe answering(CellSource answers) {
        return ProviderProbe.of(Shop.CATALOG).filledWith(Shop::facts).cellsFrom(answers);
    }

    /** The members the fetch asked about, taken from its filter. */
    private static List<MemberRef> asked(CellQuery query) {
        return query.filter() instanceof CellFilter.In in ? in.members() : List.of();
    }

    @Test
    void anAnswerWithAnotherCoordinateLengthIsDropped() {
        try (ProviderProbe probe = answering(
                (query, context, sink) -> sink.cell(List.of(), query.measures().get(0), 99.0))) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");

            assertThat(probe.reading("Sales").valueAt("Amount", berlin)).isNull();
            assertThatCells(probe.cells()).wasAskedOnce().deliveredCells(1);
        }
    }

    @Test
    void anAnswerAboutAMeasureNobodyAskedForIsDropped() {
        try (ProviderProbe probe = answering((query, context, sink) -> sink.cell(asked(query),
                new MeasureRef("Sales", "Refunds"), 99.0))) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");

            assertThat(probe.reading("Sales").valueAt("Amount", berlin)).isNull();
        }
    }

    @Test
    void anAnswerAboutAMemberNobodyAskedForIsDropped() {
        try (ProviderProbe probe = answering((query, context, sink) -> sink.cell(
                List.of(query.groupBy().get(0).member("FR", "Paris")), query.measures().get(0), 99.0))) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");

            assertThat(probe.reading("Sales").valueAt("Amount", berlin)).isNull();
        }
    }

    @Test
    void anAnswerWithoutAValueIsAnEmptyCell() {
        try (ProviderProbe probe = answering(
                (query, context, sink) -> sink.cell(asked(query), query.measures().get(0), null))) {
            Member jena = probe.member("Sales", "[Store].[DE].[Jena]");

            assertThat(probe.reading("Sales").valueAt("Amount", jena)).isNull();
        }
    }

    @Test
    void aCellThatWasAskedForAndNotDeliveredIsEmpty() {
        try (ProviderProbe probe = answering((query, context, sink) -> {
        })) {
            Member paris = probe.member("Sales", "[Store].[FR].[Paris]");

            assertThat(probe.reading("Sales").valueAt("Amount", paris)).isNull();
            assertThatCells(probe.cells()).wasAskedOnce().deliveredCells(0);
        }
    }

    @Test
    void aMeasureWithoutAnyFactIsEmptyAtALeafAndAtTheAllMemberInsteadOfFailing() {
        try (ProviderProbe probe = Shop.probe()) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");
            Member all = probe.reader().getHierarchyRootMembers(berlin.getHierarchy()).get(0);

            assertThat(probe.reading("Sales").valueAt("Refunds", berlin)).isNull();
            assertThat(probe.reading("Sales").valueAt("Refunds", all)).isNull();
        }
    }

    @Test
    void whatTheSourceAnswersAboutTheAskedCellArrives() {
        try (ProviderProbe probe = Shop.probe()) {
            Member berlin = probe.member("Sales", "[Store].[DE].[Berlin]");

            assertThat(probe.reading("Sales").valueAt("Amount", berlin)).isEqualTo(10.0);
        }
    }
}
