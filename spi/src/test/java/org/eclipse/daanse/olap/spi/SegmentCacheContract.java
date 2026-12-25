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
import static org.eclipse.daanse.olap.spi.SegmentAssert.assertThatBody;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aBodyOfTwoCells;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderOfMeasure;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderOfStar;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderWithEveryPartFilled;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.afterJavaSerialization;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.anotherBodyOfTwoCells;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.cell;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.checksumOf;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.daanse.olap.spi.SegmentCache.SegmentCacheListener;
import org.eclipse.daanse.olap.spi.SegmentCache.SegmentCacheListener.SegmentCacheEvent;
import org.eclipse.daanse.olap.spi.SegmentCache.SegmentCacheListener.SegmentCacheEvent.EventType;
import org.eclipse.daanse.olap.spi.SegmentCache.StarKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What every segment cache owes its callers, whatever it stores its entries in;
 * an implementation proves itself by extending this class, for example
 * {@code class MyCacheTest extends SegmentCacheContract}.
 */
public abstract class SegmentCacheContract {

    /** The cache under test, empty, one per test method. */
    protected abstract SegmentCache createEmptyCache();

    private SegmentCache cache;

    @BeforeEach
    void openTheCache() {
        cache = createEmptyCache();
    }

    @AfterEach
    void closeTheCache() {
        cache.tearDown();
    }

    @Test
    void putThenGetServesAFreshlyDeserializedHeader() {
        SegmentHeader header = aHeaderOfMeasure("Amount");
        assertThat(cache.put(header, aBodyOfTwoCells())).isTrue();

        assertThatBody(cache.get(afterJavaSerialization(header))).servesAt(cell(0), 10).servesAt(cell(1), 20);
    }

    @Test
    void overwritingAHeaderServesTheLatestBody() {
        SegmentHeader header = aHeaderOfMeasure("Amount");

        assertThat(cache.put(header, aBodyOfTwoCells())).isTrue();
        assertThat(cache.put(header, anotherBodyOfTwoCells())).isTrue();

        assertThatBody(cache.get(header)).servesAt(cell(0), 30).servesAt(cell(1), 40);
    }

    @Test
    void anUnknownHeaderIsAMiss() {
        cache.put(aHeaderOfMeasure("Amount"), aBodyOfTwoCells());

        assertThat(cache.get(aHeaderOfMeasure("Orders"))).isNull();
    }

    @Test
    void getSegmentHeadersNeverThrowsAndListsEntries() {
        assertThatCode(cache::getSegmentHeaders).doesNotThrowAnyException();
        assertThat(cache.getSegmentHeaders()).isEmpty();

        SegmentHeader header = aHeaderOfMeasure("Amount");
        cache.put(header, aBodyOfTwoCells());

        assertThat(cache.getSegmentHeaders()).containsExactly(header);
    }

    @Test
    void removeReportsWhatItRemoved() {
        SegmentHeader header = aHeaderOfMeasure("Amount");

        assertThat(cache.remove(header)).as("remove before put").isFalse();
        cache.put(header, aBodyOfTwoCells());
        assertThat(cache.remove(header)).as("remove after put").isTrue();
        assertThat(cache.remove(header)).as("remove once more").isFalse();
        assertThat(cache.get(header)).isNull();
    }

    @Test
    void listenersReceiveCreateAndDeleteUntilRemoved() {
        RecordedEvents recorded = new RecordedEvents();
        cache.addListener(recorded);
        SegmentHeader header = aHeaderOfMeasure("Amount");

        cache.put(header, aBodyOfTwoCells());
        cache.remove(header);
        cache.removeListener(recorded);
        cache.put(header, aBodyOfTwoCells());

        assertThat(recorded.types()).containsExactly(EventType.ENTRY_CREATED, EventType.ENTRY_DELETED);
        assertThat(recorded.events).allSatisfy(event -> {
            assertThat(event.getSource()).isEqualTo(header);
            assertThat(event.isLocal()).isTrue();
        });
    }

    @Test
    void perStarListingFiltersByChecksumAndFactTable() {
        cache.put(aHeaderOfStar("FACT_A"), aBodyOfTwoCells());
        cache.put(aHeaderOfStar("FACTxA"), aBodyOfTwoCells());
        cache.put(aHeaderOfStar("OTHER"), aBodyOfTwoCells());

        assertThat(cache.getSegmentHeaders(checksumOf(SegmentFixtures.CATALOG_NAME), "FACT_A"))
                .as("an underscore is no wildcard").containsExactly(aHeaderOfStar("FACT_A"));
        assertThat(cache.getSegmentHeaders(checksumOf(SegmentFixtures.CATALOG_NAME), "FACT_B")).isEmpty();
        assertThat(cache.getSegmentHeaders(checksumOf("Another catalog"), "FACT_A")).isEmpty();
    }

    @Test
    void knownStarsListsEveryStoredStarOnce() {
        assertThat(cache.knownStars()).isEmpty();

        cache.put(aHeaderOfStar("FACT_A"), aBodyOfTwoCells());
        cache.put(aHeaderOfMeasure("Orders"), aBodyOfTwoCells());
        cache.put(aHeaderOfStar("FACT_B"), aBodyOfTwoCells());

        assertThat(cache.knownStars()).containsExactly(
                new StarKey(checksumOf(SegmentFixtures.CATALOG_NAME).toString(), "FACT_A"),
                new StarKey(checksumOf(SegmentFixtures.CATALOG_NAME).toString(), "FACT_B"));
    }

    @Test
    void renameMovesTheBodyToTheNewHeader() {
        SegmentHeader before = aHeaderOfMeasure("Amount");
        SegmentHeader after = aHeaderOfMeasure("Amount after the flush");
        cache.put(before, aBodyOfTwoCells());

        assertThat(cache.rename(before, after)).isTrue();

        assertThat(cache.get(before)).isNull();
        assertThat(cache.getSegmentHeaders()).doesNotContain(before);
        assertThatBody(cache.get(afterJavaSerialization(after))).servesAt(cell(1), 20);
    }

    @Test
    void renameOfAMissingHeaderChangesNothing() {
        SegmentHeader before = aHeaderOfMeasure("Amount");
        SegmentHeader after = aHeaderOfMeasure("Amount after the flush");

        assertThat(cache.rename(before, after)).isFalse();

        assertThat(cache.get(after)).isNull();
        assertThat(cache.getSegmentHeaders()).isEmpty();
    }

    @Test
    void tearDownIsIdempotentAndStopsServing() {
        SegmentHeader header = aHeaderOfMeasure("Amount");
        cache.put(header, aBodyOfTwoCells());

        cache.tearDown();

        assertThat(cache.get(header)).isNull();
        assertThat(cache.put(header, aBodyOfTwoCells())).isFalse();
        assertThatCode(cache::getSegmentHeaders).doesNotThrowAnyException();
        assertThatCode(cache::tearDown).doesNotThrowAnyException();
    }

    @Test
    void headerAndBodySurviveSerialization() {
        SegmentHeader header = aHeaderWithEveryPartFilled();
        cache.put(header, aBodyOfTwoCells());

        SegmentHeader travelled = afterJavaSerialization(header);

        assertThat(travelled).isEqualTo(header).hasSameHashCodeAs(header);
        assertThat(travelled.getUniqueID()).isEqualTo(header.getUniqueID());
        assertThatBody(cache.get(travelled)).servesAt(cell(0), 10);
    }

    /** Every event a listener saw, in the order it saw them. */
    protected static final class RecordedEvents implements SegmentCacheListener {

        private final List<SegmentCacheEvent> events = new ArrayList<>();

        @Override
        public void handle(SegmentCacheEvent event) {
            events.add(event);
        }

        List<EventType> types() {
            return events.stream().map(SegmentCacheEvent::getEventType).toList();
        }
    }
}
