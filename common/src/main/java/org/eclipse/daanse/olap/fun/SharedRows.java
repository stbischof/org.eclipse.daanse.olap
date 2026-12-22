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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.eclipse.daanse.olap.api.catalog.DimensionRows;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.evaluator.Evaluator;

/**
 * Whether members of different hierarchies of one dimension stand in rows of that dimension together, as EXISTING
 * and Exists ask over such hierarchies (SSAS keeps what shares rows). The reader is
 * asked once per level and other member, for all the members of the level at once, and the answer is kept for the
 * evaluation that asks: the 52 weeks of a year under one quarter are one read, not 52.
 *
 * <p>All members, calculated members, null members and measures restrict nothing. A reader that cannot tell (no rows
 * of the dimension, hierarchies over different sources) restricts nothing either.
 */
public final class SharedRows {

    private record Asked(Level level, Member other) {
    }

    private final Evaluator evaluator;
    private final Map<Asked, Optional<DimensionRows>> read = new HashMap<>();

    public SharedRows(Evaluator evaluator) {
        this.evaluator = evaluator;
    }

    /**
     * Whether the members of two tuples that stand on different hierarchies of one dimension stand in rows of that
     * dimension together.
     */
    public boolean standTogether(List<Member> left, List<Member> right) {
        for (Member l : left) {
            if (!restrictsRows(l)) {
                continue;
            }
            for (Member r : right) {
                if (!restrictsRows(r) || l.getHierarchy().equals(r.getHierarchy()) || l.getDimension() == null
                        || !l.getDimension().equals(r.getDimension())) {
                    continue;
                }
                if (!standTogether(l, r)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether a member stands in a row with a member of another hierarchy of its dimension. */
    public boolean standTogether(Member member, Member other) {
        Optional<DimensionRows> rows = read.computeIfAbsent(new Asked(member.getLevel(), other),
                asked -> evaluator.getCatalogReader().rowsOf(evaluator.getCube(),
                        List.of(asked.level(), asked.other().getLevel()), Map.of(asked.other().getLevel(), Set.of(asked.other()))));
        return rows.isEmpty() || rows.get().has(0, member);
    }

    /** Whether a member narrows the rows of its dimension: a stored member that is not the All member. */
    public static boolean restrictsRows(Member member) {
        return member != null && !member.isAll() && !member.isCalculated() && !member.isNull() && !member.isMeasure();
    }
}
