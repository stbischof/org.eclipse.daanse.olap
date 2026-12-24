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
package org.eclipse.daanse.olap.util.format;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.eclipse.daanse.olap.util.format.internal.LruCache;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The cache of parsed formats drops the entry used least recently, not the oldest, and stays within its capacity.
 */
class LruCacheTest {

    final List<String> computed = new ArrayList<>();

    final Function<String, String> upper = key -> {
        computed.add(key);
        return key.toUpperCase();
    };

    @Test
    void theEntryUsedLeastRecentlyGoesNotTheOldest() {
        LruCache<String, String> cache = new LruCache<>(2);
        cache.getOrCompute("a", upper);
        cache.getOrCompute("b", upper);
        cache.getOrCompute("a", upper);
        cache.getOrCompute("c", upper);

        assertThat(cache.size()).isEqualTo(2);
        computed.clear();
        assertThat(cache.getOrCompute("a", upper)).isEqualTo("A");
        assertThat(computed).as("a was used after b, so b went").isEmpty();
        cache.getOrCompute("b", upper);
        assertThat(computed).containsExactly("b");
    }

    @Test
    void aValueThereIsNotComputedAgainAndANullIsComputedEachTime() {
        LruCache<String, String> cache = new LruCache<>(2);
        cache.getOrCompute("a", upper);
        cache.getOrCompute("a", upper);
        assertThat(computed).containsExactly("a");

        List<String> nulls = new ArrayList<>();
        Function<String, String> nothing = key -> {
            nulls.add(key);
            return null;
        };
        cache.getOrCompute("n", nothing);
        cache.getOrCompute("n", nothing);
        assertThat(nulls).containsExactly("n", "n");
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, -1 })
    void aCapacityBelowOneIsRefusedNamingIt(int capacity) {
        assertThatThrownBy(() -> new LruCache<String, String>(capacity)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(String.valueOf(capacity));
    }
}
