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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/**
 * Where the members of the hierarchies come from. The All member is not the source's business.
 *
 * <p>Only {@link #roots} and {@link #children} have to be answered. Everything else has a default
 * that says "work it out": the runtime then derives the answer from those two. A source over
 * something large answers more itself, so that the runtime does not walk whole levels.
 */
public interface MemberSource {

    /** The members of the top level, in their order. */
    List<MemberSpec> roots(HierarchyRef hierarchy, ContextHint hint, QueryContext context);

    /**
     * The children of several members at once, in their order. A parent without children maps to an
     * empty list or is left out.
     */
    Map<MemberRef, List<MemberSpec>> children(List<MemberRef> parents, ContextHint hint, QueryContext context);

    /**
     * All members of a level with the key path of each parent, in hierarchical order; empty to let
     * the runtime walk down from the roots.
     */
    default Optional<List<PlacedMember>> levelMembers(LevelRef level, ContextHint hint, QueryContext context) {
        return Optional.empty();
    }

    /** The member a name path leads to, top level first; empty to let the runtime walk the names down. */
    default Optional<PlacedMember> byNamePath(HierarchyRef hierarchy, List<String> namePath, QueryContext context) {
        return Optional.empty();
    }

    /** The members of a level from one to another, both included; empty to let the runtime slice the level. */
    default Optional<List<PlacedMember>> range(MemberRef from, MemberRef to, QueryContext context) {
        return Optional.empty();
    }

    /**
     * The member a number of places after (or, negative, before) a member on its level. The outer
     * Optional is empty to let the runtime work it out; the inner one is empty when there is no
     * such member.
     */
    default Optional<Optional<PlacedMember>> lead(MemberRef member, int places, QueryContext context) {
        return Optional.empty();
    }

    /** How many members a level has; empty when only counting them would tell. */
    default OptionalLong levelCardinality(LevelRef level) {
        return OptionalLong.empty();
    }

    /**
     * How many members the runtime would read for a level, counted without reading them: empty where one member can
     * stand for several keys or where the source cannot count.
     */
    default OptionalLong memberCount(LevelRef level) {
        return OptionalLong.empty();
    }

    /**
     * The members of a level whose name, or caption, is the text in any case, each with the key path of its parent:
     * the read a request for members by name or caption makes. Empty to let the runtime read the level whole.
     */
    default Optional<List<PlacedMember>> levelMembersCalled(LevelRef level, String text, boolean caption,
            QueryContext context) {
        return Optional.empty();
    }

    /**
     * The rows of a dimension projected to the key paths of the levels, distinct: each row one key path per level in
     * the order given, for a source that names rows of the dimension beside its facts (a dimension table). The
     * levels are of one dimension and of different hierarchies, all in one cube. Empty to let the runtime read the
     * rows from the facts -- a pair without facts then does not stand together, where Analysis Services reads the
     * dimension and would.
     */
    default Optional<Set<List<List<Object>>>> rows(List<LevelRef> levels, QueryContext context) {
        return Optional.empty();
    }

    /**
     * A member together with where it sits.
     *
     * @param parentKeyPath the key path of its parent; empty for a member of the top level
     */
    record PlacedMember(List<Object> parentKeyPath, MemberSpec member) {

        public PlacedMember {
            parentKeyPath = List.copyOf(parentKeyPath);
        }
    }
}
