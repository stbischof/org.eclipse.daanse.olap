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
package org.eclipse.daanse.olap.testkit.world;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.junit.jupiter.api.Test;

/**
 * A fresh world carries every option the described one was given.
 * <p>
 * The copy is written out field by field, so a new option is silently dropped unless somebody remembers
 * to add it there. This test reads the fields
 * instead of trusting the memory: set every option, copy, and compare. A new option that the copy forgets
 * fails here and nowhere else.
 */
class AFreshWorldCarriesEveryOptionTest {

    /** What a copy must not carry: the started state and the mark of the described world. */
    private static final List<String> NOT_COPIED = List.of("context", "describesAnExtension", "catalog",
            "filling", "store", "cellsMade", "membersMade", "trace", "memberTrace", "events");

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c.dimension("Store", d -> d.hierarchy(h -> h.level("Country")))
                    .measure("Amount"))
            .build();

    @Test
    void everyOptionSurvivesTheCopy() throws Exception {
        World described = World.of(SHOP, store -> store.fact("Sales").at("Store", "DE").value("Amount", 1).add())
                .config("resultLimit", 7).maxCachedCells(11).clock(Clock.system(ZoneId.of("UTC")))
                .tracing().recordingEvents();

        World copy = described.fresh();

        List<String> dropped = new ArrayList<>();
        for (Field field : World.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || NOT_COPIED.contains(field.getName())) {
                continue;
            }
            field.setAccessible(true);
            Object here = field.get(described);
            Object there = field.get(copy);
            if (isSet(here) && !String.valueOf(here).equals(String.valueOf(there)) && !sameContent(here, there)) {
                dropped.add(field.getName() + ": " + here + " -> " + there);
            }
        }
        assertThat(dropped).as("options the copy forgot").isEmpty();
    }

    private static boolean isSet(Object value) {
        if (value == null || Boolean.FALSE.equals(value)) {
            return false;
        }
        if (value instanceof java.util.Collection<?> c) {
            return !c.isEmpty();
        }
        if (value instanceof Map<?, ?> m) {
            return !m.isEmpty();
        }
        return !"0".equals(String.valueOf(value));
    }

    private static boolean sameContent(Object here, Object there) {
        if (here instanceof java.util.Collection<?> a && there instanceof java.util.Collection<?> b) {
            return a.size() == b.size() && a.containsAll(b);
        }
        if (here instanceof Map<?, ?> a && there instanceof Map<?, ?> b) {
            return a.equals(b);
        }
        return here == there || here.equals(there);
    }
}
