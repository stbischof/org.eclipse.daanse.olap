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
import static org.eclipse.daanse.olap.spi.SegmentAssert.assertThatBody;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aBodyOfTwoCells;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderOfMeasure;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.anotherBodyOfTwoCells;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.cell;

import org.eclipse.daanse.olap.spi.SegmentCache.SegmentCacheListener.SegmentCacheEvent.EventType;
import org.junit.jupiter.api.Test;

class MapSegmentCacheTest extends SegmentCacheContract {

    @Override
    protected SegmentCache createEmptyCache() {
        return MapSegmentCache.anEmptyCache();
    }

    @Test
    void aForeignDeleteReachesTheListenersWithoutTouchingTheEntries() {
        MapSegmentCache cache = MapSegmentCache.anEmptyCache();
        RecordedEvents recorded = new RecordedEvents();
        SegmentHeader header = aHeaderOfMeasure("Amount");
        cache.put(header, aBodyOfTwoCells());
        cache.addListener(recorded);

        cache.announceThatAnotherNodeDeleted(header);

        assertThat(recorded.types()).containsExactly(EventType.ENTRY_DELETED);
        assertThat(cache.get(header)).as("the entry is still there").isNotNull();
    }

    @Test
    void renameReportsFailureWhenTheBodyVanishedWhileItWasRead() {
        MapSegmentCache cache = MapSegmentCache.aCacheThatLosesTheBodyWhenItIsRead();
        SegmentHeader before = aHeaderOfMeasure("Amount");
        SegmentHeader after = aHeaderOfMeasure("Amount after the flush");
        cache.put(before, aBodyOfTwoCells());

        assertThat(cache.rename(before, after)).isFalse();
    }

    @Test
    void renameKeepsTheOldEntryWhenTheNewHeaderCannotBeStored() {
        MapSegmentCache cache = MapSegmentCache.anEmptyCache();
        SegmentHeader before = aHeaderOfMeasure("Amount");
        SegmentHeader after = aHeaderOfMeasure("Amount after the flush");
        cache.put(before, aBodyOfTwoCells());
        cache.theStoreRunsFull();

        assertThat(cache.rename(before, after)).isFalse();
        assertThatBody(cache.get(before)).servesAt(cell(0), 10);
    }

    @Test
    void renameDoesNotReplaceABodyAlreadyUnderTheNewHeader() {
        MapSegmentCache cache = MapSegmentCache.anEmptyCache();
        SegmentHeader before = aHeaderOfMeasure("Amount");
        SegmentHeader after = aHeaderOfMeasure("Orders");
        cache.put(before, aBodyOfTwoCells());
        cache.put(after, anotherBodyOfTwoCells());

        assertThat(cache.rename(before, after)).isFalse();
        assertThatBody(cache.get(after)).servesAt(cell(0), 30);
    }
}
