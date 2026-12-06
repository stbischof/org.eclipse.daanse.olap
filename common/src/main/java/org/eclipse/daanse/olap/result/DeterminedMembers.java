/*
 * Copyright (c) 2025 Contributors to the Eclipse Foundation.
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
package org.eclipse.daanse.olap.result;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.eclipse.daanse.olap.api.catalog.CatalogReader;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;

/**
 * The members the members of a slicer determine in the other hierarchies of their dimension, as Analysis Services
 * shows them on the slicer axis: a city its country, a month its year, a product code its whole range.
 * <p>
 * A dimension here has no attribute relationships of its own, so they are read off its hierarchies: a level of the
 * same name in two hierarchies is the same attribute, and a level above another in any hierarchy is what that one
 * relates to. A member determines what lies above it and nothing below; where its name leaves more than one member
 * above it, nothing is determined there. A calculated member determines nothing, and only the use of a dimension
 * the slicer names follows: another use of the same dimension is another dimension of the cube. Every member is
 * looked up through the reader, so only what the caller's role sees is determined.
 */
final class DeterminedMembers {

    private final CatalogReader reader;

    private final List<Member> named;

    DeterminedMembers(CatalogReader reader, List<Member> named) {
        this.reader = reader;
        this.named = named;
    }

    /**
     * The member the slicer's members determine in that hierarchy: the one at its deepest level whose member
     * follows; empty where none follows.
     */
    Optional<Member> of(Hierarchy hierarchy) {
        Map<String, String> known = knownNames(hierarchy.getDimension());
        if (known.isEmpty()) {
            return Optional.empty();
        }
        Member reached = null;
        for (Level level : ownLevels(hierarchy)) {
            String name = known.get(level.getName());
            if (name == null) {
                break;
            }
            List<Member> candidates = reached == null ? reader.getLevelMembers(level, false)
                    : reader.getMemberChildren(reached);
            List<Member> matching = candidates.stream()
                    .filter(member -> !member.isCalculated() && name.equals(member.getName())).toList();
            if (matching.size() != 1) {
                break;
            }
            reached = matching.getFirst();
        }
        return Optional.ofNullable(reached);
    }

    /**
     * The member name of every level, by its name, that the slicer's members of that dimension fix: their own levels
     * and those above them, then what the other hierarchies relate those to, until nothing more follows.
     */
    private Map<String, String> knownNames(Dimension dimension) {
        Map<String, String> known = new HashMap<>();
        for (Member member : named) {
            if (member.isCalculated() || member.isAll() || !dimension.equals(member.getHierarchy().getDimension())) {
                continue;
            }
            for (Member above = member; above != null && !above.isAll(); above = above.getParentMember()) {
                known.putIfAbsent(above.getLevel().getName(), above.getName());
            }
        }
        boolean grown = !known.isEmpty();
        while (grown) {
            grown = false;
            for (Hierarchy hierarchy : reader.getDimensionHierarchies(dimension)) {
                grown |= follow(ownLevels(hierarchy), known);
            }
        }
        return known;
    }

    /**
     * What one hierarchy adds: from the deepest of its levels already fixed, the levels above it that every member
     * of that name agrees on.
     */
    private boolean follow(List<Level> levels, Map<String, String> known) {
        for (int deepest = levels.size() - 1; deepest > 0; deepest--) {
            String name = known.get(levels.get(deepest).getName());
            if (name == null) {
                continue;
            }
            List<Level> above = levels.subList(0, deepest);
            if (above.stream().allMatch(level -> known.containsKey(level.getName()))) {
                return false;
            }
            List<Member> candidates = new ArrayList<>();
            for (Member member : reader.getLevelMembers(levels.get(deepest), false)) {
                if (!member.isCalculated() && name.equals(member.getName()) && agrees(member, known)) {
                    candidates.add(member);
                }
            }
            if (candidates.isEmpty()) {
                return false;
            }
            boolean grown = false;
            for (Level level : above) {
                if (known.containsKey(level.getName())) {
                    continue;
                }
                String agreed = null;
                boolean one = true;
                for (Member candidate : candidates) {
                    String at = nameAt(candidate, level);
                    if (at == null || (agreed != null && !agreed.equals(at))) {
                        one = false;
                        break;
                    }
                    agreed = at;
                }
                if (one && agreed != null) {
                    known.put(level.getName(), agreed);
                    grown = true;
                }
            }
            return grown;
        }
        return false;
    }

    /** Whether a member's own level and those above it name what is already fixed. */
    private static boolean agrees(Member member, Map<String, String> known) {
        for (Member above = member; above != null && !above.isAll(); above = above.getParentMember()) {
            String fixed = known.get(above.getLevel().getName());
            if (fixed != null && !fixed.equals(above.getName())) {
                return false;
            }
        }
        return true;
    }

    /** The name of the member's ancestor, or itself, at that level. */
    private static String nameAt(Member member, Level level) {
        for (Member above = member; above != null; above = above.getParentMember()) {
            if (above.getLevel().equals(level)) {
                return above.getName();
            }
        }
        return null;
    }

    /** The levels of a hierarchy below its All level, top first. */
    private List<Level> ownLevels(Hierarchy hierarchy) {
        return reader.getHierarchyLevels(hierarchy).stream().filter(level -> !level.isAll())
                .map(Level.class::cast).toList();
    }
}
