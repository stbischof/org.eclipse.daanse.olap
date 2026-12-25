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
package org.eclipse.daanse.olap.itests.provider.core.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.provider.api.spi.CellQuery;
import org.eclipse.daanse.olap.provider.api.spi.CellSink;
import org.eclipse.daanse.olap.provider.api.spi.CellSource;
import org.eclipse.daanse.olap.provider.api.spi.QueryContext;
import org.eclipse.daanse.olap.testkit.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * A forgetting that arrives while the cells it names are still being read.
 *
 * <p>The reading was begun before the forgetting and ends after it, so what it brings back belongs to a
 * world that no longer exists. The query that waited for it may have an answer or may fail, but it must not
 * hang -- and no later query may be served from what that reading brought, because the forgetting said that
 * those cells are to be read anew.
 *
 * <pre>
 * Geo    Sold
 * A         1     and 1000 after the change
 * B         2
 * </pre>
 */
class AForgettingDuringALoadIsNotUndoneTest {

    private static final CatalogDef CATALOG = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Geo", d -> d.hierarchy(h -> h.allMember("All Geo").level("Country")))
                    .measure("Sold"))
            .build();

    /** A source that may be held in the middle of a reading, and whose amount for A may be changed. */
    private static final class Held implements CellSource {

        private final CellSource behind;
        private final CountDownLatch reached = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);
        private final AtomicInteger readings = new AtomicInteger();
        private volatile boolean holding = true;

        Held(CellSource behind) {
            this.behind = behind;
        }

        @Override
        public void fetch(CellQuery query, QueryContext context, CellSink sink) {
            readings.incrementAndGet();
            if (holding) {
                holding = false;
                reached.countDown();
                try {
                    released.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            behind.fetch(query, context, sink);
        }
    }

    private static World world() {
        return World.of(CATALOG, store -> store
                .fact("Sales").at("Geo", "A").value("Sold", 1).add()
                .fact("Sales").at("Geo", "B").value("Sold", 2).add())
                .cellsThrough(Held::new);
    }

    private static final String TOTAL = "SELECT {[Measures].[Sold]} ON 0 FROM [Sales]";

    /** The waiting query ends, one way or the other, and what it read is not kept. */
    @Test
    @Timeout(60)
    void theWaitingQueryEndsAndWhatItReadIsNotKept() throws Exception {
        try (World world = world()) {
            Held source = world.cellSource(Held.class);
            AtomicReference<Object> answered = new AtomicReference<>();
            AtomicReference<Throwable> failed = new AtomicReference<>();

            Thread reader = new Thread(() -> {
                try {
                    Connection connection = world.connection();
                    answered.set(connection.execute(connection.parseQuery(TOTAL)).getCell(new int[] { 0 })
                            .getValue());
                } catch (RuntimeException thrown) {
                    failed.set(thrown);
                }
            }, "reader");
            reader.start();

            assertThat(source.reached.await(10, TimeUnit.SECONDS)).isTrue();
            CacheControl control = world.connection().getCacheControl(null);
            control.flush(control.createMeasuresRegion(world.cube("Sales")));
            source.released.countDown();

            reader.join(30_000);
            assertThat(reader.isAlive()).as("the waiting query ended").isFalse();
            assertThat(answered.get() != null || failed.get() != null)
                    .as("it answered or it failed, but it did not vanish").isTrue();

            world.store().fact("Sales").at("Geo", "A").value("Sold", 999).add();
            int beforeLater = source.readings.get();

            Connection later = world.connection();
            Object afterwards = later.execute(later.parseQuery(TOTAL)).getCell(new int[] { 0 }).getValue();

            assertThat(source.readings.get()).as("the source was asked again").isGreaterThan(beforeLater);
            assertThat(afterwards).as("the later reading sees the changed world").isEqualTo(1002.0);
        }
    }
}
