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
package org.eclipse.daanse.olap.api.catalog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import org.eclipse.daanse.olap.api.element.Member;

/**
 * The rows of a dimension projected to the key paths of some levels of different hierarchies of it, read distinct:
 * each row one key path per level, in the order of the levels the rows were asked for. Two members of different
 * hierarchies stand together when a row carries both; the members of a level under a member of another hierarchy
 * are the key paths at the level's position of the rows that carry the member.
 *
 * <p>Members are matched through the key paths the reader that read the rows gives them, so a role's stand-in for a
 * member answers as the member it stands for; a member the reader gives no key path (a calculated one) is in no row.
 */
public final class DimensionRows {

    private final Set<List<List<Object>>> rows;
    private final Function<Member, List<Object>> keyPathOf;
    private final List<Set<List<Object>>> byLevel = new ArrayList<>();

    /**
     * @param rows      the rows, each a list with one key path per level
     * @param keyPathOf the key path of a member as the rows carry it; {@code null} for a member that has none
     */
    public DimensionRows(Set<List<List<Object>>> rows, Function<Member, List<Object>> keyPathOf) {
        this.rows = Set.copyOf(rows);
        this.keyPathOf = keyPathOf;
    }

    /** The rows, each one key path per level. */
    public Set<List<List<Object>>> rows() {
        return rows;
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }

    public int size() {
        return rows.size();
    }

    /** The key path of a member as the rows carry it; {@code null} when it has none. */
    public List<Object> keyPathOf(Member member) {
        return member == null ? null : keyPathOf.apply(member);
    }

    /** Whether a row carries all the members, one per level in the order of the levels. */
    public boolean contains(List<Member> members) {
        List<List<Object>> keyPaths = new ArrayList<>(members.size());
        for (Member member : members) {
            List<Object> keyPath = keyPathOf(member);
            if (keyPath == null) {
                return false;
            }
            keyPaths.add(keyPath);
        }
        return rows.contains(keyPaths);
    }

    /** Whether a row carries the member at the position of its level. */
    public boolean has(int level, Member member) {
        List<Object> keyPath = keyPathOf(member);
        return keyPath != null && keyPathsOf(level).contains(keyPath);
    }

    /** The distinct key paths at the position of a level. */
    public synchronized Set<List<Object>> keyPathsOf(int level) {
        while (byLevel.size() <= level) {
            byLevel.add(null);
        }
        Set<List<Object>> paths = byLevel.get(level);
        if (paths == null) {
            paths = new HashSet<>();
            for (List<List<Object>> row : rows) {
                paths.add(row.get(level));
            }
            byLevel.set(level, paths);
        }
        return paths;
    }

    @Override
    public String toString() {
        return "DimensionRows" + rows;
    }
}
