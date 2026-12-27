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
package org.eclipse.daanse.olap.provider.api.spi;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A member as a source hands it out.
 *
 * @param key        identifies the member among its siblings, or on its whole level when the level
 *                   has unique members; a {@link java.util.List} for a compound key, and
 *                   {@link MemberKeys#MISSING} for a coordinate the data leaves open
 * @param name       the name MDX addresses it by; {@code null} means the key as text
 * @param caption    what a client shows; {@code null} means the name
 * @param level      the name of its level; {@code null} means the level below its parent. A ragged
 *                   hierarchy names a deeper level to skip some, a parent-child hierarchy has one
 * @param orderKey   sorts it among its siblings when the level is ordered; {@code null} otherwise
 * @param leaf       whether it has no children, when the source knows; {@code null} otherwise
 * @param properties the member properties of its level, by name
 */
public record MemberSpec(Object key, String name, String caption, String level, Comparable<?> orderKey,
        Boolean leaf, Map<String, Object> properties) {

    public MemberSpec {
        // a property without a value is left out, not an error of the whole description
        if (properties == null) {
            properties = Map.of();
        } else {
            Map<String, Object> given = new LinkedHashMap<>();
            properties.forEach((property, value) -> {
                if (property != null && value != null) {
                    given.put(property, value);
                }
            });
            properties = Map.copyOf(given);
        }
    }

    /** A member whose name is its key. */
    public static MemberSpec of(Object key) {
        return new MemberSpec(key, null, null, null, null, null, Map.of());
    }

    public static MemberSpec of(Object key, String name) {
        return new MemberSpec(key, name, null, null, null, null, Map.of());
    }

    public MemberSpec caption(String text) {
        return new MemberSpec(key, name, text, level, orderKey, leaf, properties);
    }

    public MemberSpec onLevel(String levelName) {
        return new MemberSpec(key, name, caption, levelName, orderKey, leaf, properties);
    }

    public MemberSpec orderKey(Comparable<?> order) {
        return new MemberSpec(key, name, caption, level, order, leaf, properties);
    }

    public MemberSpec leaf(boolean isLeaf) {
        return new MemberSpec(key, name, caption, level, orderKey, isLeaf, properties);
    }

    /**
     * This member with a value of its own, as a level's value column gives it (Analysis Services' ValueColumn): what
     * MEMBER_VALUE and {@code .MemberValue} answer instead of the name. Kept as the property MEMBER_VALUE, which a
     * member answers from its own properties first.
     */
    public MemberSpec value(Object value) {
        Map<String, Object> with = new LinkedHashMap<>(properties);
        with.put("MEMBER_VALUE", value);
        return new MemberSpec(key, name, caption, level, orderKey, leaf, with);
    }

    public MemberSpec properties(Map<String, Object> values) {
        return new MemberSpec(key, name, caption, level, orderKey, leaf, values);
    }

    /**
     * The name MDX addresses the member by, as far as the source says it: its own name, else its key
     * as text.
     *
     * <p>A key the source leaves open ({@link MemberKeys#MISSING}) reads here as the debug word of that
     * stand-in; the engine shows such a member the literal its context is told to show for a missing
     * coordinate instead.
     */
    public String effectiveName() {
        return name != null ? name : String.valueOf(key);
    }
}
