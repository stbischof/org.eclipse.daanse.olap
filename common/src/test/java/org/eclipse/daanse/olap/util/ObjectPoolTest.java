/*
* This software is subject to the terms of the Eclipse Public License v1.0
* Agreement, available at the following URL:
* http://www.eclipse.org/legal/epl-v10.html.
* You must accept the terms of that agreement to use this software.
*
* Copyright (c) 2002-2017 Hitachi Vantara..  All rights reserved.
 *
 * ---- All changes after Fork in 2023 ------------------------
 *
 * Project: Eclipse daanse
 *
 * Copyright (c) 2023 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors after Fork in 2023:
 *   SmartCity Jena - initial
 */
package org.eclipse.daanse.olap.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Test case for {@link ObjectPool}.
 *
 * @author Richard Emberson, Stefan Bischof
 */
class ObjectPoolTest{
    private static final Logger LOGGER =
            LoggerFactory.getLogger(ObjectPoolTest.class);
    static class KeyValue {
        long key;
        Object value;
        KeyValue(long key, Object value) {
            this.key = key;
            this.value = value;
        }
        @Override
		public int hashCode() {
            return (int)(key ^ (key >>> 32));
        }
        @Override
		public boolean equals(Object o) {
            return (o instanceof KeyValue kv)
                ? (kv.key == this.key)
                : false;
        }
        @Override
		public String toString() {
            return value.toString();
        }
    }

    @Test
    void string() throws Exception {
        ObjectPool<String> strings = new ObjectPool<>();
        int nos = 100000;
        String[] ss1 = genStringsArray(nos);
        for (int i = 0; i < nos; i++) {
            strings.add(ss1[i]);
        }
        assertThat(strings.size()).as("size not equal").isEqualTo(nos);

        // second array of strings, same as the first but different objects
        String[] ss2 = genStringsArray(nos);
        for (int i = 0; i < nos; i++) {
            String s = strings.add(ss2[i]);
            assertThat(ss2[i]).as("string not equal: " + s).isEqualTo(s);
            // REVIEW jvs 16-Jan-2008:  This failed for me when
            // I ran with a 1GB JVM heap size on JDK 1.5, probably
            // because of interning (I tried changing genStringsList to add a
            // gratuitous String constructor call, but that did not help).  If
            // there's a reason this test is on strings explicitly, then
            // this needs to stay disabled; if the datatype can be changed
            // to something which doesn't have any magic interning, then
            // it can be re-enabled.  This probably explains the
            // Util.PreJdk15 "unknown reasons" above.
            /*
            assertFalse("same object", (s == ss2[i]));
            */
        }

        strings.clear();
        assertThat(strings.size()).as("size not equal").isEqualTo(0);

        nos = 25;
        ss1 = genStringsArray(nos);
        for (int i = 0; i < nos; i++) {
            strings.add(ss1[i]);
        }
        assertThat(strings.size()).as("size not equal").isEqualTo(nos);

        List<String> l = genStringsList(nos);
        Iterator<String> it = strings.iterator();
        while (it.hasNext()) {
            String s = it.next();
            l.remove(s);
        }
        assertThat(l.isEmpty()).as("list not empty").isTrue();
    }

    @Test
    void keyValue() throws Exception {
        ObjectPool<KeyValue> op = new ObjectPool<>();
        int nos = 100000;
        KeyValue[] kv1 = genKeyValueArray(nos);
        for (int i = 0; i < nos; i++) {
            op.add(kv1[i]);
        }
        assertThat(op.size()).as("size not equal").isEqualTo(nos);

        // second array of KeyValues, same as the first but different objects
        KeyValue[] kv2 = genKeyValueArray(nos);
        for (int i = 0; i < nos; i++) {
            KeyValue kv = op.add(kv2[i]);
            assertThat(kv2[i]).as("KeyValue not equal: " + kv).isEqualTo(kv);
            assertThat((kv == kv2[i])).as("same object").isFalse();
        }

        op.clear();
        assertThat(op.size()).as("size not equal").isEqualTo(0);

        nos = 25;
        kv1 = genKeyValueArray(nos);
        for (int i = 0; i < nos; i++) {
            op.add(kv1[i]);
        }
        assertThat(op.size()).as("size not equal").isEqualTo(nos);

        List<KeyValue> l = genKeyValueList(nos);
        Iterator<KeyValue> it = op.iterator();
        while (it.hasNext()) {
            KeyValue kv = it.next();
            l.remove(kv);
        }
        assertThat(l.isEmpty()).as("list not empty").isTrue();
    }

    /**
     * Tests ObjectPools containing large numbers of integer and string keys,
     * and makes sure they return the same results as HashSet. Optionally
     * measures performance.
     */
    @Test
    void large() {
        // Some typical results (2.4 GHz Intel dual-core).

        // Key type:        Integer               String
        // Implementation:  ObjectPool    HashSet ObjectPool    HashSet
        //                  ========== ========== ========== ==========
        // With density=0.01, 298,477 distinct entries, 7,068 hits
        // 300,000 adds        221 ms      252 ms     293 ms    1013 ms
        // 700,000 gets        164 ms      148 ms     224 ms     746 ms
        //
        // With density=0.5, 236,022 distinct entries, 275,117 hits
        // 300,000 adds        175 ms      250 ms     116 ms     596 ms
        // 700,000 gets        147 ms      176 ms     190 ms     757 ms
        //
        // With density=0.999, 189,850 distinct entries, 442,618 hits
        // 300,000 adds        128 ms      185 ms      99 ms     614 ms
        // 700,000 gets        133 ms      184 ms     130 ms     830 ms

        checkLargeMulti(300000, 0.01,  700000, 298477, 7068);
        checkLargeMulti(300000, 0.5,   700000, 236022, 275117);
        checkLargeMulti(300000, 0.999, 700000, 189850, 442618);
    }

    private static void checkLargeMulti(
        int entryCount,
        double density,
        int retrieveCount,
        int expectedDistinct,
        int expectedHits)
    {
        checkLarge(
            true, true, entryCount, density, retrieveCount,
            expectedDistinct, expectedHits);
        checkLarge(
            false, true, entryCount, density, retrieveCount,
            expectedDistinct, expectedHits);
        checkLarge(
            false, true, entryCount, density, retrieveCount,
            expectedDistinct, expectedHits);
        checkLarge(
            false, false, entryCount, density, retrieveCount,
            expectedDistinct, expectedHits);
    }

    private static void checkLarge(
        boolean usePool,
        boolean intKey,
        int entryCount,
        double density,
        int retrieveCount,
        int expectedDistinct,
        int expectedHits)
    {
        final boolean print = false;
        final long t1 = System.currentTimeMillis();
        assert density > 0 && density <= 1;
        int space = (int) (entryCount / density);
        ObjectPool<Object> objectPool = new ObjectPool<>();
        HashSet<Object> set = new HashSet<>();
        Random random = new Random(1234);
        int distinctCount = 0;
        final String longString =
            "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxyyyyyyyyyyyyyyy";
        for (int i = 0; i < entryCount; i++) {
            final Object key = intKey
                ? random.nextInt(space)
                : longString + random.nextInt(space);
            if (usePool) {
                if (objectPool.add(key) != null) {
                    ++distinctCount;
                }
            } else {
                if (set.add(key)) {
                    ++distinctCount;
                }
            }
        }
        final long t2 = System.currentTimeMillis();
        int hitCount = 0;
        for (int i = 0; i < retrieveCount; i++) {
            final Object key = intKey
                ? random.nextInt(space)
                : longString + random.nextInt(space);
            if (usePool) {
                if (objectPool.contains(key)) {
                    ++hitCount;
                }
            } else {
                if (set.contains(key)) {
                    ++hitCount;
                }
            }
        }
        final long t3 = System.currentTimeMillis();
        if (usePool) {
// todo:           assertEquals(expectedDistinct, objectPool.size());
            distinctCount = objectPool.size();
        } else {
            assertThat(set.size()).isEqualTo(expectedDistinct);
        }
        if (print) {
            LOGGER.debug(
                "Using " + (usePool ? "ObjectPool" : "HashSet")
                    + ", density=" + density
                    + ", " + distinctCount + " distinct entries, "
                    + hitCount + " hits");
            LOGGER.debug(
                entryCount + " adds took " + (t2 - t1) + " milliseconds");
            LOGGER.debug(
                retrieveCount + " gets took " + (t3 - t2) + " milliseconds");
        }
        assertThat(distinctCount).isEqualTo(expectedDistinct);
        assertThat(hitCount).isEqualTo(expectedHits);
    }

    /////////////////////////////////////////////////////////////////////////
    // helpers
    /////////////////////////////////////////////////////////////////////////
    private static String[] genStringsArray(int nos) {
        List<String> l = genStringsList(nos);
        return l.toArray(String[]::new);
    }
    private static List<String> genStringsList(int nos) {
        List<String> l = new ArrayList<>(nos);
        for (int i = 0; i < nos; i++) {
            l.add(Integer.valueOf(i).toString());
        }
        return l;
    }
    private static KeyValue[] genKeyValueArray(int nos) {
        List<KeyValue> l = genKeyValueList(nos);
        return l.toArray(KeyValue[]::new);
    }
    private static List<KeyValue> genKeyValueList(int nos) {
        List<KeyValue> l = new ArrayList<>(nos);
        for (int i = 0; i < nos; i++) {
            l.add(new KeyValue(i, Integer.valueOf(i)));
        }
        return l;
    }

}
