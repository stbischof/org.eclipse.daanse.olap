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
package org.eclipse.daanse.olap.itests.provider.drillthrough;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import java.util.Optional;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.api.result.Cell;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellFilter;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.DrillThroughSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;

/**
 * What the provider hands a source of rows when it asks for them.
 *
 * <p>A source of its own is given here and writes down every question: the address of the cell, the fields
 * asked for and the limit. That is the contract a caller writes against, so each part of it is held --
 * including that the rows are closed when reading them fails, which a caller cannot do for itself.
 */
class WhatTheProviderAsksASourceForTest {

    private static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("G", d -> d.hierarchy(h -> h.allMember("All G").level("Kind")))
                    .dimension("H", d -> d.hierarchy(h -> h.allMember("All H").level("Sort")))
                    .measure("M"))
            .build();

    /** A source that answers nothing and writes down everything it was asked. */
    private static final class Recording implements DrillThroughSource {

        private final List<CellQuery> asked = new ArrayList<>();
        private final List<List<String>> returns = new ArrayList<>();
        private final List<Integer> limits = new ArrayList<>();
        private int closed;
        private final boolean failing;

        Recording(boolean failing) {
            this.failing = failing;
        }

        @Override
        public Rows rows(CellQuery cell, List<String> wanted, int maxRows, QueryContext context) {
            asked.add(cell);
            returns.add(wanted);
            limits.add(maxRows);
            return new Rows() {

                @Override
                public List<String> columns() {
                    return List.of("Kind", "M");
                }

                @Override
                public boolean next() {
                    if (failing) {
                        throw new IllegalStateException("the source cannot read on");
                    }
                    return false;
                }

                @Override
                public Object value(int column) {
                    return null;
                }

                @Override
                public void close() {
                    closed++;
                }
            };
        }
    }

    private static World world(Recording source) {
        return World.of(SHOP, store -> store
                .fact("Sales").at("G", "A").at("H", "X").value("M", 1).add()
                .fact("Sales").at("G", "B").at("H", "Y").value("M", 2).add()).drillThrough(source);
    }

    private static Cell cell(World world) {
        Connection connection = world.connection();
        return connection.execute(connection
                .parseQuery("SELECT {[Measures].[M]} ON 0 FROM [Sales] WHERE [G].[G].[A]"))
                .getCell(new int[] { 0 });
    }

    /** The address names the one member that restricts, and says nothing of the one standing for all. */
    @Test
    void theAddressNamesWhatRestrictsAndNothingElse() {
        Recording source = new Recording(false);
        try (World world = world(source)) {
            cell(world).drillThroughInternal(0, 0, List.of(), false, null).close();

            assertThat(source.asked).hasSize(1);
            CellFilter filter = source.asked.get(0).filter();
            assertThat(filter).isInstanceOf(CellFilter.In.class);
            assertThat(((CellFilter.In) filter).members()).hasSize(1);
        }
    }

    /** A limit of none is handed on as none, and a limit is handed on as it stands. */
    @Test
    void aLimitIsHandedOnAsItStands() {
        Recording source = new Recording(false);
        try (World world = world(source)) {
            Cell one = cell(world);
            one.drillThroughInternal(0, 0, List.of(), false, null).close();
            one.drillThroughInternal(2, 0, List.of(), false, null).close();

            assertThat(source.limits).containsExactly(0, 2);
        }
    }

    /** The fields asked for are handed on as they were named, by the names they are known under. */
    @Test
    void theFieldsAreHandedOnAsNamed() {
        Recording source = new Recording(false);
        try (World world = world(source)) {
            Connection connection = world.connection();
            connection.createStatement().executeQuery(connection.parseStatement(
                    "DRILLTHROUGH SELECT {[Measures].[M]} ON 0 FROM [Sales] "
                            + "RETURN [G].[G].[Kind], [Measures].[M]"), Optional.empty(), null);

            assertThat(source.returns).hasSize(1);
            assertThat(source.returns.get(0)).containsExactly("[G].[G].[Kind]", "[Measures].[M]");
        }
    }

    /** A source that cannot count its facts leaves the count unknown rather than guessing. */
    @Test
    void aSourceThatCannotCountLeavesItUnknown() {
        try (World world = world(new Recording(false))) {
            assertThat(cell(world).getDrillThroughCount()).isEqualTo(-1);
        }
    }

    /** Where reading the rows fails, the rows are closed all the same. */
    @Test
    void whereReadingFailsTheRowsAreClosed() {
        Recording source = new Recording(true);
        try (World world = world(source)) {
            var rows = cell(world).drillThroughInternal(0, 0, List.of(), false, null);

            assertThatThrownBy(rows::next).isInstanceOf(RuntimeException.class);
            rows.close();

            assertThat(source.closed).isEqualTo(1);
        }
    }
}
