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
package org.eclipse.daanse.olap.xmla.connector.discover;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.eclipse.daanse.olap.xmla.connector.common.DdlIds;

/**
 * The names and IDs of one collection in the DDL, as AMO accepts them below a
 * database: none of its 26 refused characters, at most 100 characters, and
 * unique in the collection.
 * <p>
 * AMO checks every object it reads into a collection and throws on the first
 * one that fails, which loses the whole answer. A database's own name is not
 * changed here: a client connects with it.
 */
final class AmoNames {

    /** The characters AMO refuses in the Name and ID of every object below a database. */
    static final Pattern REFUSED = DdlIds.REFUSED;

    /** The longest Name or ID AMO accepts for a multidimensional object. */
    static final int MAX_LENGTH = 100;

    private final Set<String> taken = new HashSet<>();

    /** A name: each refused character becomes an underscore, so names that differ stay apart. */
    String name(String wanted) {
        return unique(REFUSED.matcher(wanted).replaceAll("_"));
    }

    /** An ID: the refused characters are left out, as {@code idOf} does. */
    String id(String wanted) {
        return unique(REFUSED.matcher(wanted).replaceAll(""));
    }

    /** Whether the cleaned name is held already. */
    boolean holdsName(String wanted) {
        return taken.contains(key(cut(REFUSED.matcher(wanted).replaceAll("_"), 0)));
    }

    /** The value itself if free, otherwise the first of value 2, value 3 and so on. */
    String unique(String value) {
        String candidate = cut(value, 0);
        for (int i = 2; !taken.add(key(candidate)); i++) {
            String suffix = " " + i;
            candidate = cut(value, suffix.length()) + suffix;
        }
        return candidate;
    }

    private static String cut(String value, int room) {
        int max = MAX_LENGTH - room;
        return value.length() > max ? value.substring(0, max) : value;
    }

    private static String key(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
