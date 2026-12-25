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
package org.eclipse.daanse.olap.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aBodyOfTwoCells;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderOfMeasure;
import static org.eclipse.daanse.olap.spi.SegmentFixtures.aHeaderOfStar;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * What every segment cache answers through the defaults of the SPI, shown on a cache over a map.
 */
class SegmentCacheDefaultsTest {

    @Test
    void aBodyIsFoundWithAFreshlyReadCopyOfItsHeader() throws Exception {
        MapSegmentCache cache = MapSegmentCache.anEmptyCache();
        SegmentHeader header = aHeaderOfMeasure("Amount");
        SegmentBody body = aBodyOfTwoCells();
        cache.put(header, body);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(header);
        }
        SegmentHeader copy;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            copy = (SegmentHeader) in.readObject();
        }
        assertThat(cache.get(copy)).isSameAs(body);
    }

    @Test
    void thePutAndRemovedHeadersAreListedAndAnnounced() {
        MapSegmentCache cache = MapSegmentCache.anEmptyCache();
        assertThat(cache.getSegmentHeaders()).isEmpty();
        List<String> heard = new ArrayList<>();
        cache.addListener(event -> heard.add(event.getEventType() + " " + event.getSource().measureName + " " + event.isLocal()));
        SegmentHeader amount = aHeaderOfMeasure("Amount");
        cache.put(amount, aBodyOfTwoCells());
        cache.put(aHeaderOfMeasure("Units"), aBodyOfTwoCells());
        assertThat(cache.getSegmentHeaders()).hasSize(2).contains(amount);
        assertThat(cache.remove(amount)).isTrue();
        assertThat(cache.remove(amount)).isFalse();
        assertThat(cache.getSegmentHeaders()).hasSize(1).doesNotContain(amount);
        assertThat(heard).containsExactly("ENTRY_CREATED Amount true", "ENTRY_CREATED Units true", "ENTRY_DELETED Amount true");
    }

    @Test
    void renamingAMissingHeaderCreatesNothingAndAPresentOneMoves() {
        MapSegmentCache cache = MapSegmentCache.anEmptyCache();
        SegmentHeader old = aHeaderOfMeasure("Old");
        SegmentHeader renamed = aHeaderOfMeasure("New");
        assertThat(cache.rename(old, renamed)).isFalse();
        assertThat(cache.getSegmentHeaders()).isEmpty();
        SegmentBody body = aBodyOfTwoCells();
        cache.put(old, body);
        assertThat(cache.rename(old, renamed)).isTrue();
        assertThat(cache.get(renamed)).isSameAs(body);
        assertThat(cache.get(old)).isNull();
    }

    @Test
    void theHeadersOfOneStarAndTheStarsThemselvesAreFoundByChecksumAndFactTable() {
        MapSegmentCache cache = MapSegmentCache.anEmptyCache();
        SegmentHeader sales = aHeaderOfStar("sales_fact");
        SegmentHeader stock = aHeaderOfStar("stock_fact");
        cache.put(sales, aBodyOfTwoCells());
        cache.put(stock, aBodyOfTwoCells());
        assertThat(cache.getSegmentHeaders(sales.schemaChecksum, "sales_fact")).containsExactly(sales);
        assertThat(cache.knownStars()).containsExactlyInAnyOrder(SegmentCache.StarKey.of(sales), SegmentCache.StarKey.of(stock));
    }

    @Test
    void aCacheThatIsTornDownServesNothingAndTearsDownAgainQuietly() {
        MapSegmentCache cache = MapSegmentCache.anEmptyCache();
        SegmentHeader header = aHeaderOfMeasure("Amount");
        cache.put(header, aBodyOfTwoCells());
        cache.tearDown();
        assertThat(cache.get(header)).isNull();
        assertThat(cache.put(header, aBodyOfTwoCells())).isFalse();
        assertThatCode(cache::tearDown).doesNotThrowAnyException();
        assertThat(cache.getSegmentHeaders()).isEmpty();
    }
}
