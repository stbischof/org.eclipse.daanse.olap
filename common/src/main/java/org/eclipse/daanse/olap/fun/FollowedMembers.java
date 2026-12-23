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
package org.eclipse.daanse.olap.fun;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.catalog.DimensionRows;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;
import org.eclipse.daanse.olap.api.query.component.Expression;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.query.component.QueryAxis;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;

/**
 * The current member a hierarchy follows when another hierarchy of its dimension is set and it is not, as Analysis
 * Services answers CurrentMember under auto-exists (7a–d, q78b): under
 * {@code WHERE [Subcategory].[Sail Boats]} [Category].CurrentMember is Boats and [Assortment].CurrentMember
 * is Sail Boats, [Color].CurrentMember stays All Products; on an axis of subcategories each row has its category.
 *
 * <p>A level of the following hierarchy is followed when it depends on the level of the set member over every row
 * of the dimension -- every subcategory lies in one category -- which is what an attribute relationship of Analysis
 * Services says, read from the rows. A level that depends for the one set member only is not followed: Brakes has a
 * single colour, and Color stays All Products under it (q78b). The deepest followed level names the member; with
 * several hierarchies set the deepest answer wins. A hierarchy counts as set when its member is not its default or
 * when it stands on an axis or in the slicer of the query: the first year of a hierarchy without an All member is
 * its default and still set when the axis lists it.
 *
 * <p>Only CurrentMember follows; the cell keeps reading the hierarchy's own member, so the segments and their keys
 * stay as they are. One instance per query keeps what it has read.
 */
public final class FollowedMembers {

    private record Asked(Level set, Hierarchy follower) {
    }

    /** For a level of a set member: the rows read, and the member of the follower each key path names. */
    private record Follow(DimensionRows rows, Map<List<Object>, Member> byKey) {
    }

    private final Map<Asked, Optional<Follow>> follows = new HashMap<>();
    /** The hierarchies on the axes and in the slicer of the query, read once. */
    private Set<Hierarchy> placed;

    /** Whether CurrentMember of {@code hierarchy} may follow the context of {@code other}: another hierarchy of its dimension. */
    public static boolean mayFollow(Hierarchy hierarchy, Hierarchy other) {
        Dimension dimension = hierarchy.getDimension();
        return dimension != null && !dimension.isMeasures() && !hierarchy.equals(other)
                && dimension.equals(other.getDimension());
    }

    /**
     * The member CurrentMember of the hierarchy answers: {@code current} itself unless it is the hierarchy's default
     * and another hierarchy of the dimension is set, then the member the rows determine.
     */
    public Member follow(Hierarchy hierarchy, Member current, Member defaultMember, Evaluator evaluator,
            Function<Hierarchy, Member> defaultOf) {
        Dimension dimension = hierarchy.getDimension();
        if (dimension == null || dimension.isMeasures() || dimension.getHierarchies().size() < 2
                || !current.equals(defaultMember)
                || !evaluator.getQuery().getConnection().getContext().getConfig().autoExists()
                || placed(evaluator).contains(hierarchy)) {
            return current;
        }
        Member followed = null;
        for (Hierarchy other : dimension.getHierarchies()) {
            if (other.equals(hierarchy)) {
                continue;
            }
            Member set = evaluator.getContext(other);
            if (!SharedRows.restrictsRows(set)
                    || set.equals(defaultOf.apply(other)) && !placed(evaluator).contains(other)) {
                continue;
            }
            Member candidate = followedBy(set, hierarchy, evaluator);
            if (candidate != null && (followed == null || candidate.getDepth() > followed.getDepth())) {
                followed = candidate;
            }
        }
        return followed == null ? current : followed;
    }

    private Set<Hierarchy> placed(Evaluator evaluator) {
        if (placed == null) {
            Set<Hierarchy> hierarchies = new HashSet<>();
            Query query = evaluator.getQuery();
            for (QueryAxis axis : query.getAxes()) {
                addHierarchies(axis.getSet(), hierarchies);
            }
            if (query.getSlicerAxis() != null) {
                addHierarchies(query.getSlicerAxis().getSet(), hierarchies);
            }
            placed = hierarchies;
        }
        return placed;
    }

    private static void addHierarchies(Expression set, Set<Hierarchy> hierarchies) {
        if (set == null) {
            return;
        }
        Type type = set.getType();
        if (type instanceof SetType setType) {
            type = setType.getElementType();
        }
        Type[] types = type instanceof TupleType tuple ? tuple.elementTypes() : new Type[] { type };
        for (Type element : types) {
            if (element.getHierarchy() != null) {
                hierarchies.add(element.getHierarchy());
            }
        }
    }

    private Member followedBy(Member set, Hierarchy follower, Evaluator evaluator) {
        Optional<Follow> follow = follows.computeIfAbsent(new Asked(set.getLevel(), follower),
                asked -> read(asked, evaluator));
        if (follow.isEmpty()) {
            return null;
        }
        List<Object> key = follow.get().rows().keyPathOf(set);
        return key == null ? null : follow.get().byKey().get(key);
    }

    /**
     * The deepest level of the follower that depends on the set level over every row, top down: a level that does
     * not depend ends the walk, the levels below it cannot depend either. Empty when the reader cannot tell or the
     * first level already does not depend.
     */
    private static Optional<Follow> read(Asked asked, Evaluator evaluator) {
        CatalogReader reader = evaluator.getCatalogReader();
        Level deepest = null;
        DimensionRows deepestRows = null;
        Map<List<Object>, List<Object>> deepestKeys = null;
        for (Level level : asked.follower().getLevels()) {
            if (level.isAll()) {
                continue;
            }
            Optional<DimensionRows> rows = reader.rowsOf(evaluator.getCube(), List.of(asked.set(), level), Map.of());
            if (rows.isEmpty() || rows.get().isEmpty()) {
                break;
            }
            Map<List<Object>, List<Object>> keys = dependent(rows.get());
            if (keys == null) {
                break;
            }
            deepest = level;
            deepestRows = rows.get();
            deepestKeys = keys;
        }
        if (deepest == null) {
            return Optional.empty();
        }
        Map<List<Object>, Member> members = new HashMap<>();
        for (Member member : reader.getLevelMembers(deepest, false)) {
            List<Object> key = deepestRows.keyPathOf(member);
            if (key != null) {
                members.put(key, member);
            }
        }
        Map<List<Object>, Member> byKey = new HashMap<>();
        for (Map.Entry<List<Object>, List<Object>> entry : deepestKeys.entrySet()) {
            Member member = members.get(entry.getValue());
            if (member != null) {
                byKey.put(entry.getKey(), member);
            }
        }
        return Optional.of(new Follow(deepestRows, byKey));
    }

    /** The key path of the second level for each key path of the first, when every row agrees; null when not. */
    private static Map<List<Object>, List<Object>> dependent(DimensionRows rows) {
        Map<List<Object>, List<Object>> keys = new HashMap<>();
        for (List<List<Object>> row : rows.rows()) {
            List<Object> set = row.get(0);
            List<Object> follower = row.get(1);
            if (set == null || follower == null) {
                return null;
            }
            List<Object> before = keys.putIfAbsent(set, follower);
            if (before != null && !before.equals(follower)) {
                return null;
            }
        }
        return keys;
    }
}
