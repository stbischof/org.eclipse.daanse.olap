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
package org.eclipse.daanse.olap.agg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

import java.io.PrintWriter;

import org.eclipse.daanse.olap.api.agg.OlapAggregationManager;
import org.eclipse.daanse.olap.api.cache.OlapSegmentCacheManager;
import org.eclipse.daanse.olap.api.cache.CacheControl;
import org.eclipse.daanse.olap.api.connection.Connection;
import org.junit.jupiter.api.Test;

/**
 * What a manager of aggregations answers where it brings nothing of its own.
 *
 * <p>Two of its questions have an answer the interface gives: looking at the cache of a connection without
 * making one, and the work to be done when a connection was dropped without being closed. An implementation
 * that answers only the questions it must gets both, and the first must not quietly start a cache of its
 * own -- that is the difference between looking and asking.
 */
class WhatAnAggregationManagerAnswersByDefaultTest {

    /** A manager that answers only what it must, and counts what it was asked. */
    private static final class Bare implements OlapAggregationManager {

        private final OlapSegmentCacheManager shared = mock(OlapSegmentCacheManager.class);
        private int asked;
        private int removed;
        private int shutdowns;

        @Override
        public void shutdown() {
            shutdowns++;
        }

        @Override
        public OlapSegmentCacheManager getSegmentCacheManager(Connection connection) {
            asked++;
            return mock(OlapSegmentCacheManager.class);
        }

        @Override
        public void removeSegmentCacheManager(Connection connection) {
            removed++;
        }

        @Override
        public CacheControl getCacheControl(Connection connection, PrintWriter pw) {
            return mock(CacheControl.class);
        }

        @Override
        public OlapSegmentCacheManager getSegmentCacheManager() {
            return shared;
        }
    }

    /** Looking at the cache of a connection gives the shared one. */
    @Test
    void lookingGivesTheSharedCache() {
        Bare manager = new Bare();

        assertThat(manager.peekSegmentCacheManager(mock(Connection.class))).isSameAs(manager.shared);
    }

    /** Looking does not ask, so no cache of that connection's own is started. */
    @Test
    void lookingDoesNotStartACacheOfItsOwn() {
        Bare manager = new Bare();

        manager.peekSegmentCacheManager(mock(Connection.class));

        assertThat(manager.asked).isZero();
        assertThat(manager.removed).isZero();
    }

    /** Looking twice is looking: the same shared cache, and still nothing asked. */
    @Test
    void lookingTwiceIsLooking() {
        Bare manager = new Bare();
        Connection connection = mock(Connection.class);

        assertThat(manager.peekSegmentCacheManager(connection))
                .isSameAs(manager.peekSegmentCacheManager(connection));
        assertThat(manager.asked).isZero();
    }

    /** The work for a dropped connection is work that does nothing, and doing it changes nothing. */
    @Test
    void theWorkForADroppedConnectionDoesNothing() {
        Bare manager = new Bare();
        Runnable cleanup = manager.orphanCleanup();

        assertThatCode(cleanup::run).doesNotThrowAnyException();
        assertThatCode(cleanup::run).doesNotThrowAnyException();

        assertThat(manager.asked).isZero();
        assertThat(manager.removed).isZero();
        assertThat(manager.shutdowns).isZero();
    }
}
