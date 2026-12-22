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
package org.eclipse.daanse.olap.connection;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.eclipse.daanse.olap.api.connection.SessionFormulas;
import org.eclipse.daanse.olap.api.element.Catalog;

/**
 * The session formulas of one session, in the order they were created; a session's requests may run on several
 * threads, so every access is synchronized. Names are compared without case, as the engine resolves them.
 */
public final class SessionFormulaStore implements SessionFormulas {

    private final List<Entry> entries = new ArrayList<>();

    /** Per cube, the catalog its objects were checked against; held weakly, so a catalog read anew can go. */
    private final Map<String, WeakReference<Catalog>> checked = new HashMap<>();

    private static String key(String cube) {
        return cube.toLowerCase(Locale.ROOT);
    }

    private static boolean same(Entry entry, String cube, Kind kind, String name) {
        return entry.kind() == kind && entry.cube().toLowerCase(Locale.ROOT).equals(cube.toLowerCase(Locale.ROOT))
                && entry.name().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT));
    }

    @Override
    public synchronized List<Entry> of(String cube) {
        return entries.stream().filter(e -> e.cube().equalsIgnoreCase(cube)).toList();
    }

    @Override
    public synchronized Entry find(String cube, Kind kind, String name) {
        return entries.stream().filter(e -> same(e, cube, kind, name)).findFirst().orElse(null);
    }

    @Override
    public synchronized void put(Entry entry) {
        checked.remove(key(entry.cube()));
        for (int i = 0; i < entries.size(); i++) {
            if (same(entries.get(i), entry.cube(), entry.kind(), entry.name())) {
                entries.set(i, entry);
                return;
            }
        }
        entries.add(entry);
    }

    @Override
    public synchronized void remove(Entry entry) {
        entries.removeIf(e -> same(e, entry.cube(), entry.kind(), entry.name()));
    }

    @Override
    public synchronized Catalog checkedAgainst(String cube) {
        WeakReference<Catalog> catalog = checked.get(key(cube));
        return catalog == null ? null : catalog.get();
    }

    @Override
    public synchronized void checkedAgainst(String cube, Catalog catalog) {
        checked.put(key(cube), new WeakReference<>(catalog));
    }
}
